package com.juaneuse.voxel.rendering;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.g3d.Environment;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.ModelBatch;
import com.badlogic.gdx.graphics.g3d.attributes.ColorAttribute;
import com.badlogic.gdx.graphics.g3d.attributes.TextureAttribute;
import com.badlogic.gdx.graphics.g3d.environment.DirectionalLight;
import com.juaneuse.voxel.engine.mesh.ChunkMesher;
import com.juaneuse.voxel.engine.mesh.MeshData;
import com.juaneuse.voxel.engine.world.ChunkPos;
import com.juaneuse.voxel.engine.world.FiniteVoxelWorld;
import com.juaneuse.voxel.world.World;

public class WorldRenderer {
    private final Environment lighting = new Environment();
    private final BlockTextureAtlas atlas;
    private final Material material;
    private final Map<ChunkPos, ChunkMesh> chunks = new HashMap<>();
    private final Set<ChunkPos> failedChunks = new HashSet<>();
    private final ModelBatch modelBatch;
    private final FiniteVoxelWorld voxels;

    public WorldRenderer(World world) {
        voxels = world.getVoxelWorld();
        atlas = new BlockTextureAtlas();
        try {
            material = new Material(TextureAttribute.createDiffuse(atlas.texture()));
            modelBatch = new ModelBatch();
        } catch (RuntimeException | Error failure) {
            try {
                atlas.dispose();
            } catch (RuntimeException | Error cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
        try {
            lighting.set(new ColorAttribute(ColorAttribute.AmbientLight, 0.35f, 0.35f, 0.35f, 1f));
            lighting.add(new DirectionalLight().set(0.75f, 0.75f, 0.75f, -0.5f, -1f, -0.2f));
            for (int z = 0; z < voxels.getChunksZ(); z++) {
                for (int y = 0; y < voxels.getChunksY(); y++) {
                    for (int x = 0; x < voxels.getChunksX(); x++) {
                        rebuildChunk(new ChunkPos(x, y, z));
                    }
                }
            }
        } catch (RuntimeException | Error failure) {
            try {
                dispose();
            } catch (RuntimeException | Error cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }

    private void rebuildChunk(ChunkPos position) {
        MeshData data = ChunkMesher.build(voxels, position.x(), position.y(), position.z());
        ChunkMesh previous;
        if (data.indices().length == 0) {
            previous = chunks.remove(position);
        } else {
            ChunkMesh replacement = new ChunkMesh(data, position.x(), position.y(), position.z(), material, lighting, atlas);
            try {
                previous = chunks.put(position, replacement);
            } catch (RuntimeException | Error failure) {
                try {
                    replacement.dispose();
                } catch (RuntimeException | Error cleanupFailure) {
                    failure.addSuppressed(cleanupFailure);
                }
                throw failure;
            }
        }
        voxels.acknowledgeChunk(position);
        if (previous != null) {
            previous.dispose();
        }
    }

    private void rebuildDirtyChunks() {
        for (ChunkPos position : voxels.getDirtyChunks()) {
            try {
                rebuildChunk(position);
                failedChunks.remove(position);
                Gdx.app.debug("WorldRenderer", "Rebuilt chunk " + position);
            } catch (RuntimeException | OutOfMemoryError failure) {
                if (failedChunks.add(position)) {
                    Gdx.app.error("WorldRenderer", "Could not rebuild chunk " + position, failure);
                }
            }
        }
    }

    public void render(PerspectiveCamera camera) {
        rebuildDirtyChunks();
        Gdx.gl.glClearColor(0.53f, 0.75f, 0.92f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT);
        Gdx.gl.glEnable(GL20.GL_DEPTH_TEST);
        modelBatch.begin(camera);
        for (ChunkMesh chunk : chunks.values()) {
            chunk.render(modelBatch);
        }
        modelBatch.end();
    }

    public void dispose() {
        try {
            for (ChunkMesh chunk : chunks.values()) {
                chunk.dispose();
            }
            chunks.clear();
        } finally {
            try {
                modelBatch.dispose();
            } finally {
                atlas.dispose();
            }
        }
    }
}
