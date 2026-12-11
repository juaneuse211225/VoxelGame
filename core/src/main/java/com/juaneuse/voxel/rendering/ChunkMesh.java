package com.juaneuse.voxel.rendering;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.g3d.Environment;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.ModelBatch;
import com.badlogic.gdx.graphics.g3d.Renderable;
import com.badlogic.gdx.graphics.glutils.IndexBufferObjectSubData;
import com.badlogic.gdx.graphics.glutils.VertexBufferObjectSubData;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.Disposable;
import com.juaneuse.voxel.engine.mesh.MeshData;
import com.juaneuse.voxel.engine.world.ChunkPos;
import com.juaneuse.voxel.engine.world.VoxelBounds;

import static com.juaneuse.voxel.engine.world.ChunkCoordinates.global;

/** Owns one chunk's GPU buffers. Create, render and dispose on the rendering thread. */
final class ChunkMesh implements Disposable {
    // Skip binding vertex attributes while forcing the upload, before a shader is selected.
    private static final int[] UPLOAD_ONLY = {-1, -1, -1};
    private final Renderable renderable = new Renderable();
    private final BoundingBox bounds;
    private final int vertexCount;
    private final int triangleCount;
    private Mesh mesh;

    ChunkMesh(MeshData data, ChunkPos position, VoxelBounds world, Material material, Environment lighting,
              BlockTextureAtlas atlas) {
        vertexCount = data.vertexCount();
        triangleCount = data.indices().length / 3;
        bounds = ChunkVisibility.bounds(position, world, new BoundingBox());
        renderable.material = material;
        renderable.environment = lighting;
        renderable.worldTransform.setToTranslation(global(position.x(), 0), global(position.y(), 0), global(position.z(), 0));

        mesh = upload(data, atlas.mapVertices(data));
        renderable.meshPart.set("chunk", mesh, 0, data.indices().length, GL20.GL_TRIANGLES);
    }

    private static Mesh upload(MeshData data, float[] mappedVertices) {
        VertexBufferObjectSubData vertices = null;
        IndexBufferObjectSubData indices = null;
        try {
            vertices = new VertexBufferObjectSubData(true, data.vertexCount(),
                    VertexAttribute.Position(), VertexAttribute.Normal(), VertexAttribute.TexCoords(0));
            indices = new IndexBufferObjectSubData(true, data.indices().length);
            vertices.setVertices(mappedVertices, 0, mappedVertices.length);
            indices.setIndices(data.indices(), 0, data.indices().length);
            try {
                vertices.bind(null, UPLOAD_ONLY);
                indices.bind();
            } finally {
                try {
                    indices.unbind();
                } finally {
                    vertices.unbind(null, UPLOAD_ONLY);
                }
            }

            int error = Gdx.gl.glGetError();
            if (error != GL20.GL_NO_ERROR) {
                throw new IllegalStateException("OpenGL mesh upload failed with error " + error);
            }
            return new UploadedMesh(vertices, indices);
        } catch (RuntimeException | Error failure) {
            GraphicsDisposal.release(GraphicsDisposal.release(failure, indices), vertices);
            throw failure;
        }
    }

    /** Transfers the validated buffers to a managed LibGDX mesh. */
    private static final class UploadedMesh extends Mesh {
        UploadedMesh(VertexBufferObjectSubData vertices, IndexBufferObjectSubData indices) {
            super(vertices, indices, false);
        }
    }

    BoundingBox bounds() {
        return bounds;
    }

    int vertexCount() { return vertexCount; }

    int triangleCount() { return triangleCount; }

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
