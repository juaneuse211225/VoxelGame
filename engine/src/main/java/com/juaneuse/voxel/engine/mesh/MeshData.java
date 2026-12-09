package com.juaneuse.voxel.engine.mesh;

/** Chunk-local position XYZ, normal XYZ and local UV, with unsigned 16-bit triangle indices.
 * Face texture identifiers follow the order of the four-vertex quads.
 */
public record MeshData(float[] vertices, short[] indices, String[] faceTextures) {
    public static final int UV_OFFSET = 6;
    public static final int FLOATS_PER_VERTEX = 8;
    public static final int VERTICES_PER_FACE = 4;
    static final MeshData EMPTY = new MeshData(new float[0], new short[0], new String[0]);

    public int vertexCount() {
        return vertices.length / FLOATS_PER_VERTEX;
    }
}
