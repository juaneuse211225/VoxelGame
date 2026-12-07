package com.juaneuse.voxel.rendering;

import java.util.ArrayList;
import java.util.List;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.g3d.Environment;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.ModelBatch;
import com.badlogic.gdx.graphics.g3d.attributes.ColorAttribute;
import com.badlogic.gdx.graphics.g3d.environment.DirectionalLight;
import com.juaneuse.voxel.engine.mesh.ChunkMesher;
import com.juaneuse.voxel.engine.mesh.MeshData;
import com.juaneuse.voxel.engine.world.FiniteVoxelWorld;
import com.juaneuse.voxel.world.World;

public class WorldRenderer {
    private final Environment lighting = new Environment();
    private final Material material = new Material(ColorAttribute.createDiffuse(0.25f, 0.65f, 0.20f, 1f));
    private final List<ChunkMesh> chunks = new ArrayList<>();
    private final ModelBatch modelBatch = new ModelBatch();

    public WorldRenderer(World world) {
        try {
            lighting.set(new ColorAttribute(ColorAttribute.AmbientLight, 0.35f, 0.35f, 0.35f, 1f));
            lighting.add(new DirectionalLight().set(0.75f, 0.75f, 0.75f, -0.5f, -1f, -0.2f));
            FiniteVoxelWorld voxels = world.getVoxelWorld();
            for (int z = 0; z < voxels.getChunksZ(); z++) {
                for (int y = 0; y < voxels.getChunksY(); y++) {
                    for (int x = 0; x < voxels.getChunksX(); x++) {
                        uploadChunk(ChunkMesher.build(voxels, x, y, z), x, y, z);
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

    private void uploadChunk(MeshData data, int x, int y, int z) {
        if (data.indices().length == 0) {
            return;
        }
        ChunkMesh chunk = new ChunkMesh(data, x, y, z, material, lighting);
        try {
            chunks.add(chunk);
        } catch (RuntimeException | Error failure) {
            try {
                chunk.dispose();
            } catch (RuntimeException | Error cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }

    public void render(PerspectiveCamera camera) {
        Gdx.gl.glClearColor(0.53f, 0.75f, 0.92f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT);
        Gdx.gl.glEnable(GL20.GL_DEPTH_TEST);
        modelBatch.begin(camera);
        for (ChunkMesh chunk : chunks) {
            chunk.render(modelBatch);
        }
        modelBatch.end();
    }

    public void dispose() {
        try {
            for (ChunkMesh chunk : chunks) {
                chunk.dispose();
            }
            chunks.clear();
        } finally {
            modelBatch.dispose();
        }
    }
}
