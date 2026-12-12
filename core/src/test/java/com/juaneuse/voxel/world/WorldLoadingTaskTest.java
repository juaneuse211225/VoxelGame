package com.juaneuse.voxel.world;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.function.LongSupplier;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Disposable;
import com.juaneuse.voxel.engine.world.ChunkPos;
import org.junit.jupiter.api.Test;

import static com.juaneuse.voxel.world.WorldLoadingTask.Stage.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorldLoadingTaskTest {
    private static final WorldSettings SETTINGS = WorldSettings.defaults(742019, false);

    @Test
    void loadsProgressivelyAndAcknowledgesOnlySuccessfullyBuiltMeshes() {
        var template = new World(SETTINGS);
        var meshes = new Meshes();
        var task = loading(() -> 0, world -> {
            meshes.world = world;
            return meshes;
        }, Session::new);
        assertThat(task.stage()).isEqualTo(PREPARE);
        assertThat(task.progress()).isZero();
        task.update();
        assertThat(task.stage()).isEqualTo(TERRAIN);
        task.update();
        assertThat(task.progress()).isCloseTo(.05f + .45f * 2 / 64,
                org.assertj.core.data.Offset.offset(.00001f));
        var stages = new ArrayList<>(List.of(PREPARE, TERRAIN));
        for (int i = 0; i < 200 && task.stage() != READY; i++) {
            var stage = task.stage();
            float progress = task.progress();
            int builds = meshes.positions.size();
            task.update();
            if (stage != task.stage()) stages.add(task.stage());
            assertThat(task.progress()).isBetween(progress, 1f);
            if (task.stage() != READY) assertThat(task.progress()).isLessThan(1f);
            assertThat(meshes.positions.size() - builds).isBetween(0, 2);
        }
        assertThat(stages).containsExactly(PREPARE, TERRAIN, SPAWN, GRAPHICS, MESHES, SESSION, READY);
        assertThat(task.progress()).isOne();
        assertThat(meshes.positions).doesNotHaveDuplicates().hasSize(template.renderAccess().getAllocatedChunkCount());
        assertThat(meshes.world.renderAccess().getDirtyChunkCount()).isZero();
        var session = task.takeSession();
        assertThat(session.spawn).isEqualTo(template.findSpawn());
        assertThat(session.world).isNotSameAs(template);
        assertThatThrownBy(task::takeSession).isInstanceOf(IllegalStateException.class);
        task.dispose();
        assertThat(meshes.disposals).isZero();
        session.dispose();
        assertThat(meshes.disposals).isOne();
    }

    @Test
    void cooperativeDeadlineStopsTheNextColumnAndTheNextUpload() {
        var clock = new AtomicLong();
        var meshes = new Meshes() {
            @Override
            public void build(ChunkPos position) {
                super.build(position);
                clock.addAndGet(100);
            }
        };
        // Every clock sample reaches the deadline. An in-progress unit can finish.
        var task = loading(() -> clock.addAndGet(5), world -> meshes, Session::new);
        task.update();
        task.update();
        assertThat(task.progress()).isCloseTo(.05f + .45f / 64, org.assertj.core.data.Offset.offset(.00001f));
        advanceTo(task, MESHES);
        task.update();
        assertThat(meshes.positions).hasSize(1);
        assertThat(task.maxUpdateNs()).isGreaterThan(100);
        task.dispose();
    }

    @Test
    void cancellationStopsFurtherWorkAndReleasesPartialResourcesExactlyOnce() {
        var meshes = new Meshes();
        var task = loading(() -> 0, world -> meshes, Session::new);
        advanceTo(task, MESHES);
        task.update();
        task.dispose();
        task.dispose();
        task.update();
        assertThat(task.stage()).isEqualTo(DISPOSED);
        assertThat(meshes.positions).hasSize(2);
        assertThat(meshes.disposals).isOne();
        assertThatThrownBy(task::takeSession).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void failurePreservesTheOriginalExceptionAndDisposesPartialOwnership() {
        var uploadFailure = new IllegalStateException("upload");
        var cleanupFailure = new IllegalArgumentException("cleanup");
        var meshes = new Meshes() {
            @Override
            public void build(ChunkPos position) { throw uploadFailure; }

            @Override
            public void dispose() {
                super.dispose();
                throw cleanupFailure;
            }
        };
        var task = loading(() -> 0, world -> {
            meshes.world = world;
            return meshes;
        }, Session::new);
        advanceTo(task, MESHES);
        int pending = meshes.world.renderAccess().getDirtyChunkCount();
        assertThatThrownBy(task::update).isSameAs(uploadFailure).hasSuppressedException(cleanupFailure);
        assertThat(meshes.world.renderAccess().getDirtyChunkCount()).isEqualTo(pending);
        assertThat(task.stage()).isEqualTo(DISPOSED);
        task.dispose();
        assertThat(meshes.disposals).isOne();
    }

    @Test
    void finishingFailureKeepsTheResourcesUnderLoadingOwnership() {
        var meshes = new Meshes();
        var task = loading(() -> 0, world -> meshes, (world, built, spawn) -> {
            throw new IllegalStateException("controllers");
        });
        advanceTo(task, SESSION);
        assertThatThrownBy(task::update).hasMessage("controllers");
        assertThat(meshes.disposals).isOne();
    }

    @Test
    void anUnclaimedReadySessionIsDisposedOnCancellation() {
        var meshes = new Meshes();
        var task = loading(() -> 0, world -> meshes, Session::new);
        advanceTo(task, READY);
        task.dispose();
        task.dispose();
        assertThat(meshes.disposals).isOne();
    }

    private static WorldLoadingTask<Meshes, Session> loading(LongSupplier clock, Function<World, Meshes> meshes,
            WorldLoadingTask.SessionFactory<Meshes, Session> session) {
        return new WorldLoadingTask<>(SETTINGS, meshes, session, 2, 2, 5, clock);
    }

    private static void advanceTo(WorldLoadingTask<?, ?> task, WorldLoadingTask.Stage stage) {
        for (int i = 0; i < 300 && task.stage() != stage; i++) task.update();
        assertThat(task.stage()).isEqualTo(stage);
    }

    private static class Meshes implements WorldLoadingTask.InitialMeshes {
        final List<ChunkPos> positions = new ArrayList<>();
        World world;
        int disposals;

        @Override
        public void build(ChunkPos position) { positions.add(position); }

        @Override
        public void dispose() { disposals++; }
    }

    private record Session(World world, Meshes meshes, Vector3 spawn) implements Disposable {
        @Override
        public void dispose() { meshes.dispose(); }
    }
}
