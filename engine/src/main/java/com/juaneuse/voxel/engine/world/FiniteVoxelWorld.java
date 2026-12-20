package com.juaneuse.voxel.engine.world;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.ObjLongConsumer;

import static com.juaneuse.voxel.engine.world.ChunkCoordinates.SIZE;
import static com.juaneuse.voxel.engine.world.ChunkCoordinates.chunk;
import static com.juaneuse.voxel.engine.world.ChunkCoordinates.local;

/** A fixed-size grid of block IDs, with coordinates starting at zero. Use only on the world thread. */
public final class FiniteVoxelWorld implements VoxelWorld, ChunkedVoxelAccess {
    public static final byte AIR_ID = VoxelAccess.AIR_ID;
    /** Compatibility alias. Use ChunkCoordinates.SIZE in new code. */
    public static final int CHUNK_SIZE = SIZE;

    private final VoxelBounds bounds;
    private final int width;
    private final int height;
    private final int depth;
    private final int chunksX;
    private final int chunksY;
    private final int chunksZ;
    // An unallocated chunk consists entirely of air.
    private final Chunk[] chunks;
    // Keep insertion order for fair scheduling. Each new edit updates the revision without moving the entry.
    private final Map<ChunkPos, Long> dirtyChunks = new LinkedHashMap<>();
    private long dirtyRevision;
    private int allocatedChunks;

