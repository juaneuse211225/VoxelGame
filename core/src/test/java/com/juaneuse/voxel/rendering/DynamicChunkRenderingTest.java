package com.juaneuse.voxel.rendering;

import java.util.List;

import com.juaneuse.voxel.engine.terrain.TerrainSettings;
import com.juaneuse.voxel.engine.world.Chunk;
import com.juaneuse.voxel.engine.world.ChunkColumnPos;
import com.juaneuse.voxel.engine.world.ChunkPos;
import com.juaneuse.voxel.engine.world.ChunkStreamingController;
import com.juaneuse.voxel.engine.world.InfiniteVoxelWorld;
import com.juaneuse.voxel.engine.world.StreamingSettings;
import org.junit.jupiter.api.Test;

import static com.juaneuse.voxel.rendering.ChunkMeshCacheTest.CENTER;
import static com.juaneuse.voxel.rendering.ChunkMeshCacheTest.ORIGIN;
import static com.juaneuse.voxel.rendering.ChunkMeshCacheTest.solid;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DynamicChunkRenderingTest {
    private static final TerrainSettings TERRAIN = new TerrainSettings(742019, 24, 12, .025, 4, .5, 2);

    @Test
    void validatesTheDataMarginBeforeAllocatingGraphicalResources() {
        var streaming = new ChunkStreamingController(new InfiniteVoxelWorld(), TERRAIN, StreamingSettings.DEFAULT);
        assertThat(WorldRenderer.validateRadius(streaming, 3)).isEqualTo(3);
        assertThatThrownBy(() -> new WorldRenderer(streaming, 742019, 4)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new WorldRenderer(streaming, 742019, -1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void consumesSeveralRemovalsIncludingEmptyColumnsAndEvictsVerticalMeshesAndRetries() {
        var world = new InfiniteVoxelWorld();
        var west = new ChunkColumnPos(-1, 0);
        var westLower = new ChunkPos(-1, 0, 0);
        var westUpper = new ChunkPos(-1, 1, 0);
        world.installColumn(west, List.of(solid(westLower), solid(westUpper)));
        world.installColumn(new ChunkColumnPos(-1, -1), List.of());
        world.installColumn(CENTER, List.of(solid(ORIGIN)));
        var streaming = controller(world, 2, 2);
        var fixture = new ChunkMeshCacheTest.Fixture(world, 1, 3);
        fixture.focus(CENTER);
        fixture.frame(0, 0, 0);
        var oldWestLower = fixture.cache.meshAt(westLower);
        var oldWestUpper = fixture.cache.meshAt(westUpper);
        var oldOrigin = fixture.cache.meshAt(ORIGIN);
        assertThat(fixture.created).hasSize(3);
        world.setBlockId(-15, 1, 1, (byte) 2);
        fixture.upload = (position, data) -> { throw new IllegalStateException("test retry"); };
        fixture.frame(0, 0, 0);
        assertThat(world.dirtyRevision(westLower)).isPositive();
        assertThat(fixture.cache.meshAt(westLower)).isSameAs(oldWestLower);

        streaming.update(320, 0);
        assertThat(streaming.removedColumns()).containsExactly(new ChunkColumnPos(-1, -1), west);
        fixture.queue.discardColumns(streaming.removedColumns());
        fixture.focus(streaming.focus());
        assertThat(oldWestLower.disposals).isOne();
        assertThat(oldWestUpper.disposals).isOne();
        assertThat(oldOrigin.disposals).isOne();
        assertThat(world.dirtyRevision(westLower)).isZero();
        assertThat(fixture.cache.pendingWork().dirtyRevision(westLower)).isZero();
        assertThat(world.isColumnResident(CENTER)).isTrue();
        assertThat(fixture.cache.meshAt(ORIGIN)).isNull();
        fixture.cache.dispose();
    }

    @Test
    void detectsReloadEvenWhenEarlierNotificationsWereNotConsumed() {
        var world = new InfiniteVoxelWorld();
        world.installColumn(CENTER, List.of(solid(ORIGIN)));
        var streaming = controller(world, 1, 1);
        var fixture = new ChunkMeshCacheTest.Fixture(world, 0, 2);
        fixture.focus(CENTER);
        fixture.frame(0, 0, 0);
        var old = fixture.cache.meshAt(ORIGIN);
        Object originalResidency = world.chunkResidency(ORIGIN);

        streaming.update(-80, 0);
        assertThat(streaming.removedColumns()).contains(CENTER);
        settle(streaming, 0, 0);
        assertThat(streaming.removedColumns()).isEmpty();
        assertThat(world.chunkResidency(ORIGIN)).isNotSameAs(originalResidency);
        long revision = world.dirtyRevision(ORIGIN);
        assertThat(world.acknowledgeChunk(ORIGIN, revision)).isTrue();
        fixture.focus(streaming.focus());
        assertThat(old.disposals).isOne();
        assertThat(fixture.cache.meshAt(ORIGIN)).isNull();
        fixture.frame(0, 0, 0);
        assertThat(fixture.cache.meshAt(ORIGIN)).isNotNull().isNotSameAs(old);
        fixture.cache.dispose();
    }

    @Test
    void streamingAvailabilityInvalidatesBoundaryGeometry() {
        var world = new InfiniteVoxelWorld(64);
        var streaming = controller(world, 1, 1);
        var fixture = new ChunkMeshCacheTest.Fixture(world, 0, 4);
        var boundary = new ChunkPos(0, 3, 0);
        // An artificial upper chunk isolates the face from procedural terrain.
        var data = new Chunk(boundary);
        data.setBlockId(15, 12, 3, (byte) 1);
        world.installColumn(CENTER, List.of(data));
        fixture.focus(CENTER);
        fixture.frame(15, 60, 3);
        var againstMissing = fixture.cache.meshAt(boundary);
        assertThat(againstMissing.indices).isEqualTo(30);
        settle(streaming, 0, 0);
        fixture.focus(streaming.focus());
        fixture.frame(15, 60, 3);
        assertThat(fixture.cache.meshAt(boundary).indices).isEqualTo(36);
        assertThat(againstMissing.disposals).isOne();
        fixture.cache.dispose();
    }

    @Test
    void keepsMeshesAndPendingWorkBoundedDuringProlongedTravel() {
        var world = new InfiniteVoxelWorld(32);
        var streaming = controller(world, 2, 3);
        var fixture = new ChunkMeshCacheTest.Fixture(world, 1, 2);
        int peakMeshes = 0;
        int peakPending = 0;
        final int renderSlots = 18; // 3 x 3 columns with two vertical slots each.
        for (int step = 0; step < 384; step++) {
            int x = ((step < 192 ? step : 383 - step) - 96) * 16;
            int z = (step / 48 - 4) * 16;
            streaming.update(x, z);
            fixture.queue.discardColumns(streaming.removedColumns());
            fixture.focus(streaming.focus());
            fixture.frame(x, 20, z);
            peakMeshes = Math.max(peakMeshes, fixture.cache.meshCount());
            peakPending = Math.max(peakPending, fixture.cache.pendingWork().getDirtyChunkCount());
            assertThat(fixture.queue.attempts()).isLessThanOrEqualTo(2);
            fixture.cache.forEachMesh(mesh -> {
                assertThat(mesh.disposals).isZero();
                assertThat(world.chunkResidency(mesh.position)).isNotNull();
                assertThat(Math.abs(mesh.position.x() - streaming.focus().x())).isLessThanOrEqualTo(1);
                assertThat(Math.abs(mesh.position.z() - streaming.focus().z())).isLessThanOrEqualTo(1);
            });
        }
        assertThat(fixture.created.size()).isGreaterThan(renderSlots);
        assertThat(peakMeshes).isBetween(1, renderSlots);
        assertThat(peakPending).isBetween(0, renderSlots);
        assertThat(fixture.created.stream().filter(mesh -> mesh.disposals == 0).count())
                .isEqualTo(fixture.cache.meshCount());
        assertThat(fixture.errors).isEmpty();
        fixture.cache.dispose();
        assertThat(fixture.created).allSatisfy(mesh -> assertThat(mesh.disposals).isOne());
        System.out.printf("Simulated meshes: 384 frames, %d resources created and released, peak live=%d, peak pending=%d%n",
                fixture.created.size(), peakMeshes, peakPending);
    }

    private static ChunkStreamingController controller(InfiniteVoxelWorld world, int load, int retain) {
        return new ChunkStreamingController(world, TERRAIN, new StreamingSettings(load, retain, 0, 4, 2, Long.MAX_VALUE));
    }

    private static void settle(ChunkStreamingController streaming, int x, int z) {
        for (int i = 0; i < 64; i++) {
            streaming.update(x, z);
            var stats = streaming.statistics();
            if (stats.targetReady() && stats.pendingRemovals() == 0) return;
        }
        throw new AssertionError("Streaming did not settle");
    }
}
