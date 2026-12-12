package com.juaneuse.voxel.screen;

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

final class GameScreen extends ScreenAdapter {
    private final boolean android;
    private WorldRenderer worldRenderer;
    private Player player;
    private PlayerController controller;
    private CameraController camera;
    private BlockInteractionController interaction;
    private TouchControls touch;
    private ShapeRenderer crosshair;
    private DebugOverlay overlay;
    private boolean overlayEnabled;
    private boolean skipInput;
    private boolean disposed;

    /** The caller transfers the renderer only after this constructor returns successfully. */
    GameScreen(World world, WorldRenderer renderer, Vector3 spawn) {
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
            worldRenderer = renderer;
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
        if (disposed) return;
        skipInput = true;
        if (android) Gdx.input.setInputProcessor(touch);
        else Gdx.input.setCursorCatched(true);
    }

    @Override
    public void render(float delta) {
        if (!android && Main.backPressed()) {
            Gdx.input.setCursorCatched(!Gdx.input.isCursorCatched());
            skipInput = true;
        }
        if (!skipInput && (android || Gdx.input.isCursorCatched())) updateGameplay(delta);
        skipInput = false;

        Gdx.gl.glViewport(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        worldRenderer.render(camera.getCamera(), player.x(), player.y(), player.z(), delta);
        if (android || Gdx.input.isCursorCatched()) renderCrosshair();
        if (overlayEnabled) overlay.render(worldRenderer.statistics());
    }

    private void updateGameplay(float delta) {
        if (!android) {
            if (Gdx.input.isKeyJustPressed(Input.Keys.F3)) setOverlayEnabled(!overlayEnabled);
            camera.updateLook();
            controller.update(delta, camera.yawRadians());
        } else {
            controller.update(delta, camera.yawRadians(), touch.forward(), touch.strafe(), touch.consumeJump());
        }
        camera.follow(player);
        if (touch == null) {
            interaction.update(camera.getCamera(), player);
        } else {
            BlockDefinition edit;
            while ((edit = touch.pollEdit()) != null) interaction.edit(camera.getCamera(), player, edit);
        }
    }

    private void stopGameplayInput() {
        controller.clearPendingJump();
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
        if (touch != null) touch.resize(width, height);
        if (overlay != null) overlay.resize(width, height);
    }

    @Override
    public void dispose() {
        if (disposed) return;
        disposed = true;
        Throwable failure = GraphicsDisposal.release(null, this::stopGameplayInput);
        failure = GraphicsDisposal.release(failure, crosshair);
        failure = GraphicsDisposal.release(failure, overlay);
        var renderer = worldRenderer;
        worldRenderer = null;
        player = null;
        controller = null;
        camera = null;
        interaction = null;
        touch = null;
        crosshair = null;
        overlay = null;
        GraphicsDisposal.rethrow(GraphicsDisposal.release(failure, renderer));
    }
}
