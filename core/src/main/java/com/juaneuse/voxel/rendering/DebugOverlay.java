package com.juaneuse.voxel.rendering;

import java.util.Locale;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.BitmapFontCache;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.utils.Disposable;

/** Last pass of the frame. Owns its font and batch. */
public final class DebugOverlay implements Disposable {
    private static final long REFRESH_NS = 250_000_000L;
    private static final double MIB = 1024.0 * 1024;
    private final SpriteBatch batch;
    private final BitmapFont font;
    private final BitmapFontCache shadow;
    private final BitmapFontCache text;
    private int height;
    private long lastRefresh;
    private boolean refresh = true;
    private boolean disposed;

    public DebugOverlay(int width, int height) {
        batch = new SpriteBatch(256);
        BitmapFont ownedFont = null;
        try {
            ownedFont = new BitmapFont();
            font = ownedFont;
            shadow = new BitmapFontCache(font);
            shadow.setColor(Color.BLACK);
            text = new BitmapFontCache(font);
            text.setColor(Color.WHITE);
            resize(width, height);
        } catch (RuntimeException | Error failure) {
            GraphicsDisposal.release(GraphicsDisposal.release(failure, ownedFont), batch);
            throw failure;
        }
    }

    public void resize(int width, int height) {
        this.height = Math.max(1, height);
        font.getData().setScale(Math.max(1f, Math.min(width, height) / 540f));
        batch.getProjectionMatrix().setToOrtho2D(0, 0, Math.max(1, width), this.height);
        refresh = true;
    }

    public void render(RenderStatistics stats) {
        long now = System.nanoTime();
        if (refresh || now - lastRefresh >= REFRESH_NS) {
            String lines = String.format(Locale.ROOT, """
                    Stratawild | %d FPS | Frame %.2f ms
                    Player %.1f, %.1f, %.1f | Chunk %d, %d, %d
                    Seed %s
                    Chunk slots %d | Allocated %d | Meshes %d
                    Submitted %d | Culled %d
                    Submitted vertices %d | Triangles %d
                    Dirty %d | Attempts %d | Done %d | Failed %d
                    Rebuild %.2f ms | Java heap %.1f / %.1f MiB
                    """, stats.fps, stats.frameSeconds * 1000.0, stats.playerX, stats.playerY, stats.playerZ,
                    stats.chunkX, stats.chunkY, stats.chunkZ, stats.worldSeed == null ? "collision test" : stats.worldSeed,
                    stats.totalSlots, stats.allocatedChunks, stats.activeMeshes, stats.submittedMeshes, stats.culledMeshes,
                    stats.submittedVertices, stats.submittedTriangles, stats.pendingChunks, stats.rebuildAttempts,
                    stats.rebuiltChunks, stats.rebuildFailures, stats.rebuildNs / 1_000_000.0,
                    stats.heapUsedBytes / MIB, stats.heapCommittedBytes / MIB);
            shadow.setText(lines, 9, height - 9);
            text.setText(lines, 8, height - 8);
            lastRefresh = now;
            refresh = false;
        }
        // ModelBatch has ended, leaving depth writes enabled and blending disabled.
        boolean depthTest = Gdx.gl.glIsEnabled(GL20.GL_DEPTH_TEST);
        Gdx.gl.glDisable(GL20.GL_DEPTH_TEST);
        try {
            batch.begin();
            try {
                shadow.draw(batch);
                text.draw(batch);
            } catch (RuntimeException | Error failure) {
                GraphicsDisposal.release(failure, batch::end);
                throw failure;
            }
            batch.end();
        } finally {
            if (depthTest) {
                Gdx.gl.glEnable(GL20.GL_DEPTH_TEST);
            }
        }
    }

    @Override
    public void dispose() {
        if (!disposed) {
            disposed = true;
            Throwable failure = GraphicsDisposal.release(null, font);
            GraphicsDisposal.rethrow(GraphicsDisposal.release(failure, batch));
        }
    }
}
