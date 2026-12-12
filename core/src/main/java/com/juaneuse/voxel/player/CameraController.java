package com.juaneuse.voxel.player;

import com.badlogic.gdx.Application.ApplicationType;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector3;
import com.juaneuse.voxel.core.GameConfig;


public class CameraController {

    private final PerspectiveCamera camera;

    private float yaw = -90f;
    private float pitch = -10f;

    private boolean cursorCaptured = true;

    public CameraController(Player player) {

        camera = new PerspectiveCamera(
            GameConfig.FIELD_OF_VIEW,
            Math.max(1, Gdx.graphics.getWidth()),
            Math.max(1, Gdx.graphics.getHeight())
        );

        camera.near = GameConfig.NEAR_PLANE;
        camera.far = GameConfig.FAR_PLANE;

        updateDirection();

        follow(player);

        if (Gdx.app.getType() == ApplicationType.Desktop) {
            Gdx.input.setCursorCatched(true);
        }
    }

    public void follow(Player player) {
        camera.position.set((float) player.x(), (float) (player.y() + GameConfig.PLAYER_EYE_HEIGHT), (float) player.z());
        camera.update();
    }

    public double yawRadians() {
        return Math.toRadians(yaw);
    }

    public void updateLook() {

        if (Gdx.input.isKeyJustPressed(Input.Keys.ESCAPE)) {

            cursorCaptured = !cursorCaptured;

            Gdx.input.setCursorCatched(cursorCaptured);
        }

        if (!cursorCaptured) {
            return;
        }

        rotate(Gdx.input.getDeltaX() * GameConfig.MOUSE_SENSITIVITY,
                -Gdx.input.getDeltaY() * GameConfig.MOUSE_SENSITIVITY);
    }

    public void rotate(float yawDelta, float pitchDelta) {
        yaw += yawDelta;
        pitch += pitchDelta;
        pitch = Math.max(-89f, Math.min(89f, pitch));

        updateDirection();
    }

    private void updateDirection() {

        float yawRad = (float) Math.toRadians(yaw);
        float pitchRad = (float) Math.toRadians(pitch);

        camera.direction.set(
            (float) (Math.cos(yawRad) * Math.cos(pitchRad)),
            (float) Math.sin(pitchRad),
            (float) (Math.sin(yawRad) * Math.cos(pitchRad))
        ).nor();

        camera.up.set(Vector3.Y);
    }

    public PerspectiveCamera getCamera() {
        return camera;
    }

    public void resize(int width, int height) {

        camera.viewportWidth = Math.max(1, width);
        camera.viewportHeight = Math.max(1, height);

        camera.update();
    }
}

