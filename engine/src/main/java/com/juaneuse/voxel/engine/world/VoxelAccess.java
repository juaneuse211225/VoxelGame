package com.juaneuse.voxel.engine.world;

@FunctionalInterface
public interface VoxelAccess {
    byte AIR_ID = 0;
    int UNAVAILABLE = -1;

    /**
     * Queries global coordinates without loading or generating data. Returns an unsigned ID
     * (0–255) for known cells, AIR outside the world envelope, or UNAVAILABLE for missing data
     * inside it. Known empty space must be returned as AIR.
     * When availability changes, invalidate the affected chunk and face neighbors whose meshes
     * sampled the changed boundary.
     */
    int sample(int x, int y, int z);

    /** Worlds without a smaller known envelope may use the full integer coordinate grid. */
    default VoxelBounds bounds() {
        return VoxelBounds.INT_GRID;
    }
}
