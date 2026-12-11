package com.juaneuse.voxel.engine.world;

/** Integer voxel coordinate conversions. The same rules apply to every axis. */
public final class ChunkCoordinates {
    public static final int SIZE = 16;
    public static final int VOLUME = SIZE * SIZE * SIZE;

    private ChunkCoordinates() {
    }

    public static int chunk(int global) {
        return Math.floorDiv(global, SIZE);
    }

    public static int local(int global) {
        return Math.floorMod(global, SIZE);
    }

    /** Throws if the local coordinate is invalid or the resulting global coordinate exceeds int range. */
    public static int global(int chunk, int local) {
        checkLocal(local);
        return Math.toIntExact((long) chunk * SIZE + local);
    }

    static int index(int x, int y, int z) {
        checkLocal(x);
        checkLocal(y);
        checkLocal(z);
        return (z * SIZE + y) * SIZE + x;
    }

    private static void checkLocal(int coordinate) {
        if (coordinate < 0 || coordinate >= SIZE) {
            throw new IndexOutOfBoundsException("Local coordinate outside chunk: " + coordinate);
        }
    }
}
