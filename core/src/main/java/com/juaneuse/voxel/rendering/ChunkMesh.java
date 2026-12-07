package com.juaneuse.voxel.rendering;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.g3d.Environment;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.ModelBatch;
import com.badlogic.gdx.graphics.g3d.Renderable;
import com.badlogic.gdx.utils.Disposable;
import com.juaneuse.voxel.engine.mesh.MeshData;

import static com.juaneuse.voxel.engine.world.FiniteVoxelWorld.CHUNK_SIZE;

/** Owns one chunk's GPU buffers. Create, render and dispose on the rendering thread. */
final class ChunkMesh implements Disposable {
    private static final int VERTICES_PER_FACE = 4;

    private final Renderable renderable = new Renderable();
    private Mesh mesh;

    ChunkMesh(MeshData data, int x, int y, int z, Material material, Environment lighting) {
        renderable.material = material;
        renderable.environment = lighting;
        renderable.worldTransform.setToTranslation(x * CHUNK_SIZE, y * CHUNK_SIZE, z * CHUNK_SIZE);

        float[] vertices = addBlockColors(data);
        // Reserve vertex and index buffer storage now, before publishing the replacement.
        Mesh uploadedMesh = new Mesh(Mesh.VertexDataType.VertexBufferObjectSubData, true,
                data.vertexCount(), data.indices().length,
                VertexAttribute.Position(), VertexAttribute.Normal(), VertexAttribute.ColorPacked());
        try {
            uploadedMesh.setVertices(vertices);
            uploadedMesh.setIndices(data.indices());
            int error = Gdx.gl.glGetError();
            if (error != GL20.GL_NO_ERROR) {
                throw new IllegalStateException("OpenGL mesh allocation failed with error " + error);
            }
            renderable.meshPart.set("chunk", uploadedMesh, 0, data.indices().length, GL20.GL_TRIANGLES);
        } catch (RuntimeException | Error failure) {
            try {
                uploadedMesh.dispose();
            } catch (RuntimeException | Error cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
        mesh = uploadedMesh;
    }

    void render(ModelBatch batch) {
        batch.render(renderable);
    }

    @Override
    public void dispose() {
        if (mesh != null) {
            Mesh ownedMesh = mesh;
            mesh = null;
            renderable.meshPart.mesh = null;
            ownedMesh.dispose();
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
}
