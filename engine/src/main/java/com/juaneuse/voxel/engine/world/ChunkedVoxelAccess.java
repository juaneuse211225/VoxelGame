package com.juaneuse.voxel.engine.world;

import java.util.function.Consumer;

/** Voxel and chunk metadata needed by a mesh renderer on the world thread. */
public interface ChunkedVoxelAccess extends VoxelAccess, DirtyChunkAccess {
    /** Visits allocated chunks without exposing their mutable cells. */
    void forEachAllocatedChunk(Consumer<ChunkPos> visitor);

    /**
     * Opaque identity compared by reference, or null for an unavailable position. A streaming
     * implementation must change the identity on every reinstallation, including empty columns.
     * Fixed storage implementations can use the same identity throughout their lifetime.
     */
    default Object chunkResidency(ChunkPos position) {
        return this;
    }

    /** Number of represented slots, including slots for known air without a chunk object. */
    int getChunkCapacity();

    /** Number of instantiated chunk objects, including edited chunks that were cleared. */
    int getAllocatedChunkCount();

    /** Number of resident chunks with voxel data, when tracked by the implementation. */
    default int getNonEmptyChunkCount() { return getAllocatedChunkCount(); }
}
