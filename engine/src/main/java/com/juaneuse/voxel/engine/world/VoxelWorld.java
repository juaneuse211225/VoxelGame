package com.juaneuse.voxel.engine.world;

/** Editable voxel data. Reads and edits belong to the owning world thread. */
public interface VoxelWorld extends VoxelAccess {
    /** Writes a known cell. Coordinates outside the envelope or unavailable are ignored. */
    void setBlockId(int x, int y, int z, byte blockId);
}
