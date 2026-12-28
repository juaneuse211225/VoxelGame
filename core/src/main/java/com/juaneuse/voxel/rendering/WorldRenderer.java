package com.juaneuse.voxel.rendering;

import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.g3d.Environment;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.ModelBatch;
import com.badlogic.gdx.graphics.g3d.attributes.ColorAttribute;
import com.badlogic.gdx.graphics.g3d.attributes.TextureAttribute;
import com.badlogic.gdx.graphics.g3d.environment.DirectionalLight;
import com.badlogic.gdx.math.Frustum;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.juaneuse.voxel.core.GameConfig;
import com.juaneuse.voxel.engine.mesh.MeshData;
import com.juaneuse.voxel.engine.world.ChunkColumnPos;
import com.juaneuse.voxel.engine.world.ChunkPos;
import com.juaneuse.voxel.engine.world.ChunkStreamingController;
import com.juaneuse.voxel.engine.world.ChunkedVoxelAccess;
import com.juaneuse.voxel.world.WorldLoadingTask;

public class WorldRenderer implements WorldLoadingTask.InitialMeshes {
    private final Environment lighting = new Environment();
    private final BlockTextureAtlas atlas;
    private final Material material;
    private final ChunkMeshCache<ChunkMesh> meshes;
    private final ChunkStreamingController streaming;
    private final ChunkRebuildQueue rebuilds;
    private final RenderStatistics statistics;
    private final ModelBatch modelBatch;
    private final ChunkedVoxelAccess voxels;
    private final BoundingBox priorityBounds = new BoundingBox();
    private final Predicate<ChunkPos> visibleForPriority = this::visibleForPriority;
    private final Consumer<ChunkMesh> drawMesh = this::drawMesh;
    private Frustum priorityFrustum;
    private ChunkColumnPos priorityFocus;
    private boolean disposed;
    private boolean streamingUpdated;
    private long lastGeometryNs = -1;
    private long retiredBeforeFrame, streamingNs, evictionNs, reconcileNs;
    private boolean frustumCulling = GameConfig.CHUNK_FRUSTUM_CULLING;

    public WorldRenderer(ChunkedVoxelAccess world, long seed) {
        this(world, seed, null, ChunkMeshCache.UNLIMITED);
    }

    /** Construct and use on the rendering thread. The renderer advances this controller in render(). */
    public WorldRenderer(ChunkStreamingController streaming, long seed) {
        this(streaming, seed, GameConfig.INFINITE_RENDER_RADIUS);
    }

    public WorldRenderer(ChunkStreamingController streaming, long seed, int renderRadius) {
        this(streaming.voxelAccess(), seed, streaming, validateRadius(streaming, renderRadius));
    }

    static int validateRadius(ChunkStreamingController streaming, int radius) {
        if (radius < 0 || radius >= streaming.settings().loadRadius()) {
            throw new IllegalArgumentException("Render radius needs at least one extra loaded column on each side");
        }
        return radius;
    }

    private WorldRenderer(ChunkedVoxelAccess world, long seed, ChunkStreamingController streaming, int radius) {
        statistics = new RenderStatistics(seed);
        voxels = world;
        this.streaming = streaming;
        atlas = new BlockTextureAtlas();
        try {
            material = new Material(TextureAttribute.createDiffuse(atlas.texture()));
            modelBatch = new ModelBatch();
            meshes = new ChunkMeshCache<>(world, radius, this::createMesh,
                    (position, failure) -> Gdx.app.error("WorldRenderer", "Could not dispose chunk mesh " + position, failure));
            if (streaming != null) {
                meshes.useJobs(streaming.jobScope());
                statistics.jobs = streaming.jobScope();
                meshes.setJobPriority(position -> {
                    boolean nearby = priorityFocus != null && Math.abs(position.x() - priorityFocus.x()) <= 1
                            && Math.abs(position.z() - priorityFocus.z()) <= 1;
                    return nearby || priorityFrustum == null || visibleForPriority(position) ? 1 : 3;
                });
            }
            rebuilds = new ChunkRebuildQueue(meshes.pendingWork(), GameConfig.MAX_MESH_REBUILDS_PER_FRAME,
                    GameConfig.MESH_REBUILD_BUDGET_NS, System::nanoTime, meshes::rebuild,
                    (position, failure) -> Gdx.app.error("WorldRenderer", "Could not rebuild chunk " + position, failure));
            lighting.set(new ColorAttribute(ColorAttribute.AmbientLight, 0.35f, 0.35f, 0.35f, 1f));
            lighting.add(new DirectionalLight().set(0.75f, 0.75f, 0.75f, -0.5f, -1f, -0.2f));
        } catch (RuntimeException | Error failure) {
            GraphicsDisposal.release(failure, this);
            throw failure;
        }
    }

    @Override
    public void prepare(ChunkColumnPos focus) {
        requireOpen();
        if (streaming != null) meshes.synchronize(focus, rebuilds::discard);
    }

    @Override
    public void build(ChunkPos position) {
        requireOpen();
        if (!meshes.rebuild(position, voxels.dirtyRevision(position))) {
            throw new IllegalStateException("Chunk changed during initial mesh construction: " + position);
        }
    }

    @Override
    public long geometryNs() { return meshes.geometryNs(); }

    @Override
    public long uploadNs() { return meshes.uploadNs(); }

    @Override
    public boolean prefetch(ChunkPos position) {
        return meshes.prefetch(position, voxels.dirtyRevision(position));
    }

    @Override
    public boolean tryBuild(ChunkPos position) {
        if (streaming == null || streaming.jobs() == null) {
            build(position);
            return true;
        }
        requireOpen();
        return meshes.rebuild(position, voxels.dirtyRevision(position));
    }

