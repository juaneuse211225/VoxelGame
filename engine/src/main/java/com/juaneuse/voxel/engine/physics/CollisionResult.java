package com.juaneuse.voxel.engine.physics;

/** Allowed displacement and contacts reached in the requested direction, including exact arrival. */
public record CollisionResult(double dx, double dy, double dz, boolean hitX, boolean hitZ,
                              boolean hitFloor, boolean hitCeiling) {
    public boolean hitY() {
        return hitFloor || hitCeiling;
    }
}
