package com.juaneuse.voxel.engine.world;

/**
 * Operation counts and workDurationNs cover the latest owner update. A completed generation
 * is a successful result consumed by the owner; cancelled requests may never reach this stage.
 * Session timing totals include failed attempts and survive idle updates. Residency is instantaneous.
 */
public record StreamingStatistics(ChunkColumnPos focus, int targetColumns, int residentColumns,
                                  int missingTargetColumns, int pendingRemovals, boolean focusReady, boolean safetyReady,
                                  int acceptedRequests, int completedGenerations, int generationFailures,
                                  int installAttempts, int installedColumns, int installFailures, int cancelledRequests,
                                  int removalAttempts, int removedColumns, int removalFailures,
                                  long workDurationNs, int peakResidentColumns, long retainedEdits, long sessionInstallationNs, long sessionSynchronousGenerationNs) {
    public boolean targetReady() {
        return focus != null && missingTargetColumns == 0;
    }
}
