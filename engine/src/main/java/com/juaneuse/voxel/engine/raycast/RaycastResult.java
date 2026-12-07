package com.juaneuse.voxel.engine.raycast;

/** A voxel hit and its outward entry normal. The normal is zero for a start inside a solid voxel. */
public record RaycastResult(int x, int y, int z, int normalX, int normalY, int normalZ, double distance) {
    public boolean hasEntryFace() {
        return normalX != 0 || normalY != 0 || normalZ != 0;
    }

    public int adjacentX() {
        return x + normalX;
    }

    public int adjacentY() {
        return y + normalY;
    }

    public int adjacentZ() {
        return z + normalZ;
    }
}
