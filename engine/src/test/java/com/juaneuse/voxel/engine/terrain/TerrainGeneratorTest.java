package com.juaneuse.voxel.engine.terrain;

import java.security.MessageDigest;
import java.util.HexFormat;

import com.juaneuse.voxel.engine.mesh.ChunkMesher;
import com.juaneuse.voxel.engine.mesh.ChunkSnapshot;
import com.juaneuse.voxel.engine.physics.Aabb;
import com.juaneuse.voxel.engine.physics.VoxelCollider;
import com.juaneuse.voxel.engine.raycast.VoxelRaycaster;
import com.juaneuse.voxel.engine.world.ChunkCoordinates;
import com.juaneuse.voxel.engine.world.ChunkPos;
import com.juaneuse.voxel.engine.world.FiniteVoxelWorld;
import com.juaneuse.voxel.engine.world.VoxelAccess;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
        world.getDirtyChunks().forEach(position -> world.acknowledgeChunk(position, world.dirtyRevision(position)));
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

    @Test
    void independentNegativeColumnsMatchTheGlobalReferenceAcrossBothSeams() {
        var generator = generator(742019);
        boolean seedChanged = false;
        for (int cz = -1; cz <= 0; cz++) {
            for (int cx = -1; cx <= 0; cx++) {
                var position = new ChunkPos(cx, 1, cz);
                var chunk = generator.generateChunk(position, 64);
                var column = generator.generateColumn(cx, cz, 64);
                var different = generator(41).generateChunk(position, 64);
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        int surface = generator.surfaceY(ChunkCoordinates.global(cx, x),
                                ChunkCoordinates.global(cz, z), 64);
                        for (int y = 0; y < 16; y++) {
                            int depth = surface - (16 + y);
                            byte expected = (byte) (depth < 0 ? 0 : depth == 0 ? 1 : depth <= 3 ? 2 : 3);
                            byte actual = chunk.getBlockId(x, y, z);
                            assertThat(actual).isEqualTo(expected).isEqualTo(column.get(1).getBlockId(x, y, z));
                            seedChanged |= actual != different.getBlockId(x, y, z);
                        }
                    }
                }
            }
        }
        assertThat(seedChanged).isTrue();
    }

    @Test
    void preservesTheCommittedSprint8WorldAndMeshFingerprints() throws Exception {
        var world = new FiniteVoxelWorld(128, 64, 128);
        var generator = generator(742019L);
        for (int z = 0; z < world.getChunksZ(); z++) {
            for (int x = 0; x < world.getChunksX(); x++) {
                generator.generateColumn(x, z, world.getHeight()).forEach(world::installChunk);
            }
        }
        var voxels = MessageDigest.getInstance("SHA-256");
        for (int z = 0; z < 128; z++) {
            for (int y = 0; y < 64; y++) {
                for (int x = 0; x < 128; x++) {
                    voxels.update(world.getBlockId(x, y, z));
                }
            }
        }
        assertThat(HexFormat.of().formatHex(voxels.digest()))
                .isEqualTo("73773b04a67edc97b6700c940eb2b72c4dd9d9f86b752b4a5fd3405ee5ec350b");

        var meshes = MessageDigest.getInstance("SHA-256");
        for (int z = 0; z < world.getChunksZ(); z++) {
            for (int y = 0; y < world.getChunksY(); y++) {
                for (int x = 0; x < world.getChunksX(); x++) {
                    var mesh = ChunkMesher.build(world, x, y, z);
                    var isolated = new ChunkSnapshot(world, new ChunkPos(x, y, z)).build();
                    assertThat(isolated.vertices()).isEqualTo(mesh.vertices());
                    assertThat(isolated.indices()).isEqualTo(mesh.indices());
                    assertThat(isolated.faceTextures()).isEqualTo(mesh.faceTextures());
                    for (float value : mesh.vertices()) {
                        int bits = Float.floatToRawIntBits(value);
                        for (int shift = 24; shift >= 0; shift -= 8) {
                            meshes.update((byte) (bits >>> shift));
                        }
                    }
                    for (short index : mesh.indices()) {
                        meshes.update((byte) (index >>> 8));
                        meshes.update((byte) index);
                    }
                    for (String texture : mesh.faceTextures()) {
                        meshes.update(texture.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        meshes.update((byte) 0);
                    }
                }
            }
        }
        assertThat(HexFormat.of().formatHex(meshes.digest()))
                .isEqualTo("f18233f57b7c36cd109195492be68bd85921d88543a47cf2efb3eb3d05611207");
    }

    @Test
    void validatesVerticalExtentAndTerrainSettingsAndKeepsPartialTopAir() {
        var generator = generator(742019);
        assertThatThrownBy(() -> generator.generateChunk(new ChunkPos(0, -1, 0), 17))
                .isInstanceOf(IndexOutOfBoundsException.class);
        assertThatThrownBy(() -> generator.generateChunk(new ChunkPos(0, 2, 0), 17))
                .isInstanceOf(IndexOutOfBoundsException.class);
        assertThatThrownBy(() -> generator.generateChunk(new ChunkPos(0, 0, 0), 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TerrainSettings(1, 24, 12, 0, 4, .5, 2))
                .isInstanceOf(IllegalArgumentException.class);
        var top = generator.generateChunk(new ChunkPos(0, 1, 0), 17);
        assertThat(top.getBlockId(0, 0, 0)).isEqualTo((byte) 1);
        assertThat(top.getBlockId(0, 1, 0)).isZero();
    }

    @Test
    void independentNegativeChunkFeedsMeshingCollisionAndRaycasting() {
        var generator = generator(742019);
        var column = generator.generateColumn(-1, -1, 64);
        VoxelAccess world = (x, y, z) -> {
            int layer = ChunkCoordinates.chunk(y);
            if (ChunkCoordinates.chunk(x) != -1 || ChunkCoordinates.chunk(z) != -1
                    || layer < 0 || layer >= column.size()) {
                return VoxelAccess.AIR_ID;
            }
            return Byte.toUnsignedInt(column.get(layer).getBlockId(
                    ChunkCoordinates.local(x), ChunkCoordinates.local(y), ChunkCoordinates.local(z)));
        };
        int surface = generator.surfaceY(-1, -1, 64);
        assertThat(ChunkMesher.build(world, -1, surface / 16, -1).faceTextures()).contains("grass_top");
        var hit = VoxelRaycaster.cast(world, -.5, 63.5, -.5, 0, -1, 0, 64);
        assertThat(hit).isNotNull();
        assertThat(hit.y()).isEqualTo(surface);
        var body = new Aabb(-.8, surface + 3, -.8, -.2, surface + 4.8, -.2);
        assertThat(VoxelCollider.move(world, body, 0, -20, 0).dy()).isEqualTo(-2);
    }
}
