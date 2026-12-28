package com.juaneuse.voxel.engine.world;

import com.juaneuse.voxel.engine.jobs.CpuJobs;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

import com.juaneuse.voxel.engine.terrain.TerrainGenerator;
import com.juaneuse.voxel.engine.terrain.TerrainSettings;

/** The owning world thread schedules generation and publishes completed columns. */
public final class ChunkStreamingController {
    private static final int RETRY_INTERVAL = 8;

    public enum Operation { GENERATE, INSTALL, REMOVE }

    public record Failure(Operation operation, ChunkColumnPos position, RuntimeException cause) {}

    private final InfiniteVoxelWorld world;
    private final StreamingSettings settings;
    private final LongSupplier clock;
    private final Function<ChunkColumnPos, List<Chunk>> generateColumn;
    private final Predicate<ChunkColumnPos> removeColumn;
    private final List<ChunkColumnPos> target = new ArrayList<>();
    private final List<ChunkColumnPos> outsideRetention = new ArrayList<>();
    private final List<ChunkColumnPos> removed = new ArrayList<>();
    private final Map<ChunkColumnPos, Long> generationRetries = new HashMap<>();
    private final Map<ChunkColumnPos, Long> removalRetries = new HashMap<>();
    private final Comparator<ChunkColumnPos> nearFirst = Comparator.comparingInt(this::distance)
            .thenComparingInt(ChunkColumnPos::x).thenComparingInt(ChunkColumnPos::z);
    private final Comparator<ChunkColumnPos> farFirst = Comparator.<ChunkColumnPos>comparingInt(pos -> -distance(pos))
            .thenComparingInt(ChunkColumnPos::x).thenComparingInt(ChunkColumnPos::z);
    private ChunkColumnPos focus;
    private CpuJobs jobs;
    private CpuJobs.Scope scope;
    public CpuJobs.Scope jobScope() { return scope; }
    private boolean closed;
    private final Map<ChunkColumnPos, CpuJobs.Handle<List<Chunk>>> pending = new HashMap<>();

    /** Attach only before the first update. Null selects synchronous execution. */
    public void useJobs(CpuJobs jobs) {
        if (focus != null || closed) throw new IllegalStateException("Streaming already started or closed");
        this.jobs = jobs;
        scope = jobs == null ? null : jobs.newScope();
    }
    public CpuJobs jobs() { return jobs; }
    public int pendingGeneration() { return pending.size(); }
    public void close() {
        closed = true;
        pending.values().forEach(CpuJobs.Handle::cancel);
        pending.clear();
    }
    private boolean preferRemoval;
    private boolean settled;
    private long settledRevision;
    private long updateNumber;
    private int accepted, generationAttempts, completed, generated, generationFailures;
    private int installs, installFailures, cancellations;
    private long installationNs, synchronousGenerationNs;
    private int removalAttempts, removalFailures;
    private int peakResident;
    private long totalInstallations;
    public long totalInstallations() { return totalInstallations; }

    private long workDuration;
    private Failure lastFailure;

    public ChunkStreamingController(InfiniteVoxelWorld world, TerrainSettings terrain, StreamingSettings settings) {
        this(world, settings, System::nanoTime, generator(world, terrain), world::removeColumn);
    }

    ChunkStreamingController(InfiniteVoxelWorld world, StreamingSettings settings, LongSupplier clock,
                             Function<ChunkColumnPos, List<Chunk>> generateColumn, Predicate<ChunkColumnPos> removeColumn) {
        this.world = Objects.requireNonNull(world);
        this.settings = Objects.requireNonNull(settings);
        this.clock = Objects.requireNonNull(clock);
        this.generateColumn = Objects.requireNonNull(generateColumn);
        this.removeColumn = Objects.requireNonNull(removeColumn);
        int verticalSlots = ChunkCoordinates.chunk((int) world.bounds().maxY() - 1) + 1;
        if ((long) verticalSlots * settings.residentLimit() > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("The retention region exceeds the world's chunk slot capacity");
        }
        checkResidentLimit();
        peakResident = world.getResidentColumnCount();
    }

    private static Function<ChunkColumnPos, List<Chunk>> generator(InfiniteVoxelWorld world, TerrainSettings terrain) {
        var generator = new TerrainGenerator(Objects.requireNonNull(terrain));
        int height = (int) world.bounds().maxY();
        return pos -> generator.generateColumn(pos.x(), pos.z(), height);
    }

    /**
     * Updates terrain residency around the given world position. Coordinates use voxel floor semantics.
     * The first eligible operation may run even when selection used the budget. A running operation
     * finishes before the clock is checked again. Consume removedColumns before the next update.
     */
    public void update(double x, double z) {
        update(x, z, settings.workBudgetNs());
    }

