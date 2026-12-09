package com.juaneuse.voxel.player;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector3;
import com.juaneuse.voxel.core.GameConfig;
import com.juaneuse.voxel.engine.block.BlockDefinition;
import com.juaneuse.voxel.engine.physics.Aabb;
import com.juaneuse.voxel.engine.raycast.RaycastResult;
import com.juaneuse.voxel.engine.raycast.VoxelRaycaster;
import com.juaneuse.voxel.world.World;

public final class BlockInteractionController {
    private final World world;
    private BlockDefinition selected = BlockDefinition.GRASS;

    public BlockInteractionController(World world) {
        this.world = world;
    }

    public void update(PerspectiveCamera camera, Player player) {
        if (!Gdx.input.isCursorCatched()) {
            return;
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.NUM_1)) {
            selected = BlockDefinition.GRASS;
        } else if (Gdx.input.isKeyJustPressed(Input.Keys.NUM_2)) {
            selected = BlockDefinition.DIRT;
        } else if (Gdx.input.isKeyJustPressed(Input.Keys.NUM_3)) {
            selected = BlockDefinition.STONE;
        }
        if (Gdx.input.isButtonJustPressed(Input.Buttons.LEFT)) {
            edit(camera, player, BlockDefinition.AIR);
        } else if (Gdx.input.isButtonJustPressed(Input.Buttons.RIGHT)) {
            edit(camera, player, selected);
        }
    }

    /** AIR removes the target. A solid block is placed against the target face. */
    public void edit(PerspectiveCamera camera, Player player, BlockDefinition block) {
        Vector3 origin = camera.position;
        Vector3 direction = camera.direction;
        RaycastResult hit = VoxelRaycaster.cast(world.getVoxelWorld(), origin.x, origin.y, origin.z,
                direction.x, direction.y, direction.z, GameConfig.BLOCK_INTERACTION_DISTANCE);
        if (hit == null) {
            return;
        }
        if (block == BlockDefinition.AIR) {
            world.setBlock(hit.x(), hit.y(), hit.z(), BlockDefinition.AIR);
        } else if (hit.hasEntryFace()) {
            placeBlock(hit.adjacentX(), hit.adjacentY(), hit.adjacentZ(), player.bounds(), block);
        }
    }

    private void placeBlock(int x, int y, int z, Aabb body, BlockDefinition block) {
        if (world.isInside(x, y, z) && world.getBlock(x, y, z) == BlockDefinition.AIR
                && !body.intersects(new Aabb(x, y, z, x + 1.0, y + 1.0, z + 1.0))) {
            world.setBlock(x, y, z, block);
        }
    }
}
