package com.juaneuse.voxel.rendering;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import com.juaneuse.voxel.engine.world.ChunkPos;
import com.juaneuse.voxel.engine.world.FiniteVoxelWorld;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ChunkRebuildQueueTest {
    private final FiniteVoxelWorld world = new FiniteVoxelWorld(128, 16, 16);
    private final AtomicLong now = new AtomicLong();
    private final List<ChunkPos> built = new ArrayList<>();
    private final List<ChunkPos> logged = new ArrayList<>();

    @Test
    void capsAttemptsAndAcknowledgesOnlyCompletedWork() {
        dirty(0); dirty(1); dirty(2); dirty(2);
        var queue = queue(2, 100, built::add);
        runFrame(queue);
        assertThat(built).containsExactly(pos(0), pos(1));
        assertThat(world.getDirtyChunks()).containsExactly(pos(2));
        assertThat(queue.attempts()).isEqualTo(2);
        assertThat(queue.successes()).isEqualTo(2);
        runFrame(queue);
        assertThat(built).containsExactly(pos(0), pos(1), pos(2));
        assertThat(world.getDirtyChunks()).isEmpty();
        runFrame(queue);
        assertThat(queue.attempts()).isZero();
        assertThat(queue.elapsedNs()).isZero();
    }

    @Test
    void stopsStartingRebuildsAfterTheCooperativeDeadline() {
        dirty(0); dirty(1);
        var queue = queue(2, 100, p -> {
            built.add(p);
            now.addAndGet(120);
        });
        runFrame(queue);
        assertThat(built).containsExactly(pos(0));
        assertThat(queue.elapsedNs()).isEqualTo(120);
        assertThat(world.getDirtyChunks()).containsExactly(pos(1));
        runFrame(queue);
        assertThat(built).containsExactly(pos(0), pos(1));
    }

    @Test
    void backsOffFailuresAndRetriesTheLatestEditWithoutLoggingAgain() {
        dirty(0); dirty(1);
        var queue = queue(1, 100, p -> {
            built.add(p);
            if (p.equals(pos(0)) && world.getBlockId(1, 1, 1) != 3) {
                throw new IllegalStateException("test failure");
            }
        });
        runFrame(queue);
        assertThat(queue.attempts()).isEqualTo(1);
        assertThat(queue.failures()).isEqualTo(1);
        assertThat(queue.successes()).isZero();
        assertThat(world.getDirtyChunks()).containsExactlyInAnyOrder(pos(0), pos(1));
        runFrame(queue);
        for (int i = 0; i < 13; i++) runFrame(queue);
        assertThat(built).containsExactly(pos(0), pos(1));
        runFrame(queue);
        assertThat(built).containsExactly(pos(0), pos(1), pos(0));
        assertThat(logged).containsExactly(pos(0));
        world.setBlockId(1, 1, 1, (byte) 3);
        runFrame(queue);
        assertThat(built).containsExactly(pos(0), pos(1), pos(0), pos(0));
        assertThat(world.getDirtyChunks()).isEmpty();
        assertThat(queue.successes()).isEqualTo(1);
    }

    @Test
    void propagatesJvmMemoryExhaustionWithTheRevisionStillPending() {
        dirty(0);
        var queue = queue(2, 100, position -> { throw new OutOfMemoryError("fixture"); });
        assertThatThrownBy(() -> runFrame(queue)).isInstanceOf(OutOfMemoryError.class);
        assertThat(world.getDirtyChunks()).containsExactly(pos(0));
        assertThat(logged).isEmpty();
    }

    @Test
    void gpuMemoryExhaustionDoesNotRetryAnUnchangedUploadAndLeavesOtherWorkEligible() {
        dirty(0); dirty(1);
        var queue = queue(1, 100, position -> {
            if (position.equals(pos(0)) && world.getBlockId(1, 1, 1) != 3) {
                throw new ChunkMesh.UploadMemoryExhausted();
            }
            built.add(position);
        });
        for (int frame = 0; frame < 250; frame++) runFrame(queue);
        assertThat(built).containsExactly(pos(1));
        assertThat(logged).containsExactly(pos(0));
        assertThat(world.getDirtyChunks()).containsExactly(pos(0));
        world.setBlockId(1, 1, 1, (byte) 3);
        runFrame(queue);
        assertThat(built).containsExactly(pos(1), pos(0));
        assertThat(world.getDirtyChunkCount()).isZero();
    }

    @Test
    void schedulesEmptyMeshRemovalAfterTheLastBlockIsCleared() {
        dirty(0);
        var queue = queue(1, 100, p -> {
            if (world.getBlockId(1, 1, 1) == 0) built.remove(p);
            else built.add(p);
        });
        runFrame(queue);
        world.setBlockId(1, 1, 1, (byte) 0);
        runFrame(queue);
        assertThat(built).isEmpty();
        assertThat(world.getDirtyChunks()).isEmpty();
        assertThat(queue.successes()).isEqualTo(1);
    }

    @Test
    void prefersNearbyVisibleChunksAndBreaksTiesByCoordinates() {
        dirty(7); dirty(1); dirty(0);
        var queue = queue(1, 100, built::add);
        queue.runFrame(16, 8, 8, p -> p.equals(pos(1)));
        assertThat(built).containsExactly(pos(1));

        world.setBlockId(17, 1, 1, (byte) 2);
        queue.runFrame(16, 8, 8, p -> false);
        assertThat(built).containsExactly(pos(1), pos(0));
    }

    @Test
    void givesTheOldestEligibleChunkARegularTurnDespiteNearbyEdits() {
        dirty(7);
        var queue = queue(1, 100, built::add);
        for (int i = 1; i <= 4; i++) {
            world.setBlockId(1, 1, 1, (byte) i);
            runFrame(queue);
        }
        assertThat(built).containsExactly(pos(0), pos(0), pos(0), pos(7));
        assertThat(world.getDirtyChunks()).containsExactly(pos(0));
    }

    @Test
    void capsTheRetryDelayAndKeepsPersistentFailuresPending() {
        dirty(0);
        var tried = new ArrayList<Integer>();
        var frame = new java.util.concurrent.atomic.AtomicInteger();
        var queue = queue(2, 100, p -> {
            tried.add(frame.get());
            throw new IllegalStateException("test failure");
        });
        for (int i = 1; i <= 400; i++) {
            frame.set(i);
            runFrame(queue);
        }
        assertThat(tried).containsExactly(1, 16, 46, 106, 226, 346);
        assertThat(logged).containsExactly(pos(0));
        assertThat(world.getDirtyChunks()).containsExactly(pos(0));
    }

    @Test
    void keepsANewerEditMadeDuringRebuildAndProcessesItNextFrame() {
        dirty(0);
        var queue = queue(1, 100, p -> {
            built.add(p);
            world.setBlockId(1, 1, 1, (byte) 2);
        });
        runFrame(queue);
        assertThat(queue.successes()).isEqualTo(1);
        assertThat(world.getDirtyChunks()).containsExactly(pos(0));
        runFrame(queue);
        assertThat(built).containsExactly(pos(0), pos(0));
        assertThat(world.getDirtyChunks()).isEmpty();
    }

    @Test
    void forgetsRetryStateWhenPendingWorkIsAcknowledgedElsewhere() {
        dirty(0);
        var queue = queue(1, 100, p -> { throw new IllegalStateException("test failure"); });
        runFrame(queue);
        assertThat(world.acknowledgeChunk(pos(0), world.dirtyRevision(pos(0)))).isTrue();
        runFrame(queue);
        assertThat(queue.attempts()).isZero();
        world.setBlockId(1, 1, 1, (byte) 2);
        runFrame(queue);
        assertThat(queue.failures()).isEqualTo(1);
        assertThat(logged).containsExactly(pos(0), pos(0));
    }

    @Test
    void schedulingAnotherCpuAttemptPreservesBackoffUntilPublication() {
        dirty(0);
        var attempts = new java.util.concurrent.atomic.AtomicInteger();
        var queue = new ChunkRebuildQueue(world, 1, 100, now::get, (p, revision) -> {
            if (attempts.incrementAndGet() % 2 == 0) throw new IllegalStateException("upload failed");
            return false; // CPU work submitted. No replacement published yet.
        }, (p, failure) -> logged.add(p));
        for (int frame = 0; frame < 40; frame++) runFrame(queue);
        assertThat(attempts.get()).isEqualTo(4);
        assertThat(logged).containsExactly(pos(0));
        assertThat(world.getDirtyChunkCount()).isOne();
    }

    private static void runFrame(ChunkRebuildQueue queue) {
        queue.runFrame(0, 0, 0, p -> false);
    }

    private ChunkRebuildQueue queue(int attempts, long budget, java.util.function.Consumer<ChunkPos> rebuild) {
        return new ChunkRebuildQueue(world, attempts, budget, now::get, rebuild, (p, failure) -> logged.add(p));
    }

    private void dirty(int x) {
        world.setBlockId(x * 16 + 1, 1, 1, (byte) 1);
    }

    private static ChunkPos pos(int x) {
        return new ChunkPos(x, 0, 0);
    }
}