    /** Cooperates with a caller's frame deadline while preserving the streaming operation limits. */
    public void update(double x, double z, long budgetNs) {
        if (closed) throw new IllegalStateException("Streaming session is closed");
        if (budgetNs <= 0) throw new IllegalArgumentException("Streaming budget must be positive");
        int cx = focusChunk(x);
        int cz = focusChunk(z);
        checkResidentLimit();
        long start = clock.getAsLong();
        updateNumber++;
        generationAttempts = generated = generationFailures = removalAttempts = removalFailures = 0;
        accepted = completed = installs = installFailures = cancellations = 0;
        lastFailure = null;
        removed.clear();
        try {
            if (focus == null || focus.x() != cx || focus.z() != cz) {
                focus = new ChunkColumnPos(cx, cz);
                rebuildTarget();
                pending.entrySet().removeIf(entry -> {
                    if (distance(entry.getKey()) <= settings.loadRadius()) {
                        entry.getValue().reprioritize(priority(entry.getKey()));
                        return false;
                    }
                    cancellations++;
                    entry.getValue().cancel();
                    return true;
                });
                settled = false;
            }
            if (settled && settledRevision == world.columnRevision()) return;
            settled = false;
            collectRemovals();
            generationRetries.keySet().removeIf(pos -> distance(pos) > settings.loadRadius()
                    || world.isColumnResident(pos));
            removalRetries.keySet().removeIf(pos -> distance(pos) <= settings.retentionRadius()
                    || !world.isColumnResident(pos));
            long limit = Math.min(settings.workBudgetNs(), budgetNs);
            if (jobs != null && !pending.isEmpty()) {
                for (var position : target) {
                    var request = pending.get(position);
                    if (request == null || !request.ready()) continue;
                    if (world.getResidentColumnCount() >= settings.residentLimit()) break;
                    integrate(position, pending.remove(position));
                    // Installation and submission have independent per-update caps.
                    if (lastFailure != null) return;
                    if (clock.getAsLong() - start >= limit) return;
                    break;
                }
            }
            stream(start, limit);
            if (generationAttempts == 0 && removalAttempts == 0 && outsideRetention.isEmpty()
                    && generationRetries.isEmpty() && removalRetries.isEmpty()) {
                // With no removals and no retries, only skip if all target data is present.
                settled = target.stream().allMatch(world::isColumnResident);
                settledRevision = world.columnRevision();
            }
        } finally {
            workDuration = clock.getAsLong() - start;
        }
    }

    private static int focusChunk(double coordinate) {
        if (!Double.isFinite(coordinate) || coordinate < Integer.MIN_VALUE
                || coordinate >= (long) Integer.MAX_VALUE + 1) {
            throw new IllegalArgumentException("Focus is outside the integer voxel grid");
        }
        return ChunkCoordinates.chunk((int) Math.floor(coordinate));
    }

    private void checkResidentLimit() {
        if (world.getResidentColumnCount() > settings.residentLimit()) {
            throw new IllegalArgumentException("The world already exceeds the controller's resident column limit");
        }
    }

    private void rebuildTarget() {
        target.clear();
        int radius = settings.loadRadius();
        for (int x = focus.x() - radius; x <= focus.x() + radius; x++) {
            for (int z = focus.z() - radius; z <= focus.z() + radius; z++) {
                if (ChunkColumnPos.supports(x, z)) {
                    target.add(new ChunkColumnPos(x, z));
                }
            }
        }
        target.sort(nearFirst);
    }

    private void collectRemovals() {
        outsideRetention.clear();
        world.forEachResidentColumn(pos -> {
            if (distance(pos) > settings.retentionRadius()) {
                outsideRetention.add(pos);
            }
        });
        outsideRetention.sort(farFirst);
    }

    private int distance(ChunkColumnPos pos) {
        return Math.max(Math.abs(pos.x() - focus.x()), Math.abs(pos.z() - focus.z()));
    }

    private void stream(long start, long budgetNs) {
        while (generationAttempts < settings.maxGenerationAttempts() || removalAttempts < settings.maxRemovalAttempts()) {
            boolean attemptedWork = generationAttempts + removalAttempts > 0;
            if (attemptedWork && clock.getAsLong() - start >= budgetNs) {
                break;
            }
            boolean mayGenerate = generationAttempts < settings.maxGenerationAttempts()
                    && world.getResidentColumnCount() < settings.residentLimit();
            var load = mayGenerate ? nextEligible(target, generationRetries, false) : null;
            var unload = removalAttempts < settings.maxRemovalAttempts()
                    ? nextEligible(outsideRetention, removalRetries, true) : null;
            if (load == null && unload == null) {
                break;
            }
            if (attemptedWork && clock.getAsLong() - start >= budgetNs) {
                break;
            }
            if (unload != null && (load == null || preferRemoval)) {
                tryRemove(unload);
                preferRemoval = false;
            } else {
                tryGenerate(load);
                preferRemoval = true;
            }
        }
    }

