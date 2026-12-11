package com.juaneuse.voxel.rendering;

import com.badlogic.gdx.math.Frustum;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.juaneuse.voxel.engine.world.ChunkPos;
import com.juaneuse.voxel.engine.world.VoxelBounds;

import static com.juaneuse.voxel.engine.world.ChunkCoordinates.SIZE;
import static com.juaneuse.voxel.engine.world.ChunkCoordinates.global;

final class ChunkVisibility {
    private ChunkVisibility() {
    }

    /** Includes the full chunk extent, clipped at a partial world edge. */
    static BoundingBox bounds(ChunkPos position, VoxelBounds world, BoundingBox target) {
        int x = global(position.x(), 0), y = global(position.y(), 0), z = global(position.z(), 0);
        target.min.set(roundDown(Math.max(x, world.minX())), roundDown(Math.max(y, world.minY())),
                roundDown(Math.max(z, world.minZ())));
        target.max.set(roundUp(Math.min((long) x + SIZE, world.maxX())), roundUp(Math.min((long) y + SIZE, world.maxY())),
                roundUp(Math.min((long) z + SIZE, world.maxZ())));
        target.update();
        return target;
    }

    private static float roundDown(long coordinate) {
        float rounded = coordinate;
        return (double) rounded > coordinate ? Math.nextAfter(rounded, Float.NEGATIVE_INFINITY) : rounded;
    }

    private static float roundUp(long coordinate) {
        float rounded = coordinate;
        return (double) rounded < coordinate ? Math.nextUp(rounded) : rounded;
    }

    static boolean visible(Frustum frustum, BoundingBox bounds, boolean enabled) {
        return !enabled || frustum.boundsInFrustum(bounds);
    }
}
