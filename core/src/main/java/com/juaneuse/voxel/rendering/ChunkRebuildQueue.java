package com.juaneuse.voxel.rendering;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.ObjLongConsumer;
import java.util.function.Predicate;

import com.juaneuse.voxel.engine.world.ChunkPos;
import com.juaneuse.voxel.engine.world.DirtyChunkAccess;

import static com.juaneuse.voxel.engine.world.ChunkCoordinates.SIZE;
import static com.juaneuse.voxel.engine.world.ChunkCoordinates.global;

/** Schedules authoritative world entries. Only failed entries need additional state here. */
final class ChunkRebuildQueue {
    private static final int INITIAL_RETRY_FRAMES = 15;
    private static final int MAX_RETRY_FRAMES = 120;
    private static final int OLDEST_INTERVAL = 4;

    private final DirtyChunkAccess world;
    private final int maxAttempts;
    private final long budgetNs;
    private final LongSupplier clock;
    private final Consumer<ChunkPos> rebuild;
    private final BiConsumer<ChunkPos, Throwable> reportFailure;
    private final Map<ChunkPos, Retry> retries = new HashMap<>();
    private final ObjLongConsumer<ChunkPos> select = this::consider;
    private long frame;
    private int attemptsSinceOldest;
    private Predicate<ChunkPos> visible;
    private double playerX, playerY, playerZ;
    private double selectedBand, selectedDistance;
    private boolean selectedVisible;
    private ChunkPos selected;
    private long selectedRevision;
    private int attempts;
    private int successes;
    private long elapsedNs;

    private record Retry(long revision, long nextFrame, int delay) {
    }

    ChunkRebuildQueue(DirtyChunkAccess world, int maxAttempts, long budgetNs, LongSupplier clock,
                      Consumer<ChunkPos> rebuild, BiConsumer<ChunkPos, Throwable> reportFailure) {
        if (maxAttempts < 1 || budgetNs < 1) {
            throw new IllegalArgumentException("Mesh rebuild limits must be positive");
        }
        this.world = world;
        this.maxAttempts = maxAttempts;
        this.budgetNs = budgetNs;
        this.clock = clock;
        this.rebuild = rebuild;
        this.reportFailure = reportFailure;
    }

    void runFrame(double x, double y, double z, Predicate<ChunkPos> visible) {
        frame++;
        attempts = 0;
        successes = 0;
        elapsedNs = 0;
        if (!retries.isEmpty()) {
            retries.keySet().removeIf(position -> world.dirtyRevision(position) == 0);
        }
        if (world.getDirtyChunkCount() == 0) {
            return;
        }
        playerX = x;
        playerY = y;
        playerZ = z;
        this.visible = visible;
        long start = clock.getAsLong();
        while (attempts < maxAttempts && world.getDirtyChunkCount() > 0) {
            if (attempts > 0 && clock.getAsLong() - start >= budgetNs) {
                break;
            }
            selected = null;
            world.forEachDirtyChunk(select);
            if (selected == null || (attempts > 0 && clock.getAsLong() - start >= budgetNs)) {
                break;
            }

            attempts++;
            attemptsSinceOldest = preferOldest() ? 0 : attemptsSinceOldest + 1;
            try {
                rebuild.accept(selected);
                world.acknowledgeChunk(selected, selectedRevision);
                retries.remove(selected);
                successes++;
            } catch (RuntimeException | OutOfMemoryError failure) {
                Retry previous = retries.get(selected);
                int delay = previous == null || previous.revision != selectedRevision
                        ? INITIAL_RETRY_FRAMES : Math.min(previous.delay * 2, MAX_RETRY_FRAMES);
                retries.put(selected, new Retry(selectedRevision, frame + delay, delay));
                if (previous == null) {
                    reportFailure.accept(selected, failure);
                }
            }
        }
        selected = null;
        elapsedNs = clock.getAsLong() - start;
        this.visible = null;
    }

    private boolean preferOldest() {
        return attemptsSinceOldest == OLDEST_INTERVAL - 1;
    }

    private void consider(ChunkPos position, long revision) {
        if (preferOldest() && selected != null) {
            return;
        }
        Retry retry = retries.get(position);
        if (retry != null && retry.revision == revision && frame < retry.nextFrame) {
            return;
        }
        if (preferOldest()) {
            selected = position;
            selectedRevision = revision;
            return;
        }

        double dx = global(position.x(), 0) + SIZE / 2.0 - playerX;
        double dy = global(position.y(), 0) + SIZE / 2.0 - playerY;
        double dz = global(position.z(), 0) + SIZE / 2.0 - playerZ;
        double distance = dx * dx + dy * dy + dz * dz;
        double band = Math.floor(distance / (SIZE * SIZE));
        if (selected != null && band > selectedBand) {
            return;
        }
        boolean inView = visible.test(position);
        if (selected == null || band < selectedBand || betterWithinBand(position, inView, distance)) {
            selected = position;
            selectedRevision = revision;
            selectedBand = band;
            selectedDistance = distance;
            selectedVisible = inView;
        }
    }

    private boolean betterWithinBand(ChunkPos position, boolean inView, double distance) {
        if (inView != selectedVisible) {
            return inView;
        }
        if (distance != selectedDistance) {
            return distance < selectedDistance;
        }
        if (position.x() != selected.x()) {
            return position.x() < selected.x();
        }
        if (position.y() != selected.y()) {
            return position.y() < selected.y();
        }
        return position.z() < selected.z();
    }

    int attempts() { return attempts; }
    int successes() { return successes; }
    int failures() { return attempts - successes; }
    long elapsedNs() { return elapsedNs; }
}
