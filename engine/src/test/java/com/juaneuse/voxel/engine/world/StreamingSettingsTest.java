package com.juaneuse.voxel.engine.world;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StreamingSettingsTest {
    @Test
    void referenceSettingsUseTheConservativeLimits() {
        assertThat(StreamingSettings.DEFAULT).isEqualTo(new StreamingSettings(4, 5, 1, 1, 2, 4_000_000));
        assertThat(StreamingSettings.DEFAULT.residentLimit()).isEqualTo(121);
        assertThat(new StreamingSettings(16, 16, 16, 64, 64, Long.MAX_VALUE).residentLimit()).isEqualTo(1089);
    }

    @ParameterizedTest
    @CsvSource({
        "-1,0,0,1,1,1", "1,0,0,1,1,1", "1,1,-1,1,1,1", "1,1,2,1,1,1",
        "1,17,1,1,1,1", "1,2147483647,1,1,1,1", "1,1,1,0,1,1", "1,1,1,65,1,1",
        "1,1,1,1,-1,1", "1,1,1,1,65,1", "1,1,1,1,1,0", "1,1,1,1,1,-1"
    })
    void rejectsInvalidLimits(int load, int retain, int safety, int generation, int removal, long budget) {
        assertThatThrownBy(() -> new StreamingSettings(load, retain, safety, generation, removal, budget))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
