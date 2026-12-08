package com.juaneuse.voxel;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Application.ApplicationType;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.juaneuse.voxel.core.GameConfig;
import com.juaneuse.voxel.player.BlockInteractionController;
import com.juaneuse.voxel.player.CameraController;
import com.juaneuse.voxel.player.Player;
import com.juaneuse.voxel.player.PlayerController;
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

    @Override
    public void create() {

        world = new World();

        player = new Player(GameConfig.SPAWN_X, 2, GameConfig.SPAWN_Z);
        playerController = new PlayerController(player, world.getVoxelWorld());
        cameraController = new CameraController(player);

        worldRenderer = new WorldRenderer(world);
        if (Gdx.app.getType() == ApplicationType.Desktop) {
            blockInteraction = new BlockInteractionController(world);
            try {
                crosshair = new ShapeRenderer();
                resizeCrosshair(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
            } catch (RuntimeException | Error failure) {
                dispose();
                throw failure;
            }
        }
    }

    @Override
    public void render() {

        cameraController.updateLook();
        playerController.update(Gdx.graphics.getDeltaTime(), cameraController.yawRadians());
        cameraController.follow(player);
        if (blockInteraction != null) {
            blockInteraction.update(cameraController.getCamera(), player);
        }

        worldRenderer.render(
            cameraController.getCamera()
        );
        if (crosshair != null && Gdx.input.isCursorCatched()) {
            renderCrosshair();
        }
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
        crosshair.end();
    }

    private void resizeCrosshair(int width, int height) {
        crosshair.getProjectionMatrix().setToOrtho2D(0, 0, Math.max(1, width), Math.max(1, height));
        crosshair.updateMatrices();
    }

    @Override
    public void resize(int width, int height) {

        if (cameraController != null) {
            cameraController.resize(width, height);
        }
        if (crosshair != null) {
            resizeCrosshair(width, height);
        }

        Gdx.gl.glViewport(0, 0, width, height);
    }

    @Override
    public void dispose() {

        try {
            if (crosshair != null) {
                crosshair.dispose();
                crosshair = null;
            }
        } finally {
            if (worldRenderer != null) {
                worldRenderer.dispose();
                worldRenderer = null;
            }
        }
    }
}
