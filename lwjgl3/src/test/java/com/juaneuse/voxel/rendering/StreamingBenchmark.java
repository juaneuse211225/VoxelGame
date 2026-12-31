package com.juaneuse.voxel.rendering;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.utils.Disposable;
import com.juaneuse.voxel.engine.jobs.CpuJobs;
import com.juaneuse.voxel.world.*;
import java.util.Arrays;
import java.util.Locale;

/** Fixed camera workload in the real backend. Frame intervals include presentation and the cap. */
public final class StreamingBenchmark extends ApplicationAdapter {
    private record Session(World world, WorldRenderer renderer) implements Disposable {
        public void dispose() { world.streaming().close(); renderer.dispose(); }
    }
    private CpuJobs jobs;
    private boolean betweenSessions;
    private long closingSince;
    private WorldLoadingTask<WorldRenderer, Session> loading;
    private Session session;
    private PerspectiveCamera camera;
    private WorldWorkBudget budget;
    private int run, frame, peakColumns, peakMeshes, peakQueued, peakResults;
    private final java.util.List<java.lang.management.GarbageCollectorMXBean> collectors =
            java.lang.management.ManagementFactory.getGarbageCollectorMXBeans();
    private record Counters(long columns, long meshes, long snapshot, long geometry, long install, long upload,
                            long terrain, long waitNs, long collected, long collectionMs, long workerColumns,
                            long workerMeshes, long cancelled, long failures) {}
    private Counters baseline;
    private int edits;
    private long phaseStart;
    private Counters counters() {
        long collections = collectors.stream().mapToLong(c -> Math.max(0, c.getCollectionCount())).sum();
        long gcMs = collectors.stream().mapToLong(c -> Math.max(0, c.getCollectionTime())).sum();
        var pool = jobs == null ? null : jobs.statistics();
        var stream = session == null ? null : session.world.streaming();
        var stats = stream == null ? null : stream.statistics();
        var renderer = session == null ? null : session.renderer;
        return new Counters(stream == null ? 0 : stream.totalInstallations(),
                renderer == null ? 0 : renderer.publishedResults(),
                renderer == null ? 0 : renderer.snapshotNs(), renderer == null ? 0 : renderer.geometryNs(),
                stats == null ? 0 : stats.sessionInstallationNs(), renderer == null ? 0 : renderer.uploadNs(),
                pool == null ? (stats == null ? 0 : stats.sessionSynchronousGenerationNs()) : pool.terrainNs(),
                pool == null ? 0 : pool.waitNs(), collections, gcMs,
                pool == null ? 0 : pool.terrainFinished(), pool == null ? 0 : pool.meshFinished(),
                pool == null ? 0 : pool.cancelled(), pool == null ? 0 : pool.failed());
    }
    private void reportPhase(String phase, long end) {
        var b = counters();
        var a = baseline;
        System.out.printf(Locale.ROOT, "workers=%d run=%d phase=%s elapsedMs=%.1f mainMs=%.1f terrainMs=%.1f "
                + "geometryMs=%.1f snapshotMs=%.1f installMs=%.1f uploadMs=%.1f waitMs=%.1f "
                + "installed=%d published=%d workerColumns=%d workerMeshes=%d cancelled=%d failed=%d "
                + "edits=%d gc=%d gcMs=%d%n", run%3, run, phase, (end-phaseStart)/1e6, mainNs/1e6,
                (b.terrain-a.terrain)/1e6, (b.geometry-a.geometry)/1e6, (b.snapshot-a.snapshot)/1e6,
                (b.install-a.install)/1e6, (b.upload-a.upload)/1e6, (b.waitNs-a.waitNs)/1e6,
                b.columns-a.columns, b.meshes-a.meshes, b.workerColumns-a.workerColumns,
                b.workerMeshes-a.workerMeshes, b.cancelled-a.cancelled, b.failures-a.failures, edits,
                b.collected-a.collected, b.collectionMs-a.collectionMs);
        baseline = b;
        phaseStart = end;
        mainNs = reconcileNs = heap = 0;
        edits = peakColumns = peakMeshes = peakQueued = peakResults = 0;
    }
    private long started, lastFrame, mainNs, reconcileNs, heap;
    private final long[] intervals = new long[480];

    public static void main(String[] args) {
        var config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("Stratawild streaming benchmark");
        config.setWindowedMode(960,540);
        config.useVsync(false);
        config.setForegroundFPS(120);
        config.disableAudio(true);
        new Lwjgl3Application(new StreamingBenchmark(), config);
    }

    public void create() {
        System.out.println("OpenGL: " + Gdx.graphics.getGLVersion().getDebugVersionString());
        camera = new PerspectiveCamera(70,960,540);
        camera.far = 160;
        start();
    }

