package com.juaneuse.voxel.rendering;

import com.juaneuse.voxel.engine.jobs.CpuJobs;
import com.juaneuse.voxel.engine.mesh.ChunkSnapshot;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.ObjLongConsumer;
import java.util.function.ToIntFunction;

import com.badlogic.gdx.utils.Disposable;
import com.juaneuse.voxel.engine.mesh.ChunkMesher;
import com.juaneuse.voxel.engine.mesh.MeshData;
import com.juaneuse.voxel.engine.world.ChunkColumnPos;
import com.juaneuse.voxel.engine.world.ChunkPos;
import com.juaneuse.voxel.engine.world.ChunkedVoxelAccess;
import com.juaneuse.voxel.engine.world.DirtyChunkAccess;

/** Owns published meshes and remembers empty results while their slots stay renderable. */
final class ChunkMeshCache<M extends Disposable> implements Disposable {
    static final int UNLIMITED = -1;
    // Only the queue sees this synthetic request. The world uses positive dirty revisions.
    private static final long FIRST_BUILD = -1;

    private final ChunkedVoxelAccess world;
    private final int radius;
    private final BiFunction<ChunkPos, MeshData, M> createMesh;
    private final BiConsumer<ChunkPos, Throwable> reportDisposalFailure;
    private final Map<ChunkPos, Slot<M>> slots = new LinkedHashMap<>();
    private final DirtyChunkAccess pending = new PendingWork();
    private final Consumer<ChunkPos> track = this::track;
    private ChunkColumnPos focus;
    private record Request(Object residency, long revision, CpuJobs.Handle<MeshData> handle) {}
    private final Map<ChunkPos, Request> requests = new LinkedHashMap<>();
    private CpuJobs.Scope scope;
    void useJobs(CpuJobs.Scope scope) {
        this.scope = scope;
    }
    private ToIntFunction<ChunkPos> priority = position -> 1;
    void setJobPriority(ToIntFunction<ChunkPos> priority) { this.priority = priority; }
    private long captureNs;
    long captureNs() { return captureNs; }
    int pendingCpu() { return requests.size(); }
    private boolean eligible(ChunkPos position, long revision) {
        var request = requests.get(position);
        if (request == null) return scope == null || scope.available(CpuJobs.Kind.MESH);
        return request.revision != revision || request.handle.ready();
    }
    private int meshCount;
    private long retiredMeshes, publications;
    long publications() { return publications; }
    private long geometryNs, uploadNs, uploadFailures;

    private static final class Slot<M> {
        final Object residency;
        M mesh;
        boolean built;

        Slot(Object residency) {
            this.residency = residency;
        }
    }

    ChunkMeshCache(ChunkedVoxelAccess world, int radius, BiFunction<ChunkPos, MeshData, M> createMesh,
                   BiConsumer<ChunkPos, Throwable> reportDisposalFailure) {
        this.world = world;
        this.radius = radius;
        this.createMesh = createMesh;
        this.reportDisposalFailure = reportDisposalFailure;
    }

    /** Reconcile actual residency, even if an earlier streaming notification was skipped. */
    void synchronize(ChunkColumnPos focus, Consumer<ChunkPos> discardRetry) {
        evict(focus, discardRetry);
        if (focus != null) world.forEachAllocatedChunk(track);
        requests.forEach((position, request) -> {
            if (!request.handle.hasStarted()) request.handle.reprioritize(priority.applyAsInt(position));
        });
    }

    void evict(ChunkColumnPos focus, Consumer<ChunkPos> discardRetry) {
        this.focus = focus;
        requests.entrySet().removeIf(entry -> {
            var p = entry.getKey();
            var r = entry.getValue();
            if (inRange(p) && world.chunkResidency(p) == r.residency && world.dirtyRevision(p) == r.revision) return false;
            r.handle.cancel();
            return true;
        });
        var entries = slots.entrySet().iterator();
        while (entries.hasNext()) {
            var entry = entries.next();
            var position = entry.getKey();
            var slot = entry.getValue();
            if (!inRange(position) || !isCurrent(position, slot)) {
                entries.remove();
                discardRetry.accept(position);
                retireMesh(position, slot.mesh);
            }
        }
    }

