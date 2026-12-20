package com.juaneuse.voxel.rendering;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;

import com.badlogic.gdx.utils.Disposable;
import com.juaneuse.voxel.engine.mesh.MeshData;
import com.juaneuse.voxel.engine.world.Chunk;
import com.juaneuse.voxel.engine.world.ChunkColumnPos;
import com.juaneuse.voxel.engine.world.ChunkPos;
import com.juaneuse.voxel.engine.world.ChunkedVoxelAccess;
import com.juaneuse.voxel.engine.world.FiniteVoxelWorld;
import com.juaneuse.voxel.engine.world.InfiniteVoxelWorld;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ChunkMeshCacheTest {
    static final ChunkPos ORIGIN = new ChunkPos(0, 0, 0);
    static final ChunkColumnPos CENTER = new ChunkColumnPos(0, 0);

    @Test
    void finiteMeshesFollowReplacementEmptyResultAndRepeatedDisposal() {
        var world = new FiniteVoxelWorld(17, 17, 17);
        var edge = new ChunkPos(1, 1, 1);
        world.setBlockId(16, 16, 16, (byte) 1);
        var fixture = new Fixture(world, ChunkMeshCache.UNLIMITED, 2);
        assertThat(fixture.cache.rebuild(edge, world.dirtyRevision(edge))).isTrue();
        var first = fixture.cache.meshAt(edge);
        assertThat(first.indices).isEqualTo(36);
        // Initial loading acknowledges the built slot and the adjacent unallocated air slots.
        world.getDirtyChunks().forEach(position -> world.acknowledgeChunk(position, world.dirtyRevision(position)));
        fixture.frame(16, 16, 16);
        assertThat(fixture.queue.attempts()).isZero();

        world.setBlockId(16, 16, 16, (byte) 2);
        fixture.frame(24, 24, 24);
        var second = fixture.cache.meshAt(edge);
        assertThat(second).isNotSameAs(first);
        assertThat(first.disposals).isOne();
        assertThat(second.disposals).isZero();

        world.setBlockId(16, 16, 16, (byte) 0);
        fixture.frame(24, 24, 24);
        assertThat(fixture.cache.meshCount()).isZero();
        assertThat(fixture.cache.meshAt(edge)).isNull();
        assertThat(second.disposals).isOne();
        assertThat(fixture.created).hasSize(2);
        assertThat(fixture.cache.retiredMeshes()).isEqualTo(2);
        for (int i = 0; i < 3 && world.getDirtyChunkCount() != 0; i++) fixture.frame(24, 24, 24);
        assertThat(world.getDirtyChunkCount()).isZero();

        world.setBlockId(1, 1, 1, (byte) 1);
        fixture.frame(0, 0, 0);
        var remaining = fixture.cache.meshAt(ORIGIN);
        fixture.cache.dispose();
        fixture.cache.dispose();
        assertThat(remaining.disposals).isOne();
        assertThat(fixture.cache.meshCount()).isZero();
    }

    @Test
    void disposalReleasesRemainingMeshesWhenOneResourceThrows() {
        var world = new FiniteVoxelWorld(32, 16, 16);
        world.setBlockId(1, 1, 1, (byte) 1);
        world.setBlockId(17, 1, 1, (byte) 1);
        var fixture = new Fixture(world, ChunkMeshCache.UNLIMITED, 2);
        fixture.frame(0, 0, 0);
        var failure = new IllegalStateException("test disposal");
        fixture.created.getFirst().disposeFailure = failure;
        assertThatThrownBy(fixture.cache::dispose).isSameAs(failure);
        assertThat(fixture.created).allSatisfy(mesh -> assertThat(mesh.disposals).isOne());
        fixture.cache.dispose();
    }

    @Test
    void keepsValidMeshOnFailureAndRejectsAnUploadOvertakenByAnEdit() {
        var world = new FiniteVoxelWorld(16, 16, 16);
        world.setBlockId(1, 1, 1, (byte) 1);
        var fixture = new Fixture(world, ChunkMeshCache.UNLIMITED, 2);
        fixture.frame(0, 0, 0);
        var old = fixture.cache.meshAt(ORIGIN);
        world.setBlockId(1, 1, 1, (byte) 2);
        var uploadFailure = new IllegalStateException("test upload");
        fixture.upload = (position, data) -> { throw uploadFailure; };
        long failed = world.dirtyRevision(ORIGIN);
        fixture.frame(0, 0, 0);
        assertThat(fixture.errors).containsExactly(uploadFailure);
        assertThat(fixture.cache.meshAt(ORIGIN)).isSameAs(old);
        assertThat(world.dirtyRevision(ORIGIN)).isEqualTo(failed);

        world.setBlockId(1, 1, 1, (byte) 3);
        fixture.upload = (position, data) -> {
            world.setBlockId(2, 1, 1, (byte) 3);
            return fixture.newMesh(position, data);
        };
        fixture.frame(0, 0, 0);
        assertThat(fixture.queue.attempts()).isOne();
        assertThat(fixture.queue.successes()).isZero();
        assertThat(fixture.created.getLast().disposals).isOne();
        assertThat(fixture.cache.meshAt(ORIGIN)).isSameAs(old);
        assertThat(world.dirtyRevision(ORIGIN)).isGreaterThan(failed);
        assertThat(old.disposals).isZero();

        fixture.upload = fixture::newMesh;
        fixture.frame(0, 0, 0);
        assertThat(fixture.cache.meshAt(ORIGIN)).isNotSameAs(old);
        assertThat(old.disposals).isOne();
        assertThat(world.getDirtyChunkCount()).isZero();
        fixture.cache.dispose();
    }

    @Test
    void firstBuildsAndEmptyResultsAreTrackedOnlyInsideTheRenderSquare() {
        var world = new InfiniteVoxelWorld();
        var empty = new Chunk(new ChunkPos(0, 1, 0));
        world.installColumn(CENTER, List.of(solid(ORIGIN), empty));
        var east = new ChunkColumnPos(1, 0);
        var eastChunk = new ChunkPos(1, 0, 0);
        world.installColumn(east, List.of(solid(eastChunk)));
        var fixture = new Fixture(world, 0, 1);
        fixture.focus(CENTER);
        assertThat(fixture.cache.pendingWork().getDirtyChunkCount()).isEqualTo(2);
        fixture.frame(0, 0, 0);
        var first = fixture.cache.meshAt(ORIGIN);
        assertThat(first).isNotNull();
        assertThat(fixture.queue.attempts()).isOne();
        assertThat(fixture.cache.pendingWork().getDirtyChunkCount()).isOne();
        fixture.frame(0, 0, 0);
        fixture.frame(0, 0, 0);
        assertThat(fixture.created).containsExactly(first);
        assertThat(fixture.queue.attempts()).isZero();
        assertThat(world.dirtyRevision(eastChunk)).isPositive();

        fixture.focus(east);
        assertThat(first.disposals).isOne();
        fixture.frame(16, 0, 0);
        assertThat(fixture.cache.meshAt(eastChunk)).isNotNull();
        fixture.focus(CENTER);
        assertThat(world.dirtyRevision(ORIGIN)).isZero();
        fixture.frame(0, 0, 0);
        assertThat(fixture.cache.meshAt(ORIGIN)).isNotNull().isNotSameAs(first);
        fixture.cache.dispose();
        assertThat(fixture.created).allSatisfy(mesh -> assertThat(mesh.disposals).isOne());
    }

    @Test
    void rejectsAnOldUploadWithoutRemovingAMeshFromTheNewResidency() {
        var world = new InfiniteVoxelWorld();
        world.installColumn(CENTER, List.of(solid(ORIGIN)));
        var fixture = new Fixture(world, 0, 2);
        fixture.focus(CENTER);
        fixture.frame(0, 0, 0);
        var old = fixture.cache.meshAt(ORIGIN);
        world.setBlockId(1, 1, 1, (byte) 2);
        long oldRevision = world.dirtyRevision(ORIGIN);
        fixture.upload = (position, data) -> {
            world.removeColumn(CENTER);
            world.installColumn(CENTER, List.of(solid(ORIGIN)));
            fixture.focus(CENTER);
            var originalFactory = fixture.upload;
            fixture.upload = fixture::newMesh;
            assertThat(fixture.cache.rebuild(ORIGIN, world.dirtyRevision(ORIGIN))).isTrue();
            fixture.upload = originalFactory;
            return fixture.newMesh(position, data);
        };
        fixture.frame(0, 0, 0);
        assertThat(fixture.queue.attempts()).isOne();
        assertThat(fixture.queue.successes()).isZero();
        assertThat(world.dirtyRevision(ORIGIN)).isGreaterThan(oldRevision);
        assertThat(old.disposals).isOne();
        assertThat(fixture.created.getLast().disposals).isOne();
        assertThat(fixture.cache.meshAt(ORIGIN)).isSameAs(fixture.created.get(1));
        assertThat(fixture.created.get(1).disposals).isZero();
        fixture.cache.dispose();
    }

    static Chunk solid(ChunkPos position) {
        var chunk = new Chunk(position);
        chunk.setBlockId(1, 1, 1, (byte) 1);
        return chunk;
    }

    static final class FakeMesh implements Disposable {
        final ChunkPos position;
        final int indices;
        RuntimeException disposeFailure;
        int disposals;

        FakeMesh(ChunkPos position, MeshData data) {
            this.position = position;
            this.indices = data.indices().length;
        }

        @Override
        public void dispose() {
            if (++disposals > 1) throw new AssertionError("Mesh disposed twice: " + position);
            if (disposeFailure != null) throw disposeFailure;
        }
    }

    static final class Fixture {
        final List<FakeMesh> created = new ArrayList<>();
        final List<Throwable> errors = new ArrayList<>();
        final ChunkMeshCache<FakeMesh> cache;
        final ChunkRebuildQueue queue;
        BiFunction<ChunkPos, MeshData, FakeMesh> upload = this::newMesh;

        Fixture(ChunkedVoxelAccess world, int radius, int attempts) {
            cache = new ChunkMeshCache<>(world, radius, (position, data) -> upload.apply(position, data),
                    (position, error) -> errors.add(error));
            queue = new ChunkRebuildQueue(cache.pendingWork(), attempts, 100, () -> 0, cache::rebuild,
                    (position, error) -> errors.add(error));
        }

        FakeMesh newMesh(ChunkPos position, MeshData data) {
            var result = new FakeMesh(position, data);
            created.add(result);
            return result;
        }

        void focus(ChunkColumnPos focus) {
            cache.synchronize(focus, queue::discard);
        }

        void frame(double x, double y, double z) {
            queue.runFrame(x, y, z, position -> true);
        }
    }
}
