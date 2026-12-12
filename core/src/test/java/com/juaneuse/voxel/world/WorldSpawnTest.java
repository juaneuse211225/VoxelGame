package com.juaneuse.voxel.world;

import com.badlogic.gdx.math.Vector3;
import com.juaneuse.voxel.engine.block.BlockDefinition;
import com.juaneuse.voxel.player.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class WorldSpawnTest {
    @ParameterizedTest
    @CsvSource({"false,64.5,20,64.5", "true,14.5,1,19.5"})
    void bothWorldModesHaveDeterministicClearSpawns(boolean collisionMode, float x, float y, float z) {
        var world = new World(collisionMode);
        var spawn = world.findSpawn();
        assertThat(spawn).isEqualTo(new Vector3(x, y, z));
        assertClear(world, spawn);
    }

    @Test
    void choosesNearbySupportedCellAfterPreferredColumnIsRemovedOrBlockedByARoof() {
        var world = new World(true);
        world.setBlock(14, 0, 19, BlockDefinition.AIR);
        assertThat(world.findSpawn()).isEqualTo(new Vector3(14.5f, 1, 18.5f));
        world.setBlock(14, 15, 19, BlockDefinition.STONE);
        assertThat(world.findSpawn()).isEqualTo(new Vector3(14.5f, 1, 18.5f));
    }

    @Test
    void usesClearSpaceAboveEnvelopeWhenOnlyTopEdgeSupportsPlayer() {
        var world = new World(true);
        clear(world);
        world.setBlock(0, 15, 0, BlockDefinition.STONE);
        assertThat(world.findSpawn()).isEqualTo(new Vector3(.5f, 16f, .5f));
        assertClear(world, world.findSpawn());
    }

    @Test
    void restoresOnlyTheEmergencyFootholdInACompletelyClearedWorld() {
        var world = new World(true);
        clear(world);
        var spawn = world.findSpawn();
        assertThat(spawn).isEqualTo(new Vector3(14.5f, 1, 19.5f));
        assertClear(world, spawn);
        assertThat(world.getBlock(14, 0, 19)).isEqualTo(BlockDefinition.GRASS);
        assertThat(world.getBlock(13, 0, 19)).isEqualTo(BlockDefinition.AIR);
        assertThat(world.findSpawn()).isEqualTo(spawn);
    }

    private static void clear(World world) {
        for (int z = 0; z < world.getDepth(); z++) {
            for (int y = 0; y < world.getHeight(); y++) {
                for (int x = 0; x < world.getWidth(); x++) world.setBlock(x, y, z, BlockDefinition.AIR);
            }
        }
    }

    private static void assertClear(World world, Vector3 spawn) {
        var body = new Player(spawn.x, spawn.y, spawn.z).bounds();
        assertThat(body.minX()).isGreaterThanOrEqualTo(0);
        assertThat(body.minZ()).isGreaterThanOrEqualTo(0);
        assertThat(body.maxX()).isLessThanOrEqualTo(world.getWidth());
        assertThat(body.maxZ()).isLessThanOrEqualTo(world.getDepth());
        for (int z = (int) Math.floor(body.minZ()); z < Math.ceil(body.maxZ()); z++) {
            for (int y = (int) Math.floor(body.minY()); y < Math.ceil(body.maxY()); y++) {
                for (int x = (int) Math.floor(body.minX()); x < Math.ceil(body.maxX()); x++) {
                    assertThat(world.getBlock(x, y, z)).isEqualTo(BlockDefinition.AIR);
                }
            }
        }
        assertThat(world.getBlock((int) spawn.x, (int) spawn.y - 1, (int) spawn.z)).isNotEqualTo(BlockDefinition.AIR);
    }
}
