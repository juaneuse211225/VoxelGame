package com.juaneuse.voxel.engine.terrain;

/** Heights count blocks from Y=0. Frequency is measured per world block. */
public record TerrainSettings(long seed, int baseHeight, double amplitude, double frequency,
                              int octaves, double persistence, double lacunarity) {
    public TerrainSettings {
        if (baseHeight < 1 || !Double.isFinite(amplitude) || amplitude < 0
                || !Double.isFinite(frequency) || frequency <= 0 || octaves < 1 || octaves > 32
                || !Double.isFinite(persistence) || persistence < 0 || persistence > 1
                || !Double.isFinite(lacunarity) || lacunarity < 1
                || !(frequency * Math.pow(lacunarity, octaves - 1) <= 0x1p31)) {
            throw new IllegalArgumentException("Invalid terrain settings");
        }
    }
}
