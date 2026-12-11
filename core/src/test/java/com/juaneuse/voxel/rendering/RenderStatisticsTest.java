package com.juaneuse.voxel.rendering;

import com.juaneuse.voxel.engine.world.FiniteVoxelWorld;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RenderStatisticsTest {
    @Test
    void tracksWorldCountsAndResetsSubmissionAndRebuildCountersEachFrame() {
        var world = new FiniteVoxelWorld(64, 16, 16);
        world.setBlockId(1, 1, 1, (byte) 1);
        world.setBlockId(17, 1, 1, (byte) 1);
        var queue = new ChunkRebuildQueue(world, 2, 100, () -> 1,
                p -> { if (p.x() == 1) throw new IllegalStateException(); }, (p, failure) -> {});
        var statistics = new RenderStatistics(742019L);
        statistics.beginFrame(.02f, 50, -.5, 16.25, -16.01);
        queue.runFrame(0, 0, 0, p -> true);
        statistics.recordWorld(world, 3, queue);
        statistics.submit(12, 6);
        statistics.submit(4, 2);
        statistics.culledMeshes++;
        statistics.sampleHeap(0);
        assertThat(statistics.frameSeconds).isEqualTo(.02f);
        assertThat(statistics.fps).isEqualTo(50);
        assertThat(statistics.chunkX).isEqualTo(-1);
        assertThat(statistics.chunkY).isEqualTo(1);
        assertThat(statistics.chunkZ).isEqualTo(-2);
        assertThat(statistics.totalSlots).isEqualTo(4);
        assertThat(statistics.allocatedChunks).isEqualTo(2);
        assertThat(statistics.pendingChunks).isEqualTo(1);
        assertThat(statistics.rebuildAttempts).isEqualTo(statistics.rebuiltChunks + statistics.rebuildFailures);
        assertThat(statistics.rebuildFailures).isEqualTo(1);
        assertThat(statistics.activeMeshes).isEqualTo(statistics.submittedMeshes + statistics.culledMeshes);
        assertThat(statistics.submittedVertices).isEqualTo(16);
        assertThat(statistics.submittedTriangles).isEqualTo(8);
        assertThat(statistics.heapUsedBytes).isBetween(1L, statistics.heapCommittedBytes);

        statistics.beginFrame(.01f, 100, 0, 0, 0);
        queue.runFrame(0, 0, 0, p -> true);
        statistics.recordWorld(world, 3, queue);
        assertThat(statistics.submittedMeshes).isZero();
        assertThat(statistics.culledMeshes).isZero();
        assertThat(statistics.submittedVertices).isZero();
        assertThat(statistics.submittedTriangles).isZero();
        assertThat(statistics.rebuildAttempts).isZero();
        assertThat(statistics.rebuildFailures).isZero();
        assertThat(statistics.pendingChunks).isEqualTo(1);
    }
}
