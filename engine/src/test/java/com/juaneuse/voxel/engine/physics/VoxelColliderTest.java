package com.juaneuse.voxel.engine.physics;

import com.juaneuse.voxel.engine.world.FiniteVoxelWorld;
import com.juaneuse.voxel.engine.world.VoxelAccess;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class VoxelColliderTest {
    private final FiniteVoxelWorld world = new FiniteVoxelWorld(33, 17, 18);
    private final Aabb body = new Aabb(4, 4, 4, 5, 5, 5);

    @Test
    void movesFreelyThroughAir() {
        assertThat(VoxelCollider.move(world, body, 4, -3, 8))
                .isEqualTo(new CollisionResult(4, -3, 8, false, false, false, false));
    }

    @ParameterizedTest
    @CsvSource({"1,0,0", "-1,0,0", "0,1,0", "0,-1,0", "0,0,1", "0,0,-1"})
    void stopsAtTheNearestSolidPlaneInEitherDirectionWithoutTunneling(int x, int y, int z) {
        world.setBlockId(4 + 3*x, 4 + 3*y, 4 + 3*z, (byte) 2);
        world.setBlockId(4 + 2*x, 4 + 2*y, 4 + 2*z, (byte) -1);

        CollisionResult result = VoxelCollider.move(world, body, x * 1e8, y * 1e8, z * 1e8);

        assertThat(result).isEqualTo(new CollisionResult(x, y, z, x != 0, z != 0, y < 0, y > 0));
    }

    @Test
    void slidesAlongTheWallAndLandsOnTheFloorAtTheNewFootprint() {
        world.setBlockId(6, 4, 4, (byte) 1);
        world.setBlockId(5, 0, 7, (byte) 1);
        assertThat(VoxelCollider.move(world, body, 9, -20, 3))
                .isEqualTo(new CollisionResult(1, -3, 3, true, false, true, false));
    }

    @Test
    void diagonalMoveResolvesXBeforeZ() {
        world.setBlockId(5, 4, 5, (byte) 1);
        assertThat(VoxelCollider.move(world, body, 1, 0, 1))
                .isEqualTo(new CollisionResult(1, 0, 0, false, true, false, false));
    }

    @Test
    void canWalkOffALedgeAndFallInTheSameStep() {
        world.setBlockId(4, 3, 4, (byte) 1);
        assertThat(VoxelCollider.move(world, body, 1, -1, 0))
                .isEqualTo(new CollisionResult(1, -1, 0, false, false, false, false));
    }

    @Test
    void detectsExactArrivalAndKeepsRestingContactWithoutBlockingSliding() {
        world.setBlockId(4, 2, 4, (byte) 1);
        CollisionResult landing = VoxelCollider.move(world, body, 0, -1, 0);
        assertThat(landing.hitFloor()).isTrue();
        Aabb resting = body.translated(0, landing.dy(), 0);
        assertThat(VoxelCollider.move(world, resting, .25, -1e-12, 0))
                .isEqualTo(new CollisionResult(.25, 0, 0, false, false, true, false));
        assertThat(VoxelCollider.move(world, resting, 0, 1e-12, 0).dy()).isEqualTo(1e-12);
    }

    @Test
    void preservesSubVoxelGapsAndClampsAtTheActualPlane() {
        world.setBlockId(5, 4, 4, (byte) 1);
        Aabb almostTouching = new Aabb(4, 4, 4, Math.nextDown(5.0), 5, 5);
        double gap = 5 - almostTouching.maxX();
        assertThat(VoxelCollider.move(world, almostTouching, gap / 2, 0, 0).hitX()).isFalse();
        assertThat(VoxelCollider.move(world, almostTouching, gap * 2, 0, 0).dx()).isEqualTo(gap);
    }

    @ParameterizedTest
    @ValueSource(ints = {16, 32})
    void consultsGlobalVoxelsAcrossChunkSeamsAndPartialEdges(int obstacleX) {
        world.setBlockId(obstacleX, 4, 4, (byte) 1);
        assertThat(VoxelCollider.move(world, body, 500, 0, 0).dx()).isEqualTo(obstacleX - 5);
    }

    @Test
    void ignoresAnInitiallyPenetratingVoxelButStillStopsAtTheNextSolid() {
        world.setBlockId(4, 4, 4, (byte) 1);
        world.setBlockId(6, 4, 4, (byte) 1);
        Aabb embedded = body.translated(.25, 0, 0);
        assertThat(VoxelCollider.move(world, embedded, 10, 0, 0).dx()).isEqualTo(.75);
        assertThat(VoxelCollider.move(world, embedded, -3, 0, 0).dx()).isEqualTo(-3);
    }

    @Test
    void readsEditsImmediatelyWithoutConsumingDirtyChunks() {
        world.setBlockId(6, 4, 4, (byte) 3);
        assertThat(VoxelCollider.move(world, body, 2, 0, 0).dx()).isEqualTo(1);
        world.setBlockId(6, 4, 4, FiniteVoxelWorld.AIR_ID);
        assertThat(VoxelCollider.move(world, body, 2, 0, 0).dx()).isEqualTo(2);
        assertThat(world.getDirtyChunks()).hasSize(1);
    }

    @Test
    void clipsSweepsToFiniteBoundsAndTreatsExteriorAsAir() {
        world.setBlockId(0, 0, 0, (byte) 1);
        Aabb outside = new Aabb(-11, 0, 0, -10, 1, 1);
        assertThat(VoxelCollider.move(world, outside, 1e12, 0, 0).dx()).isEqualTo(10);
        assertThat(VoxelCollider.move(world, outside, -1e12, 0, 0).dx()).isEqualTo(-1e12);
        assertThat(VoxelCollider.move(world, outside.translated(0, -1, 0), 1e12, 0, 0).dx()).isEqualTo(1e12);
        assertThat(VoxelCollider.move(world, body, 0, -1e12, 0).dy()).isEqualTo(-1e12);
    }

    @Test
    void detectsPartialOverlapWithAVoxelAtTheNegativeWorldEdge() {
        world.setBlockId(0, 0, 0, (byte) 1);
        Aabb partlyOutside = new Aabb(-.3, 2, -.3, .3, 3.8, .3);
        assertThat(VoxelCollider.move(world, partlyOutside, 0, -3, 0).dy()).isEqualTo(-1);
        assertThat(VoxelCollider.move(world, partlyOutside.translated(-.3, 0, 0), 0, -3, 0).dy()).isEqualTo(-3);
    }

    @Test
    void rejectsNonFiniteMotion() {
        assertThatIllegalArgumentException().isThrownBy(() -> VoxelCollider.move(world, body, 0, Double.NaN, 0));
    }

    @Test
    void slidesAndLandsAfterSweepingAcrossANegativeChunkBoundary() {
        VoxelAccess world = (x, y, z) -> x == -17 && y == 0 || y == -2 ? 1 : 0;
        var box = new Aabb(-20, 0, -2, -19, 1, -1);
        var motion = VoxelCollider.move(world, box, 5000, -2, 2);
        assertThat(motion.dx()).isEqualTo(2);
        assertThat(motion.dz()).isEqualTo(2);
        assertThat(motion.dy()).isEqualTo(-1);
        assertThat(motion.hitFloor()).isTrue();
    }

    @Test
    void blocksAtUnavailableCeilingsAndDetectsContactAtNegativePlanes() {
        VoxelAccess world = (x, y, z) -> y == -2 ? VoxelAccess.UNAVAILABLE : 0;
        var box = new Aabb(-4, -4, -4, -3, -2, -3);
        var motion = VoxelCollider.move(world, box, 0, 10, 0);
        assertThat(motion.dy()).isZero();
        assertThat(motion.hitCeiling()).isTrue();
    }
}
