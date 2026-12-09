package com.juaneuse.voxel.player;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.juaneuse.voxel.core.GameConfig;
import com.juaneuse.voxel.engine.block.BlockDefinition;
import com.juaneuse.voxel.engine.world.FiniteVoxelWorld;

public final class PlayerController {
    private static final double STEP = 1.0 / 60;
    private static final int MAX_STEPS = 8;
    private static final double RESPAWN_Y = -8;

    private double accumulator;
    private boolean jumpPending;
    private final Player player;
    private final FiniteVoxelWorld world;

    public PlayerController(Player player, FiniteVoxelWorld world) {
        this.player = player;
        this.world = world;
    }

    public void update(double frameTime, double yaw) {
        update(frameTime, yaw, key(Input.Keys.W) - key(Input.Keys.S),
                key(Input.Keys.D) - key(Input.Keys.A), Gdx.input.isKeyJustPressed(Input.Keys.SPACE));
    }

    public void update(double frameTime, double yaw, double forward, double strafe, boolean jump) {
        double speed = GameConfig.PLAYER_SPEED / Math.max(1, Math.sqrt(forward * forward + strafe * strafe));
        double cos = Math.cos(yaw);
        double sin = Math.sin(yaw);
        double speedX = (forward * cos - strafe * sin) * speed;
        double speedZ = (forward * sin + strafe * cos) * speed;
        jumpPending |= jump;
        accumulator = Math.min(accumulator + Math.max(frameTime, 0), MAX_STEPS * STEP);
        while (accumulator >= STEP) {
            player.step(world, speedX, speedZ, jumpPending, STEP);
            jumpPending = false;
            accumulator -= STEP;
            if (player.y() < RESPAWN_Y) {
                respawn();
            }
        }
    }

    private void respawn() {
        int x = (int) Math.floor(GameConfig.SPAWN_X);
        int z = (int) Math.floor(GameConfig.SPAWN_Z);
        int support = world.getHeight() - 1;
        while (support >= 0 && world.getBlockId(x, support, z) == FiniteVoxelWorld.AIR_ID) {
            support--;
        }
        if (support < 0) {
            support = 0;
            world.setBlockId(x, support, z, BlockDefinition.GRASS.id());
        }
        player.reset(GameConfig.SPAWN_X, support + 1, GameConfig.SPAWN_Z);
    }

    private static int key(int keycode) {
        return Gdx.input.isKeyPressed(keycode) ? 1 : 0;
    }
}
