package com.juaneuse.voxel.engine.world;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ChunkColumnPosTest {
    @ParameterizedTest
    @CsvSource({
        "-33,-3,15", "-32,-2,0", "-17,-2,15", "-16,-1,0", "-1,-1,15",
        "0,0,0", "15,0,15", "16,1,0", "31,1,15", "32,2,0",
        "-2147483648,-134217728,0", "2147483647,134217727,15"
    })
    void roundTripsGlobalCoordinatesOnBothAxes(int block, int chunk, int local) {
        var position = ChunkColumnPos.fromBlock(block, block);
        assertThat(position).isEqualTo(new ChunkColumnPos(chunk, chunk));
        assertThat(position.originX() + local).isEqualTo(block);
        assertThat(position.originZ() + local).isEqualTo(block);
        assertThat(ChunkCoordinates.local(block)).isEqualTo(local);
    }

    @Test
    void keepsAxesIndependentAndRejectsBothOverflowDirections() {
        var position = ChunkColumnPos.fromBlock(-33, 32);
        assertThat(position).isEqualTo(new ChunkColumnPos(-3, 2))
                .hasSameHashCodeAs(new ChunkColumnPos(-3, 2))
                .isNotEqualTo(new ChunkColumnPos(2, -3));
        assertThatThrownBy(() -> new ChunkColumnPos(-134217729, 0)).isInstanceOf(ArithmeticException.class);
        assertThatThrownBy(() -> new ChunkColumnPos(0, 134217728)).isInstanceOf(ArithmeticException.class);
    }
}
