package com.juaneuse.voxel.rendering;

import com.juaneuse.voxel.engine.world.ChunkCoordinates;
import com.juaneuse.voxel.engine.world.ChunkedVoxelAccess;
import com.juaneuse.voxel.engine.world.StreamingStatistics;

/** Renderer-owned counters for one frame, plus an interval sample of JVM heap usage. */
public final class RenderStatistics {
    private static final long HEAP_SAMPLE_INTERVAL_NS = 250_000_000L;
    private static final Runtime RUNTIME = Runtime.getRuntime();

    public int pendingMeshJobs, pendingTerrainJobs;
    public long snapshotTotalNs;
    com.juaneuse.voxel.engine.jobs.CpuJobs.Scope jobs;

    final Long worldSeed;
    String worldName = "Stratawild";
    StreamingStatistics streaming;
    boolean streamingUpdated;
    long streamingNs, cleanupNs, evictionNs, reconcileNs, geometryNs, uploadNs;
    int nonEmptyChunks;
    int fps;
    float frameSeconds;
    double playerX, playerY, playerZ;
    int chunkX, chunkY, chunkZ;
    int totalSlots, allocatedChunks, activeMeshes, submittedMeshes, culledMeshes, pendingChunks;
    int rebuildAttempts, rebuiltChunks, rebuildFailures, peakMeshes;
    long rebuildNs, residencyNs, submittedVertices, submittedTriangles, uploadFailures;
    long removedMeshes, totalRemovedMeshes;
    long heapUsedBytes, heapCommittedBytes, peakHeapUsedBytes;
    private boolean sampledHeap;
    private long lastHeapSample;

    RenderStatistics(Long worldSeed) {
        this.worldSeed = worldSeed;
    }

    public void setWorldName(String worldName) {
        this.worldName = worldName;
    }

    void recordStreaming(StreamingStatistics streaming, boolean updated, long elapsedNs, long evicted, long reconciled) {
        this.streaming = streaming;
        streamingUpdated = updated;
        streamingNs = elapsedNs;
        evictionNs = evicted;
        reconcileNs = reconciled;
        cleanupNs = evicted + reconciled;
        residencyNs = elapsedNs + cleanupNs;
    }

    void beginFrame(float duration, int fps, double x, double y, double z) {
        frameSeconds = duration;
        this.fps = fps;
        playerX = x;
        playerY = y;
        playerZ = z;
        chunkX = ChunkCoordinates.chunk((int) Math.floor(x));
        chunkY = ChunkCoordinates.chunk((int) Math.floor(y));
        chunkZ = ChunkCoordinates.chunk((int) Math.floor(z));
        submittedMeshes = 0;
        culledMeshes = 0;
        submittedVertices = 0;
        submittedTriangles = 0;
        residencyNs = 0;
        streamingUpdated = false;
        streamingNs = cleanupNs = evictionNs = reconcileNs = geometryNs = uploadNs = 0;
        removedMeshes = 0;
    }

    void recordWorld(ChunkedVoxelAccess world, int meshCount, ChunkRebuildQueue rebuilds) {
        recordWorld(world, meshCount, rebuilds, world.getDirtyChunkCount());
    }

    void recordWorld(ChunkedVoxelAccess world, int meshCount, ChunkRebuildQueue rebuilds, int pending) {
        totalSlots = world.getChunkCapacity();
        allocatedChunks = world.getAllocatedChunkCount();
        activeMeshes = meshCount;
        peakMeshes = Math.max(peakMeshes, meshCount);
        nonEmptyChunks = world.getNonEmptyChunkCount();
        pendingChunks = pending;
        rebuildAttempts = rebuilds == null ? 0 : rebuilds.attempts();
        rebuiltChunks = rebuilds == null ? 0 : rebuilds.successes();
        rebuildFailures = rebuilds == null ? 0 : rebuilds.failures();
        rebuildNs = rebuilds == null ? 0 : rebuilds.elapsedNs();
    }

    void submit(int vertices, int triangles) {
        submittedMeshes++;
        submittedVertices += vertices;
        submittedTriangles += triangles;
    }

    void sampleHeap(long now) {
        if (!sampledHeap || now - lastHeapSample >= HEAP_SAMPLE_INTERVAL_NS) {
            sampledHeap = true;
            lastHeapSample = now;
            heapCommittedBytes = RUNTIME.totalMemory();
            heapUsedBytes = heapCommittedBytes - RUNTIME.freeMemory();
            peakHeapUsedBytes = Math.max(peakHeapUsedBytes, heapUsedBytes);
        }
    }
}
