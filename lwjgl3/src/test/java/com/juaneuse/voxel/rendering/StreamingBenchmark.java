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
    private final WorldWorkBudget budget = new WorldWorkBudget();
    private int run, frame, peakColumns, peakMeshes, peakQueued, peakResults;
    private final java.util.List<java.lang.management.GarbageCollectorMXBean> collectors =
            java.lang.management.ManagementFactory.getGarbageCollectorMXBeans();
    private long initialCollections, initialCollectionMs;
    private long started, lastFrame, loadMs, mainNs, uploadNs, heap;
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
        initialCollections = collectors.stream().mapToLong(c -> Math.max(0, c.getCollectionCount())).sum();
        initialCollectionMs = collectors.stream().mapToLong(c -> Math.max(0, c.getCollectionTime())).sum();
        started = System.nanoTime();
        frame = peakColumns = peakMeshes = peakQueued = peakResults = 0;
        mainNs = uploadNs = heap = 0;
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
            if (now - started > 60_000_000_000L) throw new AssertionError("Loading stalled");
            if (loading.stage() == WorldLoadingTask.Stage.READY) {
                session = loading.takeSession();
                loadMs = (System.nanoTime() - started) / 1_000_000;
                lastFrame = now;
            }
            return;
        }
        if (frame >= 60) intervals[frame-60] = now-lastFrame;
        lastFrame = now;
        int x = frame < 120 ? 0 : frame < 260 ? frame-120 : frame < 480 ? 400-frame : 0;
        var world = session.world;
        var renderer = session.renderer;
        budget.beginFrame();
        long allowance = budget.streamFirst(world.safetyReadyAt(x,0),renderer.hasPendingMeshes(),false)
                ? budget.remainingNs() : 0;
        renderer.prepareTerrain(x,0,allowance);
        budget.beginGameplay();
        if (frame % 16 == 0) world.getVoxelWorld().setBlockId(x,30,0,(byte) (1+frame%3));
        camera.position.set(x+.5f,35,.5f);
        camera.direction.set(.9f,-.4f,-.1f).nor();
        camera.update();
        budget.endGameplay();
        renderer.renderPrepared(camera,x,35,0,x,0,Gdx.graphics.getDeltaTime(),budget::meshAllowanceNs);
        var stats = renderer.statistics();
        peakColumns = Math.max(peakColumns, stats.streaming.residentColumns());
        peakMeshes = Math.max(peakMeshes, stats.activeMeshes);
        mainNs += stats.residencyNs + stats.rebuildNs;
        uploadNs += stats.uploadNs;
        heap = Math.max(heap,stats.heapUsedBytes);
        if (jobs != null) {
            var counts = jobs.statistics();
            peakQueued = Math.max(peakQueued,counts.queued());
            peakResults = Math.max(peakResults,counts.completed());
        }
        if (++frame < 540) return;
        Arrays.sort(intervals);
        double sum = 0;
        for (long interval : intervals) sum += interval;
        System.out.printf(Locale.ROOT,"workers=%d run=%d loadMs=%d fps=%.1f p50/p95/p99/maxMs=%.2f/%.2f/%.2f/%.2f mainMs=%.1f uploadMs=%.1f snapshotMs=%.1f columns=%d meshes=%d queue=%d results=%d heapMiB=%.1f pool=%s%n",
                run%3,run,loadMs,480e9/sum,intervals[239]/1e6,intervals[455]/1e6,intervals[475]/1e6,
                intervals[479]/1e6, mainNs/1e6,uploadNs/1e6,stats.snapshotTotalNs/1e6,peakColumns,peakMeshes,
                peakQueued,peakResults,heap/1048576., jobs == null ? "sync" : jobs.statistics());
        long collections = collectors.stream().mapToLong(c -> Math.max(0, c.getCollectionCount())).sum();
        long collectionMs = collectors.stream().mapToLong(c -> Math.max(0, c.getCollectionTime())).sum();
        System.out.printf(Locale.ROOT, "JVM collections=%d collectionMs=%d%n",
                collections - initialCollections, collectionMs - initialCollectionMs);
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
