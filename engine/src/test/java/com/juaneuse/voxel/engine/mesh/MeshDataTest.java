package com.juaneuse.voxel.engine.mesh;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class MeshDataTest {
    @ParameterizedTest
    @ValueSource(ints = {0, 1, 4})
    void countsVerticesFromPositionNormalAndUvComponents(int vertexCount) {
        MeshData mesh = new MeshData(new float[vertexCount * 8], new short[0], new String[0]);

        assertThat(MeshData.FLOATS_PER_VERTEX).isEqualTo(8);
        assertThat(mesh.vertexCount()).isEqualTo(vertexCount);
    }
}
