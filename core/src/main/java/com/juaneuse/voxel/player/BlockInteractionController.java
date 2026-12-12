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
import com.juaneuse.voxel.engine.world.VoxelAccess;
import com.juaneuse.voxel.engine.world.VoxelWorld;

public final class BlockInteractionController {
    private final VoxelWorld world;
    private BlockDefinition selected = BlockDefinition.GRASS;

    public BlockInteractionController(VoxelWorld world) {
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
        RaycastResult hit = VoxelRaycaster.cast(world, origin.x, origin.y, origin.z,
                direction.x, direction.y, direction.z, GameConfig.BLOCK_INTERACTION_DISTANCE);
        if (hit == null) {
            return;
        }
        if (block == BlockDefinition.AIR) {
            world.setBlockId(hit.x(), hit.y(), hit.z(), VoxelAccess.AIR_ID);
        } else if (hit.hasEntryFace()) {
            placeBlock(hit, player.bounds(), block);
        }
    }

    private void placeBlock(RaycastResult hit, Aabb body, BlockDefinition block) {
        long x = (long) hit.x() + hit.normalX();
        long y = (long) hit.y() + hit.normalY();
        long z = (long) hit.z() + hit.normalZ();
        if (world.bounds().contains(x, y, z) && world.sample((int) x, (int) y, (int) z) == VoxelAccess.AIR_ID
                && !body.intersects(new Aabb(x, y, z, x + 1, y + 1, z + 1))) {
            world.setBlockId((int) x, (int) y, (int) z, block.id());
        }
    }
}
