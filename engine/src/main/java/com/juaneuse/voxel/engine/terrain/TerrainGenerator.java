package com.juaneuse.voxel.engine.terrain;

import com.juaneuse.voxel.engine.block.BlockDefinition;
import com.juaneuse.voxel.engine.world.FiniteVoxelWorld;

import static com.juaneuse.voxel.engine.world.FiniteVoxelWorld.AIR_ID;
import static com.juaneuse.voxel.engine.world.FiniteVoxelWorld.CHUNK_SIZE;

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

    /** Replaces only the requested chunk, including air. Use on fresh chunks or for deliberate regeneration. */
    public void generateChunk(FiniteVoxelWorld world, int chunkX, int chunkY, int chunkZ) {
        if (chunkX < 0 || chunkY < 0 || chunkZ < 0
                || chunkX >= world.getChunksX() || chunkY >= world.getChunksY() || chunkZ >= world.getChunksZ()) {
            throw new IndexOutOfBoundsException("Chunk outside finite world");
        }
        int startX = chunkX * CHUNK_SIZE, startY = chunkY * CHUNK_SIZE, startZ = chunkZ * CHUNK_SIZE;
        int endX = startX + Math.min(CHUNK_SIZE, world.getWidth() - startX);
        int endY = startY + Math.min(CHUNK_SIZE, world.getHeight() - startY);
        int endZ = startZ + Math.min(CHUNK_SIZE, world.getDepth() - startZ);
        for (int z = startZ; z < endZ; z++) {
            for (int x = startX; x < endX; x++) {
                int surface = surfaceY(x, z, world.getHeight());
                for (int y = startY; y < endY; y++) {
                    world.setBlockId(x, y, z, blockAt(y, surface));
                }
            }
        }
    }

    private static byte blockAt(int y, int surface) {
        if (y > surface) {
            return AIR_ID;
        }
        if (y == surface) {
            return GRASS;
        }
        return surface - y <= DIRT_DEPTH ? DIRT : STONE;
    }
}
