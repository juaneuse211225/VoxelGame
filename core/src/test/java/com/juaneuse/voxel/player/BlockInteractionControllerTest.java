package com.juaneuse.voxel.player;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.juaneuse.voxel.engine.block.BlockDefinition;
import com.juaneuse.voxel.engine.world.ChunkColumnPos;
import com.juaneuse.voxel.engine.world.ChunkPos;
import com.juaneuse.voxel.engine.world.FiniteVoxelWorld;
import com.juaneuse.voxel.engine.world.InfiniteVoxelWorld;
import com.juaneuse.voxel.engine.world.VoxelWorld;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BlockInteractionControllerTest {
    @Test
    void editsAcrossAResidentBoundaryAndRejectsUnavailableDataAndTheVerticalLimit() {
        var world = new InfiniteVoxelWorld(16);
        world.installColumn(new ChunkColumnPos(-1, 0), List.of());
        world.setBlockId(-1, 2, 3, BlockDefinition.STONE.id());
        var editor = new BlockInteractionController(world);
        var player = new Player(3, 2, 3);
        var camera = new PerspectiveCamera();
        camera.position.set(2.5f, 2.5f, 3.5f);
        camera.direction.set(-1, 0, 0);
        editor.edit(camera, player, BlockDefinition.AIR);
        assertThat(world.sample(-1, 2, 3)).isEqualTo(BlockDefinition.STONE.id());

        world.installColumn(new ChunkColumnPos(0, 0), List.of());
        var west = new ChunkPos(-1, 0, 0);
        long revision = world.dirtyRevision(west);
        editor.edit(camera, player, BlockDefinition.DIRT);
        assertThat(world.sample(0, 2, 3)).isEqualTo(BlockDefinition.DIRT.id());
        assertThat(world.dirtyRevision(west)).isGreaterThan(revision);
        editor.edit(camera, player, BlockDefinition.AIR);
        editor.edit(camera, player, BlockDefinition.AIR);
        assertThat(world.sample(0, 2, 3)).isZero();
        assertThat(world.sample(-1, 2, 3)).isZero();

        world.setBlockId(0, 15, 3, BlockDefinition.STONE.id());
        long edits = world.getRetainedEditCount();
        camera.position.set(.5f, 17, 3.5f);
        camera.direction.set(0, -1, 0);
        editor.edit(camera, player, BlockDefinition.DIRT);
        assertThat(world.sample(0, 16, 3)).isZero();
        assertThat(world.getRetainedEditCount()).isEqualTo(edits);
    }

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

        var control = new FiniteVoxelWorld(8, 2, 2);
        control.setBlockId(6, 0, 0, BlockDefinition.STONE.id());
        camera.position.set(7.5f, .5f, .5f);
        new BlockInteractionController(control).edit(camera, new Player(1, 1, 1), BlockDefinition.DIRT);
        assertThat(control.sample(7, 0, 0)).isEqualTo(BlockDefinition.DIRT.id());
    }
}