    private ChunkColumnPos nextEligible(List<ChunkColumnPos> positions, Map<ChunkColumnPos, Long> retries,
                                        boolean mustBeResident) {
        if (!mustBeResident && jobs != null) {
            jobs.checkHealth();
            if (!jobs.available(CpuJobs.Kind.TERRAIN)) return null;
        }
        for (ChunkColumnPos pos : positions) {
            if (!mustBeResident && pending.containsKey(pos)) continue;
            Long retry = retries.get(pos);
            if ((retry == null || updateNumber - retry >= 0) && world.isColumnResident(pos) == mustBeResident) {
                return pos;
            }
        }
        return null;
    }

    private int priority(ChunkColumnPos pos) {
        return distance(pos) <= settings.safetyRadius() ? 0 : 2;
    }

    private void tryGenerate(ChunkColumnPos pos) {
        generationAttempts++;
        if (scope != null) {
            var generator = generateColumn;
            var handle = scope.submit(CpuJobs.Kind.TERRAIN, priority(pos), () -> generator.apply(pos));
            if (handle != null) {
                pending.put(pos, handle);
                accepted++;
            }
            return;
        }
        accepted++;
        integrate(pos, null);
    }

    private void integrate(ChunkColumnPos pos, CpuJobs.Handle<List<Chunk>> request) {
        List<Chunk> data;
        try {
            if (request != null) {
                data = request.take();
            } else {
                long start = System.nanoTime();
                try {
                    data = generateColumn.apply(pos);
                } finally {
                    synchronousGenerationNs += System.nanoTime() - start;
                }
            }
            completed++;
        } catch (RuntimeException failure) {
            generationFailures++;
            lastFailure = new Failure(Operation.GENERATE, pos, failure);
            generationRetries.put(pos, updateNumber + RETRY_INTERVAL);
            return;
        }
        if (world.isColumnResident(pos)) return;
        installs++;
        long start = System.nanoTime();
        try {
            world.installColumn(pos, data);
        } catch (RuntimeException failure) {
            if (world.isColumnResident(pos)) throw failure;
            installFailures++;
            lastFailure = new Failure(Operation.INSTALL, pos, failure);
            generationRetries.put(pos, updateNumber + RETRY_INTERVAL);
            return;
        } finally {
            installationNs += System.nanoTime() - start;
        }
        generationRetries.remove(pos);
        generated++;
        totalInstallations++;
        peakResident = Math.max(peakResident, world.getResidentColumnCount());
    }

    private void tryRemove(ChunkColumnPos pos) {
        removalAttempts++;
        try {
            if (!removeColumn.test(pos)) {
                throw new IllegalStateException("The resident column could not be removed");
            }
        } catch (RuntimeException failure) {
            if (!world.isColumnResident(pos)) {
                throw failure;
            }
            removalFailures++;
            lastFailure = new Failure(Operation.REMOVE, pos, failure);
            removalRetries.put(pos, updateNumber + RETRY_INTERVAL);
            return;
        }
        removalRetries.remove(pos);
        removed.add(pos);
    }

    public ChunkedVoxelAccess voxelAccess() {
        return world;
    }

    public StreamingSettings settings() {
        return settings;
    }

    /** The current focus column, or null before the first update. */
    public ChunkColumnPos focus() {
        return focus;
    }

    /** Immutable snapshot of removed positions from the latest update, in removal order. */
    public List<ChunkColumnPos> removedColumns() {
        return List.copyOf(removed);
    }

    /** Latest recoverable failure in the current update, or null. JVM errors propagate. */
    public Failure lastFailure() {
        return lastFailure;
    }

    /** Computes a snapshot on demand. Readiness refers to resident terrain. */
    public boolean safetyReady() {
        if (focus == null) return false;
        for (var position : target) {
            if (distance(position) > settings.safetyRadius()) break;
            if (!world.isColumnResident(position)) return false;
        }
        return true;
    }

    /** Number of unavailable columns in the current focus's clipped safety square. */
    public int missingSafetyColumns() {
        int missing = 0;
        for (var position : target) {
            if (distance(position) > settings.safetyRadius()) break;
            if (!world.isColumnResident(position)) missing++;
        }
        return missing;
    }

    public StreamingStatistics statistics() {
        int missing = 0;
        boolean safetyReady = focus != null;
        for (ChunkColumnPos pos : target) {
            if (!world.isColumnResident(pos)) {
                missing++;
                if (distance(pos) <= settings.safetyRadius()) {
                    safetyReady = false;
                }
            }
        }
        return new StreamingStatistics(focus, target.size(), world.getResidentColumnCount(), missing,
                outsideRetention.size() - removed.size(), focus != null && world.isColumnResident(focus), safetyReady,
                accepted, completed, generationFailures, installs, generated, installFailures, cancellations, removalAttempts, removed.size(), removalFailures,
                workDuration, peakResident, world.getRetainedEditCount(), installationNs, synchronousGenerationNs);
    }
}
