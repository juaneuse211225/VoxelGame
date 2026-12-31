package com.juaneuse.voxel.engine.jobs;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/** A small application-owned pool. Handles are consumed or cancelled by their submitting session. */
public final class CpuJobs implements AutoCloseable {
    public enum Kind { TERRAIN, MESH }
    private final List<Handle<?>> admitted = new ArrayList<>();
    private final List<Handle<?>> queue = new ArrayList<>();
    private final Thread[] workers;
    private final int queueLimit, capacity;
    private boolean closed;
    private int turn, running, peak;
    private long sequence, rejected, cancelled, failures, waitNs, executionNs;
    private long terrainNs, meshNs, terrainFinished, meshFinished;
    private volatile Error fatal;

    public CpuJobs(int count, int queueLimit, int capacity) {
        if (count < 1 || count > 4 || queueLimit < 2 || capacity < queueLimit) {
            throw new IllegalArgumentException("Invalid CPU pool limits");
        }
        this.capacity = capacity;
        this.queueLimit = queueLimit;
        workers = new Thread[count];
        try {
            for (int i = 0; i < count; i++) {
                workers[i] = new Thread(this::work, "Stratawild-CPU-" + (i + 1));
                workers[i].setDaemon(true);
                workers[i].start();
            }
        } catch (RuntimeException | Error failure) {
            close();
            throw failure;
        }
    }

    public final class Handle<T> {
        public final long id;
        private final Kind kind;
        private int priority;
        private final Scope scope;
        private final long submitted = System.nanoTime();
        private Supplier<T> task;
        private T value;
        private Throwable failure;
        private Thread worker;
        private volatile boolean started;
        private boolean done, discarded;

        /** A started handle can never return to the queue. Dispatch may race a false reading. */
        public boolean hasStarted() { return started; }

        private Handle(Scope scope, Kind kind, int priority, Supplier<T> task) {
            this.scope = scope;
            this.id = ++sequence;
            this.kind = kind;
            this.priority = priority;
            this.task = task;
        }

        /** Only queued work changes rank. Its insertion order and identity stay intact. */
        public boolean reprioritize(int newPriority) {
            synchronized (CpuJobs.this) {
                if (started || discarded) return false;
                priority = newPriority;
                return true;
            }
        }

        public boolean ready() {
            synchronized (CpuJobs.this) { checkHealth(); return done && !discarded; }
        }

        public T take() {
            synchronized (CpuJobs.this) {
                if (!ready()) throw new IllegalStateException("Result unavailable");
                admitted.remove(this);
                discarded = true;
                if (failure instanceof RuntimeException ex) throw ex;
                T result = value;
                value = null;
                return result;
            }
        }

        public void cancel() {
            synchronized (CpuJobs.this) {
                if (discarded) return;
                discarded = true;
                cancelled++;
                if (scope != null) scope.cancellations++;
                value = null;
                if (worker != null) worker.interrupt();
                if (!started || done) {
                    queue.remove(this);
                    admitted.remove(this);
                    task = null;
                }
            }
        }

        private void execute() {
            T result = null;
            Throwable problem = null;
            long start = System.nanoTime();
            try { result = task.get(); }
            catch (RuntimeException | Error ex) { problem = ex; }
            synchronized (CpuJobs.this) {
                long elapsed = System.nanoTime() - start;
                if (scope != null) {
                    if (kind == Kind.MESH) scope.meshNs += elapsed;
                    else scope.terrainNs += elapsed;
                    if (!discarded && problem != null) scope.failures++;
                }
                executionNs += elapsed;
                if (kind == Kind.TERRAIN) {
                    terrainNs += elapsed;
                    if (!discarded && problem == null) terrainFinished++;
                } else {
                    meshNs += elapsed;
                    if (!discarded && problem == null) meshFinished++;
                }
                running--;
                worker = null;
                Thread.interrupted();
                task = null;
                done = true;
                failure = problem;
                if (problem != null && !discarded) failures++;
                if (problem instanceof Error error) {
                    fatal = error;
                    CpuJobs.this.notifyAll();
                    // After application shutdown there may be no owner left to poll checkHealth().
                    if (closed) {
                        admitted.remove(this);
                        throw error;
                    }
                }
                if (discarded) admitted.remove(this);
                else value = result;
            }
        }
    }

    public void checkHealth() { if (fatal != null) throw fatal; }

