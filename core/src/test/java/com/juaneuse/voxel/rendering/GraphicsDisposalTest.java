package com.juaneuse.voxel.rendering;

import java.util.ArrayList;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GraphicsDisposalTest {
    @Test
    void attemptsRemainingDisposalsAndRetainsBothErrors() {
        var first = new IllegalStateException("mesh");
        var second = new IllegalStateException("batch");
        var released = new ArrayList<String>();
        Throwable failure = GraphicsDisposal.release(null, () -> { throw first; });
        failure = GraphicsDisposal.release(failure, () -> { throw second; });
        Throwable result = GraphicsDisposal.release(failure, () -> released.add("atlas"));
        assertThat(released).containsExactly("atlas");
        assertThatThrownBy(() -> GraphicsDisposal.rethrow(result)).isSameAs(first);
        assertThat(result.getSuppressed()).containsExactly(second);
    }
}
