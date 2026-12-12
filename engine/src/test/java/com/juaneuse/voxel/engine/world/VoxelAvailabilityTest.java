package com.juaneuse.voxel.engine.world;

import com.juaneuse.voxel.engine.mesh.ChunkMesher;
import com.juaneuse.voxel.engine.physics.Aabb;
import com.juaneuse.voxel.engine.physics.VoxelCollider;
import com.juaneuse.voxel.engine.raycast.VoxelRaycaster;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class VoxelAvailabilityTest {
    @Test
    void treatsLazyFiniteAirAndUnsignedIdsAsKnownData() {
        var world = new FiniteVoxelWorld(17, 16, 16);
        assertThat(world.getAllocatedChunkCount()).isZero();
        assertThat(world.sample(16, 1, 1)).isZero();
        world.installChunk(new Chunk(new ChunkPos(1, 0, 0)));
        assertThat(world.sample(16, 1, 1)).isZero();
        world.setBlockId(16, 1, 1, (byte) 255);
        assertThat(world.sample(16, 1, 1)).isEqualTo(255);
        assertThat(world.sample(17, 1, 1)).isZero();
        assertThat(world.sample(-1, 1, 1)).isZero();
    }

    @Test
    void remeshingAndQueriesObserveAMissingBoundaryBecomingAir() {
        int[] boundary = {VoxelAccess.UNAVAILABLE};
        VoxelAccess world = (x, y, z) -> {
            if (y != 1 || z != 1) return 0;
            if (x == 15 || x == 17) return 255;
            return x == 16 ? boundary[0] : 0;
        };
        assertThat(ChunkMesher.build(world, 0, 0, 0).indices()).hasSize(30);
        assertThat(VoxelRaycaster.cast(world, 16.5, 1.5, 1.5, 1, 0, 0, 2)).isNull();
        var body = new Aabb(15.2, 1.1, 1.1, 15.8, 1.9, 1.9);
        assertThat(VoxelCollider.move(world, body, 2, 0, 0).dx()).isCloseTo(.2,
                org.assertj.core.api.Assertions.within(1e-12));

        boundary[0] = VoxelAccess.AIR_ID;
        assertThat(ChunkMesher.build(world, 0, 0, 0).indices()).hasSize(36);
        assertThat(VoxelRaycaster.cast(world, 16.5, 1.5, 1.5, 1, 0, 0, 2).x()).isEqualTo(17);
        assertThat(VoxelCollider.move(world, body, 2, 0, 0).dx()).isCloseTo(1.2,
                org.assertj.core.api.Assertions.within(1e-12));
    }

    @Test
    void allowsAnOverlappingBodyToLeaveButBlocksEntryIntoNewUnavailableCells() {
        VoxelAccess world = (x, y, z) -> x == 0 || x == 1 ? VoxelAccess.UNAVAILABLE : 0;
        var body = new Aabb(.1, .1, .1, .9, .9, .9);
        assertThat(VoxelCollider.move(world, body, -2, 0, 0).dx()).isEqualTo(-2);
        assertThat(VoxelCollider.move(world, body, 2, 0, 0).dx()).isCloseTo(.1,
                org.assertj.core.api.Assertions.within(1e-12));
    }
}
