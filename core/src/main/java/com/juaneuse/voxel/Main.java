package com.juaneuse.voxel;

import com.juaneuse.voxel.engine.jobs.CpuJobs;
import java.util.function.Supplier;

import com.badlogic.gdx.Application.ApplicationType;
import com.badlogic.gdx.Game;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.Screen;
import com.juaneuse.voxel.rendering.GraphicsDisposal;
import com.juaneuse.voxel.screen.MainMenuScreen;
import com.juaneuse.voxel.screen.MenuSkin;

/** Application lifetime and screen changes at frame boundaries. */
public final class Main extends Game {
    private CpuJobs jobs;
    private MenuSkin ui;

    public CpuJobs jobs() {
        int workers = Integer.getInteger("stratawild.cpuWorkers", 1);
        if (workers == 0) return null;
        if (jobs == null) jobs = new CpuJobs(workers, 16, 32);
        jobs.checkHealth();
        return jobs;
    }
    private Supplier<? extends Screen> pending;
    private boolean backgrounded;
    private boolean drawable;
    private boolean discardDelta;
    private boolean disposed;

    @Override
    public void create() {
        ui = new MenuSkin();
        try {
            if (isAndroid()) Gdx.input.setCatchKey(Input.Keys.BACK, true);
            changeScreen(new MainMenuScreen(this));
            resize(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        } catch (RuntimeException | Error failure) {
            GraphicsDisposal.release(failure, this::dispose);
            throw failure;
        }
    }

    public MenuSkin ui() { return ui; }

    public static boolean isAndroid() {
        return Gdx.app.getType() == ApplicationType.Android;
    }

    public static boolean backPressed() {
        return Gdx.input.isKeyJustPressed(isAndroid() ? Input.Keys.BACK : Input.Keys.ESCAPE);
    }

    /** First request wins. Suppliers run between frames, after the requesting callback has returned. */
    public boolean requestScreen(Supplier<? extends Screen> next) {
        if (disposed || pending != null) return false;
        pending = next;
        return true;
    }

    @Override
    public void render() {
        if (jobs != null) jobs.checkHealth();
        if (backgrounded || !drawable || disposed) return;
        if (pending != null) {
            var next = pending;
            pending = null;
            changeScreen(next.get());
        }
        if (screen != null) {
            float delta = discardDelta ? 0f : Gdx.graphics.getDeltaTime();
            discardDelta = false;
            screen.render(delta);
        }
    }

    private void changeScreen(Screen next) {
        Throwable failure = retireScreen();
        if (failure instanceof Error) {
            GraphicsDisposal.release(failure, next::dispose);
            GraphicsDisposal.rethrow(failure);
        }
        try {
            super.setScreen(next);
        } catch (RuntimeException | Error activationFailure) {
            if (failure != null && failure != activationFailure) activationFailure.addSuppressed(failure);
            GraphicsDisposal.release(activationFailure, () -> GraphicsDisposal.rethrow(retireScreen()));
            throw activationFailure;
        }
        if (failure != null) Gdx.app.error("Stratawild", "Screen cleanup failed", failure);
        discardDelta = true;
    }

    private Throwable retireScreen() {
        Screen previous = screen;
        screen = null;
        if (previous == null) return null;
        return GraphicsDisposal.release(GraphicsDisposal.release(null, previous::hide), previous::dispose);
    }

    @Override
    public void resize(int width, int height) {
        drawable = width > 0 && height > 0;
        discardDelta = true;
        super.resize(width, height);
    }

    @Override
    public void pause() {
        if (backgrounded || disposed) return;
        backgrounded = true;
        super.pause();
    }

    @Override
    public void resume() {
        if (!backgrounded || disposed) return;
        backgrounded = false;
        discardDelta = true;
        super.resume();
    }

    @Override
    public void dispose() {
        if (disposed) return;
        disposed = true;
        pending = null;
        Throwable failure = retireScreen();
        if (jobs != null) jobs.close();
        if (isAndroid()) {
            failure = GraphicsDisposal.release(failure, () -> Gdx.input.setCatchKey(Input.Keys.BACK, false));
        }
        var ownedUi = ui;
        ui = null;
        GraphicsDisposal.rethrow(GraphicsDisposal.release(failure, ownedUi));
    }
}
