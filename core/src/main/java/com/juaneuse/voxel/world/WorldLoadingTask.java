package com.juaneuse.voxel.world;

import com.juaneuse.voxel.engine.jobs.CpuJobs;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.function.Function;
import java.util.function.LongSupplier;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Disposable;
import com.juaneuse.voxel.engine.terrain.TerrainGenerator;
import com.juaneuse.voxel.engine.world.ChunkColumnPos;
import com.juaneuse.voxel.engine.world.ChunkPos;
import com.juaneuse.voxel.rendering.GraphicsDisposal;

/** One session's initialization on the render thread. Also runs with fake graphics in unit tests. */
public final class WorldLoadingTask<M extends WorldLoadingTask.InitialMeshes, S extends Disposable> implements Disposable {
    public enum Stage { PREPARE, TERRAIN, SPAWN, GRAPHICS, MESHES, SESSION, READY, TRANSFERRED, DISPOSED }

    public interface InitialMeshes extends Disposable {
        default void prepare(ChunkColumnPos focus) {}
        void build(ChunkPos position);
        default boolean prefetch(ChunkPos position) { return true; }
        default boolean tryBuild(ChunkPos position) { build(position); return true; }
        default long geometryNs() { return 0; }
        default long uploadNs() { return 0; }
    }

    @FunctionalInterface
    public interface SessionFactory<M, S> {
        /** On success the session owns the meshes. On failure they still belong to the task. */
        S create(World world, M meshes, Vector3 spawn);
    }

    private record PendingMesh(ChunkPos position, long revision) {}

    private CpuJobs jobs;
    public void useJobs(CpuJobs jobs) {
        if (stage != Stage.PREPARE) throw new IllegalStateException("Loading already started");
        this.jobs = jobs;
    }
    private final WorldSettings settings;
    private final Function<World, M> createMeshes;
    private final SessionFactory<M, S> createSession;
    private final int columnsPerFrame;
    private final int meshesPerFrame;
    private final long budgetNs;
    private final LongSupplier clock;
    private final List<PendingMesh> pending = new ArrayList<>();
    private Stage stage = Stage.PREPARE;
    private World world;
    private TerrainGenerator generator;
    private Vector3 spawn;
    private M meshes;
    private S session;
    private int columns, generated, built, scheduled;
    private long terrainNs, meshNs, maxUpdateNs;
    private final long[] stageNs = new long[Stage.values().length];
    private long geometryNs, uploadNs;

    public WorldLoadingTask(WorldSettings settings, Function<World, M> createMeshes,
                            SessionFactory<M, S> createSession, int columnsPerFrame, int meshesPerFrame,
                            long budgetNs, LongSupplier clock) {
        if (columnsPerFrame < 1 || meshesPerFrame < 1 || budgetNs < 1) {
            throw new IllegalArgumentException("Loading budgets must be positive");
        }
        this.settings = settings;
        this.createMeshes = createMeshes;
        this.createSession = createSession;
        this.columnsPerFrame = columnsPerFrame;
        this.meshesPerFrame = meshesPerFrame;
        this.budgetNs = budgetNs;
        this.clock = clock;
    }

