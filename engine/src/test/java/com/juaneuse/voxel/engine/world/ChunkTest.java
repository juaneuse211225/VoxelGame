package com.juaneuse.voxel.engine.world;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;

class ChunkTest {
    @Test
    void supportsAllBytesAndReturnsToLazyAirStorageWhenCleared() {
        var position = new ChunkPos(-2, 1, 3);
        var chunk = new Chunk(position);
        assertThat(chunk.position()).isEqualTo(position);
        assertThat(chunk.isEmpty()).isTrue();
        assertThat(chunk.getBlockId(15, 15, 15)).isZero();
        assertThat(chunk.setBlockId(0, 0, 0, (byte) 0)).isFalse();
        for (int i = 1; i <= 255; i++) {
            assertThat(chunk.setBlockId(i % 16, i / 16, 1, (byte) i)).isTrue();
        }
        for (int i = 1; i <= 255; i++) {
            assertThat(chunk.getBlockId(i % 16, i / 16, 1)).isEqualTo((byte) i);
            assertThat(chunk.setBlockId(i % 16, i / 16, 1, (byte) i)).isFalse();
            assertThat(chunk.setBlockId(i % 16, i / 16, 1, (byte) 0)).isTrue();
        }
        assertThat(chunk.isEmpty()).isTrue();
    }

    @Test
    void replacesCellsWithoutSharingMutableStorageBetweenChunks() {
        var first = new Chunk(new ChunkPos(-1, 0, 0));
        var second = new Chunk(first.position());
        first.setBlockId(15, 2, 4, (byte) 4);
        assertThat(first.setBlockId(15, 2, 4, (byte) 5)).isTrue();
        assertThat(first.getBlockId(15, 2, 4)).isEqualTo((byte) 5);
        assertThat(second.getBlockId(15, 2, 4)).isZero();
        assertThat(first.getBlockId(15, 2, 5)).isZero();
    }

    @Test
    void validatesAllAxesEvenWhenEmpty() {
        var chunk = new Chunk(new ChunkPos(0, 0, 0));
        assertThatThrownBy(() -> chunk.getBlockId(-1, 0, 0)).isInstanceOf(IndexOutOfBoundsException.class);
        assertThatThrownBy(() -> chunk.setBlockId(0, 16, 0, (byte) 0)).isInstanceOf(IndexOutOfBoundsException.class);
        assertThatThrownBy(() -> chunk.getBlockId(0, 0, -1)).isInstanceOf(IndexOutOfBoundsException.class);
    }
}
