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
        assertThat(control.tryRespawn(1.0 / 60)).isFalse();
        double x = player.x(), y = player.y();
        control.update(10, 0, 1, 0, true);
        assertThat(player.x()).isEqualTo(x);
        assertThat(player.y()).isEqualTo(y);

        world.streaming().update(.5, .5);
        assertThat(control.tryRespawn(1.0 / 60)).isFalse();
        prepareSafety(world, .5, .5);
        assertThat(control.tryRespawn(1.0 / 60)).isTrue();
        assertThat(player.x()).isEqualTo(.5);
        assertThat(player.y()).isEqualTo(12);
        assertThat(world.bodyAvailable(player.bounds())).isTrue();
        control.update(1.0 / 60, 0, 0, 0, false);
        assertThat(player.x()).isEqualTo(.5);
        assertThat(player.y()).isEqualTo(12);
        assertThat(player.isGrounded()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(ints = {30, 60, 144})
    void timesOutOnlyAfterFiveActiveSecondsWithoutProgress(int fps) {
        var world = flat(64);
        var control = fallingAtDistantFocus(world);
        for (int i = 0; i < fps * 4; i++) assertThat(control.tryRespawn(1.0 / fps)).isFalse();
        // Paused frames contribute no elapsed time.
        for (int i = 0; i < fps * 10; i++) assertThat(control.tryRespawn(0)).isFalse();
        int elapsedFrames = fps * 4;
        while (elapsedFrames < fps * 5 + 2) {
            elapsedFrames++;
            try {
                assertThat(control.tryRespawn(1.0 / fps)).isFalse();
            } catch (IllegalStateException failure) {
                assertThat(failure).hasMessageContaining("preparar");
                assertThat(elapsedFrames).isBetween(fps * 5, fps * 5 + 1);
                assertThat(control.respawnPending()).isTrue();
                return;
            }
        }
        throw new AssertionError("Relocation stall did not expire");
    }

    @Test
    void slowSafetyProgressRestartsTheStallWindow() {
        var world = flat(64);
        var control = fallingAtDistantFocus(world);
        assertThat(control.tryRespawn(4)).isFalse();
        world.streaming().update(.5, .5);
        assertThat(control.tryRespawn(4)).isFalse();
        prepareSafety(world, .5, .5);
        assertThat(control.tryRespawn(1)).isTrue();
    }

    @Test
    void findsNeighborAfterOriginWasClearedAndWaitsForTheNewSafetySquare() {
        var world = flat(64);
        var control = fallingAtDistantFocus(world);
        prepareSafety(world, .5, .5);
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                for (int y = 0; y < 12; y++) world.getVoxelWorld().setBlockId(x, y, z, (byte) 0);
            }
        }
        assertThat(control.tryRespawn(1)).isFalse();
        double x = control.respawnFocusX(), z = control.respawnFocusZ();
        assertThat(x).isNegative();
        assertThat(z).isNegative();
        assertThat(world.safetyReadyAt(x, z)).isFalse();
        prepareSafety(world, x, z);
        assertThat(control.tryRespawn(1)).isTrue();
        assertThat(world.safeInfiniteSpawn(x, 12, z)).isTrue();
    }

    @Test
    void failsSafelyWhenNoResidentDestinationProvidesHeadroom() {
        var world = flat(1);
        var control = fallingAtDistantFocus(world);
        prepareSafety(world, .5, .5);
        assertThatThrownBy(() -> control.tryRespawn(1)).hasMessageContaining("segura");
        assertThat(control.respawnPending()).isTrue();
    }

    @Test
    void relocationWaitsForWorkerGeneratedSafetyColumnsAndResetsVelocity() throws InterruptedException {
        var world = flat(64);
        var jobs = new com.juaneuse.voxel.engine.jobs.CpuJobs(1, 4, 8);
        try (jobs) {
            var streaming = world.streaming();
            streaming.useJobs(jobs);
            awaitWorkerSafety(world, -160, -160);
            var player = new Player(-160, -9, -160);
            var controller = new PlayerController(player, world);
            controller.update(1, 0, 1, 0, true);
            assertThat(controller.respawnPending()).isTrue();
            assertThat(controller.tryRespawn(0)).isFalse();
            awaitWorkerSafety(world, .5, .5);
            assertThat(controller.tryRespawn(.016)).isTrue();
            controller.update(1.0 / 60, 0, 0, 0, false);
            assertThat(player.isGrounded()).isTrue();
            assertThat(player.y()).isEqualTo(12);
            streaming.close();
        }
        assertThat(jobs.awaitTermination(2, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
    }

    private static void awaitWorkerSafety(World world, double x, double z) {
        long start = System.nanoTime();
        while (!world.safetyReadyAt(x, z) && System.nanoTime() - start < 5_000_000_000L) {
            world.streaming().update(x, z);
            Thread.yield();
        }
        assertThat(world.safetyReadyAt(x, z)).isTrue();
    }

    private static PlayerController fallingAtDistantFocus(World world) {
        prepareSafety(world, -160, -160);
        var control = new PlayerController(new Player(-160, -9, -160), world);
        control.update(1, 0, 0, 0, false);
        assertThat(control.respawnPending()).isTrue();
        return control;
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
