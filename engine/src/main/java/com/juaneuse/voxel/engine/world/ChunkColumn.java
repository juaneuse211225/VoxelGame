package com.juaneuse.voxel.engine.world;

import java.util.Collection;
import java.util.List;
import java.util.NavigableMap;
import java.util.TreeMap;

import static com.juaneuse.voxel.engine.world.ChunkCoordinates.SIZE;
import static com.juaneuse.voxel.engine.world.ChunkCoordinates.chunk;
import static com.juaneuse.voxel.engine.world.ChunkCoordinates.global;
import static com.juaneuse.voxel.engine.world.ChunkCoordinates.local;
import static com.juaneuse.voxel.engine.world.VoxelAccess.AIR_ID;

/** Resident data owned by a single world. Missing vertical chunks are known air. */
final class ChunkColumn {
    private final ChunkColumnPos position;
    private final Object residency = new Object();
    private final NavigableMap<Integer, Chunk> chunks = new TreeMap<>();

    ChunkColumn(ChunkColumnPos position, int worldHeight, List<Chunk> sources) {
        this.position = position;
        int top = chunk(worldHeight - 1);
        for (Chunk source : sources) {
            ChunkPos chunkPosition = source.position();
            int y = chunkPosition.y();
            if (chunkPosition.x() != position.x() || chunkPosition.z() != position.z() || y < 0 || y > top) {
                throw new IllegalArgumentException("Chunk outside column: " + chunkPosition);
            }
            if (chunks.containsKey(y)) {
                throw new IllegalArgumentException("Duplicate vertical chunk: " + chunkPosition);
            }
            int height = Math.min(SIZE, worldHeight - global(y, 0));
            chunks.put(y, clippedCopy(source, height));
        }
    }

    ChunkColumnPos position() {
        return position;
    }

    Object residency() {
        return residency;
    }

    Chunk chunkAt(int y) {
        return chunks.get(y);
    }

    Collection<Chunk> chunks() {
        return chunks.values();
    }

    byte read(int x, int y, int z) {
        Chunk data = chunkAt(chunk(y));
        return data == null ? AIR_ID : data.getBlockId(x, local(y), z);
    }

    void write(int x, int y, int z, byte id) {
        int cy = chunk(y);
        Chunk data = chunkAt(cy);
        if (data == null) {
            if (id == AIR_ID) {
                return;
            }
            data = new Chunk(new ChunkPos(position.x(), cy, position.z()));
            chunks.put(cy, data);
        }
        data.setBlockId(x, local(y), z, id);
    }

    private static Chunk clippedCopy(Chunk source, int height) {
        if (height == SIZE || source.isEmpty()) {
            return source.copy();
        }
        Chunk data = new Chunk(source.position());
        for (int z = 0; z < SIZE; z++) {
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < SIZE; x++) {
                    data.setBlockId(x, y, z, source.getBlockId(x, y, z));
                }
            }
        }
        return data;
    }
}
