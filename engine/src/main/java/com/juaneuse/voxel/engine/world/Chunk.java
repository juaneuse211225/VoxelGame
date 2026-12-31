package com.juaneuse.voxel.engine.world;

import java.util.Objects;

import static com.juaneuse.voxel.engine.world.ChunkCoordinates.VOLUME;

/** Independent voxel data. Local coordinates are 0 through SIZE - 1 on every axis. */
public final class Chunk {
    private final ChunkPos position;
    private byte[] blocks;
    private int nonAir;

    public Chunk(ChunkPos position) {
        this.position = Objects.requireNonNull(position);
    }

    public ChunkPos position() {
        return position;
    }

    /** Empty chunks use no voxel array. */
    public boolean isEmpty() {
        return blocks == null;
    }

    /** Throws for invalid local coordinates, even on an empty chunk. */
    public byte getBlockId(int x, int y, int z) {
        int index = ChunkCoordinates.index(x, y, z);
        return blocks == null ? 0 : blocks[index];
    }

    /** Throws for invalid local coordinates. Returns whether the stored byte changed. */
    public boolean setBlockId(int x, int y, int z, byte id) {
        int index = ChunkCoordinates.index(x, y, z);
        if (blocks == null) {
            if (id == 0) {
                return false;
            }
            blocks = new byte[VOLUME];
        }
        byte previous = blocks[index];
        if (previous == id) {
            return false;
        }
        blocks[index] = id;
        if (previous == 0) {
            nonAir++;
        } else if (id == 0 && --nonAir == 0) {
            blocks = null;
        }
        return true;
    }

    /** The column reader splits rows at chunk boundaries before calling this method. */
    void copyRow(int x, int y, int z, int length, short[] output, int offset) {
        if (blocks == null) {
            java.util.Arrays.fill(output, offset, offset + length, (short) 0);
            return;
        }
        int source = ChunkCoordinates.index(x, y, z);
        for (int i = 0; i < length; i++) output[offset + i] = (short) Byte.toUnsignedInt(blocks[source + i]);
    }

    Chunk copy() {
        Chunk copy = new Chunk(position);
        if (blocks != null) {
            copy.blocks = blocks.clone();
            copy.nonAir = nonAir;
        }
        return copy;
    }
}
