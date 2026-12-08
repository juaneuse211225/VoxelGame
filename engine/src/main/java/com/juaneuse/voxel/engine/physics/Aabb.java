package com.juaneuse.voxel.engine.physics;

/** A box with positive extents. Only strict overlap on all three axes is penetration. */
public record Aabb(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
    public Aabb {
        if (!validExtent(minX, maxX) || !validExtent(minY, maxY) || !validExtent(minZ, maxZ)) {
            throw new IllegalArgumentException("Each box extent must be positive and finite");
        }
    }

    private static boolean validExtent(double min, double max) {
        return min < max && Double.isFinite(max - min);
    }

    public Aabb translated(double dx, double dy, double dz) {
        return new Aabb(minX + dx, minY + dy, minZ + dz, maxX + dx, maxY + dy, maxZ + dz);
    }

    public boolean intersects(Aabb other) {
        return minX < other.maxX && maxX > other.minX
                && minY < other.maxY && maxY > other.minY
                && minZ < other.maxZ && maxZ > other.minZ;
    }
}
