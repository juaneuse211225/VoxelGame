package com.juaneuse.voxel.engine.mesh;

import com.juaneuse.voxel.engine.world.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class ChunkSnapshotTest {
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {-134217728, -1, 0, 134217727})
    void matchesIndividualSamplesAndGeometryAfterWorldChanges(int cx) {
        var world = new InfiniteVoxelWorld(19);
        var column = new ChunkColumnPos(cx, cx);
        var pos = new ChunkPos(cx, 1, cx);
        var solid = new Chunk(pos);
        for (int z = 0; z < 16; z++) for (int y = 0; y < 3; y++) {
            for (int x = 0; x < 16; x++) solid.setBlockId(x, y, z, (byte) (128 + x + z));
        }
        world.installColumn(column, List.of(solid));
        int neighborX = cx == ChunkCoordinates.chunk(Integer.MAX_VALUE) ? cx - 1 : cx + 1;
        world.installColumn(new ChunkColumnPos(neighborX, cx), List.of());
        world.setBlockId(ChunkCoordinates.global(neighborX, neighborX < cx ? 15 : 0),
                16, ChunkCoordinates.global(cx, 7), (byte) 255);
        VoxelAccess scalar = new VoxelAccess() {
            public VoxelBounds bounds() { return world.bounds(); }
            public int sample(int x, int y, int z) { return world.sample(x, y, z); }
        };
        for (int chunkY : new int[]{0, 1}) {
            var position = new ChunkPos(cx, chunkY, cx);
            var expected = new ChunkSnapshot(scalar, position);
            var actual = new ChunkSnapshot(world, position);
            int origin = ChunkCoordinates.global(cx, 0);
            world.setBlockId(origin, chunkY * 16, origin, (byte) 255);
            for (long x = (long) origin - 1; x <= (long) origin + 16; x++) {
                for (long z = (long) origin - 1; z <= (long) origin + 16; z++) {
                    for (int y = chunkY * 16 - 1; y <= chunkY * 16 + 16; y++) {
                        assertThat(actual.sample((int)x, y, (int)z)).isEqualTo(expected.sample((int)x, y, (int)z));
                    }
                }
            }
            var a = actual.build();
            var b = expected.build();
            assertThat(a.vertices()).isEqualTo(b.vertices());
            assertThat(a.indices()).isEqualTo(b.indices());
            assertThat(a.faceTextures()).isEqualTo(b.faceTextures());
        }
    }

    @Test void capturesNegativeChunkAndUnavailableNeighborBeforeEditsAndPartialHeight() {
        var world = new InfiniteVoxelWorld(17);
        world.installColumn(new ChunkColumnPos(-1, 0), List.of());
        var position = new ChunkPos(-1,1,0);
        world.setBlockId(-1,16,1,(byte)255);
        var expected = ChunkMesher.build(world,-1,1,0);
        var snapshot = new ChunkSnapshot(world,position);
        world.installColumn(new ChunkColumnPos(0,0),List.of());
        world.setBlockId(-1,16,1,(byte)0);
        assertThat(snapshot.sample(-1,16,1)).isEqualTo(255);
        assertThat(snapshot.sample(0,16,1)).isEqualTo(-1);
        assertThat(snapshot.sample(-1,17,1)).isZero();
        var actual = snapshot.build();
        assertThat(actual.vertices()).isEqualTo(expected.vertices());
        assertThat(actual.indices()).isEqualTo(expected.indices());
        assertThat(actual.faceTextures()).isEqualTo(expected.faceTextures());
    }
}
