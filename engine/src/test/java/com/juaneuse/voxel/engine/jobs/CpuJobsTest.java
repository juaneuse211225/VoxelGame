package com.juaneuse.voxel.engine.jobs;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static com.juaneuse.voxel.engine.jobs.CpuJobs.Kind.*;

class CpuJobsTest {
    static void until(BooleanSupplier condition) {
        long start = System.nanoTime();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() - start > TimeUnit.SECONDS.toNanos(5)) throw new AssertionError("Timed out");
            Thread.yield();
        }
    }

    private static void awaitTermination(CpuJobs pool) {
        try {
            assertThat(pool.awaitTermination(5,TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException interrupted) { throw new AssertionError(interrupted); }
    }

    private static void await(CountDownLatch gate) {
        try {
            if (!gate.await(5, TimeUnit.SECONDS)) throw new AssertionError("Latch timed out");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    @Test void queuedPriorityChangesPreserveIdentityAndSeparateOverlappingSessionMetrics() {
        var gate = new CountDownLatch(1);
        try (var pool = new CpuJobs(1, 8, 16)) {
            var old = pool.newScope();
            var current = pool.newScope();
            var running = old.submit(MESH, 0, () -> { await(gate); return 0; });
            until(() -> old.statistics().running() == 1);
            assertThat(running.reprioritize(3)).isFalse();
            var order = Collections.synchronizedList(new ArrayList<Integer>());
            var first = current.submit(TERRAIN, 1, () -> order.add(1));
            var promoted = current.submit(TERRAIN, 3, () -> order.add(2));
            assertThat(promoted.reprioritize(0)).isTrue();
            gate.countDown();
            until(first::ready);
            assertThat(order).containsExactly(2, 1);
            assertThat(promoted.reprioritize(4)).isFalse();
            assertThat(current.statistics().completed()).isEqualTo(2);
            assertThat(current.statistics().meshNs()).isZero();
            assertThat(old.statistics().meshNs()).isPositive();
            assertThat(current.statistics().terrainNs()).isEqualTo(pool.statistics().terrainNs());
            first.take();
            promoted.take();
            assertThat(current.statistics().completed()).isZero();
        } finally { gate.countDown(); }
    }

    @Test void boundsCompletedResultsAndMakesCancellationIdempotent() {
        assertThatThrownBy(() -> new CpuJobs(5, 16, 32)).isInstanceOf(IllegalArgumentException.class);
        var pool = new CpuJobs(2, 2, 2);
        try {
            var a = pool.submit(TERRAIN, 0, () -> Thread.currentThread().getName());
            var b = pool.submit(MESH, 1, () -> 42);
            until(() -> a.ready() && b.ready());
            assertThat(pool.statistics().completed()).isEqualTo(2);
            assertThat(pool.submit(TERRAIN, 1, () -> 1)).isNull();
            assertThat(a.take()).startsWith("Stratawild-CPU");
            b.cancel();
            b.cancel();
            assertThat(pool.statistics().cancelled()).isOne();
            assertThat(pool.available(MESH)).isTrue();
        } finally { pool.close(); }
        awaitTermination(pool);
    }

    @Test void servesOldestEveryFourthDispatchAndSupportsRunningCancellation() {
        var gate = new CountDownLatch(1);
        var pool = new CpuJobs(1, 16, 32);
        try {
            var first = pool.submit(TERRAIN, 0, () -> { await(gate); return 0; });
            until(() -> pool.statistics().running() == 1);
            List<Integer> order = Collections.synchronizedList(new ArrayList<>());
            var old = pool.submit(MESH, 4, () -> order.add(4));
            for (int i = 0; i < 4; i++) pool.submit(TERRAIN, 0, () -> order.add(0));
            first.cancel();
            until(old::ready);
            assertThat(order.indexOf(4)).isEqualTo(2);
            assertThat(pool.statistics().peak()).isEqualTo(6);
        } finally { gate.countDown(); pool.close(); }
        awaitTermination(pool);
    }

    @Test void runningCancellationKeepsItsSlotUntilNonCooperativeWorkExits() {
        var pool = new CpuJobs(1, 2, 2);
        var interrupted = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try {
            var result = pool.submit(MESH, 1, () -> {
                try {
                    release.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException cancellation) {
                    interrupted.countDown();
                    await(release);
                }
                return 42;
            });
            until(() -> pool.statistics().running() == 1);
            result.cancel();
            await(interrupted);
            assertThat(pool.submit(MESH, 1, () -> 43)).isNull();
            assertThat(result.ready()).isFalse();
            release.countDown();
            until(() -> pool.available(MESH));
            assertThat(pool.statistics().completed()).isZero();
            assertThat(pool.statistics().cancelled()).isOne();
        } finally {
            release.countDown();
            pool.close();
        }
        awaitTermination(pool);
        assertThat(pool.submit(MESH, 1, () -> 44)).isNull();
    }

    @Test void exposesRecoverableAndFatalFailures() {
        var pool = new CpuJobs(1, 2, 4);
        try {
            var bad = pool.submit(TERRAIN, 0, () -> { throw new IllegalArgumentException(); });
            until(bad::ready);
            assertThatThrownBy(bad::take).isInstanceOf(IllegalArgumentException.class);
            pool.submit(MESH, 1, () -> { throw new OutOfMemoryError("fixture"); });
            until(() -> pool.statistics().failed() == 2);
            assertThatThrownBy(pool::checkHealth).isInstanceOf(OutOfMemoryError.class);
        } finally { pool.close(); }
        awaitTermination(pool);
    }
}