    private void start() {
        int count = run % 3;
        jobs = count == 0 ? null : new CpuJobs(count,16,32);
        var settings = WorldSettings.fromForm("Benchmark","742019",false,() -> 0);
        loading = new WorldLoadingTask<>(settings, w -> new WorldRenderer(w.streaming(),settings.seed()),
                (w,r,spawn) -> new Session(w,r),2,2,4_000_000,System::nanoTime);
        loading.useJobs(jobs);
        budget = new WorldWorkBudget();
        baseline = counters();
        phaseStart = started = System.nanoTime();
        frame = edits = peakColumns = peakMeshes = peakQueued = peakResults = 0;
        mainNs = reconcileNs = heap = 0;
    }

    public void render() {
        long now = System.nanoTime();
        if (betweenSessions) {
            if (jobs != null && !jobs.terminated()) {
                if (now - closingSince > 5_000_000_000L) throw new AssertionError("Workers did not terminate");
                return;
            }
            betweenSessions = false;
            if (++run == 6) Gdx.app.exit();
            else start();
            return;
        }
        if (session == null) {
            loading.update();
            mainNs += System.nanoTime() - now;
            if (now - started > 60_000_000_000L) throw new AssertionError("Loading stalled");
            if (loading.stage() == WorldLoadingTask.Stage.READY) {
                session = loading.takeSession();
                reportPhase("loading", System.nanoTime());
                lastFrame = now;
            }
            return;
        }
        if (frame == 60) reportPhase("warmup", now);
        if (frame > 60) intervals[frame-61] = now-lastFrame;
        if (frame == 540) {
            finish(now);
            return;
        }
        lastFrame = now;
        int x = frame < 120 ? 0 : frame < 260 ? frame-120 : frame < 480 ? 400-frame : 0;
        var world = session.world;
        var renderer = session.renderer;
        budget.beginFrame();
        long allowance = budget.streamFirst(world.safetyReadyAt(x,0),renderer.hasPendingMeshes(),false)
                ? budget.remainingNs() : 0;
        renderer.prepareTerrain(x,0,allowance);
        budget.beginGameplay();
        if (frame % 16 == 0) {
            var voxels = world.getVoxelWorld();
            int previous = voxels.sample(x, 30, 0);
            if (previous < 0) throw new AssertionError("Unavailable edit at frame " + frame);
            byte replacement = (byte) (previous == 3 ? 2 : 3);
            voxels.setBlockId(x, 30, 0, replacement);
            if (voxels.sample(x, 30, 0) != replacement) throw new AssertionError("Edit was ignored");
            edits++;
        }
        camera.position.set(x+.5f,35,.5f);
        camera.direction.set(.9f,-.4f,-.1f).nor();
        camera.update();
        budget.endGameplay();
        renderer.renderPrepared(camera,x,35,0,x,0,Gdx.graphics.getDeltaTime(),budget::meshAllowanceNs);
        var stats = renderer.statistics();
        peakColumns = Math.max(peakColumns, stats.streaming.residentColumns());
        peakMeshes = Math.max(peakMeshes, stats.activeMeshes);
        reconcileNs += stats.reconcileNs;
        mainNs += stats.residencyNs + stats.rebuildNs;

        if (frame % 30 == 0) {
            var runtime = Runtime.getRuntime();
            heap = Math.max(heap, runtime.totalMemory() - runtime.freeMemory());
        }
        if (jobs != null) {
            var counts = jobs.statistics();
            peakQueued = Math.max(peakQueued,counts.queued());
            peakResults = Math.max(peakResults,counts.completed());
        }
        frame++;
    }

    private void finish(long now) {
        if (edits != 30) throw new AssertionError("Expected 30 exploration edits, got " + edits);
        Arrays.sort(intervals);
        double sum = 0;
        for (long interval : intervals) sum += interval;
        System.out.printf(Locale.ROOT, "workers=%d run=%d exploration fps=%.1f p50/p95/p99/maxMs=%.2f/%.2f/%.2f/%.2f "
                + "reconcileMs=%.1f peakColumns=%d meshes=%d queue=%d results=%d heapMiB=%.1f%n",
                run%3,run,480e9/sum,intervals[239]/1e6,intervals[455]/1e6,intervals[475]/1e6,
                intervals[479]/1e6,reconcileNs/1e6,peakColumns,peakMeshes,peakQueued,peakResults,heap/1048576.);
        reportPhase("exploration", now);
        dispose();
        betweenSessions = true;
        closingSince = System.nanoTime();
    }

    public void dispose() {
        if (session != null) session.dispose();
        session = null;
        if (loading != null) loading.dispose();
        if (jobs != null) jobs.close();
    }
}
