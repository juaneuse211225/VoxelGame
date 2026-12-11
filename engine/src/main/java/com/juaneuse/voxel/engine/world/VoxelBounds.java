package com.juaneuse.voxel.engine.world;

/** Known world envelope. Minimums are inclusive and maximums exclusive. */
public record VoxelBounds(long minX, long minY, long minZ, long maxX, long maxY, long maxZ) {
    private static final long END = (long) Integer.MAX_VALUE + 1;
    public static final VoxelBounds INT_GRID = new VoxelBounds(Integer.MIN_VALUE, Integer.MIN_VALUE,
            Integer.MIN_VALUE, END, END, END);

    public VoxelBounds {
        validate(minX, maxX);
        validate(minY, maxY);
        validate(minZ, maxZ);
    }

    private static void validate(long min, long max) {
        if (min < Integer.MIN_VALUE || max > END || min >= max) {
            throw new IllegalArgumentException("Bounds must enclose valid integer voxel coordinates");
        }
    }

    public boolean contains(long x, long y, long z) {
        return x >= minX && x < maxX && y >= minY && y < maxY && z >= minZ && z < maxZ;
    }
}
