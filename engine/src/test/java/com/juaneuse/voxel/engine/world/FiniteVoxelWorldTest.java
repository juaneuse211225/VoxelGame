package com.juaneuse.voxel.engine.world;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static com.juaneuse.voxel.engine.world.FiniteVoxelWorld.AIR_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class FiniteVoxelWorldTest {
    @ParameterizedTest
    @CsvSource({"1, 1, 1, 1, 1, 1", "16, 32, 48, 1, 2, 3", "33, 18, 17, 3, 2, 2"})
    void roundsChunkCountsUpWithoutChangingWorldDimensions(int width, int height, int depth,
            int chunksX, int chunksY, int chunksZ) {
        FiniteVoxelWorld world = new FiniteVoxelWorld(width, height, depth);

        assertThat(new int[]{world.getWidth(), world.getHeight(), world.getDepth()})
                .containsExactly(width, height, depth);
        assertThat(new int[]{world.getChunksX(), world.getChunksY(), world.getChunksZ()})
                .containsExactly(chunksX, chunksY, chunksZ);
    }

    @Test
    void mapsIndependentCellsAcrossChunkBoundariesOnAllAxes() {
        FiniteVoxelWorld world = new FiniteVoxelWorld(33, 18, 17);
        for (int z = 0; z < world.getDepth(); z++) {
            for (int y = 0; y < world.getHeight(); y++) {
                for (int x = 0; x < world.getWidth(); x++) {
                    assertThat(world.getBlockId(x, y, z)).isEqualTo(AIR_ID);
                    world.setBlockId(x, y, z, coordinateId(x, y, z));
                }
            }
        }

        for (int z = 0; z < world.getDepth(); z++) {
            for (int y = 0; y < world.getHeight(); y++) {
                for (int x = 0; x < world.getWidth(); x++) {
                    assertThat(world.getBlockId(x, y, z))
                            .as("voxel at (%s, %s, %s)", x, y, z)
                            .isEqualTo(coordinateId(x, y, z));
                }
            }
        }
    }

    @Test
    void overwritesAndClearsBlocksWithoutChangingNeighbors() {
        FiniteVoxelWorld world = new FiniteVoxelWorld(17, 1, 1);
        world.setBlockId(15, 0, 0, (byte) 7);
        world.setBlockId(16, 0, 0, (byte) 42);

        for (int id = 1; id <= 255; id++) {
            world.setBlockId(15, 0, 0, (byte) id);
            assertThat(world.getBlockId(15, 0, 0)).isEqualTo((byte) id);
        }
        world.setBlockId(15, 0, 0, AIR_ID);

        assertThat(world.getBlockId(15, 0, 0)).isEqualTo(AIR_ID);
        assertThat(world.getBlockId(16, 0, 0)).isEqualTo((byte) 42);
    }

    @ParameterizedTest
    @CsvSource({"-1, 0, 0", "33, 0, 0", "0, -1, 0", "0, 18, 0", "0, 0, -1", "0, 0, 17"})
    void readsAirAndIgnoresWritesOutsideFiniteBounds(int x, int y, int z) {
        FiniteVoxelWorld world = new FiniteVoxelWorld(33, 18, 17);
        world.setBlockId(32, 17, 16, (byte) 7);
        world.setBlockId(x, y, z, (byte) 42);

        assertThat(world.isInside(x, y, z)).isFalse();
        assertThat(world.getBlockId(x, y, z)).isEqualTo(AIR_ID);
        assertThat(world.isInside(32, 17, 16)).isTrue();
        assertThat(world.getBlockId(32, 17, 16)).isEqualTo((byte) 7);
    }

    @ParameterizedTest
    @CsvSource({"0, 1, 1", "1, -1, 1", "1, 1, 0"})
    void rejectsNonPositiveDimensions(int width, int height, int depth) {
        assertThatIllegalArgumentException().isThrownBy(() -> new FiniteVoxelWorld(width, height, depth));
    }

    @ParameterizedTest
    @CsvSource({"50000, 50000, 1", "1024, 1024, 2048", "2147483647, 2147483647, 2147483647"})
    void rejectsWorldVolumesThatOverflowTheSupportedRange(int width, int height, int depth) {
        assertThatIllegalArgumentException().isThrownBy(() -> new FiniteVoxelWorld(width, height, depth));
    }

    private static byte coordinateId(int x, int y, int z) {
        return (byte) (1 + (x + 7 * y + 31 * z) % 255);
    }

    @Test
    void installsADefensiveCopyAndClipsAFiniteEdge() {
        var world = new FiniteVoxelWorld(17, 18, 19);
        var source = new Chunk(new ChunkPos(1, 1, 1));
        source.setBlockId(0, 1, 2, (byte) 255);
        source.setBlockId(1, 1, 2, (byte) 3);
        world.installChunk(source);
        world.getDirtyChunks().forEach(position -> world.acknowledgeChunk(position, world.dirtyRevision(position)));
        source.setBlockId(0, 1, 2, (byte) 7);
        assertThat(world.getBlockId(16, 17, 18)).isEqualTo((byte) 255);
        assertThat(world.getBlockId(17, 17, 18)).isZero();
        assertThat(world.getDirtyChunks()).isEmpty();
        assertThatThrownBy(() -> world.installChunk(source))
                .isInstanceOf(IllegalStateException.class);
        world.setBlockId(0, 0, 0, (byte) 1);
        world.setBlockId(0, 0, 0, (byte) 0);
        assertThatThrownBy(() -> world.installChunk(new Chunk(new ChunkPos(0, 0, 0))))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> world.installChunk(new Chunk(new ChunkPos(-1, 0, 0))))
                .isInstanceOf(IndexOutOfBoundsException.class);
    }
}
