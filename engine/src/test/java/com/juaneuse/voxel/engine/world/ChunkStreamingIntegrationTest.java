package com.juaneuse.voxel.engine.world;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;

import com.juaneuse.voxel.engine.mesh.ChunkMesher;
import com.juaneuse.voxel.engine.physics.Aabb;
import com.juaneuse.voxel.engine.physics.VoxelCollider;
import com.juaneuse.voxel.engine.raycast.VoxelRaycaster;
import com.juaneuse.voxel.engine.terrain.TerrainGenerator;
import com.juaneuse.voxel.engine.terrain.TerrainSettings;
import org.junit.jupiter.api.Test;

import static com.juaneuse.voxel.engine.world.ChunkCoordinates.SIZE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ChunkStreamingIntegrationTest {
    private static final TerrainSettings TERRAIN = new TerrainSettings(742019L, 24, 12, .025, 4, .5, 2);

    @Test
    void meshesRaysAndCollisionFollowAvailabilityAndRejectAnOldResidencyRevision() {
        var world = new InfiniteVoxelWorld();
        var settings = new StreamingSettings(1, 1, 0, 3, 2, 4_000_000);
        var controller = new ChunkStreamingController(world, TERRAIN, settings);
        for (int i = 0; i < 40 && !controller.statistics().targetReady(); i++) controller.update(-1, 0);
        assertThat(controller.statistics().targetReady()).isTrue();
        var owner = new ChunkPos(0, 3, 0);
        var neighbor = new ChunkPos(1, 3, 0);
        var box = new Aabb(15.2, 60.1, 2.1, 15.8, 60.9, 2.9);
        world.setBlockId(15, 60, 1, (byte) 3);
        assertThat(ChunkMesher.build(world, 0, 3, 0).indices()).hasSize(30);
        assertThat(world.sample(16, 60, 1)).isEqualTo(VoxelAccess.UNAVAILABLE);
        assertThat(VoxelCollider.move(world, box, 2, 0, 0).dx()).isCloseTo(.2, within(1e-12));
        assertThat(VoxelRaycaster.cast(world, 15.5, 60.5, 2.5, 1, 0, 0, 8)).isNull();
        long beforeLoad = world.dirtyRevision(owner);

        settle(controller, 0, 0);
        assertThat(world.sample(16, 60, 1)).isZero();
        assertThat(world.dirtyRevision(owner)).isGreaterThan(beforeLoad);
        assertThat(ChunkMesher.build(world, 0, 3, 0).indices()).hasSize(36);
        assertThat(VoxelCollider.move(world, box, 2, 0, 0).dx()).isEqualTo(2);
        world.setBlockId(17, 60, 2, (byte) 3);
        assertThat(VoxelRaycaster.cast(world, 15.5, 60.5, 2.5, 1, 0, 0, 8).x()).isEqualTo(17);
        long previousResidency = world.dirtyRevision(neighbor);

        settle(controller, -1, 0);
        assertThat(world.dirtyRevision(neighbor)).isZero();
        assertThat(ChunkMesher.build(world, 0, 3, 0).indices()).hasSize(30);
        assertThat(VoxelRaycaster.cast(world, 15.5, 60.5, 2.5, 1, 0, 0, 8)).isNull();
        settle(controller, 0, 0);
        assertThat(world.sample(17, 60, 2)).isEqualTo(3);
        assertThat(world.dirtyRevision(neighbor)).isGreaterThan(previousResidency);
        assertThat(world.acknowledgeChunk(neighbor, previousResidency)).isFalse();
    }

    @Test
    void reloadsNegativeEditedTerrainAndKeepsSessionsIndependent() {
        var world = new InfiniteVoxelWorld();
        var settings = new StreamingSettings(0, 0, 0, 1, 1, 4_000_000);
        var controller = new ChunkStreamingController(world, TERRAIN, settings);
        settle(controller, -17, -1);
        assertThat(world.sample(-17, 0, -1)).isEqualTo(3);
        world.setBlockId(-17, 0, -1, VoxelAccess.AIR_ID);
        world.setBlockId(-18, 0, -1, (byte) 1);
        world.setBlockId(-18, 0, -1, (byte) 2);
        world.setBlockId(-17, 60, -1, (byte) 255);
        for (int i = 0; i < 3; i++) {
            settle(controller, 80, 80);
            assertThat(world.sample(-17, 60, -1)).isEqualTo(VoxelAccess.UNAVAILABLE);
            assertThat(world.getRetainedEditCount()).isEqualTo(3);
            settle(controller, -17, -1);
            assertThat(world.sample(-17, 0, -1)).isZero();
            assertThat(world.sample(-18, 0, -1)).isEqualTo(2);
            assertThat(world.sample(-17, 60, -1)).isEqualTo(255);
        }
        var independent = new InfiniteVoxelWorld();
        settle(new ChunkStreamingController(independent, TERRAIN, settings), -17, -1);
        assertThat(independent.sample(-17, 0, -1)).isEqualTo(3);
        assertThat(independent.sample(-17, 60, -1)).isZero();
        assertThat(independent.getRetainedEditCount()).isZero();
    }

    @Test
    void boundsProlongedExplorationAndRestoresEditsOnTheReturnTrip() {
        var trip = new Exploration();
        trip.settleAt(0, 0);
        for (int x = 1; x <= 128; x++) trip.update(x, 0);
        for (int z = -1; z >= -128; z--) trip.update(128, z);
        for (int x = 127; x >= -128; x--) trip.update(x, -128);
        for (int z = -127; z <= 128; z++) trip.update(-128, z);
        for (int x = -127; x <= 0; x++) trip.update(x, 128);
        for (int z = 127; z >= 0; z--) trip.update(0, z);
        assertThat(trip.world.getRetainedEditCount()).isZero();

        trip.settleAt(-9, -9);
        int editedX = -9 * SIZE, editedZ = -9 * SIZE;
        trip.world.setBlockId(editedX, 63, editedZ, (byte) 7);
        trip.world.setBlockId(editedX, 63, editedZ, (byte) 9);
        for (int i = 0; i < 32; i++) {
            trip.update(i % 2 == 0 ? 150 : -150, 150 + i);
        }
        trip.settleAt(64, -64);
        assertThat(trip.world.sample(editedX, 63, editedZ)).isEqualTo(VoxelAccess.UNAVAILABLE);
        trip.settleAt(-9, -9);
        assertThat(trip.world.sample(editedX, 63, editedZ)).isEqualTo(9);
        assertThat(trip.world.getRetainedEditCount()).isOne();
        assertThat(trip.controller.statistics().targetReady()).isTrue();
        assertThat(trip.controller.statistics().pendingRemovals()).isZero();
        assertThat(trip.world.getDirtyChunkCount()).isZero();
        trip.update(-9, -9);
        assertThat(trip.controller.statistics().generationAttempts()).isZero();
        assertThat(trip.controller.statistics().removalAttempts()).isZero();
        trip.report();
    }

    @Test
    void reachesTheHardCapDuringRapidMovementWithoutGeneratingObsoleteRequests() {
        var world = new InfiniteVoxelWorld();
        var settings = new StreamingSettings(1, 2, 1, 3, 1, 100);
        var attempts = new ArrayList<ChunkColumnPos>();
        var controller = new ChunkStreamingController(world, settings, () -> 0, pos -> {
            attempts.add(pos);
            return java.util.List.of();
        }, world::removeColumn);
        for (int i = 0; i < 80; i++) {
            int focus = i % 2 == 0 ? i * 7 : -i * 7;
            attempts.clear();
            controller.update(focus * SIZE, 0);
            assertThat(attempts).allSatisfy(pos -> {
                assertThat(Math.abs(pos.x() - focus)).isLessThanOrEqualTo(1);
                assertThat(Math.abs(pos.z())).isLessThanOrEqualTo(1);
            });
            assertThat(controller.statistics().residentColumns()).isLessThanOrEqualTo(settings.residentLimit());
            assertThat(controller.statistics().missingTargetColumns()).isBetween(0, 9);
        }
        assertThat(controller.statistics().peakResidentColumns()).isEqualTo(settings.residentLimit());
        settle(controller, 0, 0);
        assertThat(controller.statistics().safetyReady()).isTrue();
        assertThat(controller.statistics().residentColumns()).isEqualTo(9);
    }

    private static void settle(ChunkStreamingController controller, int x, int z) {
        for (int i = 0; i < 256; i++) {
            controller.update(x, z);
            var stats = controller.statistics();
            if (stats.targetReady() && stats.pendingRemovals() == 0) return;
        }
        throw new AssertionError("Streaming did not settle");
    }

    private static final class Exploration {
        private final InfiniteVoxelWorld world = new InfiniteVoxelWorld();
        private final TerrainGenerator generator = new TerrainGenerator(TERRAIN);
        private final ChunkStreamingController controller = new ChunkStreamingController(world,
                StreamingSettings.DEFAULT, () -> 0,
                pos -> generator.generateColumn(pos.x(), pos.z(), InfiniteVoxelWorld.DEFAULT_HEIGHT),
                world::removeColumn);
        private final ArrayList<Long> timings = new ArrayList<>();
        private final LinkedHashMap<ChunkPos, Long> pendingDirty = new LinkedHashMap<>();
        private int generated, removed, peakGeneration, peakRemoval;

        void update(int x, int z) {
            long start = System.nanoTime();
            controller.update(x * SIZE, z * SIZE);
            timings.add(System.nanoTime() - start);
            var stats = controller.statistics();
            generated += stats.generatedColumns();
            removed += stats.removedColumns();
            peakGeneration = Math.max(peakGeneration, stats.missingTargetColumns());
            peakRemoval = Math.max(peakRemoval, stats.pendingRemovals());
            assertThat(stats.residentColumns()).isLessThanOrEqualTo(121);
            assertThat(stats.missingTargetColumns()).isBetween(0, 81);
            assertThat(stats.pendingRemovals()).isBetween(0, stats.residentColumns());
            assertThat(controller.lastFailure()).isNull();
            for (ChunkColumnPos pos : controller.removedColumns()) {
                assertThat(world.isColumnResident(pos)).isFalse();
            }
            world.forEachDirtyChunk(pendingDirty::put);
            pendingDirty.forEach((position, revision) -> {
                assertThat(world.isColumnResident(new ChunkColumnPos(position.x(), position.z()))).isTrue();
                assertThat(world.acknowledgeChunk(position, revision)).isTrue();
            });
            pendingDirty.clear();
        }

        void settleAt(int x, int z) {
            for (int i = 0; i < 256; i++) {
                update(x, z);
                var stats = controller.statistics();
                if (stats.targetReady() && stats.pendingRemovals() == 0) return;
            }
            throw new AssertionError("Exploration did not settle");
        }

        void report() {
            long total = timings.stream().mapToLong(Long::longValue).sum();
            Collections.sort(timings);
            long p95 = timings.get((int) Math.ceil(timings.size() * .95) - 1);
            System.out.printf(Locale.ROOT,
                    "CPU exploration: updates=%d generated=%d removed=%d residentPeak=%d "
                            + "generationPendingPeak=%d removalPendingPeak=%d edits=%d "
                            + "updateTotalMs=%.3f updateMeanMs=%.4f updateMaxMs=%.3f updateP95Ms=%.3f%n",
                    timings.size(), generated, removed, controller.statistics().peakResidentColumns(),
                    peakGeneration, peakRemoval, world.getRetainedEditCount(), total / 1e6,
                    total / 1e6 / timings.size(), timings.getLast() / 1e6, p95 / 1e6);
        }
    }
}
