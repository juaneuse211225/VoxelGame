package com.juaneuse.voxel.engine.world;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.ObjLongConsumer;

import static com.juaneuse.voxel.engine.world.ChunkCoordinates.SIZE;
import static com.juaneuse.voxel.engine.world.ChunkCoordinates.chunk;
import static com.juaneuse.voxel.engine.world.ChunkCoordinates.local;

/**
 * Sparse horizontal columns within the signed-int voxel grid and the vertical interval [0, height).
 * All operations, including queries and acknowledgments, belong to the owning world thread.
 */
public final class InfiniteVoxelWorld implements VoxelWorld, ChunkedVoxelAccess {
    public static final int DEFAULT_HEIGHT = 64;

    private final VoxelBounds bounds;
    private long columnRevision;
    private final int height;
    private final int slotsPerColumn;
    private final Map<ChunkColumnPos, ChunkColumn> columns = new LinkedHashMap<>();
    private final Map<ChunkPos, Long> dirtyChunks = new LinkedHashMap<>();
    private final ChunkEditStore edits = new ChunkEditStore();
    private long revision;
    // Consecutive voxel samples usually stay within one column.
    private ChunkColumn lastColumn;

    public InfiniteVoxelWorld() {
        this(DEFAULT_HEIGHT);
    }

    public InfiniteVoxelWorld(int height) {
        if (height <= 0) {
            throw new IllegalArgumentException("World height must be positive");
        }
        this.height = height;
        slotsPerColumn = chunk(height - 1) + 1;
        var grid = VoxelBounds.INT_GRID;
        bounds = new VoxelBounds(grid.minX(), 0, grid.minZ(), grid.maxX(), height, grid.maxZ());
    }

    @Override
    public VoxelBounds bounds() {
        return bounds;
    }

    @Override
    public int sample(int x, int y, int z) {
        if (y < 0 || y >= height) {
            return AIR_ID;
        }
        ChunkColumn column = findColumn(chunk(x), chunk(z));
        return column == null ? UNAVAILABLE : Byte.toUnsignedInt(column.read(local(x), y, local(z)));
    }

    @Override
    public void copyRow(int x, int y, int z, int length, short[] output, int offset) {
        int copied = 0;
        while (copied < length) {
            int globalX = Math.addExact(x, copied);
            int localX = local(globalX);
            int count = Math.min(length - copied, SIZE - localX);
            ChunkColumn column = findColumn(chunk(globalX), chunk(z));
            Chunk data = column == null ? null : column.chunkAt(chunk(y));
            if (data == null) {
                short value = (short) (column == null ? UNAVAILABLE : AIR_ID);
                java.util.Arrays.fill(output, offset + copied, offset + copied + count, value);
            } else {
                data.copyRow(localX, local(y), local(z), count, output, offset + copied);
            }
            copied += count;
        }
    }

    @Override
    public void setBlockId(int x, int y, int z, byte id) {
        if (y < 0 || y >= height) {
            return;
        }
        int cx = chunk(x), cy = chunk(y), cz = chunk(z);
        ChunkColumn column = findColumn(cx, cz);
        if (column == null) {
            return;
        }
        int lx = local(x), ly = local(y), lz = local(z);
        byte previous = column.read(lx, y, lz);
        if (id == previous) {
            return;
        }
        column.write(lx, y, lz, id);
        edits.record(column.position(), lx, y, lz, previous, id);
        markDirty(column.chunkAt(cy).position());

        if (lx == 0) markNeighborDirty(cx - 1, cy, cz);
        if (lx == SIZE - 1) markNeighborDirty(cx + 1, cy, cz);
        if (ly == 0) markNeighborDirty(cx, cy - 1, cz);
        if (ly == SIZE - 1) markNeighborDirty(cx, cy + 1, cz);
        if (lz == 0) markNeighborDirty(cx, cy, cz - 1);
        if (lz == SIZE - 1) markNeighborDirty(cx, cy, cz + 1);
    }

    /**
     * Copies independently generated chunks before publication and applies any retained edits.
     * An empty list installs known air. Cells above the world height are clipped.
     * A resident column cannot be replaced. Invalid input leaves residency and dirty state intact.
     * The represented slot count must fit in the int-valued chunk metadata contract.
     */
    public void installColumn(ChunkColumnPos position, List<Chunk> chunks) {
        Objects.requireNonNull(position);
        if (columns.containsKey(position)) {
            throw new IllegalStateException("Column is already resident: " + position);
        }
        Math.toIntExact((columns.size() + 1L) * slotsPerColumn);
        ChunkColumn column = new ChunkColumn(position, height, chunks);
        edits.restore(column);
        columns.put(position, column);
        columnRevision++;
        for (Chunk data : column.chunks()) {
            if (!data.isEmpty()) {
                markDirty(data.position());
            }
        }
        invalidateAdjacentFaces(position);
    }