    /** Owner-thread producers can check before capturing a snapshot. Submission rechecks admission. */
    public synchronized boolean available(Kind kind) {
        checkHealth();
        if (closed || queue.size() >= queueLimit || admitted.size() >= capacity) return false;
        int queued = 0, total = 0;
        for (Handle<?> handle : admitted) if (handle.kind == kind) {
            total++;
            if (!handle.started) queued++;
        }
        return total < (capacity + 1L) / 2 && queued < (queueLimit + 1L) / 2;
    }

    public <T> Handle<T> submit(Kind kind, int priority, Supplier<T> work) {
        return submit(null, kind, priority, work);
    }

    /** Per-session accounting follows the handle even if its worker finishes after session closure. */
    public final class Scope {
        private long meshNs, terrainNs, waitNs, cancellations, failures;

        public boolean available(Kind kind) { return CpuJobs.this.available(kind); }

        public <T> Handle<T> submit(Kind kind, int priority, Supplier<T> work) {
            return CpuJobs.this.submit(this, kind, priority, work);
        }

        public long meshNs() {
            synchronized (CpuJobs.this) { return meshNs; }
        }

        public SessionStats statistics() {
            synchronized (CpuJobs.this) {
                int queued = 0, running = 0, completed = 0;
                for (Handle<?> h : admitted) {
                    if (h.scope != this) continue;
                    if (!h.started) queued++;
                    else if (!h.done) running++;
                    else completed++;
                }
                return new SessionStats(queued, running, completed, cancellations, failures, waitNs, terrainNs, meshNs);
            }
        }
    }

    public record SessionStats(int queued, int running, int completed, long cancelled, long failed,
                               long waitNs, long terrainNs, long meshNs) {}

    public Scope newScope() { return new Scope(); }

    private synchronized <T> Handle<T> submit(Scope scope, Kind kind, int priority, Supplier<T> work) {
        java.util.Objects.requireNonNull(kind);
        java.util.Objects.requireNonNull(work);
        if (!available(kind)) { rejected++; return null; }
        Handle<T> handle = new Handle<>(scope, kind, priority, work);
        admitted.add(handle);
        queue.add(handle);
        peak = Math.max(peak, admitted.size());
        notifyAll();
        return handle;
    }

    private void work() {
        while (true) {
            Handle<?> next;
            synchronized (this) {
                while (!closed && fatal == null && queue.isEmpty()) {
                    try { wait(); } catch (InterruptedException ignored) { if (closed) return; }
                }
                if (closed || fatal != null) return;
                int selected = 0;
                if (++turn % 4 != 0) {
                    for (int i = 1; i < queue.size(); i++) {
                        if (queue.get(i).priority < queue.get(selected).priority) selected = i;
                    }
                }
                next = queue.remove(selected);
                next.started = true;
                next.worker = Thread.currentThread();
                running++;
                long waited = System.nanoTime() - next.submitted;
                waitNs += waited;
                if (next.scope != null) next.scope.waitNs += waited;
            }
            next.execute();
        }
    }

    public record Stats(int workers, int queued, int running, int completed, int peak, long rejected,
                        long cancelled, long failed, long waitNs, long executionNs,
                        long terrainNs, long meshNs, long terrainFinished, long meshFinished) {}
    public synchronized Stats statistics() {
        return new Stats(workers.length, queue.size(), running, admitted.size()-queue.size()-running, peak,
                rejected, cancelled, failures, waitNs, executionNs, terrainNs, meshNs, terrainFinished, meshFinished);
    }

    public synchronized void close() {
        if (closed) return;
        closed = true;
        for (var handle : new ArrayList<>(admitted)) handle.cancel();
        for (Thread worker : workers) if (worker != null) worker.interrupt();
        notifyAll();
    }

    /** Optional teardown check for tests and tools. Never called from the render loop. */
    public boolean awaitTermination(long timeout, TimeUnit unit) throws InterruptedException {
        long start = System.nanoTime();
        for (Thread worker : workers) {
            long remaining = unit.toNanos(timeout) - (System.nanoTime() - start);
            if (remaining <= 0) return terminated();
            TimeUnit.NANOSECONDS.timedJoin(worker, remaining);
        }
        return terminated();
    }

    public boolean terminated() {
        for (Thread worker : workers) if (worker.isAlive()) return false;
        return true;
    }
}
