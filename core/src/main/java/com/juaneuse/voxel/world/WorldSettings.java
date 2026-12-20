package com.juaneuse.voxel.world;

import java.util.Objects;
import java.util.function.LongSupplier;

import com.juaneuse.voxel.core.GameConfig;
import com.juaneuse.voxel.engine.terrain.TerrainSettings;

/** Immutable configuration for one temporary session. The terrain settings own the seed. */
public record WorldSettings(String name, int width, int height, int depth,
                            TerrainSettings terrain, boolean collisionTest, boolean infinite) {
    public static final String DEFAULT_NAME = "Mi mundo";
    public static final int MAX_NAME_LENGTH = 40;
    private static final int TEST_WIDTH = 32;
    private static final int TEST_HEIGHT = 16;
    private static final int TEST_DEPTH = 32;

    public WorldSettings {
        name = name.strip();
        if (name.isEmpty() || name.codePointCount(0, name.length()) > MAX_NAME_LENGTH
                || name.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Escribe un nombre de 1 a 40 caracteres.");
        }
        if (height <= 0 || (infinite && (width != 0 || depth != 0 || collisionTest))
                || (!infinite && (width <= 0 || depth <= 0 || (long) width * height > Integer.MAX_VALUE / depth))
                || (collisionTest && (width != TEST_WIDTH || height != TEST_HEIGHT || depth != TEST_DEPTH))) {
            throw new IllegalArgumentException("Las dimensiones del mundo no son válidas.");
        }
        Objects.requireNonNull(terrain, "terrain");
    }

    public WorldSettings(String name, int width, int height, int depth, TerrainSettings terrain, boolean collisionTest) {
        this(name, width, height, depth, terrain, collisionTest, false);
    }

    public long seed() {
        return terrain.seed();
    }

    public static WorldSettings defaults(long seed, boolean collisionTest) {
        return configure(DEFAULT_NAME, seed, collisionTest, false);
    }

    public static WorldSettings fromForm(String name, String seed, boolean collisionTest, LongSupplier randomSeed) {
        String value = seed.strip();
        long resolved;
        try {
            resolved = value.isEmpty() ? randomSeed.getAsLong() : Long.parseLong(value);
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException("La semilla debe ser un entero de 64 bits.", invalid);
        }
        return configure(name, resolved, collisionTest, !collisionTest);
    }

    private static WorldSettings configure(String name, long seed, boolean collisionTest, boolean infinite) {
        var defaults = GameConfig.TERRAIN;
        var terrain = new TerrainSettings(seed, defaults.baseHeight(), defaults.amplitude(), defaults.frequency(),
                defaults.octaves(), defaults.persistence(), defaults.lacunarity());
        return new WorldSettings(name, infinite ? 0 : collisionTest ? TEST_WIDTH : GameConfig.WORLD_WIDTH,
                collisionTest ? TEST_HEIGHT : GameConfig.WORLD_HEIGHT,
                infinite ? 0 : collisionTest ? TEST_DEPTH : GameConfig.WORLD_DEPTH, terrain, collisionTest, infinite);
    }
}
