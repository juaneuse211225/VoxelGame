package com.juaneuse.voxel.engine.world;

import java.util.function.Consumer;

/** Voxel and chunk metadata needed by a mesh renderer on the world thread. */
public interface ChunkedVoxelAccess extends VoxelAccess, DirtyChunkAccess {
    /** Visits allocated chunks without exposing their mutable cells. */
    void forEachAllocatedChunk(Consumer<ChunkPos> visitor);

    /** Number of represented slots, including lazily empty slots in a finite world. */
    int getChunkCapacity();

    /** Number of instantiated chunk objects, including edited chunks that were cleared. */
    int getAllocatedChunkCount();
}
