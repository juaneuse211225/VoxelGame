package com.juaneuse.voxel.player;

import com.juaneuse.voxel.engine.terrain.TerrainSettings;
import com.juaneuse.voxel.engine.world.ChunkColumnPos;
import com.juaneuse.voxel.world.World;
import com.juaneuse.voxel.world.WorldSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InfinitePlayerTest {
    @ParameterizedTest
    @ValueSource(ints = {-1, 1})
    void cannotCrossMissingColumnsEvenAboveTheWorldAndCanCrossAfterLoading(int direction) {
        var world = flat(64);
        world.streaming().update(.5, .5);
        assertThat(world.streaming().statistics().residentColumns()).isOne();
        double edge = direction < 0 ? 0 : 16;
        double yaw = direction < 0 ? Math.PI : 0;
        var player = new Player(edge - .5 * direction, 66, .5);
        var controller = new PlayerController(player, world);
        controller.update(10, yaw, 1, 0, false);
        assertThat((player.x() - edge) * direction).isNegative();
        assertThat(world.bodyAvailable(player.bounds())).isTrue();
        assertThat(world.streaming().statistics().residentColumns()).isOne();

        prepareSafety(world, .5, .5);
        controller.update(10, yaw, 1, 0, false);
        assertThat((player.x() - edge) * direction).isPositive();
        assertThat(world.bodyAvailable(player.bounds())).isTrue();
    }

    @Test
    void respawnWaitsForAnUnloadedDestinationThenClearsMovementAndVerticalVelocity() {
        var world = flat(64);
        prepareSafety(world, -160, -160);
        assertThat(world.streaming().focus()).isEqualTo(new ChunkColumnPos(-10, -10));
        assertThat(world.getVoxelWorld().sample(0, 0, 0)).isEqualTo(-1);
        var player = new Player(-160, -9, -160);
        var control = new PlayerController(player, world);
        control.update(10, 0, 1, 0, true);
        assertThat(control.respawnPending()).isTrue();
        assertThat(control.tryRespawn()).isFalse();
        double x = player.x(), y = player.y();
        control.update(10, 0, 1, 0, true);
        assertThat(player.x()).isEqualTo(x);
        assertThat(player.y()).isEqualTo(y);

        world.streaming().update(.5, .5);
        assertThat(control.tryRespawn()).isFalse();
        prepareSafety(world, .5, .5);
        assertThat(control.tryRespawn()).isTrue();
        assertThat(player.x()).isEqualTo(.5);
        assertThat(player.y()).isEqualTo(12);
        assertThat(world.bodyAvailable(player.bounds())).isTrue();
        control.update(1.0 / 60, 0, 0, 0, false);
        assertThat(player.x()).isEqualTo(.5);
        assertThat(player.y()).isEqualTo(12);
        assertThat(player.isGrounded()).isTrue();
    }

    @Test
    void failsSafelyWhenTheDestinationCannotProvideHeadroomOrTimesOut() {
        var world = flat(1);
        prepareSafety(world, -160, -160);
        var player = new Player(-160, -9, -160);
        var control = new PlayerController(player, world);
        control.update(1, 0, 0, 0, false);
        for (int i = 0; i < 239; i++) assertThat(control.tryRespawn()).isFalse();
        assertThatThrownBy(control::tryRespawn).hasMessageContaining("preparar");
        assertThat(player.x()).isEqualTo(-160);
        prepareSafety(world, .5, .5);
        assertThatThrownBy(control::tryRespawn).hasMessageContaining("segura");
        assertThat(control.respawnPending()).isTrue();
        assertThat(player.x()).isEqualTo(-160);
    }

    private static World flat(int height) {
        return new World(new WorldSettings("Llano", 0, height, 0,
                new TerrainSettings(742019, 12, 0, .025, 4, .5, 2), false, true));
    }

    private static void prepareSafety(World world, double x, double z) {
        for (int i = 0; i < 160 && !world.safetyReadyAt(x, z); i++) world.streaming().update(x, z);
        assertThat(world.safetyReadyAt(x, z)).isTrue();
    }
}
