package com.juaneuse.voxel.engine.world;

import java.util.HashSet;
import java.util.Set;

/** A fixed-size grid of block IDs, with coordinates starting at zero. */
public final class FiniteVoxelWorld {
    public static final byte AIR_ID = 0;
    public static final int CHUNK_SIZE = 16;

    private final int width;
    private final int height;
    private final int depth;
    private final int chunksX;
    private final int chunksY;
    private final int chunksZ;
    // An unallocated chunk consists entirely of air.
    private final byte[][] chunks;
    private final Set<ChunkPos> dirtyChunks = new HashSet<>();

    public FiniteVoxelWorld(int width, int height, int depth) {
        if (width <= 0 || height <= 0 || depth <= 0) {
            throw new IllegalArgumentException("World dimensions must be positive");
        }

        long layerSize = (long) width * height;
        if (layerSize > Integer.MAX_VALUE / depth) {
            throw new IllegalArgumentException("World volume exceeds the maximum array size");
        }

        this.width = width;
        this.height = height;
        this.depth = depth;
        chunksX = 1 + (width - 1) / CHUNK_SIZE;
        chunksY = 1 + (height - 1) / CHUNK_SIZE;
        chunksZ = 1 + (depth - 1) / CHUNK_SIZE;
        chunks = new byte[chunksX * chunksY * chunksZ][];
    }

    public int getChunksX() {
        return chunksX;
    }

    public int getChunksY() {
        return chunksY;
    }

    public int getChunksZ() {
        return chunksZ;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public int getDepth() {
        return depth;
    }

    public boolean isInside(int x, int y, int z) {
        return x >= 0 && x < width
            && y >= 0 && y < height
            && z >= 0 && z < depth;
    }

    /** Returns a snapshot. Reading it leaves all pending updates in place. */
    public Set<ChunkPos> getDirtyChunks() {
        return dirtyChunks.isEmpty() ? Set.of() : Set.copyOf(dirtyChunks);
    }

    /** Acknowledge a successful rebuild on the world thread, before the next edit. */
    public void acknowledgeChunk(ChunkPos position) {
        dirtyChunks.remove(position);
    }

    /** Returns air for coordinates outside the world. */
    public byte getBlockId(int x, int y, int z) {
        if (!isInside(x, y, z)) {
            return AIR_ID;
        }
        byte[] chunk = chunks[chunkIndex(x, y, z)];
        return chunk == null ? AIR_ID : chunk[localIndex(x, y, z)];
    }

    /** Ignores writes outside the world. */
    public void setBlockId(int x, int y, int z, byte blockId) {
        if (!isInside(x, y, z)) {
            return;
        }
        int index = chunkIndex(x, y, z);
        byte[] chunk = chunks[index];
        if (chunk == null) {
            if (blockId == AIR_ID) {
                return;
            }
            chunk = new byte[CHUNK_SIZE * CHUNK_SIZE * CHUNK_SIZE];
            chunks[index] = chunk;
        }
        int localIndex = localIndex(x, y, z);
        if (chunk[localIndex] == blockId) {
            return;
        }
        chunk[localIndex] = blockId;
        markAffectedChunks(x, y, z);
    }

    private void markAffectedChunks(int x, int y, int z) {
        int chunkX = x / CHUNK_SIZE;
        int chunkY = y / CHUNK_SIZE;
        int chunkZ = z / CHUNK_SIZE;
        dirtyChunks.add(new ChunkPos(chunkX, chunkY, chunkZ));

        int neighborX = boundaryNeighbor(x, width);
        int neighborY = boundaryNeighbor(y, height);
        int neighborZ = boundaryNeighbor(z, depth);
        if (neighborX != chunkX) {
            dirtyChunks.add(new ChunkPos(neighborX, chunkY, chunkZ));
        }
        if (neighborY != chunkY) {
            dirtyChunks.add(new ChunkPos(chunkX, neighborY, chunkZ));
        }
        if (neighborZ != chunkZ) {
            dirtyChunks.add(new ChunkPos(chunkX, chunkY, neighborZ));
        }
    }

    /** Returns the owning chunk when there is no face across a chunk boundary. */
    private static int boundaryNeighbor(int coordinate, int limit) {
        int local = coordinate % CHUNK_SIZE;
        if (local == 0 && coordinate > 0) {
            return coordinate / CHUNK_SIZE - 1;
        }
        if (local == CHUNK_SIZE - 1 && coordinate + 1 < limit) {
            return coordinate / CHUNK_SIZE + 1;
        }
        return coordinate / CHUNK_SIZE;
    }

    private int chunkIndex(int x, int y, int z) {
        return ((z / CHUNK_SIZE) * chunksY + y / CHUNK_SIZE) * chunksX + x / CHUNK_SIZE;
    }

    private static int localIndex(int x, int y, int z) {
        return ((z % CHUNK_SIZE) * CHUNK_SIZE + y % CHUNK_SIZE) * CHUNK_SIZE + x % CHUNK_SIZE;
    }
}
