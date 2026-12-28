package com.juaneuse.voxel.screen;

import java.util.function.LongSupplier;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.ScreenAdapter;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Vector3;
import com.juaneuse.voxel.Main;
import com.juaneuse.voxel.core.GameConfig;
import com.juaneuse.voxel.engine.block.BlockDefinition;
import com.juaneuse.voxel.input.TouchControls;
import com.juaneuse.voxel.player.BlockInteractionController;
import com.juaneuse.voxel.player.CameraController;
import com.juaneuse.voxel.player.Player;
import com.juaneuse.voxel.player.PlayerController;
import com.juaneuse.voxel.rendering.DebugOverlay;
import com.juaneuse.voxel.rendering.GraphicsDisposal;
import com.juaneuse.voxel.rendering.WorldRenderer;
import com.juaneuse.voxel.world.World;
import com.juaneuse.voxel.world.WorldSettings;
import com.juaneuse.voxel.rendering.WorldWorkBudget;

final class GameScreen extends ScreenAdapter {
    private final Main game;
    private final boolean android;
    private static final LongSupplier NO_WORK = () -> 0;
    private final WorldWorkBudget workBudget = new WorldWorkBudget();
    private final LongSupplier remaining = workBudget::meshAllowanceNs;
    private World world;
    private WorldRenderer worldRenderer;
    private Player player;
    private PlayerController controller;
    private CameraController camera;
    private BlockInteractionController interaction;
    private TouchControls touch;
    private ShapeRenderer crosshair;
    private PauseMenu pauseMenu;
    private DebugOverlay overlay;
    private boolean overlayEnabled;
    private boolean paused;
    private boolean resumeRequested;
    private boolean skipInput;
    private boolean leaving;
    private boolean disposed;
    private boolean waitForMovementRelease;

