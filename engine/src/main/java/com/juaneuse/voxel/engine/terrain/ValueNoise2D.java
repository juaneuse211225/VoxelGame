package com.juaneuse.voxel.engine.terrain;

/** Value noise using a seeded integer lattice, quintic smoothing and bilinear interpolation. */
final class ValueNoise2D {
    private ValueNoise2D() {
    }

    static double sample(long seed, double x, double z) {
        long left = (long) Math.floor(x), north = (long) Math.floor(z);
        double u = smooth(x - left), v = smooth(z - north);
        double a = interpolate(value(seed, left, north), value(seed, left + 1, north), u);
        double b = interpolate(value(seed, left, north + 1), value(seed, left + 1, north + 1), u);
        return interpolate(a, b, v);
    }

    private static double smooth(double t) {
        return t * t * t * (t * (t * 6 - 15) + 10);
    }

    private static double interpolate(double a, double b, double t) {
        return a + (b - a) * t;
    }

    private static double value(long seed, long x, long z) {
        // Multiplication wraps intentionally. The final mix is the SplitMix64 output mixer.
        long hash = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xD1B54A32D192ED03L);
        hash = (hash ^ (hash >>> 30)) * 0xBF58476D1CE4E5B9L;
        hash = (hash ^ (hash >>> 27)) * 0x94D049BB133111EBL;
        return ((hash ^ (hash >>> 31)) >>> 11) * 0x1.0p-52 - 1;
    }
}
