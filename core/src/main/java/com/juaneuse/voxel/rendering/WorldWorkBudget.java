package com.juaneuse.voxel.rendering;

import java.util.function.LongSupplier;

import com.juaneuse.voxel.core.GameConfig;

/** A shared monotonic deadline for optional incremental work on the gameplay thread. */
public final class WorldWorkBudget {
    private final LongSupplier clock;
    private final long budgetNs;
    private long start;
    private int turn;

    public WorldWorkBudget() {
        this(System::nanoTime, GameConfig.GAMEPLAY_WORLD_BUDGET_NS);
    }

    WorldWorkBudget(LongSupplier clock, long budgetNs) {
        if (budgetNs <= 0) throw new IllegalArgumentException("Frame budget must be positive");
        this.clock = clock;
        this.budgetNs = budgetNs;
    }

    public void beginFrame() {
        start = clock.getAsLong();
        turn = (turn + 1) % 4;
    }

    public boolean streamFirst(boolean safetyReady, boolean meshesPending, boolean relocating) {
        // Give meshing a turn even when the safety region repeatedly changes during movement.
        return relocating || !meshesPending || (turn % 2 != 0 || (!safetyReady && turn == 2));
    }

    public long remainingNs() {
        return Math.max(0, budgetNs - (clock.getAsLong() - start));
    }
}
