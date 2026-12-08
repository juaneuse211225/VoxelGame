package com.juaneuse.voxel.player;

import com.juaneuse.voxel.core.GameConfig;
import com.juaneuse.voxel.engine.physics.Aabb;
import com.juaneuse.voxel.engine.physics.CollisionResult;
import com.juaneuse.voxel.engine.physics.VoxelCollider;
import com.juaneuse.voxel.engine.world.FiniteVoxelWorld;

/** Physical position is the center of the feet in world coordinates. */
public final class Player {
    private double x, y, z;
    private double velocityX, velocityY, velocityZ;
    private boolean grounded;

    public Player(double x, double y, double z) {
        reset(x, y, z);
    }

    void reset(double x, double y, double z) {
        velocityX = 0;
        velocityY = 0;
        velocityZ = 0;
        grounded = false;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public double x() { return x; }
    public double y() { return y; }
    public double z() { return z; }

    public boolean isGrounded() {
        return grounded;
    }

    public Aabb bounds() {
        double radius = GameConfig.PLAYER_WIDTH / 2;
        return new Aabb(x - radius, y, z - radius, x + radius, y + GameConfig.PLAYER_HEIGHT, z + radius);
    }

    void step(FiniteVoxelWorld world, double speedX, double speedZ, boolean jump, double dt) {
        velocityX = speedX;
        velocityZ = speedZ;
        Aabb body = bounds();
        // The support might have been removed since the previous simulation step.
        if (jump && grounded && VoxelCollider.move(world, body, 0, -1, 0).dy() == 0) {
            velocityY = GameConfig.JUMP_VELOCITY;
        }
        velocityY -= GameConfig.GRAVITY * dt;
        CollisionResult motion = VoxelCollider.move(world, body, velocityX * dt, velocityY * dt, velocityZ * dt);
        x += motion.dx();
        y += motion.dy();
        z += motion.dz();
        if (motion.hitX()) {
            x = alignToPlane(x, Math.copySign(GameConfig.PLAYER_WIDTH / 2, velocityX));
            velocityX = 0;
        }
        if (motion.hitY()) {
            y = alignToPlane(y, motion.hitFloor() ? 0 : GameConfig.PLAYER_HEIGHT);
            velocityY = 0;
        }
        if (motion.hitZ()) {
            z = alignToPlane(z, Math.copySign(GameConfig.PLAYER_WIDTH / 2, velocityZ));
            velocityZ = 0;
        }
        grounded = motion.hitFloor();
    }

    // Store the feet center on the safe side when adding/subtracting a decimal body offset
    // cannot reproduce an integer contact plane exactly (e.g. 2.3 - 0.3).
    private static double alignToPlane(double position, double faceOffset) {
        double plane = Math.rint(position + faceOffset);
        double aligned = plane - faceOffset;
        if (faceOffset > 0 && aligned + faceOffset > plane) {
            return Math.nextAfter(aligned, Double.NEGATIVE_INFINITY);
        }
        if (faceOffset < 0 && aligned + faceOffset < plane) {
            return Math.nextUp(aligned);
        }
        return aligned;
    }
}
