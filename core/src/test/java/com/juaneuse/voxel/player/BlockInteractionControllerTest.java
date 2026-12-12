package com.juaneuse.voxel.player;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.juaneuse.voxel.engine.block.BlockDefinition;
import com.juaneuse.voxel.engine.world.FiniteVoxelWorld;
import com.juaneuse.voxel.engine.world.VoxelWorld;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BlockInteractionControllerTest {
    @Test
    void refusesPlacementInsidePlayerButAllowsExactContact() {
        var world = new FiniteVoxelWorld(8, 8, 8);
        world.setBlockId(2, 2, 2, BlockDefinition.STONE.id());
        var edit = new BlockInteractionController(world);
        var camera = new PerspectiveCamera();
        camera.position.set(2.5f, 2.5f, 5.5f);
        camera.direction.set(0, 0, -1);
        edit.edit(camera, new Player(2.5, 1, 3.5), BlockDefinition.DIRT);
        assertThat(world.sample(2, 2, 3)).isZero();
        edit.edit(camera, new Player(2.5, 3, 3.5), BlockDefinition.DIRT);
        assertThat(world.sample(2, 2, 3)).isEqualTo(2);
    }

    @Test
    void ignoresPlacementBeyondTheIntegerGridWithoutOverflow() {
        VoxelWorld world = new VoxelWorld() {
            public int sample(int x, int y, int z) { return x == Integer.MAX_VALUE ? 3 : 0; }
            public void setBlockId(int x, int y, int z, byte id) { throw new AssertionError("Out of range edit"); }
        };
        var camera = new PerspectiveCamera();
        camera.position.set(2147483648f, .5f, .5f);
        camera.direction.set(-1, 0, 0);
        new BlockInteractionController(world).edit(camera, new Player(1, 1, 1), BlockDefinition.DIRT);
    }
}
