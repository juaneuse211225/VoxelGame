package com.juaneuse.voxel.engine.terrain;

import com.juaneuse.voxel.engine.mesh.ChunkMesher;
import com.juaneuse.voxel.engine.physics.Aabb;
import com.juaneuse.voxel.engine.physics.VoxelCollider;
import com.juaneuse.voxel.engine.raycast.VoxelRaycaster;
import com.juaneuse.voxel.engine.world.FiniteVoxelWorld;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class TerrainGeneratorTest {
    private static TerrainGenerator generator(long seed) {
        return new TerrainGenerator(new TerrainSettings(seed, 24, 12, 0.025, 4, 0.5, 2));
    }

    @Test
    void seededNoiseIsCoherentAcrossNegativeLatticeCoordinates() {
        double north = ValueNoise2D.sample(742019, -2, -3);
        assertThat(north).isBetween(-1.0, 1.0).isEqualTo(ValueNoise2D.sample(742019, -2, -3));
        assertThat(ValueNoise2D.sample(742019, -2.0001, -3.0001)).isCloseTo(north, within(1e-9));
        assertThat(ValueNoise2D.sample(742019, -1.9999, -2.9999)).isCloseTo(north, within(1e-9));
        assertThat(ValueNoise2D.sample(742019, -2.25, -3.5))
                .isNotEqualTo(ValueNoise2D.sample(742019, -2, -3));
    }

    @Test
    void identicalSeedsMatchAndDifferentLongSeedsVaryTheHeightmap() {
        var first = generator(49);
        var same = generator(49);
        var different = generator(49 + (1L << 40));
        boolean changed = false;
        for (int x = -32; x <= 32; x++) {
            for (int z = -32; z <= 32; z++) {
                int y = first.surfaceY(x, z, 64);
                assertThat(y).isBetween(11, 35).isEqualTo(same.surfaceY(x, z, 64));
                changed |= y != different.surfaceY(x, z, 64);
            }
        }
        assertThat(changed).isTrue();
    }

    @Test
    void clipsBothEndsOfTheHeightRange() {
        assertThat(generator(1).surfaceY(-10, 15, 1)).isZero();
        assertThat(generator(1).surfaceY(35, 15, 4)).isEqualTo(3);
        boolean reachesBottom = false;
        var low = new TerrainGenerator(new TerrainSettings(1, 1, 100, 1, 1, 0, 1));
        for (int x = -20; x <= 20; x++) {
            reachesBottom |= low.surfaceY(x, 2, 64) == 0;
        }
        assertThat(reachesBottom).isTrue();
    }

    @Test
    void independentlyGeneratedChunksMatchTheGlobalColumnReferenceInEitherOrder() {
        var first = generator(742019);
        var forward = new FiniteVoxelWorld(33, 35, 19);
        var reverse = new FiniteVoxelWorld(33, 35, 19);
        for (int z = 0; z < 2; z++) {
            for (int y = 0; y < 3; y++) {
                for (int x = 0; x < 3; x++) {
                    first.generateChunk(forward, x, y, z);
                    first.generateChunk(reverse, 2 - x, 2 - y, 1 - z);
                }
            }
        }
        for (int z = 0; z < 19; z++) {
            for (int x = 0; x < 33; x++) {
                int surface = first.surfaceY(x, z, 35);
                for (int y = 0; y < 35; y++) {
                    byte expected = (byte) (y > surface ? 0 : y == surface ? 1 : y >= surface - 3 ? 2 : 3);
                    assertThat(forward.getBlockId(x, y, z)).isEqualTo(expected);
                    assertThat(reverse.getBlockId(x, y, z)).isEqualTo(expected);
                }
            }
        }
        for (int z = 0; z < 19; z++) {
            for (int x : new int[]{16, 32}) {
                assertThat(Math.abs(first.surfaceY(x, z, 35) - first.surfaceY(x - 1, z, 35))).isLessThanOrEqualTo(2);
            }
        }
    }

    @Test
    void repeatedChunkGenerationLeavesMeshesCleanAndRestoresEditedCellsIncludingAir() {
        var generator = generator(25);
        var world = new FiniteVoxelWorld(17, 64, 17);
        for (int y = 0; y < 4; y++) {
            generator.generateChunk(world, 1, y, 1);
        }
        world.getDirtyChunks().forEach(world::acknowledgeChunk);
        for (int y = 0; y < 4; y++) {
            generator.generateChunk(world, 1, y, 1);
        }
        assertThat(world.getDirtyChunks()).isEmpty();

        int surface = generator.surfaceY(16, 16, 64);
        world.setBlockId(16, surface, 16, (byte) 0);
        world.setBlockId(16, 63, 16, (byte) 3);
        generator.generateChunk(world, 1, surface / 16, 1);
        generator.generateChunk(world, 1, 3, 1);
        assertThat(world.getBlockId(16, surface, 16)).isEqualTo((byte) 1);
        assertThat(world.getBlockId(16, 63, 16)).isZero();
        assertThat(world.getBlockId(15, surface, 16)).isZero();
    }

    @Test
    void meshingCollisionAndRaycastingUseTheGeneratedSurface() {
        var generator = generator(25);
        var world = new FiniteVoxelWorld(17, 64, 17);
        for (int y = 0; y < 4; y++) {
            generator.generateChunk(world, 1, y, 1);
        }
        int surface = generator.surfaceY(16, 16, 64);
        var mesh = ChunkMesher.build(world, 1, surface / 16, 1);
        assertThat(mesh.faceTextures()).contains("grass_top");
        var hit = VoxelRaycaster.cast(world, 16.5, 63.5, 16.5, 0, -1, 0, 64);
        assertThat(hit).isNotNull();
        assertThat(hit.y()).isEqualTo(surface);
        var body = new Aabb(16.2, surface + 3, 16.2, 16.8, surface + 4.8, 16.8);
        var landing = VoxelCollider.move(world, body, 0, -20, 0);
        assertThat(landing.hitFloor()).isTrue();
        assertThat(landing.dy()).isEqualTo(-2);
    }
}
