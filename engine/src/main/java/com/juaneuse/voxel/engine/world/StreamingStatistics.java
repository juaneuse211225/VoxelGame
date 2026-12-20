package com.juaneuse.voxel.engine.world;

/** Terrain residency and the latest streaming update. Before the first update the focus is null. */
public record StreamingStatistics(ChunkColumnPos focus, int targetColumns, int residentColumns,
                                  int missingTargetColumns, int pendingRemovals, boolean focusReady, boolean safetyReady,
                                  int generationAttempts, int generatedColumns, int generationFailures,
                                  int removalAttempts, int removedColumns, int removalFailures,
                                  long workDurationNs, int peakResidentColumns, long retainedEdits) {
    public boolean targetReady() {
        return focus != null && missingTargetColumns == 0;
    }
}
