package com.juaneuse.voxel.rendering;

import com.badlogic.gdx.Gdx;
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
    private final Renderable renderable = new Renderable();
    private Mesh mesh;

    ChunkMesh(MeshData data, int x, int y, int z, Material material, Environment lighting,
              BlockTextureAtlas atlas) {
        renderable.material = material;
        renderable.environment = lighting;
        renderable.worldTransform.setToTranslation(x * CHUNK_SIZE, y * CHUNK_SIZE, z * CHUNK_SIZE);

        float[] vertices = atlas.mapVertices(data);
        // Reserve vertex and index buffer storage now, before publishing the replacement.
        Mesh uploadedMesh = new Mesh(Mesh.VertexDataType.VertexBufferObjectSubData, true,
                data.vertexCount(), data.indices().length,
                VertexAttribute.Position(), VertexAttribute.Normal(), VertexAttribute.TexCoords(0));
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
}