    /** The caller transfers the renderer only after this constructor returns successfully. */
    GameScreen(Main game, WorldSettings settings, World world, WorldRenderer renderer, Vector3 spawn) {
        this.game = game;
        this.world = world;
        android = Main.isAndroid();
        player = new Player(spawn.x, spawn.y, spawn.z);
        controller = new PlayerController(player, world);
        camera = new CameraController(player);
        interaction = new BlockInteractionController(world.getVoxelWorld());
        try {
            crosshair = new ShapeRenderer();
            if (android) {
                touch = new TouchControls(camera, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
                setOverlayEnabled(GameConfig.ANDROID_DEBUG_OVERLAY);
            }
            pauseMenu = new PauseMenu(game.ui(), settings.name(), () -> resumeRequested = true, this::leave);
            worldRenderer = renderer;
            renderer.statistics().setWorldName(settings.name());
        } catch (RuntimeException | Error failure) {
            GraphicsDisposal.release(failure, this::dispose);
            throw failure;
        }
    }

    @Override
    public void show() {
        resume();
    }

    @Override
    public void resume() {
        if (disposed || leaving) return;
        if (paused) {
            pauseMenu.activate();
        } else {
            skipInput = true;
            if (android) Gdx.input.setInputProcessor(touch);
            else Gdx.input.setCursorCatched(true);
        }
    }

    @Override
    public void render(float delta) {
        if (!leaving) {
            if (Main.backPressed()) {
                if (!paused) openPause();
                else if (!pauseMenu.dismissConfirmation()) resumeRequested = true;
            } else if (!paused && touch != null && touch.consumePause()) {
                openPause();
            }
            if (resumeRequested) closePause();
        }

        boolean active = !paused && !leaving;
        boolean relocating = controller.respawnPending();
        double focusX = relocating ? controller.respawnFocusX() : player.x();
        double focusZ = relocating ? controller.respawnFocusZ() : player.z();
        workBudget.beginFrame();
        long streamingBudget = active && world.streaming() != null
                && workBudget.streamFirst(world.safetyReadyAt(focusX, focusZ), worldRenderer.hasPendingMeshes(), relocating)
                ? workBudget.remainingNs() : 0;
        worldRenderer.prepareTerrain(focusX, focusZ, streamingBudget);

        workBudget.beginGameplay();
        if (active && relocating) {
            if (touch != null) touch.reset();
            try {
                if (controller.tryRespawn(skipInput ? 0 : delta)) {
                    waitForMovementRelease = !android;
                    pauseMenu.notice("");
                    camera.follow(player);
                }
            } catch (IllegalStateException failure) {
                pauseMenu.notice(failure.getMessage());
                openPause();
                active = false;
            }
        } else if (active && !skipInput) {
            updateGameplay(delta);
        }
        workBudget.endGameplay();
        skipInput = false;
        if (!controller.respawnPending()) {
            focusX = player.x();
            focusZ = player.z();
        }

        // Stage drawing uses its own viewport. Restore the full backbuffer for the 3D pass.
        Gdx.gl.glViewport(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        worldRenderer.renderPrepared(camera.getCamera(), player.x(), player.y(), player.z(),
                focusX, focusZ, delta, active ? remaining : NO_WORK);
        if (paused) {
            pauseMenu.render(delta);
        } else {
            renderCrosshair();
            if (overlayEnabled) overlay.render(worldRenderer.statistics());
        }
    }

    private void updateGameplay(float delta) {
        if (!android) {
            if (Gdx.input.isKeyJustPressed(Input.Keys.F3)) setOverlayEnabled(!overlayEnabled);
            camera.updateLook();
            if (waitForMovementRelease) {
                waitForMovementRelease = movementHeld();
                controller.update(delta, camera.yawRadians(), 0, 0, false);
            } else {
                controller.update(delta, camera.yawRadians());
            }
        } else {
            controller.update(delta, camera.yawRadians(), touch.forward(), touch.strafe(), touch.consumeJump());
        }
        camera.follow(player);
        if (controller.respawnPending()) {
            if (touch != null) touch.reset();
            return;
        }
        if (touch == null) {
            interaction.update(camera.getCamera(), player);
        } else {
            BlockDefinition edit;
            while ((edit = touch.pollEdit()) != null) interaction.edit(camera.getCamera(), player, edit);
        }
    }

    private static boolean movementHeld() {
        return Gdx.input.isKeyPressed(Input.Keys.W) || Gdx.input.isKeyPressed(Input.Keys.A)
                || Gdx.input.isKeyPressed(Input.Keys.S) || Gdx.input.isKeyPressed(Input.Keys.D)
                || Gdx.input.isKeyPressed(Input.Keys.SPACE);
    }

    private void openPause() {
        paused = true;
        stopGameplayInput();
        pauseMenu.activate();
    }

    private void closePause() {
        resumeRequested = false;
        paused = false;
        pauseMenu.deactivate();
        resume();
    }

    private void leave() {
        leaving = game.requestScreen(() -> new MainMenuScreen(game));
    }

    private void stopGameplayInput() {
        controller.resetInput();
        if (touch != null) {
            touch.reset();
            if (Gdx.input.getInputProcessor() == touch) Gdx.input.setInputProcessor(null);
        }
        if (!android) Gdx.input.setCursorCatched(false);
    }

    @Override
    public void pause() {
        if (disposed) return;
        stopGameplayInput();
        pauseMenu.deactivate();
        resumeRequested = false;
    }

    @Override
    public void hide() {
        pause();
    }

    private void setOverlayEnabled(boolean enabled) {
        if (enabled && overlay == null) overlay = new DebugOverlay(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        overlayEnabled = enabled;
    }

    private void renderCrosshair() {
        float x = Gdx.graphics.getWidth() / 2f;
        float y = Gdx.graphics.getHeight() / 2f;
        Gdx.gl.glDisable(GL20.GL_DEPTH_TEST);
        crosshair.begin(ShapeRenderer.ShapeType.Filled);
        crosshair.setColor(0f, 0f, 0f, 1f);
        crosshair.rect(x - 8, y - 2, 16, 4);
        crosshair.rect(x - 2, y - 8, 4, 16);
        crosshair.setColor(1f, 1f, 1f, 1f);
        crosshair.rect(x - 7, y - 1, 14, 2);
        crosshair.rect(x - 1, y - 7, 2, 14);
        if (touch != null) touch.draw(crosshair);
        crosshair.end();
    }

    @Override
    public void resize(int width, int height) {
        camera.resize(width, height);
        crosshair.getProjectionMatrix().setToOrtho2D(0, 0, Math.max(1, width), Math.max(1, height));
        crosshair.updateMatrices();
        pauseMenu.resize(width, height);
        if (touch != null) touch.resize(width, height);
        if (overlay != null) overlay.resize(width, height);
    }

    @Override
    public void dispose() {
        if (disposed) return;
        disposed = true;
        Throwable failure = GraphicsDisposal.release(null, this::stopGameplayInput);
        failure = GraphicsDisposal.release(failure, pauseMenu);
        failure = GraphicsDisposal.release(failure, crosshair);
        failure = GraphicsDisposal.release(failure, overlay);
        var renderer = worldRenderer;
        worldRenderer = null;
        if (world != null && world.streaming() != null) world.streaming().close();
        world = null;
        player = null;
        controller = null;
        camera = null;
        interaction = null;
        touch = null;
        pauseMenu = null;
        crosshair = null;
        overlay = null;
        GraphicsDisposal.rethrow(GraphicsDisposal.release(failure, renderer));
    }
}
