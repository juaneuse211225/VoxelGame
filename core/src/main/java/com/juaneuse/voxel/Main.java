package com.juaneuse.voxel;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Application.ApplicationType;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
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



public class Main extends ApplicationAdapter {
    private World world;
    private WorldRenderer worldRenderer;
    private CameraController cameraController;
    private Player player;
    private PlayerController playerController;
    private BlockInteractionController blockInteraction;
    private ShapeRenderer crosshair;
    private TouchControls touchControls;
    private InputProcessor previousInputProcessor;
    private DebugOverlay overlay;
    private boolean overlayEnabled;
    private boolean surfaceAvailable;

    @Override
    public void create() {

        surfaceAvailable = Gdx.graphics.getWidth() > 0 && Gdx.graphics.getHeight() > 0;
        world = new World(GameConfig.USE_COLLISION_TEST_WORLD);

        var spawn = world.findSpawn();
        player = new Player(spawn.x, spawn.y, spawn.z);
        playerController = new PlayerController(player, world);
        cameraController = new CameraController(player);

        worldRenderer = new WorldRenderer(world.renderAccess());
        ApplicationType platform = Gdx.app.getType();
        if (platform == ApplicationType.Desktop || platform == ApplicationType.Android) {
            blockInteraction = new BlockInteractionController(world.getVoxelWorld());
            try {
                crosshair = new ShapeRenderer();
                resizeCrosshair(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
                if (platform == ApplicationType.Android) {
                    touchControls = new TouchControls(cameraController, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
                    previousInputProcessor = Gdx.input.getInputProcessor();
                    Gdx.input.setInputProcessor(touchControls);
                    setOverlayEnabled(GameConfig.ANDROID_DEBUG_OVERLAY);
                }
            } catch (RuntimeException | Error failure) {
                GraphicsDisposal.release(failure, this::dispose);
                throw failure;
            }
        }
    }

    @Override
    public void render() {
        if (!surfaceAvailable) return;
        if (Gdx.app.getType() == ApplicationType.Desktop && Gdx.input.isKeyJustPressed(Input.Keys.F3)) {
            setOverlayEnabled(!overlayEnabled);
        }

        float frameTime = Gdx.graphics.getDeltaTime();
        if (touchControls == null) {
            cameraController.updateLook();
            playerController.update(frameTime, cameraController.yawRadians());
        } else {
            playerController.update(frameTime, cameraController.yawRadians(), touchControls.forward(),
                    touchControls.strafe(), touchControls.consumeJump());
        }
        cameraController.follow(player);
        if (touchControls != null) {
            BlockDefinition edit;
            while ((edit = touchControls.pollEdit()) != null) {
                blockInteraction.edit(cameraController.getCamera(), player, edit);
            }
        } else if (blockInteraction != null) {
            blockInteraction.update(cameraController.getCamera(), player);
        }

        worldRenderer.render(cameraController.getCamera(), player.x(), player.y(), player.z(), frameTime);
        if (crosshair != null && (touchControls != null || Gdx.input.isCursorCatched())) {
            renderCrosshair();
        }
        if (overlayEnabled) {
            overlay.render(worldRenderer.statistics());
        }
    }

    private void setOverlayEnabled(boolean enabled) {
        if (enabled && overlay == null) {
            overlay = new DebugOverlay(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        }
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
        if (touchControls != null) {
            touchControls.draw(crosshair);
        }
        crosshair.end();
    }

    private void resizeCrosshair(int width, int height) {
        crosshair.getProjectionMatrix().setToOrtho2D(0, 0, Math.max(1, width), Math.max(1, height));
        crosshair.updateMatrices();
    }

    @Override
    public void resize(int width, int height) {
        surfaceAvailable = width > 0 && height > 0;

        if (cameraController != null) {
            cameraController.resize(width, height);
        }
        if (crosshair != null) {
            resizeCrosshair(width, height);
        }
        if (touchControls != null) {
            touchControls.resize(width, height);
        }

        if (overlay != null) {
            overlay.resize(width, height);
        }
        Gdx.gl.glViewport(0, 0, Math.max(0, width), Math.max(0, height));
    }

    @Override
    public void pause() {
        if (playerController != null) playerController.clearPendingJump();
        if (touchControls != null) {
            touchControls.reset();
        }
    }

    @Override
    public void dispose() {
        var ownedTouch = touchControls;
        var priorInput = previousInputProcessor;
        var ownedCrosshair = crosshair;
        var ownedOverlay = overlay;
        var ownedRenderer = worldRenderer;
        touchControls = null;
        previousInputProcessor = null;
        crosshair = null;
        overlay = null;
        worldRenderer = null;
        overlayEnabled = false;
        surfaceAvailable = false;

        Throwable failure = null;
        if (ownedTouch != null) {
            failure = GraphicsDisposal.release(failure, () -> {
                if (Gdx.input.getInputProcessor() == ownedTouch) {
                    Gdx.input.setInputProcessor(priorInput);
                }
            });
        }
        failure = GraphicsDisposal.release(failure, ownedCrosshair);
        failure = GraphicsDisposal.release(failure, ownedOverlay);
        GraphicsDisposal.rethrow(GraphicsDisposal.release(failure, ownedRenderer));
    }
}
