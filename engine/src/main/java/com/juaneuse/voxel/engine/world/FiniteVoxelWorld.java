package com.juaneuse.voxel.engine.world;

/** A fixed-size grid of block IDs, with coordinates starting at zero. */
public final class FiniteVoxelWorld {
    public static final byte AIR_ID = 0;

    private final int width;
    private final int height;
    private final int depth;
    private final byte[] blockIds;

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
        blockIds = new byte[(int) (layerSize * depth)];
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

    /** Returns air for coordinates outside the world. */
    public byte getBlockId(int x, int y, int z) {
        if (!isInside(x, y, z)) {
            return AIR_ID;
        }
        return blockIds[indexOf(x, y, z)];
    }

    /** Ignores writes outside the world. */
    public void setBlockId(int x, int y, int z, byte blockId) {
        if (isInside(x, y, z)) {
            blockIds[indexOf(x, y, z)] = blockId;
        }
    }

    private int indexOf(int x, int y, int z) {
        return (z * height + y) * width + x;
    }
}
