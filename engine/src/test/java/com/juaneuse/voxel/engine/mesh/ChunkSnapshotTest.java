package com.juaneuse.voxel.engine.mesh;

import com.juaneuse.voxel.engine.world.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class ChunkSnapshotTest {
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
