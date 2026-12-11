package com.juaneuse.voxel.engine.world;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.*;

class ChunkCoordinatesTest {
    @ParameterizedTest
    @CsvSource({"-33,-3,15", "-32,-2,0", "-17,-2,15", "-16,-1,0", "-1,-1,15", "0,0,0",
            "15,0,15", "16,1,0", "31,1,15", "32,2,0", "-2147483648,-134217728,0",
            "2147483647,134217727,15"})
    void roundTripsGlobalCoordinates(int global, int chunk, int local) {
        assertThat(ChunkCoordinates.chunk(global)).isEqualTo(chunk);
        assertThat(ChunkCoordinates.local(global)).isEqualTo(local);
        assertThat(ChunkCoordinates.global(chunk, local)).isEqualTo(global);
    }

    @Test
    void rejectsInvalidLocalsAndOverflow() {
        assertThatThrownBy(() -> ChunkCoordinates.global(0, -1)).isInstanceOf(IndexOutOfBoundsException.class);
        assertThatThrownBy(() -> ChunkCoordinates.global(0, 16)).isInstanceOf(IndexOutOfBoundsException.class);
        assertThatThrownBy(() -> ChunkCoordinates.global(134217728, 0)).isInstanceOf(ArithmeticException.class);
        assertThatThrownBy(() -> ChunkCoordinates.global(-134217729, 15)).isInstanceOf(ArithmeticException.class);
    }
}
