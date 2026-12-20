package com.juaneuse.voxel.engine.world;

/** Horizontal chunk coordinates whose full column fits in the signed-int voxel grid. */
public record ChunkColumnPos(int x, int z) {
    private static final int MIN = ChunkCoordinates.chunk(Integer.MIN_VALUE);
    private static final int MAX = ChunkCoordinates.chunk(Integer.MAX_VALUE);

    /** Throws ArithmeticException if either column coordinate would overflow the voxel grid. */
    public ChunkColumnPos {
        ChunkCoordinates.global(x, 0);
        ChunkCoordinates.global(z, 0);
    }

    public static ChunkColumnPos fromBlock(int x, int z) {
        return new ChunkColumnPos(ChunkCoordinates.chunk(x), ChunkCoordinates.chunk(z));
    }

    public int originX() {
        return ChunkCoordinates.global(x, 0);
    }

    public int originZ() {
        return ChunkCoordinates.global(z, 0);
    }

    static boolean supports(int x, int z) {
        return x >= MIN && x <= MAX && z >= MIN && z <= MAX;
    }
}