    public FiniteVoxelWorld(int width, int height, int depth) {
        if (width <= 0 || height <= 0 || depth <= 0) {
            throw new IllegalArgumentException("World dimensions must be positive");
        }

        long layerSize = (long) width * height;
        if (layerSize > Integer.MAX_VALUE / depth) {
            throw new IllegalArgumentException("World volume exceeds the maximum array size");
        }

        bounds = new VoxelBounds(0, 0, 0, width, height, depth);
        this.width = width;
        this.height = height;
        this.depth = depth;
        chunksX = 1 + chunk(width - 1);
        chunksY = 1 + chunk(height - 1);
        chunksZ = 1 + chunk(depth - 1);
        chunks = new Chunk[chunksX * chunksY * chunksZ];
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

    @Override
    public void forEachAllocatedChunk(Consumer<ChunkPos> visitor) {
        for (Chunk data : chunks) {
            if (data != null) {
                visitor.accept(data.position());
            }
        }
    }

    @Override
    public Object chunkResidency(ChunkPos position) {
        return containsChunk(position.x(), position.y(), position.z()) ? this : null;
    }

    @Override
    public int getChunkCapacity() {
        return chunks.length;
    }

    /** Number of instantiated chunk objects, including previously edited empty chunks. */
    @Override
    public int getAllocatedChunkCount() {
        return allocatedChunks;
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
        return dirtyChunks.isEmpty() ? Set.of() : Set.copyOf(dirtyChunks.keySet());
    }

    @Override
    public int getDirtyChunkCount() {
        return dirtyChunks.size();
    }

    /** Visits pending chunks in first-dirtied order. The visitor must not mutate the world. */
    @Override
    public void forEachDirtyChunk(ObjLongConsumer<ChunkPos> visitor) {
        for (var entry : dirtyChunks.entrySet()) {
            visitor.accept(entry.getKey(), entry.getValue());
        }
    }

    private void markDirty(ChunkPos position) {
        dirtyChunks.put(position, ++dirtyRevision);
    }

    @Override
    public long dirtyRevision(ChunkPos position) {
        return dirtyChunks.getOrDefault(position, 0L);
    }

    @Override
    public boolean acknowledgeChunk(ChunkPos position, long expectedRevision) {
        return dirtyChunks.remove(position, expectedRevision);
    }

    /** Returns air for coordinates outside the world. */
    public byte getBlockId(int x, int y, int z) {
        if (!isInside(x, y, z)) {
            return AIR_ID;
        }
        Chunk data = chunks[chunkIndex(chunk(x), chunk(y), chunk(z))];
        return data == null ? AIR_ID : data.getBlockId(local(x), local(y), local(z));
    }

    @Override
    public int sample(int x, int y, int z) {
        return Byte.toUnsignedInt(getBlockId(x, y, z));
    }

    @Override
    public VoxelBounds bounds() {
        return bounds;
    }

    /** Ignores writes outside the world. */
    @Override
    public void setBlockId(int x, int y, int z, byte blockId) {
        if (!isInside(x, y, z)) {
            return;
        }
        int cx = chunk(x), cy = chunk(y), cz = chunk(z);
        int index = chunkIndex(cx, cy, cz);
        Chunk data = chunks[index];
        if (data == null) {
            if (blockId == AIR_ID) {
                return;
            }
            data = new Chunk(new ChunkPos(cx, cy, cz));
            chunks[index] = data;
            allocatedChunks++;
        }
        int lx = local(x), ly = local(y), lz = local(z);
        if (data.setBlockId(lx, ly, lz, blockId)) {
            markDirty(data.position());
            if (lx == 0 && cx > 0) markDirty(new ChunkPos(cx - 1, cy, cz));
            if (lx == SIZE - 1 && cx + 1 < chunksX) markDirty(new ChunkPos(cx + 1, cy, cz));
            if (ly == 0 && cy > 0) markDirty(new ChunkPos(cx, cy - 1, cz));
            if (ly == SIZE - 1 && cy + 1 < chunksY) markDirty(new ChunkPos(cx, cy + 1, cz));
            if (lz == 0 && cz > 0) markDirty(new ChunkPos(cx, cy, cz - 1));
            if (lz == SIZE - 1 && cz + 1 < chunksZ) markDirty(new ChunkPos(cx, cy, cz + 1));
        }
    }

    /**
     * Copies data into a previously unused slot, discarding cells beyond a partial finite edge.
     * The caller retains its chunk. An installed or edited slot, even if cleared, cannot be replaced.
     * Invalid positions and occupied slots throw without changing the world.
     */
    public void installChunk(Chunk source) {
        ChunkPos pos = source.position();
        int x = pos.x(), y = pos.y(), z = pos.z();
        if (!containsChunk(x, y, z)) {
            throw new IndexOutOfBoundsException("Chunk outside finite world");
        }
        int index = chunkIndex(x, y, z);
        if (chunks[index] != null) {
            throw new IllegalStateException("Chunk already installed or edited: " + pos);
        }
        int w = Math.min(SIZE, width - ChunkCoordinates.global(x, 0));
        int h = Math.min(SIZE, height - ChunkCoordinates.global(y, 0));
        int d = Math.min(SIZE, depth - ChunkCoordinates.global(z, 0));
        Chunk data;
        if (w == SIZE && h == SIZE && d == SIZE) {
            data = source.copy();
        } else {
            data = new Chunk(pos);
            for (int lz = 0; lz < d; lz++) {
                for (int ly = 0; ly < h; ly++) {
                    for (int lx = 0; lx < w; lx++) {
                        data.setBlockId(lx, ly, lz, source.getBlockId(lx, ly, lz));
                    }
                }
            }
        }
        chunks[index] = data;
        allocatedChunks++;
        markDirty(pos);
        if (!data.isEmpty()) {
            markInstalledFace(data, 0, -1, x - 1, y, z);
            markInstalledFace(data, 0, 1, x + 1, y, z);
            markInstalledFace(data, 1, -1, x, y - 1, z);
            markInstalledFace(data, 1, 1, x, y + 1, z);
            markInstalledFace(data, 2, -1, x, y, z - 1);
            markInstalledFace(data, 2, 1, x, y, z + 1);
        }
    }

    private void markInstalledFace(Chunk data, int axis, int direction, int x, int y, int z) {
        if (!containsChunk(x, y, z)) {
            return;
        }
        int edge = direction < 0 ? 0 : SIZE - 1;
        for (int v = 0; v < SIZE; v++) {
            for (int u = 0; u < SIZE; u++) {
                byte id = switch (axis) {
                    case 0 -> data.getBlockId(edge, u, v);
                    case 1 -> data.getBlockId(u, edge, v);
                    default -> data.getBlockId(u, v, edge);
                };
                if (id != AIR_ID) {
                    markDirty(new ChunkPos(x, y, z));
                    return;
                }
            }
        }
    }

    private boolean containsChunk(int x, int y, int z) {
        return x >= 0 && x < chunksX && y >= 0 && y < chunksY && z >= 0 && z < chunksZ;
    }

    private int chunkIndex(int x, int y, int z) {
        return (z * chunksY + y) * chunksX + x;
    }
}
