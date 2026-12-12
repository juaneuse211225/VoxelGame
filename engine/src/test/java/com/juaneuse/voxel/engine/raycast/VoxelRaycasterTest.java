package com.juaneuse.voxel.engine.raycast;

import com.juaneuse.voxel.engine.world.FiniteVoxelWorld;
import com.juaneuse.voxel.engine.world.VoxelAccess;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.within;

class VoxelRaycasterTest {
    @ParameterizedTest
    @CsvSource({"0.5, 2.5, 2.5, 1, 0, 0", "4.5, 2.5, 2.5, -1, 0, 0",
        "2.5, 0.5, 2.5, 0, 1, 0", "2.5, 4.5, 2.5, 0, -1, 0",
        "2.5, 2.5, 0.5, 0, 0, 1", "2.5, 2.5, 4.5, 0, 0, -1"})
    void hitsAlongEveryAxisWithTheCorrectNormalAndPlacementCell(
            double x, double y, double z, int dx, int dy, int dz) {
        FiniteVoxelWorld world = new FiniteVoxelWorld(5, 5, 5);
        world.setBlockId(2, 2, 2, (byte) 1);

        RaycastResult hit = VoxelRaycaster.cast(world, x, y, z, dx * 20, dy * 20, dz * 20, 1.5);

        assertThat(hit).isEqualTo(new RaycastResult(2, 2, 2, -dx, -dy, -dz, 1.5));
        assertThat(hit.hasEntryFace()).isTrue();
        assertThat(new int[]{hit.adjacentX(), hit.adjacentY(), hit.adjacentZ()})
                .containsExactly(2 - dx, 2 - dy, 2 - dz);
    }

    @Test
    void selectsTheFirstSolidVoxelAcrossAChunkBoundary() {
        FiniteVoxelWorld world = new FiniteVoxelWorld(33, 8, 8);
        world.setBlockId(16, 2, 2, (byte) 2);
        world.setBlockId(21, 2, 2, (byte) 1);

        assertThat(VoxelRaycaster.cast(world, 15.5, 2.5, 2.5, 1, 0, 0, 10))
                .isEqualTo(new RaycastResult(16, 2, 2, -1, 0, 0, 0.5));
    }

    @Test
    void limitsDiagonalRaysByWorldSpaceDistance() {
        FiniteVoxelWorld world = new FiniteVoxelWorld(5, 5, 5);
        world.setBlockId(2, 1, 1, (byte) 1);

        assertThat(VoxelRaycaster.cast(world, 0.5, 0.5, 1.5, 2, 1, 0, 1.6)).isNull();
        RaycastResult hit = VoxelRaycaster.cast(world, 0.5, 0.5, 1.5, 2, 1, 0, 1.7);

        assertThat(hit).isNotNull();
        assertThat(new int[]{hit.x(), hit.y(), hit.z()}).containsExactly(2, 1, 1);
        assertThat(hit.distance()).isCloseTo(0.75 * Math.sqrt(5), within(1e-12));
    }

    @Test
    void missesEmptyWorldsAndRaysPointedAwayFromTheWorld() {
        FiniteVoxelWorld world = new FiniteVoxelWorld(5, 5, 5);
        assertThat(VoxelRaycaster.cast(world, 0.5, 0.5, 0.5, 1, 0, 0, 100)).isNull();
        world.setBlockId(0, 0, 0, (byte) 1);
        assertThat(VoxelRaycaster.cast(world, -2, 0.5, 0.5, -1, 0, 0, 100)).isNull();
        assertThat(VoxelRaycaster.cast(world, -2, 5, 0.5, 1, 0, 0, 100)).isNull();
    }

    @Test
    void reportsNoEntryFaceWhenTheRayStartsInsideSolidGeometry() {
        FiniteVoxelWorld world = new FiniteVoxelWorld(2, 2, 2);
        world.setBlockId(0, 0, 0, (byte) 1);

        RaycastResult hit = VoxelRaycaster.cast(world, 0.5, 0.5, 0.5, 0, 1, 0, 0);

        assertThat(hit).isEqualTo(new RaycastResult(0, 0, 0, 0, 0, 0, 0));
        assertThat(hit.hasEntryFace()).isFalse();
    }

    @Test
    void clipsAnOutsideRayAndIncludesAHitAtTheExactDistanceLimit() {
        FiniteVoxelWorld world = new FiniteVoxelWorld(5, 5, 5);
        world.setBlockId(4, 1, 1, (byte) 1);

        assertThat(VoxelRaycaster.cast(world, 7, 1.5, 1.5, -2, 0, 0, 1.999)).isNull();
        assertThat(VoxelRaycaster.cast(world, 7, 1.5, 1.5, -2, 0, 0, 2))
                .isEqualTo(new RaycastResult(4, 1, 1, 1, 0, 0, 2));
    }

