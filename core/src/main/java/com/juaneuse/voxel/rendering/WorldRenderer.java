package com.juaneuse.voxel.rendering;

import java.util.HashMap;
import java.util.Map;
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
import com.badlogic.gdx.utils.Disposable;
import com.juaneuse.voxel.core.GameConfig;
import com.juaneuse.voxel.engine.mesh.ChunkMesher;
import com.juaneuse.voxel.engine.mesh.MeshData;
import com.juaneuse.voxel.engine.world.ChunkPos;
import com.juaneuse.voxel.engine.world.FiniteVoxelWorld;
import com.juaneuse.voxel.world.World;

public class WorldRenderer implements Disposable {
    private final Environment lighting = new Environment();
    private final BlockTextureAtlas atlas;
    private final Material material;
    private final Map<ChunkPos, ChunkMesh> chunks = new HashMap<>();
    private final ChunkRebuildQueue rebuilds;
    private final RenderStatistics statistics = new RenderStatistics(
            GameConfig.USE_COLLISION_TEST_WORLD ? null : GameConfig.WORLD_SEED);
    private final ModelBatch modelBatch;
    private final FiniteVoxelWorld voxels;
    private final BoundingBox priorityBounds = new BoundingBox();
    private final Predicate<ChunkPos> visibleForPriority = this::visibleForPriority;
    private Frustum priorityFrustum;
    private boolean disposed;
    private boolean frustumCulling = GameConfig.CHUNK_FRUSTUM_CULLING;

    public WorldRenderer(World world) {
        this(world, GameConfig.MAX_MESH_REBUILDS_PER_FRAME, GameConfig.MESH_REBUILD_BUDGET_NS);
    }

    WorldRenderer(World world, int maxRebuilds, long rebuildBudgetNs) {
        voxels = world.getVoxelWorld();
        rebuilds = new ChunkRebuildQueue(voxels, maxRebuilds, rebuildBudgetNs, System::nanoTime, this::rebuildChunk,
                (position, failure) -> Gdx.app.error("WorldRenderer", "Could not rebuild chunk " + position, failure));
        atlas = new BlockTextureAtlas();
        try {
            material = new Material(TextureAttribute.createDiffuse(atlas.texture()));
            modelBatch = new ModelBatch();
        } catch (RuntimeException | Error failure) {
            GraphicsDisposal.release(failure, atlas);
            throw failure;
        }
        try {
            lighting.set(new ColorAttribute(ColorAttribute.AmbientLight, 0.35f, 0.35f, 0.35f, 1f));
            lighting.add(new DirectionalLight().set(0.75f, 0.75f, 0.75f, -0.5f, -1f, -0.2f));
            for (int z = 0; z < voxels.getChunksZ(); z++) {
                for (int y = 0; y < voxels.getChunksY(); y++) {
                    for (int x = 0; x < voxels.getChunksX(); x++) {
                        ChunkPos position = new ChunkPos(x, y, z);
                        rebuildChunk(position);
                        voxels.acknowledgeChunk(position);
                    }
                }
            }
        } catch (RuntimeException | Error failure) {
            GraphicsDisposal.release(failure, this);
            throw failure;
        }
    }

    private void rebuildChunk(ChunkPos position) {
        MeshData data = ChunkMesher.build(voxels, position.x(), position.y(), position.z());
        ChunkMesh previous;
        if (data.indices().length == 0) {
            previous = chunks.remove(position);
        } else {
            ChunkMesh replacement = new ChunkMesh(data, position, voxels.bounds(), material, lighting, atlas);
            try {
                previous = chunks.put(position, replacement);
            } catch (RuntimeException | Error failure) {
                GraphicsDisposal.release(failure, replacement);
                throw failure;
            }
        }
        if (previous != null) {
            try {
                previous.dispose();
            } catch (RuntimeException | OutOfMemoryError failure) {
                Gdx.app.error("WorldRenderer", "Could not dispose previous chunk mesh " + position, failure);
            }
        }
    }

    public void setFrustumCulling(boolean enabled) {
        frustumCulling = enabled;
    }

    private boolean visibleForPriority(ChunkPos position) {
        if (!frustumCulling) {
            return true;
        }
        ChunkMesh mesh = chunks.get(position);
        BoundingBox bounds = mesh == null
                ? ChunkVisibility.bounds(position, voxels.bounds(), priorityBounds) : mesh.bounds();
        return ChunkVisibility.visible(priorityFrustum, bounds, true);
    }

    public RenderStatistics statistics() {
        return statistics;
    }

    /** The caller supplies a camera whose matrices and frustum have been updated. */
    public void render(PerspectiveCamera camera, double playerX, double playerY, double playerZ, float frameSeconds) {
        statistics.beginFrame(frameSeconds, Gdx.graphics.getFramesPerSecond(), playerX, playerY, playerZ);
        priorityFrustum = camera.frustum;
        rebuilds.runFrame(playerX, playerY, playerZ, visibleForPriority);
        statistics.recordWorld(voxels, chunks.size(), rebuilds);
        statistics.sampleHeap(System.nanoTime());
        Gdx.gl.glClearColor(0.53f, 0.75f, 0.92f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT);
        Gdx.gl.glEnable(GL20.GL_DEPTH_TEST);
        modelBatch.begin(camera);
        try {
            for (ChunkMesh chunk : chunks.values()) {
                if (ChunkVisibility.visible(camera.frustum, chunk.bounds(), frustumCulling)) {
                    chunk.render(modelBatch);
                    statistics.submit(chunk.vertexCount(), chunk.triangleCount());
                } else {
                    statistics.culledMeshes++;
                }
            }
        } finally {
            modelBatch.end();
        }
    }

    @Override
    public void dispose() {
        if (disposed) {
            return;
        }
        disposed = true;
        Throwable failure = null;
        for (ChunkMesh chunk : chunks.values()) {
            failure = GraphicsDisposal.release(failure, chunk);
        }
        chunks.clear();
        failure = GraphicsDisposal.release(failure, modelBatch);
        GraphicsDisposal.rethrow(GraphicsDisposal.release(failure, atlas));
    }
}
