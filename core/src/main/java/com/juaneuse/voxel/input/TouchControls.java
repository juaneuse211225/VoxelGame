package com.juaneuse.voxel.input;

import java.util.ArrayDeque;

import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Vector2;
import com.juaneuse.voxel.engine.block.BlockDefinition;
import com.juaneuse.voxel.player.CameraController;

/** Android controls. Layout units scale with the shorter side of the screen. */
public final class TouchControls extends InputAdapter {
    private static final float SHORT_SIDE = 360f;
    private static final float STICK_CENTER = 84f;
    private static final float STICK_RADIUS = 58f;
    private static final float BUTTON_SIZE = 54f;
    private static final float MARGIN = 18f;
    private static final float GAP = 8f;
    private static final float LOOK_SENSITIVITY = 0.32f;
    private static final BlockDefinition[] BLOCKS = {BlockDefinition.GRASS, BlockDefinition.DIRT, BlockDefinition.STONE};
    private static final Color[] BLOCK_COLORS = {new Color(0x5f9e48ff), new Color(0x9b6243ff), new Color(0x8895a4ff)};

    private final CameraController camera;
    private final Vector2 movement = new Vector2();
    private final ArrayDeque<BlockDefinition> edits = new ArrayDeque<>();
    private boolean jumpQueued;
    private boolean pauseQueued;
    private int selected;
    private int stickPointer = -1;
    private int lookPointer = -1;
    private int lookX, lookY;
    private int screenHeight;
    private float scale, width, height;

    public TouchControls(CameraController camera, int screenWidth, int screenHeight) {
        this.camera = camera;
        resize(screenWidth, screenHeight);
    }

    public void resize(int screenWidth, int screenHeight) {
        this.screenHeight = Math.max(1, screenHeight);
        scale = Math.max(1, Math.min(screenWidth, screenHeight)) / SHORT_SIDE;
        width = Math.max(1, screenWidth) / scale;
        height = this.screenHeight / scale;
        reset();
    }

    public float forward() {
        return movement.y;
    }

    public float strafe() {
        return movement.x;
    }

    public BlockDefinition pollEdit() {
        return edits.poll();
    }

    public boolean consumeJump() {
        boolean jump = jumpQueued;
        jumpQueued = false;
        return jump;
    }

    public boolean consumePause() {
        boolean pause = pauseQueued;
        pauseQueued = false;
        return pause;
    }

    @Override
    public boolean touchDown(int screenX, int screenY, int pointer, int button) {
        float x = screenX / scale;
        float y = (screenHeight - screenY) / scale;
        if (inside(x, y, actionX(false), height - MARGIN - BUTTON_SIZE)) {
            pauseQueued = true;
            return true;
        }
        for (int i = 0; i < BLOCKS.length; i++) {
            if (inside(x, y, selectorX(i), height - MARGIN - BUTTON_SIZE)) {
                selected = i;
                return true;
            }
        }
        if (inside(x, y, actionX(false), jumpY())) {
            jumpQueued = true;
            return true;
        }
        if (inside(x, y, actionX(true), MARGIN)) {
            edits.add(BlockDefinition.AIR);
            return true;
        }
        if (inside(x, y, actionX(false), MARGIN)) {
            edits.add(BLOCKS[selected]);
            return true;
        }
        if (stickPointer < 0 && Vector2.dst2(x, y, STICK_CENTER, STICK_CENTER) <= STICK_RADIUS * STICK_RADIUS) {
            stickPointer = pointer;
            moveStick(x, y);
            return true;
        }
        if (lookPointer < 0 && x >= width / 2) {
            lookPointer = pointer;
            lookX = screenX;
            lookY = screenY;
            return true;
        }
        return false;
    }

    @Override
    public boolean touchDragged(int screenX, int screenY, int pointer) {
        if (pointer == stickPointer) {
            moveStick(screenX / scale, (screenHeight - screenY) / scale);
            return true;
        }
        if (pointer == lookPointer) {
            camera.rotate((screenX - lookX) * LOOK_SENSITIVITY / scale,
                    (lookY - screenY) * LOOK_SENSITIVITY / scale);
            lookX = screenX;
            lookY = screenY;
            return true;
        }
        return false;
    }

