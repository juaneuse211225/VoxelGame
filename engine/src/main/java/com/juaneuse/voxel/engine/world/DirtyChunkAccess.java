package com.juaneuse.voxel.engine.world;

import java.util.function.ObjLongConsumer;

/** Authority for pending mesh work. Use from the owning world thread. */
public interface DirtyChunkAccess {
    int getDirtyChunkCount();

    /** Visits in first-dirtied order. The visitor must not mutate the pending entries. */
    void forEachDirtyChunk(ObjLongConsumer<ChunkPos> visitor);

    /** Zero means no pending work. Each actual invalidation assigns a new revision. */
    long dirtyRevision(ChunkPos position);

    /** Removes work only if the revision just rebuilt is still pending. */
    boolean acknowledgeChunk(ChunkPos position, long expectedRevision);
}
