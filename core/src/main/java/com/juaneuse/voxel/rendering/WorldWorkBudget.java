package com.juaneuse.voxel.rendering;

import java.util.function.LongSupplier;

import com.juaneuse.voxel.core.GameConfig;

/** A shared monotonic deadline for optional incremental work on the gameplay thread. */
public final class WorldWorkBudget {
    static final long ONE_MESH_ATTEMPT = -1;

    private final LongSupplier clock;
    private final long budgetNs;
    private long start;
    private long gameplayStart;
    private boolean meshFirst;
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
        meshFirst = false;
    }

    public boolean streamFirst(boolean safetyReady, boolean meshesPending, boolean relocating) {
        // Give meshing a turn even when the safety region repeatedly changes during movement.
        meshFirst = !relocating && meshesPending && (turn == 0 || (turn == 2 && safetyReady));
        return !meshFirst;
    }

    public void beginGameplay() {
        gameplayStart = clock.getAsLong();
    }

    public void endGameplay() {
        // Charge streaming and graphics work, excluding physics, input and camera updates.
        start += clock.getAsLong() - gameplayStart;
    }

    public long meshAllowanceNs() {
        // A reserved turn may start one indivisible operation even if mandatory cleanup used its budget.
        long remaining = remainingNs();
        return meshFirst && remaining == 0 ? ONE_MESH_ATTEMPT : remaining;
    }

    public long remainingNs() {
        return Math.max(0, budgetNs - (clock.getAsLong() - start));
    }
}
