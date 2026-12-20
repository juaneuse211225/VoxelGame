package com.juaneuse.voxel.rendering;

import java.util.concurrent.atomic.AtomicLong;

import com.juaneuse.voxel.engine.world.FiniteVoxelWorld;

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
    @Test
    void expensiveGameplayCannotStarveMeshingAndMandatoryOverrunsPermitOneAttemptOnly() {
        var clock = new AtomicLong();
        var budget = new WorldWorkBudget(clock::get, 100);
        var world = new FiniteVoxelWorld(128, 16, 16);
        for (int x = 1; x < 128; x += 16) world.setBlockId(x, 1, 1, (byte) 1);
        var queue = new ChunkRebuildQueue(world, 2, 100, clock::get, position -> {}, (position, failure) -> {});
        for (int frame = 0; frame < 8; frame++) {
            budget.beginFrame();
            boolean streamFirst = budget.streamFirst(true, true, false);
            budget.beginGameplay();
            clock.addAndGet(125);
            budget.endGameplay();
            assertThat(budget.remainingNs()).isEqualTo(100);
            clock.addAndGet(120);
            queue.runFrame(0, 0, 0, position -> true, budget.meshAllowanceNs());
            assertThat(queue.attempts()).isEqualTo(streamFirst ? 0 : 1);
        }
        assertThat(world.getDirtyChunkCount()).isEqualTo(4);
    }
}
