package com.juaneuse.voxel.player;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector3;
import com.juaneuse.voxel.blocks.BlockType;
import com.juaneuse.voxel.core.GameConfig;
import com.juaneuse.voxel.engine.physics.Aabb;
import com.juaneuse.voxel.engine.raycast.RaycastResult;
import com.juaneuse.voxel.engine.raycast.VoxelRaycaster;
import com.juaneuse.voxel.world.World;

public final class BlockInteractionController {
    private final World world;

    public BlockInteractionController(World world) {
        this.world = world;
    }

    public void update(PerspectiveCamera camera, Player player) {
        if (!Gdx.input.isCursorCatched()) {
            return;
        }
        boolean breaking = Gdx.input.isButtonJustPressed(Input.Buttons.LEFT);
        if (!breaking && !Gdx.input.isButtonJustPressed(Input.Buttons.RIGHT)) {
            return;
        }

        Vector3 origin = camera.position;
        Vector3 direction = camera.direction;
        RaycastResult hit = VoxelRaycaster.cast(world.getVoxelWorld(), origin.x, origin.y, origin.z,
                direction.x, direction.y, direction.z, GameConfig.BLOCK_INTERACTION_DISTANCE);
        if (hit == null) {
            return;
        }
        if (breaking) {
            world.setBlock(hit.x(), hit.y(), hit.z(), BlockType.AIR);
        } else if (hit.hasEntryFace()) {
            placeBlock(hit.adjacentX(), hit.adjacentY(), hit.adjacentZ(), player.bounds());
        }
    }

    private void placeBlock(int x, int y, int z, Aabb body) {
        if (world.isInside(x, y, z) && world.getBlock(x, y, z) == BlockType.AIR
                && !body.intersects(new Aabb(x, y, z, x + 1.0, y + 1.0, z + 1.0))) {
            world.setBlock(x, y, z, BlockType.GRASS);
        }
    }
}