    @Test
    void choosesTheForwardCellOnAnExactBoundaryAndThePositiveSideOfAParallelPlane() {
        FiniteVoxelWorld world = new FiniteVoxelWorld(5, 5, 5);
        world.setBlockId(1, 1, 1, (byte) 1);
        world.setBlockId(2, 1, 1, (byte) 1);
        world.setBlockId(2, 0, 1, (byte) 1);

        assertThat(VoxelRaycaster.cast(world, 2, 1, 1.5, -1, 0, 0, 0))
                .isEqualTo(new RaycastResult(1, 1, 1, 1, 0, 0, 0));
        assertThat(VoxelRaycaster.cast(world, 2, 1, 1.5, 1, 0, 0, 0))
                .isEqualTo(new RaycastResult(2, 1, 1, -1, 0, 0, 0));
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "1, 1"})
    void skipsCellsTouchedOnlyAtAnEdgeOrCorner(int dz, int targetZ) {
        FiniteVoxelWorld world = new FiniteVoxelWorld(3, 3, 3);
        world.setBlockId(0, 1, 0, (byte) 1);
        world.setBlockId(1, 0, 0, (byte) 1);
        world.setBlockId(1, 1, targetZ, (byte) 1);

        assertThat(VoxelRaycaster.cast(world, 0.5, 0.5, 0.5, 1, 1, dz, 2))
                .isEqualTo(new RaycastResult(1, 1, targetZ, -1, 0, 0, 0.5 * Math.sqrt(2 + dz)));
    }

    @Test
    void missesWhenTheRayOnlyTouchesAnExteriorCorner() {
        FiniteVoxelWorld world = new FiniteVoxelWorld(1, 1, 1);
        world.setBlockId(0, 0, 0, (byte) 1);

        assertThat(VoxelRaycaster.cast(world, -1, 1, 0.5, 1, -1, 0, 3)).isNull();
    }

    @ParameterizedTest
    @CsvSource({"0, 0, 0, 6", "NaN, 0, 1, 6", "0, Infinity, 0, 6", "0, 0, -Infinity, 6",
        "1, 0, 0, -1", "1, 0, 0, NaN", "1, 0, 0, Infinity"})
    void rejectsInvalidDirectionsAndDistances(double dx, double dy, double dz, double distance) {
        FiniteVoxelWorld world = new FiniteVoxelWorld(1, 1, 1);

        assertThatIllegalArgumentException().isThrownBy(
                () -> VoxelRaycaster.cast(world, 0, 0, 0, dx, dy, dz, distance));
    }

    @Test
    void rejectsNonFiniteOrigins() {
        FiniteVoxelWorld world = new FiniteVoxelWorld(1, 1, 1);

        assertThatIllegalArgumentException().isThrownBy(
                () -> VoxelRaycaster.cast(world, Double.POSITIVE_INFINITY, 0, 0, -1, 0, 0, 6));
    }

    @Test
    void crossesZeroAndReportsNegativeCoordinatesAndEntryFaces() {
        VoxelAccess world = (x, y, z) -> (x == -17 || x == 1) && y == 0 && z == 0 ? 255 : 0;
        assertThat(VoxelRaycaster.cast(world, -.5, .5, .5, 1, 0, 0, 1.5))
                .isEqualTo(new RaycastResult(1, 0, 0, -1, 0, 0, 1.5));
        assertThat(VoxelRaycaster.cast(world, -.5, .5, .5, -1, 0, 0, 15.5))
                .isEqualTo(new RaycastResult(-17, 0, 0, 1, 0, 0, 15.5));
        assertThat(VoxelRaycaster.cast(world, -.5, .5, .5, 1, 0, 0, 1.49)).isNull();
    }

    @Test
    void stopsAtMissingDataAndAtTheIntegerCoordinateLimit() {
        VoxelAccess missing = (x, y, z) -> x == -1 ? VoxelAccess.UNAVAILABLE : x == -2 ? 1 : 0;
        assertThat(VoxelRaycaster.cast(missing, .5, .5, .5, -1, 0, 0, 10)).isNull();
        VoxelAccess edge = (x, y, z) -> x == Integer.MIN_VALUE ? 1 : 0;
        assertThat(VoxelRaycaster.cast(edge, Integer.MAX_VALUE - .5, .5, .5, 1, 0, 0, 10)).isNull();
    }

    @Test
    void reportsEdgeHitsWithoutWrappingAnUnrepresentablePlacementCoordinate() {
        VoxelAccess world = (x, y, z) -> x == Integer.MAX_VALUE || x == Integer.MIN_VALUE ? 255 : 0;
        var top = VoxelRaycaster.cast(world, (long) Integer.MAX_VALUE + 1, .5, .5, -1, 0, 0, 0);
        assertThat(top).isEqualTo(new RaycastResult(Integer.MAX_VALUE, 0, 0, 1, 0, 0, 0));
        org.assertj.core.api.Assertions.assertThatThrownBy(top::adjacentX).isInstanceOf(ArithmeticException.class);
        var bottom = VoxelRaycaster.cast(world, (long) Integer.MIN_VALUE - 1, .5, .5, 1, 0, 0, 1);
        assertThat(bottom).isEqualTo(new RaycastResult(Integer.MIN_VALUE, 0, 0, -1, 0, 0, 1));
        org.assertj.core.api.Assertions.assertThatThrownBy(bottom::adjacentX).isInstanceOf(ArithmeticException.class);
    }
}
