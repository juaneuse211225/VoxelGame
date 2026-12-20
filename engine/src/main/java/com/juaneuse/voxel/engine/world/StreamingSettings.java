package com.juaneuse.voxel.engine.world;

/** Square region radii from 0 to 16 and operation limits from 1 to 64. */
public record StreamingSettings(int loadRadius, int retentionRadius, int safetyRadius,
                                int maxGenerationAttempts, int maxRemovalAttempts, long workBudgetNs) {
    public static final StreamingSettings DEFAULT = new StreamingSettings(4, 5, 1, 1, 2, 4_000_000L);
    private static final int MAX_RADIUS = 16;
    private static final int MAX_ATTEMPTS = 64;

    public StreamingSettings {
        if (safetyRadius < 0 || loadRadius < safetyRadius || retentionRadius < loadRadius
                || retentionRadius > MAX_RADIUS) {
            throw new IllegalArgumentException("Radii must satisfy 0 <= safety <= load <= retention <= 16");
        }
        if (maxGenerationAttempts < 1 || maxGenerationAttempts > MAX_ATTEMPTS
                || maxRemovalAttempts < 1 || maxRemovalAttempts > MAX_ATTEMPTS || workBudgetNs <= 0) {
            throw new IllegalArgumentException("Attempt limits must be between 1 and 64 and the budget must be positive");
        }
    }

    /** Hard resident limit, including during transitions. Edge clipping can reduce the steady-state count. */
    public int residentLimit() {
        int diameter = 2 * retentionRadius + 1;
        return diameter * diameter;
    }
}