    /**
     * Removes a resident column, leaving its sparse session edits available for reinstallation.
     * Returns false for an already unavailable column. Callers that cache meshes must evict the
     * removed column's meshes on success, since dirty work only describes resident chunks.
     */
    public boolean removeColumn(ChunkColumnPos position) {
        ChunkColumn column = columns.remove(position);
        if (column == null) {
            return false;
        }
        columnRevision++;
        if (lastColumn == column) {
            lastColumn = null;
        }
        for (Chunk data : column.chunks()) {
            dirtyChunks.remove(data.position());
        }
        invalidateAdjacentFaces(position);
        return true;
    }

    /** Resident empty columns also return true. */
    public boolean isColumnResident(ChunkColumnPos position) {
        return columns.containsKey(position);
    }

    @Override
    public Object chunkResidency(ChunkPos position) {
        if (position.y() < 0 || position.y() >= slotsPerColumn) {
            return null;
        }
        ChunkColumn column = findColumn(position.x(), position.z());
        return column == null ? null : column.residency();
    }

    /** Changes whenever a column becomes available or unavailable on the world thread. */
    long columnRevision() {
        return columnRevision;
    }

    public int getResidentColumnCount() {
        return columns.size();
    }

    /** Visits resident positions in installation order. The visitor must not mutate the world. */
    public void forEachResidentColumn(Consumer<ChunkColumnPos> visitor) {
        columns.keySet().forEach(visitor);
    }

    /** Represented vertical slots in resident columns, including empty slots without a Chunk. */
    @Override
    public int getChunkCapacity() {
        return columns.size() * slotsPerColumn;
    }

    /** Counts instantiated chunks, including cleared ones, in resident columns. */
    @Override
    public int getAllocatedChunkCount() {
        int count = 0;
        for (ChunkColumn column : columns.values()) {
            count += column.chunks().size();
        }
        return count;
    }

    /** Counts the resident Chunk objects currently backed by voxel arrays. */
    @Override
    public int getNonEmptyChunkCount() {
        return getAllocatedVoxelArrayCount();
    }

    public int getAllocatedVoxelArrayCount() {
        int count = 0;
        for (ChunkColumn column : columns.values()) {
            for (Chunk data : column.chunks()) {
                if (!data.isEmpty()) {
                    count++;
                }
            }
        }
        return count;
    }

    /** Sparse overrides across resident and removed columns. */
    public long getRetainedEditCount() {
        return edits.size();
    }

    /** The visitor must not mutate the world. */
    @Override
    public void forEachAllocatedChunk(Consumer<ChunkPos> visitor) {
        for (ChunkColumn column : columns.values()) {
            for (Chunk data : column.chunks()) {
                visitor.accept(data.position());
            }
        }
    }

    @Override
    public int getDirtyChunkCount() {
        return dirtyChunks.size();
    }

    @Override
    public void forEachDirtyChunk(ObjLongConsumer<ChunkPos> visitor) {
        for (var entry : dirtyChunks.entrySet()) {
            visitor.accept(entry.getKey(), entry.getValue());
        }
    }

    @Override
    public long dirtyRevision(ChunkPos position) {
        return dirtyChunks.getOrDefault(position, 0L);
    }

    @Override
    public boolean acknowledgeChunk(ChunkPos position, long expectedRevision) {
        return dirtyChunks.remove(position, expectedRevision);
    }

    private ChunkColumn findColumn(int x, int z) {
        if (lastColumn != null && lastColumn.position().x() == x && lastColumn.position().z() == z) {
            return lastColumn;
        }
        if (!ChunkColumnPos.supports(x, z)) {
            return null;
        }
        ChunkColumn column = columns.get(new ChunkColumnPos(x, z));
        if (column != null) {
            lastColumn = column;
        }
        return column;
    }

    private void markDirty(ChunkPos position) {
        revision = Math.incrementExact(revision);
        dirtyChunks.put(position, revision);
    }

    private void markNeighborDirty(int x, int y, int z) {
        ChunkColumn column = findColumn(x, z);
        Chunk data = column == null ? null : column.chunkAt(y);
        if (data != null && !data.isEmpty()) {
            markDirty(data.position());
        }
    }

    private void invalidateAdjacentFaces(ChunkColumnPos position) {
        int x = position.x(), z = position.z();
        markHorizontalFace(findColumn(x - 1, z), true, SIZE - 1);
        markHorizontalFace(findColumn(x + 1, z), true, 0);
        markHorizontalFace(findColumn(x, z - 1), false, SIZE - 1);
        markHorizontalFace(findColumn(x, z + 1), false, 0);
    }

    private void markHorizontalFace(ChunkColumn neighbor, boolean xFace, int edge) {
        if (neighbor == null) {
            return;
        }
        for (Chunk data : neighbor.chunks()) {
            if (!data.isEmpty() && hasSolidOnFace(data, xFace, edge)) {
                markDirty(data.position());
            }
        }
    }

    private static boolean hasSolidOnFace(Chunk data, boolean xFace, int edge) {
        for (int y = 0; y < SIZE; y++) {
            for (int along = 0; along < SIZE; along++) {
                byte id = xFace ? data.getBlockId(edge, y, along) : data.getBlockId(along, y, edge);
                if (id != AIR_ID) {
                    return true;
                }
            }
        }
        return false;
    }
}
