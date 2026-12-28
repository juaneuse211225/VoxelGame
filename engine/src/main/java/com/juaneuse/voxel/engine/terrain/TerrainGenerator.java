package com.juaneuse.voxel.engine.terrain;

import java.util.ArrayList;
import java.util.List;

import com.juaneuse.voxel.engine.block.BlockDefinition;
import com.juaneuse.voxel.engine.world.Chunk;
import com.juaneuse.voxel.engine.world.ChunkCoordinates;
import com.juaneuse.voxel.engine.world.ChunkPos;
import com.juaneuse.voxel.engine.world.FiniteVoxelWorld;

import static com.juaneuse.voxel.engine.world.ChunkCoordinates.SIZE;

/** Generates opaque heightmap terrain independently for each requested chunk. */
public final class TerrainGenerator {
    private static final int DIRT_DEPTH = 3;
    private static final byte GRASS = BlockDefinition.GRASS.id();
    private static final byte DIRT = BlockDefinition.DIRT.id();
    private static final byte STONE = BlockDefinition.STONE.id();
    private final TerrainSettings settings;

    public TerrainGenerator(TerrainSettings settings) {
        this.settings = settings;
    }

    /** Returns the surface block Y for a global column, including negative X and Z. */
    public int surfaceY(int x, int z, int worldHeight) {
        if (worldHeight <= 0) {
            throw new IllegalArgumentException("World height must be positive");
        }
        double frequency = settings.frequency(), weight = 1, totalWeight = 0, sum = 0;
        for (int octave = 0; octave < settings.octaves(); octave++) {
            long octaveSeed = settings.seed() + octave * 0x9E3779B97F4A7C15L;
            sum += weight * ValueNoise2D.sample(octaveSeed, x * frequency, z * frequency);
            totalWeight += weight;
            frequency *= settings.lacunarity();
            weight *= settings.persistence();
        }
        long columnHeight = Math.round(settings.baseHeight() + settings.amplitude() * (sum / totalWeight));
        return (int) Math.max(1, Math.min(worldHeight, columnHeight)) - 1;
    }

    /** Creates one chunk for global X/Z and the vertical interval [0, worldHeight). */
    public Chunk generateChunk(ChunkPos position, int worldHeight) {
        if (worldHeight <= 0) {
            throw new IllegalArgumentException("World height must be positive");
        }
        if (position.y() < 0 || position.y() > ChunkCoordinates.chunk(worldHeight - 1)) {
            throw new IndexOutOfBoundsException("Chunk outside terrain height");
        }
        return fill(position, heightmap(position.x(), position.z(), worldHeight));
    }

    /** Generates the nonempty chunks in a column, bottom to top, with one temporary heightmap. */
    public List<Chunk> generateColumn(int chunkX, int chunkZ, int worldHeight) {
        int[] heights = heightmap(chunkX, chunkZ, worldHeight);
        int highest = 0;
        for (int surface : heights) {
            highest = Math.max(highest, surface);
        }
        int topChunk = ChunkCoordinates.chunk(highest);
        var chunks = new ArrayList<Chunk>(topChunk + 1);
        for (int y = 0; y <= topChunk; y++) {
            chunks.add(fill(new ChunkPos(chunkX, y, chunkZ), heights));
        }
        return chunks;
    }

    private int[] heightmap(int chunkX, int chunkZ, int worldHeight) {
        int originX = ChunkCoordinates.global(chunkX, 0);
        int originZ = ChunkCoordinates.global(chunkZ, 0);
        int[] heights = new int[SIZE * SIZE];
        for (int z = 0; z < SIZE; z++) {
            if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException();
            for (int x = 0; x < SIZE; x++) {
                heights[z * SIZE + x] = surfaceY(originX + x, originZ + z, worldHeight);
            }
        }
        return heights;
    }

    private static Chunk fill(ChunkPos position, int[] heights) {
        var chunk = new Chunk(position);
        int originY = ChunkCoordinates.global(position.y(), 0);
        for (int z = 0; z < SIZE; z++) {
            if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException();
            for (int x = 0; x < SIZE; x++) {
                int surface = heights[z * SIZE + x];
                int lastY = Math.min(SIZE - 1, surface - originY);
                for (int y = 0; y <= lastY; y++) {
                    int depth = surface - originY - y;
                    byte id = depth == 0 ? GRASS : depth <= DIRT_DEPTH ? DIRT : STONE;
                    chunk.setBlockId(x, y, z, id);
                }
            }
        }
        return chunk;
    }

    /**
     * Explicitly regenerates a finite slot, including air. Retained for callers that intentionally
     * replace edited terrain. New worlds should install independent chunks instead.
     */
    public void generateChunk(FiniteVoxelWorld world, int chunkX, int chunkY, int chunkZ) {
        if (chunkX < 0 || chunkY < 0 || chunkZ < 0
                || chunkX >= world.getChunksX() || chunkY >= world.getChunksY() || chunkZ >= world.getChunksZ()) {
            throw new IndexOutOfBoundsException("Chunk outside finite world");
        }
        var data = generateChunk(new ChunkPos(chunkX, chunkY, chunkZ), world.getHeight());
        int originX = ChunkCoordinates.global(chunkX, 0);
        int originY = ChunkCoordinates.global(chunkY, 0);
        int originZ = ChunkCoordinates.global(chunkZ, 0);
        int width = Math.min(SIZE, world.getWidth() - originX);
        int height = Math.min(SIZE, world.getHeight() - originY);
        int depth = Math.min(SIZE, world.getDepth() - originZ);
        for (int z = 0; z < depth; z++) {
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    world.setBlockId(originX + x, originY + y, originZ + z, data.getBlockId(x, y, z));
                }
            }
        }
    }
}
