package com.juaneuse.voxel.player;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector3;
import com.juaneuse.voxel.core.GameConfig;


public class CameraController {

    private final PerspectiveCamera camera;

    private final Vector3 movement = new Vector3();
    private final Vector3 right = new Vector3();

    private float yaw = -135f;
    private float pitch = -17f;

    private boolean cursorCaptured = true;

    public CameraController() {

        camera = new PerspectiveCamera(
            GameConfig.FIELD_OF_VIEW,
            Gdx.graphics.getWidth(),
            Gdx.graphics.getHeight()
        );

        camera.position.set(GameConfig.WORLD_WIDTH / 2f + 21f, 18.5f, 36f);

        camera.near = GameConfig.NEAR_PLANE;
        camera.far = GameConfig.FAR_PLANE;

        updateDirection();

        camera.update();

        Gdx.input.setCursorCatched(true);
    }

    public void update(float delta) {

        handleMouse();
        handleKeyboard(delta);

        camera.update();
    }

    private void handleMouse() {

        if (Gdx.input.isKeyJustPressed(Input.Keys.ESCAPE)) {

            cursorCaptured = !cursorCaptured;

            Gdx.input.setCursorCatched(cursorCaptured);
        }

        if (!cursorCaptured) {
            return;
        }

        float mouseX = Gdx.input.getDeltaX();
        float mouseY = Gdx.input.getDeltaY();

        yaw += mouseX * GameConfig.MOUSE_SENSITIVITY;

        pitch -= mouseY * GameConfig.MOUSE_SENSITIVITY;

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

    private void handleKeyboard(float delta) {

        movement.setZero();

        float speed = GameConfig.PLAYER_SPEED * delta;

        // Movimiento horizontal hacia adelante
        if (Gdx.input.isKeyPressed(Input.Keys.W)) {
            movement.add(
                camera.direction.x,
                0,
                camera.direction.z
            );
        }

        // Movimiento horizontal hacia atrás
        if (Gdx.input.isKeyPressed(Input.Keys.S)) {
            movement.sub(
                camera.direction.x,
                0,
                camera.direction.z
            );
        }

        // Dirección lateral
        right.set(camera.direction).crs(Vector3.Y).nor();

        if (Gdx.input.isKeyPressed(Input.Keys.D)) {
            movement.add(right);
        }

        if (Gdx.input.isKeyPressed(Input.Keys.A)) {
            movement.sub(right);
        }

        if (movement.len2() > 0f) {
            movement.nor().scl(speed);
            camera.position.add(movement);
        }
    }

    public PerspectiveCamera getCamera() {
        return camera;
    }

    public void resize(int width, int height) {

        camera.viewportWidth = width;
        camera.viewportHeight = height;

        camera.update();
    }
}

