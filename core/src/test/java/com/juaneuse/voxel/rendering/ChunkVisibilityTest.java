package com.juaneuse.voxel.rendering;

import com.badlogic.gdx.math.Frustum;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.juaneuse.voxel.engine.world.ChunkPos;
import com.juaneuse.voxel.engine.world.VoxelBounds;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ChunkVisibilityTest {
    @Test
    void cachesConservativeBoundsForNegativeChunksAndPartialEdges() {
        var world = new VoxelBounds(-19, 0, -32, 19, 18, 32);
        var box = ChunkVisibility.bounds(new ChunkPos(-2, 1, -1), world, new BoundingBox());
        assertThat(box.min).isEqualTo(new Vector3(-19, 16, -16));
        assertThat(box.max).isEqualTo(new Vector3(-16, 18, 0));
        var far = ChunkVisibility.bounds(new ChunkPos(134217727, 0, 0), VoxelBounds.INT_GRID, box);
        assertThat((double) far.min.x).isLessThanOrEqualTo(2147483632d);
        assertThat((double) far.max.x).isGreaterThanOrEqualTo(2147483648d);
    }

    @Test
    void includesIntersectionsAtBothDepthPlanesAndRejectsBoxesBehindTheCamera() {
        var frustum = new Frustum();
        // Orthographic frustum looking along -Z from (0,0,-0.5), without OpenGL or JNI.
        frustum.planes[0].set(0, 0, -1, -1);
        frustum.planes[1].set(0, 0, 1, 40);
        frustum.planes[2].set(1, 0, 0, 8);
        frustum.planes[3].set(-1, 0, 0, 8);
        frustum.planes[4].set(0, 1, 0, 8);
        frustum.planes[5].set(0, -1, 0, 8);
        var bounds = new BoundingBox();
        assertThat(ChunkVisibility.visible(frustum, ChunkVisibility.bounds(new ChunkPos(0, 0, -2),
                VoxelBounds.INT_GRID, bounds), true)).isTrue();
        assertThat(ChunkVisibility.visible(frustum, ChunkVisibility.bounds(new ChunkPos(0, 0, -1),
                VoxelBounds.INT_GRID, bounds), true)).isTrue();
        assertThat(ChunkVisibility.visible(frustum, ChunkVisibility.bounds(new ChunkPos(-1, 0, -3),
                VoxelBounds.INT_GRID, bounds), true)).isTrue();
        assertThat(ChunkVisibility.visible(frustum, ChunkVisibility.bounds(new ChunkPos(0, 0, -4),
                VoxelBounds.INT_GRID, bounds), true)).isFalse();
        assertThat(ChunkVisibility.visible(frustum, ChunkVisibility.bounds(new ChunkPos(0, 0, 1),
                VoxelBounds.INT_GRID, bounds), true)).isFalse();
        assertThat(ChunkVisibility.visible(frustum, bounds, false)).isTrue();
    }
}
