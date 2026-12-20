package com.juaneuse.voxel.player;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.juaneuse.voxel.core.GameConfig;
import com.juaneuse.voxel.engine.physics.Aabb;
import com.juaneuse.voxel.world.World;

public final class PlayerController {
    private static final double STEP = 1.0 / 60;
    private static final int MAX_STEPS = 8;
    private static final double RESPAWN_Y = -8;

    private double accumulator;
    private boolean jumpPending;
    private boolean respawnPending;
    private int respawnFrames;
    private final Player player;
    private final World world;

    public PlayerController(Player player, World world) {
        this.player = player;
        this.world = world;
    }

    public void update(double frameTime, double yaw) {
        update(frameTime, yaw, key(Input.Keys.W) - key(Input.Keys.S),
                key(Input.Keys.D) - key(Input.Keys.A), Gdx.input.isKeyJustPressed(Input.Keys.SPACE));
    }

    public void update(double frameTime, double yaw, double forward, double strafe, boolean jump) {
        if (respawnPending || (world.streaming() != null && !world.bodyAvailable(player.bounds()))) {
            resetInput();
            return;
        }
        double speed = GameConfig.PLAYER_SPEED / Math.max(1, Math.sqrt(forward * forward + strafe * strafe));
        double cos = Math.cos(yaw);
        double sin = Math.sin(yaw);
        double speedX = (forward * cos - strafe * sin) * speed;
        double speedZ = (forward * sin + strafe * cos) * speed;
        jumpPending |= jump;
        accumulator = Math.min(accumulator + Math.max(frameTime, 0), MAX_STEPS * STEP);
        while (accumulator >= STEP) {
            if (world.streaming() == null) {
                player.step(world.getVoxelWorld(), speedX, speedZ, jumpPending, STEP);
            } else {
                var bounds = world.getVoxelWorld().bounds();
                var body = player.bounds();
                double dx = boundedDisplacement(player.x(), speedX, bounds.minX(), bounds.maxX());
                double dz = boundedDisplacement(player.z(), speedZ, bounds.minZ(), bounds.maxZ());
                // Check the horizontal swept box even above the vertical voxel envelope. Z uses the
                // full X sweep so an X collision cannot redirect the body into an unavailable column.
                if (!world.bodyAvailable(body.translated(dx, 0, 0))) dx = 0;
                var zSweep = new Aabb(body.minX() + Math.min(0, dx), body.minY(), body.minZ() + dz,
                        body.maxX() + Math.max(0, dx), body.maxY(), body.maxZ() + dz);
                if (!world.bodyAvailable(zSweep)) dz = 0;
                player.step(world.getVoxelWorld(), dx / STEP, dz / STEP, jumpPending, STEP);
            }
            jumpPending = false;
            accumulator -= STEP;
            if (player.y() < RESPAWN_Y) {
                if (world.streaming() == null) {
                    respawn();
                } else {
                    respawnPending = true;
                    resetInput();
                    return;
                }
            }
        }
    }

    /** Discards a queued input event when Android pauses before the next simulation step. */
    public void clearPendingJump() {
        jumpPending = false;
    }

    /** The screen calls this when it relinquishes gameplay input. */
    public void resetInput() {
        clearPendingJump();
        accumulator = 0;
    }

    public boolean respawnPending() {
        return respawnPending;
    }

    /** Called once per active frame after the destination has received its streaming turn. */
    public boolean tryRespawn() {
        if (!respawnPending) return false;
        if (!world.spawnRegionReady()) {
            if (++respawnFrames >= 240) {
                respawnFrames = 0;
                throw new IllegalStateException("No se pudo preparar el terreno de reaparición.");
            }
            return false;
        }
        respawn();
        respawnPending = false;
        respawnFrames = 0;
        resetInput();
        return true;
    }

    private static double boundedDisplacement(double position, double speed, long min, long max) {
        double radius = GameConfig.PLAYER_WIDTH / 2;
        return Math.clamp(speed * STEP, min + radius - position, max - radius - position);
    }

    private void respawn() {
        var spawn = world.findSpawn();
        player.reset(spawn.x, spawn.y, spawn.z);
    }

    private static int key(int keycode) {
        return Gdx.input.isKeyPressed(keycode) ? 1 : 0;
    }
}
