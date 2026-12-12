package com.juaneuse.voxel.rendering;

import java.util.ArrayDeque;
import java.util.List;

import com.badlogic.gdx.graphics.GL20;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ChunkMeshTest {
    @Test
    void drainsPreviousErrorsSeparatelyFromTheCurrentUpload() {
        var errors = new ArrayDeque<>(List.of(GL20.GL_INVALID_ENUM, GL20.GL_INVALID_VALUE, GL20.GL_NO_ERROR));
        assertThat(ChunkMesh.drainErrors(errors::remove)).isEqualTo(GL20.GL_INVALID_ENUM);
        assertThat(errors).isEmpty();
        errors.add(GL20.GL_NO_ERROR);
        assertThat(ChunkMesh.drainErrors(errors::remove)).isEqualTo(GL20.GL_NO_ERROR);
        errors.addAll(List.of(GL20.GL_OUT_OF_MEMORY, GL20.GL_NO_ERROR));
        assertThat(ChunkMesh.drainErrors(errors::remove)).isEqualTo(GL20.GL_OUT_OF_MEMORY);
    }
}
