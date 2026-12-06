package com.juaneuse.voxel;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.juaneuse.voxel.player.CameraController;
import com.juaneuse.voxel.rendering.WorldRenderer;
import com.juaneuse.voxel.world.World;



public class Main extends ApplicationAdapter {
    private World world;
    private WorldRenderer worldRenderer;
    private CameraController cameraController;

    @Override
    public void create() {

        world = new World();

        cameraController = new CameraController();

        worldRenderer = new WorldRenderer(world);
    }

    @Override
    public void render() {

        float delta = Math.min(
            Gdx.graphics.getDeltaTime(),
            1f / 30f
        );

        cameraController.update(delta);

        worldRenderer.render(
            cameraController.getCamera()
        );
    }

    @Override
    public void resize(int width, int height) {

        if (cameraController != null) {
            cameraController.resize(width, height);
        }

        Gdx.gl.glViewport(0, 0, width, height);
    }

    @Override
    public void dispose() {

        if (worldRenderer != null) {
            worldRenderer.dispose();
        }
    }
}