    @Override
    public boolean touchUp(int screenX, int screenY, int pointer, int button) {
        if (pointer == stickPointer) {
            stickPointer = -1;
            movement.setZero();
            return true;
        }
        if (pointer == lookPointer) {
            lookPointer = -1;
            return true;
        }
        return false;
    }

    @Override
    public boolean touchCancelled(int screenX, int screenY, int pointer, int button) {
        return touchUp(screenX, screenY, pointer, button);
    }

    public void reset() {
        stickPointer = -1;
        lookPointer = -1;
        movement.setZero();
        edits.clear();
        jumpQueued = false;
        pauseQueued = false;
    }

    /** Draw inside the HUD's filled shape pass. Its projection uses screen pixels. */
    public void draw(ShapeRenderer shapes) {
        shapes.setColor(0.12f, 0.16f, 0.20f, 1f);
        shapes.circle(STICK_CENTER * scale, STICK_CENTER * scale, STICK_RADIUS * scale, 40);
        shapes.setColor(0.45f, 0.52f, 0.60f, 1f);
        shapes.circle((STICK_CENTER + movement.x * 39) * scale,
                (STICK_CENTER + movement.y * 39) * scale, 19 * scale, 32);
        for (int i = 0; i < BLOCKS.length; i++) {
            float x = selectorX(i), y = height - MARGIN - BUTTON_SIZE;
            shapes.setColor(i == selected ? Color.WHITE : Color.DARK_GRAY);
            rect(shapes, x, y, BUTTON_SIZE, BUTTON_SIZE);
            shapes.setColor(BLOCK_COLORS[i]);
            rect(shapes, x + 5, y + 5, BUTTON_SIZE - 10, BUTTON_SIZE - 10);
        }
        drawAction(shapes, actionX(true), false);
        drawAction(shapes, actionX(false), true);
        drawJump(shapes);
        float x = actionX(false), y = height - MARGIN - BUTTON_SIZE;
        shapes.setColor(0.12f, 0.16f, 0.20f, 1f);
        rect(shapes, x, y, BUTTON_SIZE, BUTTON_SIZE);
        shapes.setColor(Color.WHITE);
        rect(shapes, x + 18, y + 15, 6, 24);
        rect(shapes, x + 30, y + 15, 6, 24);
    }

    private void moveStick(float x, float y) {
        movement.set((x - STICK_CENTER) / (STICK_RADIUS - 19), (y - STICK_CENTER) / (STICK_RADIUS - 19)).limit(1);
    }

    private float selectorX(int index) {
        return (width - 3 * BUTTON_SIZE - 2 * GAP) / 2 + index * (BUTTON_SIZE + GAP);
    }

    private float actionX(boolean breaking) {
        return width - MARGIN - BUTTON_SIZE - (breaking ? BUTTON_SIZE + GAP : 0);
    }

    private static float jumpY() {
        return MARGIN + BUTTON_SIZE + GAP;
    }

    private static boolean inside(float x, float y, float left, float bottom) {
        return x >= left && x < left + BUTTON_SIZE && y >= bottom && y < bottom + BUTTON_SIZE;
    }

    private void drawAction(ShapeRenderer shapes, float x, boolean placing) {
        shapes.setColor(0.12f, 0.16f, 0.20f, 1f);
        rect(shapes, x, MARGIN, BUTTON_SIZE, BUTTON_SIZE);
        shapes.setColor(Color.WHITE);
        rect(shapes, x + 14, MARGIN + 25, 26, 4);
        if (placing) {
            rect(shapes, x + 25, MARGIN + 14, 4, 26);
        }
    }

    private void drawJump(ShapeRenderer shapes) {
        float x = actionX(false), y = jumpY();
        shapes.setColor(0.12f, 0.16f, 0.20f, 1f);
        rect(shapes, x, y, BUTTON_SIZE, BUTTON_SIZE);
        shapes.setColor(Color.WHITE);
        rect(shapes, x + 24, y + 13, 6, 17);
        shapes.triangle((x + 14) * scale, (y + 27) * scale, (x + 40) * scale, (y + 27) * scale,
                (x + 27) * scale, (y + 41) * scale);
    }

    private void rect(ShapeRenderer shapes, float x, float y, float w, float h) {
        shapes.rect(x * scale, y * scale, w * scale, h * scale);
    }
}
