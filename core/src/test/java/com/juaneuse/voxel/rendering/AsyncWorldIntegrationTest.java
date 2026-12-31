package com.juaneuse.voxel.rendering;

import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import com.juaneuse.voxel.engine.jobs.CpuJobs;
import com.juaneuse.voxel.engine.world.*;
import com.juaneuse.voxel.core.GameConfig;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class AsyncWorldIntegrationTest {
    private static void until(BooleanSupplier done) {
        long start = System.nanoTime();
        while (!done.getAsBoolean()) {
            if (System.nanoTime()-start > TimeUnit.SECONDS.toNanos(8)) throw new AssertionError("Work stalled");
            Thread.yield();
        }
    }

    @Test void queuedMeshCanOvertakeTerrainAfterVisibilityChanges() throws InterruptedException {
        var position = new ChunkPos(0, 0, 0);
        var column = new ChunkColumnPos(0, 0);
        var world = new InfiniteVoxelWorld(16);
        world.installColumn(column, List.of(ChunkMeshCacheTest.solid(position)));
        var fixture = new ChunkMeshCacheTest.Fixture(world, 0, 1);
        var blocked = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        try (var pool = new CpuJobs(1, 8, 16)) {
            var session = pool.newScope();
            fixture.cache.useJobs(session);
            pool.submit(CpuJobs.Kind.TERRAIN, 0, () -> {
                blocked.countDown();
                try {
                    if (!release.await(5, TimeUnit.SECONDS)) throw new AssertionError("Timed out");
                } catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
                return 0;
            });
            assertThat(blocked.await(5, TimeUnit.SECONDS)).isTrue();
            fixture.cache.setJobPriority(p -> 3);
            fixture.focus(column);
            fixture.frame(0, 0, 0);
            var probe = pool.submit(CpuJobs.Kind.TERRAIN, 2, session::meshNs);
            fixture.cache.setJobPriority(p -> 1);
            fixture.focus(column);
            release.countDown();
            until(probe::ready);
            long completedGeometry = probe.take();
            assertThat(completedGeometry).isPositive();
            assertThat(fixture.cache.geometryNs()).isEqualTo(completedGeometry);
            fixture.cache.setJobPriority(p -> { throw new AssertionError("Completed mesh was reprioritized"); });
            fixture.focus(column);
            fixture.frame(0, 0, 0);
            assertThat(world.dirtyRevision(position)).isZero();
            assertThat(fixture.created).hasSize(1);
        } finally {
            release.countDown();
            fixture.cache.dispose();
        }
    }

    @Test void replacesExpiredRequestsAndPublishesOnlyTheCurrentRevision() {
        var pool = new CpuJobs(2, 8, 16);
        var world = new InfiniteVoxelWorld();
        var p = new ChunkPos(-1,0,0);
        var column = new ChunkColumnPos(-1,0);
        var fixture = new ChunkMeshCacheTest.Fixture(world,0,2);
        fixture.cache.useJobs(pool.newScope());
        try {
            world.installColumn(column,List.of(ChunkMeshCacheTest.solid(p)));
            fixture.focus(column);
            fixture.frame(-2,1,1);
            assertThat(world.dirtyRevision(p)).isPositive();
            world.removeColumn(column);
            world.installColumn(column,List.of(ChunkMeshCacheTest.solid(p)));
            fixture.focus(column);
            fixture.frame(-2,1,1);
            world.setBlockId(-14,1,1,(byte)2);
            fixture.focus(column);
            until(() -> {
                fixture.frame(-2,1,1);
                return world.dirtyRevision(p)==0;
            });
            assertThat(fixture.created).hasSize(1);
            assertThat(fixture.created.getFirst().indices).isEqualTo(60);
            assertThat(pool.statistics().cancelled()).isGreaterThanOrEqualTo(2);
        } finally { fixture.cache.dispose(); pool.close(); }
        until(pool::terminated);
    }

    @Test void keepsOldMeshAfterFailedUploadAndPublishesRetriedOrEmptyResults() {
        var world = new InfiniteVoxelWorld(16);
        var column = new ChunkColumnPos(0, 0);
        var position = new ChunkPos(0, 0, 0);
        world.installColumn(column, List.of(ChunkMeshCacheTest.solid(position)));
        var fixture = new ChunkMeshCacheTest.Fixture(world, 0, 1);
        try (var jobs = new CpuJobs(1, 4, 8)) {
            fixture.cache.useJobs(jobs.newScope());
            fixture.focus(column);
            until(() -> {
                fixture.frame(0, 0, 0);
                return world.dirtyRevision(position) == 0;
            });
            var first = fixture.cache.meshAt(position);
            world.setBlockId(1, 1, 1, (byte) 2);
            fixture.upload = (p, data) -> { throw new IllegalStateException("upload failed"); };
            until(() -> {
                fixture.frame(0, 0, 0);
                return !fixture.errors.isEmpty();
            });
            assertThat(world.dirtyRevision(position)).isPositive();
            assertThat(fixture.cache.meshAt(position)).isSameAs(first);
            fixture.upload = fixture::newMesh;
            until(() -> {
                fixture.frame(0, 0, 0);
                return world.dirtyRevision(position) == 0;
            });
            assertThat(first.disposals).isOne();
            world.setBlockId(1, 1, 1, (byte) 0);
            until(() -> {
                fixture.frame(0, 0, 0);
                return world.dirtyRevision(position) == 0;
            });
            assertThat(fixture.cache.meshCount()).isZero();
        } finally {
            fixture.cache.dispose();
        }
    }

    @Test void independentlyGeneratedWorkerColumnMatchesEveryVoxelAndReleasesThePoolAfterCancellation() {
        var world = new InfiniteVoxelWorld(49);
        var stream = new ChunkStreamingController(world, GameConfig.TERRAIN, StreamingSettings.DEFAULT);
        var generator = new com.juaneuse.voxel.engine.terrain.TerrainGenerator(GameConfig.TERRAIN);
        var pool = new CpuJobs(2,4,8);
        try {
            stream.useJobs(pool);
            until(() -> {
                stream.update(-16,32);
                return stream.safetyReady();
            });
            var expected = new InfiniteVoxelWorld(49);
            expected.installColumn(new ChunkColumnPos(-1,2),generator.generateColumn(-1,2,49));
            for (int y=0;y<49;y++) for (int x=-16;x<0;x++) for (int z=32;z<48;z++) {
                assertThat(world.sample(x,y,z)).isEqualTo(expected.sample(x,y,z));
            }
            stream.update(1600,0);
        } finally {
            stream.close();
            pool.close();
        }
        until(pool::terminated);
        assertThat(pool.statistics().completed()).isZero();
    }

    @Test void cancelledSessionsAndRapidFocusChangesDoNotPublishOldColumns() {
        var pool = new CpuJobs(1,4,8);
        var settings = new StreamingSettings(1,1,0,2,2,4_000_000);
        var oldWorld = new InfiniteVoxelWorld();
        var old = new ChunkStreamingController(oldWorld,GameConfig.TERRAIN,settings);
        old.useJobs(pool);
        try {
            old.update(-320,0);
            assertThat(oldWorld.sample(-320,0,0)).isEqualTo(VoxelAccess.UNAVAILABLE);
            old.close();
            assertThatThrownBy(() -> old.update(0,0)).isInstanceOf(IllegalStateException.class);
            var world = new InfiniteVoxelWorld();
            var stream = new ChunkStreamingController(world,GameConfig.TERRAIN,settings);
            stream.useJobs(pool);
            boolean edited = false;
            for (int dest : new int[]{-320,320,-320}) {
                until(() -> {
                    stream.update(dest,0);
                    assertThat(world.getResidentColumnCount()).isLessThanOrEqualTo(9);
                    return stream.statistics().targetReady();
                });
                if (dest < 0) {
                    if (edited) assertThat(world.sample(-320,0,0)).isZero();
                    else {
                        assertThat(world.sample(-320,0,0)).isPositive();
                        world.setBlockId(-320,0,0,(byte)0);
                        edited = true;
                    }
                }
                else assertThat(world.sample(-320,0,0)).isEqualTo(VoxelAccess.UNAVAILABLE);
            }
            assertThat(world.sample(-320,0,0)).isZero();
            assertThat(oldWorld.getResidentColumnCount()).isZero();
            assertThat(pool.statistics().peak()).isLessThanOrEqualTo(8);
            stream.close();
        } finally { pool.close(); }
        until(pool::terminated);
    }
}
