package com.juaneuse.voxel.rendering;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.juaneuse.voxel.core.GameConfig;
import com.juaneuse.voxel.engine.block.BlockDefinition;
import com.juaneuse.voxel.engine.terrain.TerrainSettings;
import com.juaneuse.voxel.engine.world.ChunkColumnPos;
import com.juaneuse.voxel.engine.world.VoxelAccess;
import com.juaneuse.voxel.player.BlockInteractionController;
import com.juaneuse.voxel.player.Player;
import com.juaneuse.voxel.player.PlayerController;
import com.juaneuse.voxel.world.World;
import com.juaneuse.voxel.world.WorldSettings;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class InfiniteGameplayIntegrationTest {
    @Test
    void exploresAcrossBothSignsAndRestoresEditsWithBoundedMeshesAndResidency() {
        var settings = new WorldSettings("Ruta", 0, 64, 0,
                new TerrainSettings(742019, 12, 0, .025, 4, .5, 2), false, true);
        var world = new World(settings);
        var streaming = world.streaming();
        for (int i = 0; i < 81; i++) streaming.update(.5, .5);
        var spawn = world.findSpawn();
        var player = new Player(spawn.x, spawn.y, spawn.z);
        var controller = new PlayerController(player, world);
        var interaction = new BlockInteractionController(world.getVoxelWorld());
        var fixture = new ChunkMeshCacheTest.Fixture(world.renderAccess(), GameConfig.INFINITE_RENDER_RADIUS, 2);
        var budget = new WorldWorkBudget(() -> 0, GameConfig.GAMEPLAY_WORLD_BUDGET_NS);

        var camera = new PerspectiveCamera();
        camera.direction.set(0, -1, 0);
        camera.position.set(.5f, 15, 2.5f);
        interaction.edit(camera, player, BlockDefinition.AIR);
        camera.position.set(-.5f, 15, 2.5f);
        interaction.edit(camera, player, BlockDefinition.STONE);
        assertThat(world.getVoxelWorld().sample(0, 11, 2)).isZero();
        assertThat(world.getVoxelWorld().sample(-1, 12, 2)).isEqualTo(BlockDefinition.STONE.id());

        int peakMeshes = 0;
        int peakPending = 0;
        int peakColumns = 0;
        int unloadedColumns = 0;
        long start = System.nanoTime();
        for (int frame = 0; frame < 700; frame++) {
            budget.beginFrame();
            boolean stream = budget.streamFirst(world.safetyReadyAt(player.x(), player.z()),
                    fixture.cache.pendingWork().getDirtyChunkCount() > 0, false);
            if (stream) {
                streaming.update(player.x(), player.z(), budget.remainingNs());
                fixture.queue.discardColumns(streaming.removedColumns());
                fixture.cache.evict(streaming.focus(), fixture.queue::discard);
                unloadedColumns += streaming.removedColumns().size();
            }
            budget.beginGameplay();
            double yaw = frame < 170 || frame >= 510 ? 0 : Math.PI;
            double movement = frame >= 680 ? 0 : 1;
            controller.update(8.0 / 60, yaw, movement, 0, false);
            budget.endGameplay();
            fixture.focus(ChunkColumnPos.fromBlock((int) Math.floor(player.x()), (int) Math.floor(player.z())));
            fixture.queue.runFrame(player.x(), player.y(), player.z(), position -> true, budget.meshAllowanceNs());
            peakMeshes = Math.max(peakMeshes, fixture.cache.meshCount());
            peakPending = Math.max(peakPending, fixture.cache.pendingWork().getDirtyChunkCount());
            assertThat(world.bodyAvailable(player.bounds())).isTrue();
            peakColumns = Math.max(peakColumns, streaming.statistics().residentColumns());
            assertThat(peakColumns).isLessThanOrEqualTo(121);
            assertThat(fixture.queue.attempts()).isLessThanOrEqualTo(2);
            if (frame == 169 || frame == 509) {
                assertThat(Math.abs(player.x())).isGreaterThan(96);
                assertThat(world.getVoxelWorld().sample(0, 11, 2)).isEqualTo(VoxelAccess.UNAVAILABLE);
            }
        }
        assertThat(peakMeshes).isBetween(1, 49 * 4);
        assertThat(peakPending).isBetween(1, 49 * 4);
        assertThat(Math.abs(player.x())).isLessThan(5);
        assertThat(world.getVoxelWorld().sample(0, 11, 2)).isZero();
        assertThat(world.getVoxelWorld().sample(-1, 12, 2)).isEqualTo(BlockDefinition.STONE.id());
        assertThat(world.streaming().statistics().retainedEdits()).isEqualTo(2);
        assertThat(fixture.errors).isEmpty();
        fixture.cache.dispose();
        assertThat(fixture.created).allSatisfy(mesh -> assertThat(mesh.disposals).isOne());

        var independent = new World(settings);
        for (int i = 0; i < 9; i++) independent.streaming().update(.5, .5);
        assertThat(independent.getVoxelWorld().sample(0, 11, 2)).isEqualTo(BlockDefinition.GRASS.id());
        assertThat(independent.getVoxelWorld().sample(-1, 12, 2)).isZero();
        System.out.printf(java.util.Locale.ROOT,
                "Gameplay CPU with simulated graphics: 700 frames, unloaded=%d peakColumns=%d peakMeshes=%d peakPending=%d totalMs=%.1f%n",
                unloadedColumns, peakColumns, peakMeshes, peakPending, (System.nanoTime() - start) / 1e6);
    }
}