    /** A frame works on one stage and checks the shared deadline before starting another unit. */
    public void update() {
        long start = clock.getAsLong();
        Stage current = stage;
        try {
            switch (current) {
                case PREPARE -> {
                    world = new World(settings, false);
                    if (world.streaming() == null) {
                        generator = new TerrainGenerator(settings.terrain());
                        columns = world.generationUnits();
                    } else {
                        world.streaming().useJobs(jobs);
                        int diameter = 2 * world.streaming().settings().loadRadius() + 1;
                        columns = diameter * diameter;
                    }
                    stage = Stage.TERRAIN;
                }
                case TERRAIN -> {
                    if (world.streaming() == null) {
                        for (int i = 0; i < columnsPerFrame && generated < columns && hasTime(start, i); i++) {
                            world.generate(generated, generator);
                            generated++;
                        }
                    } else {
                        // One bounded streaming update per loading frame. At the origin the target is never clipped.
                        var streaming = world.streaming();
                        streaming.update(World.INFINITE_SPAWN_CENTER, World.INFINITE_SPAWN_CENTER, budgetNs);
                        var failure = streaming.lastFailure();
                        if (failure != null) {
                            throw new IllegalStateException("No se pudo generar el terreno inicial.", failure.cause());
                        }
                        var stats = streaming.statistics();
                        generated = stats.targetColumns() - stats.missingTargetColumns();
                    }
                    if (generated == columns) {
                        generator = null;
                        stage = Stage.SPAWN;
                    }
                }
                case SPAWN -> {
                    spawn = world.findSpawn();
                    stage = Stage.GRAPHICS;
                }
                case GRAPHICS -> {
                    prepareMeshWork();
                    meshes = createMeshes.apply(world);
                    if (world.streaming() != null) meshes.prepare(world.streaming().focus());
                    stage = Stage.MESHES;
                }
                case MESHES -> {
                    if (jobs != null) {
                        for (int i = 0; i < meshesPerFrame && scheduled < pending.size() && hasTime(start, i); i++) {
                            if (!meshes.prefetch(pending.get(scheduled).position())) break;
                            scheduled++;
                        }
                    }
                    for (int i = 0; i < meshesPerFrame && built < (jobs == null ? pending.size() : scheduled) && hasTime(start, jobs == null ? i : 1+i); i++) {
                        var work = pending.get(built);
                        if (!meshes.tryBuild(work.position())) break;
                        world.renderAccess().acknowledgeChunk(work.position(), work.revision());
                        built++;
                    }
                    if (built == pending.size()) {
                        pending.clear();
                        stage = Stage.SESSION;
                    }
                }
                case SESSION -> {
                    geometryNs = meshes.geometryNs();
                    uploadNs = meshes.uploadNs();
                    session = createSession.create(world, meshes, spawn);
                    meshes = null;
                    world = null;
                    spawn = null;
                    stage = Stage.READY;
                }
                default -> { }
            }
        } catch (RuntimeException | Error failure) {
            GraphicsDisposal.release(failure, this);
            throw failure;
        } finally {
            long elapsed = clock.getAsLong() - start;
            maxUpdateNs = Math.max(maxUpdateNs, elapsed);
            stageNs[current.ordinal()] += elapsed;
            if (current == Stage.TERRAIN) terrainNs += elapsed;
            if (current == Stage.MESHES) meshNs += elapsed;
        }
    }

    private void prepareMeshWork() {
        var voxels = world.renderAccess();
        var dirty = new HashMap<ChunkPos, Long>();
        // Include an emergency foothold if spawn validation had to create one.
        voxels.forEachDirtyChunk(dirty::put);
        voxels.forEachAllocatedChunk(position -> {
            if (!world.rendersInitially(position)) return;
            Long revision = dirty.remove(position);
            pending.add(new PendingMesh(position, revision == null ? 0L : revision));
        });
        // Unallocated finite slots are known empty and have no initial mesh to build.
        if (world.streaming() == null) dirty.forEach(voxels::acknowledgeChunk);
    }

    private boolean hasTime(long start, int attempts) {
        return attempts == 0 || clock.getAsLong() - start < budgetNs;
    }

    public Stage stage() {
        return stage;
    }

    /** Weighted fractions of completed units in each stage. */
    public float progress() {
        return switch (stage) {
            case PREPARE, DISPOSED -> 0f;
            case TERRAIN -> 0.05f + 0.45f * generated / columns;
            case SPAWN -> 0.50f;
            case GRAPHICS -> 0.53f;
            case MESHES -> pending.isEmpty() ? 0.95f : 0.55f + 0.40f * built / pending.size();
            case SESSION -> 0.95f;
            case READY, TRANSFERRED -> 1f;
        };
    }

    public long terrainNs() { return terrainNs; }
    public long meshNs() { return meshNs; }
    public long maxUpdateNs() { return maxUpdateNs; }
    public long stageNs(Stage stage) { return stageNs[stage.ordinal()]; }
    public long geometryNs() { return geometryNs; }
    public long uploadNs() { return uploadNs; }

    public S takeSession() {
        if (stage != Stage.READY) {
            throw new IllegalStateException("No completed session to transfer");
        }
        S result = session;
        session = null;
        stage = Stage.TRANSFERRED;
        return result;
    }

    @Override
    public void dispose() {
        stage = Stage.DISPOSED;
        var ownedSession = session;
        var ownedMeshes = meshes;
        if (world != null && world.streaming() != null) world.streaming().close();
        session = null;
        meshes = null;
        world = null;
        generator = null;
        spawn = null;
        pending.clear();
        Throwable failure = GraphicsDisposal.release(null, ownedSession);
        GraphicsDisposal.rethrow(GraphicsDisposal.release(failure, ownedMeshes));
    }
}