    private boolean isCurrent(ChunkPos position, Slot<M> slot) {
        return world.chunkResidency(position) == slot.residency;
    }

    private boolean inRange(ChunkPos position) {
        return focus != null && Math.abs(position.x() - focus.x()) <= radius
                && Math.abs(position.z() - focus.z()) <= radius;
    }

    private void track(ChunkPos position) {
        if (inRange(position) && !slots.containsKey(position)) {
            Object residency = world.chunkResidency(position);
            if (residency != null) {
                slots.put(position, new Slot<>(residency));
            }
        }
    }

    DirtyChunkAccess pendingWork() {
        return radius == UNLIMITED ? world : pending;
    }

    private final class PendingWork implements DirtyChunkAccess {
        @Override
        public int getDirtyChunkCount() {
            int count = 0;
            for (var entry : slots.entrySet()) {
                if (pendingRevision(entry.getKey(), entry.getValue()) != 0) {
                    count++;
                }
            }
            return count;
        }

        @Override
        public void forEachDirtyChunk(ObjLongConsumer<ChunkPos> visitor) {
            // Preserve first-dirtied order for authoritative revisions.
            world.forEachDirtyChunk((position, revision) -> {
                var slot = slots.get(position);
                if (slot != null && isCurrent(position, slot) && eligible(position, revision)) {
                    visitor.accept(position, revision);
                }
            });
            for (var entry : slots.entrySet()) {
                if (pendingRevision(entry.getKey(), entry.getValue()) == FIRST_BUILD && eligible(entry.getKey(), 0)) {
                    visitor.accept(entry.getKey(), FIRST_BUILD);
                }
            }
        }

        @Override
        public long dirtyRevision(ChunkPos position) {
            var slot = slots.get(position);
            return slot == null ? 0 : pendingRevision(position, slot);
        }

        @Override
        public boolean acknowledgeChunk(ChunkPos position, long expectedRevision) {
            return expectedRevision == FIRST_BUILD || world.acknowledgeChunk(position, expectedRevision);
        }
    }

    private long pendingRevision(ChunkPos position, Slot<M> slot) {
        if (!isCurrent(position, slot)) {
            return 0;
        }
        long revision = world.dirtyRevision(position);
        return revision == 0 && !slot.built ? FIRST_BUILD : revision;
    }

    boolean prefetch(ChunkPos position, long revision) {
        if (scope == null || requests.containsKey(position)) return true;
        if (!scope.available(CpuJobs.Kind.MESH)) return false;
        long start = System.nanoTime();
        Object residency = world.chunkResidency(position);
        var snapshot = new ChunkSnapshot(world, position);
        captureNs += System.nanoTime() - start;
        var handle = scope.submit(CpuJobs.Kind.MESH, priority.applyAsInt(position), snapshot::build);
        if (handle == null) return false;
        requests.put(position, new Request(residency, revision, handle));
        return true;
    }

