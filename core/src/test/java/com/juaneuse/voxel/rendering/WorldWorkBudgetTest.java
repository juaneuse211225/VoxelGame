package com.juaneuse.voxel.rendering;

import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WorldWorkBudgetTest {
    @Test
    void sharesElapsedTimeAndReservesMeshTurnsEvenWhenTerrainIsBehind() {
        var clock = new AtomicLong();
        var budget = new WorldWorkBudget(clock::get, 100);
        budget.beginFrame();
        assertThat(budget.streamFirst(false, true, false)).isTrue();
        clock.addAndGet(65);
        assertThat(budget.remainingNs()).isEqualTo(35);
        clock.addAndGet(45);
        assertThat(budget.remainingNs()).isZero();
        budget.beginFrame();
        assertThat(budget.streamFirst(true, true, false)).isFalse();
        assertThat(budget.remainingNs()).isEqualTo(100);
        budget.beginFrame();
        budget.beginFrame();
        assertThat(budget.streamFirst(false, true, false)).isFalse();
        assertThat(budget.streamFirst(false, true, true)).isTrue();
        assertThat(budget.streamFirst(false, false, false)).isTrue();
    }
}
