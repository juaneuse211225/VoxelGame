package com.juaneuse.voxel.world;

import java.util.ArrayList;
import java.util.List;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Disposable;
import com.juaneuse.voxel.engine.mesh.ChunkMesher;
import com.juaneuse.voxel.engine.world.ChunkColumnPos;
import com.juaneuse.voxel.engine.world.ChunkPos;
import com.juaneuse.voxel.player.Player;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InfiniteWorldLoadingTest {
    @Test
    void waitsForTerrainAndEveryInitialMeshAndTransfersOnce() {
        var task = task(new Meshes(false));
        float progress = 0;
        int frames = 0;
        while (task.stage() != WorldLoadingTask.Stage.READY && frames++ < 220) {
            assertThat(task.progress()).isLessThan(1);
            task.update();
            assertThat(task.progress()).isGreaterThanOrEqualTo(progress);
            progress = task.progress();
        }
        assertThat(progress).isEqualTo(1);
        var session = task.takeSession();
        assertThat(session.world.streaming().statistics().residentColumns()).isEqualTo(81);
        assertThat(session.world.spawnRegionReady()).isTrue();
        assertThat(session.world.bodyAvailable(new Player(session.spawn.x, session.spawn.y, session.spawn.z).bounds()))
                .isTrue();
        var expected = new ArrayList<ChunkPos>();
        session.world.renderAccess().forEachAllocatedChunk(position -> {
            if (session.world.rendersInitially(position)) expected.add(position);
        });
        assertThat(session.meshes.built).containsExactlyInAnyOrderElementsOf(expected);
        assertThat(session.world.renderAccess().getDirtyChunkCount()).isPositive();
        assertThatThrownBy(task::takeSession).isInstanceOf(IllegalStateException.class);
        task.dispose();
        assertThat(session.meshes.disposals).isZero();
        session.dispose();
        assertThat(session.meshes.disposals).isOne();
    }

    @Test
    void cancellationAndFirstUploadFailureReleaseThePartialInfiniteSession() {
        var cancelledMeshes = new Meshes(false);
        var cancelled = task(cancelledMeshes);
        advanceToMeshes(cancelled);
        cancelled.update();
        assertThat(cancelledMeshes.built).isNotEmpty();
        cancelled.dispose();
        cancelled.dispose();
        assertThat(cancelledMeshes.disposals).isOne();
        assertThat(cancelled.stage()).isEqualTo(WorldLoadingTask.Stage.DISPOSED);
        assertThatThrownBy(cancelled::takeSession).isInstanceOf(IllegalStateException.class);

        var meshes = new Meshes(true);
        var failed = task(meshes);
        advanceToMeshes(failed);
        assertThatThrownBy(failed::update).hasMessage("test upload");
        assertThat(meshes.disposals).isOne();
        assertThat(failed.stage()).isEqualTo(WorldLoadingTask.Stage.DISPOSED);
        failed.dispose();
        assertThat(meshes.disposals).isOne();
    }

    @Test
    void cancelsLoadingWithWorkersAndTransfersOnlyTheNextSessionsResources() {
        var pool = new com.juaneuse.voxel.engine.jobs.CpuJobs(1, 4, 8);
        try {
            var cancelled = task(new Meshes(false));
            cancelled.useJobs(pool);
            cancelled.update();
            cancelled.update();
            cancelled.dispose();
            assertThatThrownBy(cancelled::takeSession).isInstanceOf(IllegalStateException.class);

            var next = task(new Meshes(false));
            next.useJobs(pool);
            long start = System.nanoTime();
            while (next.stage() != WorldLoadingTask.Stage.READY) {
                next.update();
                if (System.nanoTime() - start > 10_000_000_000L) throw new AssertionError("Loading stalled");
                Thread.yield();
            }
            var session = next.takeSession();
            next.dispose();
            assertThat(session.world.streaming().safetyReady()).isTrue();
            assertThat(session.meshes.disposals).isZero();
            session.world.streaming().close();
            session.dispose();
            assertThat(session.meshes.disposals).isOne();
        } finally { pool.close(); }
    }

    private static void advanceToMeshes(WorldLoadingTask<Meshes, Session> task) {
        for (int i = 0; i < 128 && task.stage() != WorldLoadingTask.Stage.MESHES; i++) task.update();
        assertThat(task.stage()).isEqualTo(WorldLoadingTask.Stage.MESHES);
    }

    private static WorldLoadingTask<Meshes, Session> task(Meshes meshes) {
        return new WorldLoadingTask<>(settings(), world -> {
            meshes.world = world;
            assertThat(world.streaming().statistics().targetReady()).isTrue();
            return meshes;
        }, Session::new, 2, 2, 4_000_000, () -> 0);
    }

    private static WorldSettings settings() {
        return WorldSettings.fromForm("Infinito", "742019", false, () -> 0);
    }

    private record Session(World world, Meshes meshes, Vector3 spawn) implements Disposable {
        @Override public void dispose() { meshes.dispose(); }
    }

    private static final class Meshes implements WorldLoadingTask.InitialMeshes {
        final boolean fail;
        final List<ChunkPos> built = new ArrayList<>();
        World world;
        int disposals;

        Meshes(boolean fail) { this.fail = fail; }

        @Override
        public void prepare(ChunkColumnPos focus) {
            assertThat(focus).isEqualTo(new ChunkColumnPos(0, 0));
        }

        @Override
        public void build(ChunkPos position) {
            if (fail) throw new IllegalStateException("test upload");
            ChunkMesher.build(world.renderAccess(), position.x(), position.y(), position.z());
            built.add(position);
        }

        @Override public void dispose() { disposals++; }
    }
}
