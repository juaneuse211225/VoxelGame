package com.juaneuse.voxel.engine.mesh;

/** Chunk-local XYZ and normal XYZ per vertex, with unsigned 16-bit triangle indices. */
public record MeshData(float[] vertices, short[] indices) {
    public static final int FLOATS_PER_VERTEX = 6;
    static final MeshData EMPTY = new MeshData(new float[0], new short[0]);

    public int vertexCount() {
        return vertices.length / FLOATS_PER_VERTEX;
    }
}