    private ChunkMesh createMesh(ChunkPos position, MeshData data) {
        return new ChunkMesh(data, position, voxels.bounds(), material, lighting, atlas);
    }

    private void requireOpen() {
        if (disposed) {
            throw new IllegalStateException("World renderer is closed");
        }
    }

    public void setFrustumCulling(boolean enabled) {
        frustumCulling = enabled;
    }

    private boolean visibleForPriority(ChunkPos position) {
        if (!frustumCulling) {
            return true;
        }
        ChunkMesh mesh = meshes.meshAt(position);
        BoundingBox bounds = mesh == null
                ? ChunkVisibility.bounds(position, voxels.bounds(), priorityBounds) : mesh.bounds();
        return ChunkVisibility.visible(priorityFrustum, bounds, true);
    }

    public long snapshotNs() { return meshes.captureNs(); }

    public long publishedResults() { return meshes.publications(); }

    public RenderStatistics statistics() {
        return statistics;
    }

    /** The caller supplies a camera whose matrices and frustum have been updated. */
    public void render(PerspectiveCamera camera, double playerX, double playerY, double playerZ, float frameSeconds,
                       boolean advanceRebuilds) {
        prepareTerrain(playerX, playerZ, advanceRebuilds ? Long.MAX_VALUE : 0);
        renderPrepared(camera, playerX, playerY, playerZ, playerX, playerZ, frameSeconds,
                () -> advanceRebuilds ? Long.MAX_VALUE : 0);
    }

    /** Advance residency before physics, then consume removals before any other update or draw. */
    public void prepareTerrain(double x, double z, long availableNs) {
        requireOpen();
        retiredBeforeFrame = meshes.retiredMeshes();
        streamingNs = evictionNs = reconcileNs = 0;
        streamingUpdated = false;
        if (streaming != null && availableNs > 0) {
            long start = System.nanoTime();
            streaming.update(x, z, availableNs);
            streamingNs = System.nanoTime() - start;
            streamingUpdated = true;
            start = System.nanoTime();
            var removed = streaming.removedColumns();
            if (!removed.isEmpty()) {
                rebuilds.discardColumns(removed);
                meshes.evict(streaming.focus(), rebuilds::discard);
            }
            evictionNs = System.nanoTime() - start;
        }
    }

    public boolean hasPendingMeshes() {
        return statistics.pendingChunks > 0;
    }

    public void renderPrepared(PerspectiveCamera camera, double playerX, double playerY, double playerZ,
                               double focusX, double focusZ, float frameSeconds, LongSupplier remainingNs) {
        requireOpen();
        priorityFrustum = camera.frustum;
        statistics.beginFrame(frameSeconds, Gdx.graphics.getFramesPerSecond(), playerX, playerY, playerZ);
        if (streaming != null) {
            long start = System.nanoTime();
            priorityFocus = ChunkColumnPos.fromBlock((int) Math.floor(focusX), (int) Math.floor(focusZ));
            meshes.synchronize(priorityFocus, rebuilds::discard);
            reconcileNs = System.nanoTime() - start;
            statistics.recordStreaming(streaming.statistics(), streamingUpdated, streamingNs, evictionNs, reconcileNs);
        }
        long available = remainingNs.getAsLong();
        if (lastGeometryNs < 0) lastGeometryNs = meshes.geometryNs();
        long previousUpload = meshes.uploadNs();
        long previousUploadFailures = meshes.uploadFailures();
        if (available != 0) {
            rebuilds.runFrame(focusX, playerY, focusZ, visibleForPriority, available);
        }
        statistics.recordWorld(voxels, meshes.meshCount(), available != 0 ? rebuilds : null,
                meshes.pendingWork().getDirtyChunkCount());
        statistics.pendingMeshJobs = meshes.pendingCpu();
        statistics.pendingTerrainJobs = streaming == null ? 0 : streaming.pendingGeneration();
        statistics.snapshotTotalNs = meshes.captureNs();
        long geometryTotal = meshes.geometryNs();
        statistics.geometryNs = geometryTotal - lastGeometryNs;
        lastGeometryNs = geometryTotal;
        statistics.uploadNs = meshes.uploadNs() - previousUpload;
        statistics.uploadFailures = meshes.uploadFailures() - previousUploadFailures;
        statistics.removedMeshes = meshes.retiredMeshes() - retiredBeforeFrame;
        statistics.totalRemovedMeshes = meshes.retiredMeshes();
        statistics.sampleHeap(System.nanoTime());
        Gdx.gl.glClearColor(0.53f, 0.75f, 0.92f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT);
        Gdx.gl.glEnable(GL20.GL_DEPTH_TEST);
        modelBatch.begin(camera);
        try {
            meshes.forEachMesh(drawMesh);
        } catch (RuntimeException | Error failure) {
            GraphicsDisposal.release(failure, modelBatch::end);
            throw failure;
        }
        modelBatch.end();
    }

    private void drawMesh(ChunkMesh chunk) {
        if (ChunkVisibility.visible(priorityFrustum, chunk.bounds(), frustumCulling)) {
            chunk.render(modelBatch);
            statistics.submit(chunk.vertexCount(), chunk.triangleCount());
        } else {
            statistics.culledMeshes++;
        }
    }

    @Override
    public void dispose() {
        if (disposed) {
            return;
        }
        disposed = true;
        Throwable failure = GraphicsDisposal.release(null, meshes);
        failure = GraphicsDisposal.release(failure, modelBatch);
        GraphicsDisposal.rethrow(GraphicsDisposal.release(failure, atlas));
    }
}
