package com.juaneuse.voxel.engine.physics;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class AabbTest {
    private final Aabb unit = new Aabb(0, 0, 0, 1, 1, 1);

    @ParameterizedTest
    @CsvSource({"1,0,0,false", "1,1,0,false", "1,1,1,false", "-1,0,0,false",
            "0,2,0,false", "0.9999999999999999,0,0,true", "0.5,-0.5,0.5,true"})
    void intersectionRequiresStrictOverlapOnEveryAxis(double dx, double dy, double dz, boolean expected) {
        Aabb moved = unit.translated(dx, dy, dz);

        assertThat(unit.intersects(moved)).isEqualTo(expected);
        assertThat(moved.intersects(unit)).isEqualTo(expected);
    }

    @Test
    void containedBoxIntersectsAndTranslationMovesBothCorners() {
        Aabb inside = new Aabb(.25, .25, .25, .75, .75, .75);
        assertThat(unit.intersects(inside)).isTrue();
        assertThat(inside.intersects(unit)).isTrue();
        assertThat(inside.translated(-3, 4, 2)).isEqualTo(new Aabb(-2.75, 4.25, 2.25, -2.25, 4.75, 2.75));
    }

    @ParameterizedTest
    @CsvSource({"1,0,0,1,1,1", "0,2,0,1,1,1", "0,0,1,1,1,0", "NaN,0,0,1,1,1",
            "0,-Infinity,0,1,1,1", "0,0,0,1,1,Infinity", "-1e308,0,0,1e308,1,1"})
    void rejectsInvalidExtents(double x, double y, double z, double endX, double endY, double endZ) {
        assertThatIllegalArgumentException().isThrownBy(() -> new Aabb(x, y, z, endX, endY, endZ));
    }
}
