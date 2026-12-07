package com.juaneuse.voxel.rendering;

import java.util.ArrayList;
import java.util.List;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.g3d.Environment;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.ModelBatch;
import com.badlogic.gdx.graphics.g3d.Renderable;
import com.badlogic.gdx.graphics.g3d.attributes.ColorAttribute;
import com.badlogic.gdx.graphics.g3d.environment.DirectionalLight;
import com.juaneuse.voxel.engine.mesh.ChunkMesher;
import com.juaneuse.voxel.engine.mesh.MeshData;
import com.juaneuse.voxel.engine.world.FiniteVoxelWorld;
import com.juaneuse.voxel.world.World;

public class WorldRenderer {
    private static final int VERTICES_PER_FACE = 4;
    private final ModelBatch modelBatch = new ModelBatch();
    private final Environment lighting = new Environment();
    private final Material material = new Material(ColorAttribute.createDiffuse(0.25f, 0.65f, 0.20f, 1f));
    private final List<Renderable> chunks = new ArrayList<>();

    public WorldRenderer(World world) {
        lighting.set(new ColorAttribute(ColorAttribute.AmbientLight, 0.35f, 0.35f, 0.35f, 1f));
        lighting.add(new DirectionalLight().set(0.75f, 0.75f, 0.75f, -0.5f, -1f, -0.2f));
        FiniteVoxelWorld voxels = world.getVoxelWorld();
        try {
            for (int z = 0; z < voxels.getChunksZ(); z++) {
                for (int y = 0; y < voxels.getChunksY(); y++) {
                    for (int x = 0; x < voxels.getChunksX(); x++) {
                        uploadChunk(ChunkMesher.build(voxels, x, y, z), x, y, z);
                    }
                }
            }
        } catch (RuntimeException | Error failure) {
            dispose();
            throw failure;
        }
    }

    private void uploadChunk(MeshData data, int x, int y, int z) {
        if (data.indices().length == 0) {
            return;
        }
        Mesh mesh = new Mesh(true, data.vertexCount(), data.indices().length,
                VertexAttribute.Position(), VertexAttribute.Normal(), VertexAttribute.ColorPacked());
        try {
            mesh.setVertices(addBlockColors(data));
            mesh.setIndices(data.indices());
            Renderable chunk = new Renderable();
            chunk.environment = lighting;
            chunk.material = material;
            chunk.meshPart.set("chunk", mesh, 0, data.indices().length, GL20.GL_TRIANGLES);
            int size = FiniteVoxelWorld.CHUNK_SIZE;
            chunk.worldTransform.setToTranslation(x * size, y * size, z * size);
            chunks.add(chunk);
        } catch (RuntimeException | Error failure) {
            mesh.dispose();
            throw failure;
        }
    }

    private static float[] addBlockColors(MeshData data) {
        int stride = MeshData.FLOATS_PER_VERTEX;
        float[] geometry = data.vertices();
        float[] colored = new float[data.vertexCount() * (stride + 1)];
        for (int face = 0; face < geometry.length; face += VERTICES_PER_FACE * stride) {
            // The first and third corners are opposite. Move their midpoint half a block inward.
            int opposite = face + 2 * stride;
            int blockX = (int) ((geometry[face] + geometry[opposite] - geometry[face + 3]) * 0.5f);
            int blockY = (int) ((geometry[face + 1] + geometry[opposite + 1] - geometry[face + 4]) * 0.5f);
            int blockZ = (int) ((geometry[face + 2] + geometry[opposite + 2] - geometry[face + 5]) * 0.5f);
            float shade = ((blockX + blockY + blockZ) & 1) == 0 ? 1f : 0.82f;
            float color = Color.toFloatBits(shade, shade, shade, 1f);
            for (int corner = 0; corner < VERTICES_PER_FACE; corner++) {
                int source = face + corner * stride;
                int target = source / stride * (stride + 1);
                System.arraycopy(geometry, source, colored, target, stride);
                colored[target + stride] = color;
            }
        }
        return colored;
    }

    public void render(PerspectiveCamera camera) {
        Gdx.gl.glClearColor(0.53f, 0.75f, 0.92f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT);
        Gdx.gl.glEnable(GL20.GL_DEPTH_TEST);
        modelBatch.begin(camera);
        for (Renderable chunk : chunks) {
            modelBatch.render(chunk);
        }
        modelBatch.end();
    }

    public void dispose() {
        modelBatch.dispose();
        for (Renderable chunk : chunks) {
            chunk.meshPart.mesh.dispose();
        }
        chunks.clear();
    }
}
