package com.juaneuse.voxel.engine.world;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ChunkStreamingControllerTest {
    @ParameterizedTest
    @CsvSource({
        "-32.01, -3", "-32, -2", "-16.01, -2", "-16, -1", "-0.01, -1", "0,0",
        "15.99,0", "16,1", "32,2", "-2147483648,-134217728", "2147483647.99,134217727"
    })
    void floorsFractionalFocusPositionsOnBothAxes(double coordinate, int column) {
        var world = new InfiniteVoxelWorld();
        var controller = empty(world, new StreamingSettings(0, 0, 0, 1, 1, 1));
        controller.update(coordinate, coordinate);
        assertThat(controller.statistics().focus()).isEqualTo(new ChunkColumnPos(column, column));
        assertThat(controller.statistics().targetReady()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, -2147483648.01, 2147483648.0})
    void rejectsInvalidFocusWithoutMutatingResidency(double coordinate) {
        var world = new InfiniteVoxelWorld();
        var controller = empty(world, StreamingSettings.DEFAULT);
        assertThatThrownBy(() -> controller.update(coordinate, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> controller.update(0, coordinate)).isInstanceOf(IllegalArgumentException.class);
        assertThat(world.getResidentColumnCount()).isZero();
        assertThat(controller.statistics().focus()).isNull();
        assertThat(controller.statistics().targetReady()).isFalse();
    }

    @Test
    void retriesFailedWorkerGenerationWithoutPublishingPartialTerrain() {
        var world = new InfiniteVoxelWorld();
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        var stream = new ChunkStreamingController(world, new StreamingSettings(0, 0, 0, 1, 1, 100),
                () -> 0L, position -> {
                    if (calls.incrementAndGet() == 1) throw new IllegalStateException("generation failed");
                    return List.of();
                }, world::removeColumn);
        try (var jobs = new com.juaneuse.voxel.engine.jobs.CpuJobs(1, 4, 8)) {
            stream.useJobs(jobs);
            boolean observedFailure = false;
            long start = System.nanoTime();
            while (!stream.statistics().targetReady() && System.nanoTime() - start < 5_000_000_000L) {
                stream.update(0, 0);
                if (stream.lastFailure() != null) {
                    observedFailure = true;
                    assertThat(stream.statistics().generationAttempts()).isOne();
                    assertThat(world.sample(0, 0, 0)).isEqualTo(VoxelAccess.UNAVAILABLE);
                }
                Thread.yield();
            }
            assertThat(observedFailure).isTrue();
            assertThat(calls.get()).isEqualTo(2);
            assertThat(world.sample(0, 0, 0)).isEqualTo(VoxelAccess.AIR_ID);
            stream.close();
        }
    }

    @Test
    void clipsTargetAndSafetyAtTheIntegerCorner() {
        var world = new InfiniteVoxelWorld();
        var controller = empty(world, new StreamingSettings(1, 2, 1, 9, 2, 1));
        controller.update(Integer.MIN_VALUE, Integer.MAX_VALUE);
        assertThat(controller.statistics().targetColumns()).isEqualTo(4);
        assertThat(controller.statistics().residentColumns()).isEqualTo(4);
        assertThat(controller.statistics().safetyReady()).isTrue();
    }

    @Test
    void completesAStationaryTargetInDeterministicNearToFarOrder() {
        var world = new InfiniteVoxelWorld();
        var attempts = new ArrayList<ChunkColumnPos>();
        var controller = new ChunkStreamingController(world, new StreamingSettings(2, 2, 1, 1, 2, 1),
                () -> 0, pos -> {
                    attempts.add(pos);
                    return List.of();
                }, world::removeColumn);
        controller.update(.5, -.5);
        assertThat(world.sample(0, 63, -1)).isZero();
        assertThat(world.sample(-1, 63, -1)).isEqualTo(VoxelAccess.UNAVAILABLE);
        assertThat(controller.statistics().focusReady()).isTrue();
        assertThat(controller.statistics().safetyReady()).isFalse();
        ChunkColumnPos firstFocus = controller.statistics().focus();
        for (int i = 1; i < 25; i++) {
            controller.update(i / 2.0, -.25);
            assertThat(controller.statistics().focus()).isSameAs(firstFocus);
            assertThat(controller.statistics().generationAttempts()).isOne();
            assertThat(controller.statistics().safetyReady()).isEqualTo(i >= 8);
        }
        assertThat(attempts.subList(0, 10)).containsExactly(
                new ChunkColumnPos(0, -1),
                new ChunkColumnPos(-1, -2), new ChunkColumnPos(-1, -1), new ChunkColumnPos(-1, 0),
                new ChunkColumnPos(0, -2), new ChunkColumnPos(0, 0),
                new ChunkColumnPos(1, -2), new ChunkColumnPos(1, -1), new ChunkColumnPos(1, 0),
                new ChunkColumnPos(-2, -3));
        assertThat(attempts).hasSize(25).doesNotHaveDuplicates();
        controller.update(7, -7);
        assertThat(controller.statistics().targetReady()).isTrue();
        assertThat(controller.statistics().generationAttempts()).isZero();
        assertThat(controller.statistics().removalAttempts()).isZero();
    }

    @Test
    void settledFocusRemainsIdleAndNoticesAnExternalResidencyChangeWithUnchangedCount() {
        var world = new InfiniteVoxelWorld();
        var controller = empty(world, new StreamingSettings(0, 0, 0, 1, 1, 100));
        for (int frame = 0; frame < 6; frame++) controller.update(0, 0);
        assertThat(controller.statistics().generationAttempts()).isZero();
        assertThat(controller.statistics().removalAttempts()).isZero();
        assertThat(world.removeColumn(pos(0))).isTrue();
        world.installColumn(pos(1), List.of());
        controller.update(0, 0);
        assertThat(controller.removedColumns()).containsExactly(pos(1));
        assertThat(controller.statistics().targetReady()).isTrue();
        assertThat(controller.statistics().residentColumns()).isOne();
    }

    @Test
    void referenceTargetLoads81ColumnsAndRetainsTheMarginOnBoundaryOscillation() {
        var world = new InfiniteVoxelWorld();
        var controller = empty(world, StreamingSettings.DEFAULT);
        for (int i = 0; i < 81; i++) controller.update(0, 0);
        assertThat(controller.statistics().targetColumns()).isEqualTo(81);
        assertThat(controller.statistics().residentColumns()).isEqualTo(81);
        assertThat(controller.statistics().targetReady()).isTrue();
        for (int i = 0; i < 9; i++) controller.update(-1, 0);
        assertThat(controller.statistics().residentColumns()).isEqualTo(90);
        for (int i = 0; i < 8; i++) {
            controller.update(i % 2 == 0 ? 0 : -1, 0);
            assertThat(controller.statistics().generationAttempts()).isZero();
            assertThat(controller.statistics().removalAttempts()).isZero();
        }
        assertThat(world.isColumnResident(new ChunkColumnPos(-5, 0))).isTrue();
        assertThat(world.isColumnResident(new ChunkColumnPos(5, 0))).isFalse();
    }

    @Test
    void removesFarthestFirstWithDeterministicTiesAndPreservesTheSafetyRegion() {
        var world = new InfiniteVoxelWorld();
        for (var pos : List.of(pos(5), pos(-5), pos(0), pos(2), pos(3), pos(-1))) {
            world.installColumn(pos, List.of());
        }
        var controller = empty(world, new StreamingSettings(1, 2, 1, 1, 2, 100));
        controller.update(0, 0);
        var firstRemovals = controller.removedColumns();
        assertThat(firstRemovals).containsExactly(pos(-5), pos(5));
        assertThat(controller.statistics().pendingRemovals()).isOne();
        assertThat(world.isColumnResident(pos(2))).isTrue();
        assertThat(world.isColumnResident(pos(0))).isTrue();
        assertThat(world.isColumnResident(pos(-1))).isTrue();
        controller.update(0, 0);
        assertThat(controller.removedColumns()).containsExactly(pos(3));
        assertThat(firstRemovals).containsExactly(pos(-5), pos(5));
    }

    @Test
    void sharesTheBudgetBetweenGenerationAndRemovalAndContinuesOnLaterUpdates() {
        var world = new InfiniteVoxelWorld();
        world.installColumn(pos(30), List.of());
        world.installColumn(pos(31), List.of());
        var clock = new AtomicLong();
        var controller = new ChunkStreamingController(world, new StreamingSettings(1, 1, 0, 3, 2, 4),
                clock::get, pos -> {
                    clock.addAndGet(7);
                    return List.of();
                }, pos -> {
                    clock.addAndGet(6);
                    return world.removeColumn(pos);
                });
        controller.update(0, 0);
        assertThat(controller.statistics().workDurationNs()).isEqualTo(7);
        assertThat(controller.statistics().generatedColumns()).isOne();
        assertThat(controller.statistics().removalAttempts()).isZero();
        controller.update(0, 0);
        assertThat(controller.removedColumns()).containsExactly(pos(31));
        assertThat(controller.statistics().workDurationNs()).isEqualTo(6);
        assertThat(controller.statistics().generationAttempts()).isZero();
        controller.update(0, 0);
        assertThat(controller.statistics().generatedColumns()).isOne();
        controller.update(0, 0);
        assertThat(controller.removedColumns()).containsExactly(pos(30));
    }

    @Test
    void willNotLoadPastTheHardLimitWhenCleanupCannotFinishInTheSameUpdate() {
        var world = new InfiniteVoxelWorld();
        world.installColumn(pos(4), List.of());
        var clock = new AtomicLong();
        var controller = new ChunkStreamingController(world, new StreamingSettings(0, 0, 0, 1, 1, 4),
                clock::get, pos -> List.of(), pos -> {
                    clock.addAndGet(5);
                    return world.removeColumn(pos);
                });
        controller.update(0, 0);
        assertThat(controller.removedColumns()).containsExactly(pos(4));
        assertThat(controller.statistics().generationAttempts()).isZero();
        assertThat(controller.statistics().focusReady()).isFalse();
        controller.update(0, 0);
        assertThat(controller.statistics().focusReady()).isTrue();
        assertThat(controller.statistics().residentColumns()).isOne();
        assertThat(controller.statistics().peakResidentColumns()).isOne();
    }

    @Test
    void generationFailureUsesAnAttemptAndDefersOnlyTheFailedColumn() {
        var world = new InfiniteVoxelWorld();
        var error = new IllegalStateException("test generator");
        var controller = new ChunkStreamingController(world, new StreamingSettings(1, 1, 0, 2, 1, 100),
                () -> 0, pos -> {
                    if (pos.equals(pos(0))) throw error;
                    return List.of();
                }, world::removeColumn);
        controller.update(0, 0);
        assertThat(controller.lastFailure()).isEqualTo(
                new ChunkStreamingController.Failure(ChunkStreamingController.Operation.GENERATE, pos(0), error));
        assertThat(controller.statistics().generationAttempts()).isEqualTo(2);
        assertThat(controller.statistics().generationFailures()).isOne();
        assertThat(controller.statistics().generatedColumns()).isOne();
        assertThat(controller.statistics().safetyReady()).isFalse();
        for (int i = 0; i < 7; i++) {
            controller.update(0, 0);
            assertThat(controller.lastFailure()).isNull();
        }
        assertThat(controller.statistics().missingTargetColumns()).isOne();
        controller.update(0, 0);
        assertThat(controller.statistics().generationFailures()).isOne();
    }

    @Test
    void reportsInstallFailuresAndDiscardsRetriesWhenTheFocusMovesAway() {
        var world = new InfiniteVoxelWorld();
        var controller = new ChunkStreamingController(world, new StreamingSettings(0, 0, 0, 1, 1, 100),
                () -> 0, pos -> pos.equals(pos(0)) ? List.of(new Chunk(new ChunkPos(1, 0, 0))) : List.of(),
                world::removeColumn);
        controller.update(0, 0);
        assertThat(controller.lastFailure().operation()).isEqualTo(ChunkStreamingController.Operation.INSTALL);
        assertThat(world.getResidentColumnCount()).isZero();
        assertThat(controller.statistics().generationFailures()).isOne();
        controller.update(-48, 0);
        assertThat(controller.statistics().targetReady()).isTrue();
        controller.update(0, 0);
        assertThat(controller.statistics().generationFailures()).isOne();
        assertThat(controller.removedColumns()).containsExactly(pos(-3));
    }

    @Test
    void failedRemovalCountsAndOtherRemovalsContinueThenStaleRetryIsCleared() {
        var world = new InfiniteVoxelWorld();
        world.installColumn(pos(10), List.of());
        world.installColumn(pos(11), List.of());
        var error = new IllegalStateException("test removal");
        var controller = new ChunkStreamingController(world, new StreamingSettings(1, 1, 0, 1, 2, 100),
                () -> 0, pos -> List.of(), pos -> {
                    if (pos.equals(pos(11))) throw error;
                    return world.removeColumn(pos);
                });
        controller.update(0, 0);
        assertThat(controller.statistics().removalAttempts()).isEqualTo(2);
        assertThat(controller.statistics().removalFailures()).isOne();
        assertThat(controller.lastFailure().operation()).isEqualTo(ChunkStreamingController.Operation.REMOVE);
        assertThat(controller.removedColumns()).containsExactly(pos(10));
        controller.update(0, 0);
        assertThat(controller.statistics().removalAttempts()).isZero();
        controller.update(176, 0);
        assertThat(world.isColumnResident(pos(11))).isTrue();
        controller.update(0, 0);
        assertThat(controller.statistics().removalFailures()).isOne();
    }

    @Test
    void propagatesFatalErrorsAndRejectsOverfullOrUnrepresentableWorlds() {
        var world = new InfiniteVoxelWorld();
        var settings = new StreamingSettings(0, 0, 0, 1, 1, 1);
        var fatal = new OutOfMemoryError("test resource exhaustion");
        var controller = new ChunkStreamingController(world, settings, () -> 0, pos -> { throw fatal; },
                world::removeColumn);
        assertThatThrownBy(() -> controller.update(0, 0)).isSameAs(fatal);
        assertThat(world.getResidentColumnCount()).isZero();
        world.installColumn(pos(0), List.of());
        world.installColumn(pos(1), List.of());
        assertThatThrownBy(() -> empty(world, settings)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> empty(new InfiniteVoxelWorld(Integer.MAX_VALUE), StreamingSettings.DEFAULT))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static ChunkStreamingController empty(InfiniteVoxelWorld world, StreamingSettings settings) {
        return new ChunkStreamingController(world, settings, () -> 0, pos -> List.of(), world::removeColumn);
    }

    private static ChunkColumnPos pos(int x) {
        return new ChunkColumnPos(x, 0);
    }
}
