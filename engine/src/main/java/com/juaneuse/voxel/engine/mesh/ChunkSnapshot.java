package com.juaneuse.voxel.engine.mesh;

import com.juaneuse.voxel.engine.world.ChunkCoordinates;
import com.juaneuse.voxel.engine.world.ChunkPos;
import com.juaneuse.voxel.engine.world.VoxelAccess;
import com.juaneuse.voxel.engine.world.VoxelBounds;
import static com.juaneuse.voxel.engine.world.ChunkCoordinates.SIZE;

/** Isolated central voxels and six one-cell faces. Shorts distinguish unavailable from all byte IDs. */
public final class ChunkSnapshot implements VoxelAccess {
    private static final int SIDE = SIZE + 2;
    private final short[] cells = new short[SIDE * SIDE * SIDE];
    private final VoxelBounds bounds;
    private final ChunkPos position;
    private final int x, y, z;

    public ChunkSnapshot(VoxelAccess source, ChunkPos position) {
        this.position = position;
        bounds = source.bounds();
        x = ChunkCoordinates.global(position.x(), 0);
        y = ChunkCoordinates.global(position.y(), 0);
        z = ChunkCoordinates.global(position.z(), 0);
        java.util.Arrays.fill(cells, (short) UNAVAILABLE);
        for (int k = -1; k <= SIZE; k++) for (int j = -1; j <= SIZE; j++) {
            int borders = (k < 0 || k == SIZE ? 1 : 0) + (j < 0 || j == SIZE ? 1 : 0);
            if (borders == 2) continue;
            int start = borders == 0 ? -1 : 0;
            int length = SIZE - 2 * start;
            int offset = index(start, j, k);
            long left = (long) x + start;
            long rowY = (long) y + j;
            long rowZ = (long) z + k;
            long low = Math.max(left, bounds.minX());
            long high = Math.min(left + length, bounds.maxX());
            if (rowY < bounds.minY() || rowY >= bounds.maxY() || rowZ < bounds.minZ()
                    || rowZ >= bounds.maxZ() || low >= high) {
                java.util.Arrays.fill(cells, offset, offset + length, (short) AIR_ID);
            } else {
                int dest = offset + (int) (low - left);
                int count = (int) (high - low);
                java.util.Arrays.fill(cells, offset, dest, (short) AIR_ID);
                source.copyRow((int) low, (int) rowY, (int) rowZ, count, cells, dest);
                java.util.Arrays.fill(cells, dest + count, offset + length, (short) AIR_ID);
            }
        }
    }

    private static int index(int i, int j, int k) { return ((k+1)*SIDE + j+1)*SIDE + i+1; }
    @Override
    public int sample(int gx, int gy, int gz) {
        long dx = (long) gx - x, dy = (long) gy - y, dz = (long) gz - z;
        if (dx < -1 || dx > SIZE || dy < -1 || dy > SIZE || dz < -1 || dz > SIZE) {
            return bounds.contains(gx, gy, gz) ? UNAVAILABLE : AIR_ID;
        }
        return cells[index((int)dx, (int)dy, (int)dz)];
    }
    public VoxelBounds bounds() { return bounds; }
    public MeshData build() { return ChunkMesher.build(this, position.x(), position.y(), position.z()); }
}