    boolean rebuild(ChunkPos position, long expectedRevision) {
        long revision = expectedRevision == FIRST_BUILD ? 0 : expectedRevision;
        Slot<M> previous = slots.get(position);
        Object residency = world.chunkResidency(position);
        if (residency == null || (radius != UNLIMITED && (previous == null || !inRange(position)))
                || (previous != null && previous.residency != residency) || world.dirtyRevision(position) != revision) {
            return false;
        }
        M oldMesh = previous == null ? null : previous.mesh;
        M replacement = null;
        boolean current;
        try {
            long start = System.nanoTime();
            MeshData data;
            if (scope != null) {
                var request = requests.get(position);
                if (request != null && (request.residency != residency || request.revision != revision)) {
                    request.handle.cancel();
                    requests.remove(position);
                    request = null;
                }
                if (request == null) {
                    prefetch(position, revision);
                    return false;
                }
                if (!request.handle.ready()) return false;
                requests.remove(position);
                data = request.handle.take();
            } else try {
                data = ChunkMesher.build(world, position.x(), position.y(), position.z());
            } finally {
                geometryNs += System.nanoTime() - start;
            }
            if (data.indices().length != 0) {
                start = System.nanoTime();
                try {
                    replacement = Objects.requireNonNull(createMesh.apply(position, data), "Mesh factory returned null");
                } catch (RuntimeException failure) {
                    uploadFailures++;
                    throw failure;
                } finally {
                    uploadNs += System.nanoTime() - start;
                }
            }
            current = slots.get(position) == previous && world.chunkResidency(position) == residency
                    && world.dirtyRevision(position) == revision;
            if (current) {
                publish(position, previous, residency, replacement);
                publications++;
            }
        } catch (RuntimeException | Error failure) {
            GraphicsDisposal.release(failure, replacement);
            GraphicsDisposal.release(failure, () -> retireExpiredSlot(position, previous));
            throw failure;
        }
        if (!current) {
            Throwable failure = GraphicsDisposal.release(null, replacement);
            failure = GraphicsDisposal.release(failure, () -> retireExpiredSlot(position, previous));
            reportReleaseFailure(position, failure);
            return false;
        }
        if (replacement != null) {
            meshCount++;
        }
        retireMesh(position, oldMesh);
        return true;
    }

    private void publish(ChunkPos position, Slot<M> previous, Object residency, M replacement) {
        if (radius == UNLIMITED && replacement == null) {
            slots.remove(position);
        } else if (previous != null) {
            previous.mesh = replacement;
            previous.built = true;
        } else {
            var slot = new Slot<M>(residency);
            slot.mesh = replacement;
            slot.built = true;
            try {
                slots.put(position, slot);
            } catch (RuntimeException | Error failure) {
                slots.remove(position, slot);
                throw failure;
            }
        }
    }

    private void retireExpiredSlot(ChunkPos position, Slot<M> oldSlot) {
        if (oldSlot != null && !isCurrent(position, oldSlot) && slots.remove(position, oldSlot)) {
            retireMesh(position, oldSlot.mesh);
        }
    }

    private void retireMesh(ChunkPos position, M mesh) {
        if (mesh != null) {
            meshCount--;
            retiredMeshes++;
            releaseMesh(position, mesh);
        }
    }

    private void releaseMesh(ChunkPos position, M mesh) {
        reportReleaseFailure(position, GraphicsDisposal.release(null, mesh));
    }

    private void reportReleaseFailure(ChunkPos position, Throwable failure) {
        if (failure instanceof Error) {
            GraphicsDisposal.rethrow(failure);
        }
        if (failure != null) {
            reportDisposalFailure.accept(position, failure);
        }
    }

    M meshAt(ChunkPos position) {
        var slot = slots.get(position);
        return slot != null && isCurrent(position, slot) ? slot.mesh : null;
    }

    void forEachMesh(Consumer<M> visitor) {
        for (var entry : slots.entrySet()) {
            var slot = entry.getValue();
            if (slot.mesh != null && isCurrent(entry.getKey(), slot)) {
                visitor.accept(slot.mesh);
            }
        }
    }

    int meshCount() { return meshCount; }
    long retiredMeshes() { return retiredMeshes; }
    long geometryNs() { return scope == null ? geometryNs : scope.meshNs(); }
    long uploadNs() { return uploadNs; }
    long uploadFailures() { return uploadFailures; }

    @Override
    public void dispose() {
        requests.values().forEach(request -> request.handle.cancel());
        requests.clear();
        Throwable failure = null;
        for (var slot : slots.values()) {
            failure = GraphicsDisposal.release(failure, slot.mesh);
        }
        slots.clear();
        meshCount = 0;
        GraphicsDisposal.rethrow(failure);
    }
}
