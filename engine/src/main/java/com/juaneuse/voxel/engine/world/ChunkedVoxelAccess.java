package com.juaneuse.voxel.engine.world;

import java.util.function.Consumer;

/** Voxel and chunk metadata needed by a mesh renderer on the world thread. */
public interface ChunkedVoxelAccess extends VoxelAccess, DirtyChunkAccess {
    /** Visits allocated chunks without exposing their mutable cells. */
    void forEachAllocatedChunk(Consumer<ChunkPos> visitor);

    /** Number of represented slots, including slots for known air without a chunk object. */
    int getChunkCapacity();

    /** Number of instantiated chunk objects, including edited chunks that were cleared. */
    int getAllocatedChunkCount();
}
