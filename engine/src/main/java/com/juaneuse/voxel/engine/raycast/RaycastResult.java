package com.juaneuse.voxel.engine.raycast;

/** A voxel hit and its outward entry normal. The normal is zero for a start inside a solid voxel. */
public record RaycastResult(int x, int y, int z, int normalX, int normalY, int normalZ, double distance) {
    public boolean hasEntryFace() {
        return normalX != 0 || normalY != 0 || normalZ != 0;
    }

    /** Adjacent coordinate methods throw if the placement cell exceeds the integer grid. */
    public int adjacentX() {
        return Math.addExact(x, normalX);
    }

    public int adjacentY() {
        return Math.addExact(y, normalY);
    }

    public int adjacentZ() {
        return Math.addExact(z, normalZ);
    }
}
