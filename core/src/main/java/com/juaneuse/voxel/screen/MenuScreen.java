package com.juaneuse.voxel.screen;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.ScreenAdapter;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Dialog;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.utils.viewport.ExtendViewport;
import com.juaneuse.voxel.Main;

/** A menu owns its Stage. The application owns the skin shared by every Stage. */
abstract class MenuScreen extends ScreenAdapter {
    protected final Main game;
    protected final MenuSkin skin;
    protected final Stage stage;
    protected final Table root;
    private boolean disposed;

    MenuScreen(Main game) {
        this.game = game;
        skin = game.ui();
        stage = new Stage(new ExtendViewport(640, 360));
        root = new Table();
        root.setFillParent(true);
        root.setBackground(skin.getDrawable("landscape"));
        stage.addActor(root);
    }

    protected Table card() {
        Table panel = new Table(skin);
        panel.setBackground(skin.getDrawable("panel"));
        panel.pad(14, 22, 14, 22);
        root.add(panel);
        return panel;
    }

    protected Label label(String value, String style, float scale) {
        Label label = new Label(value, skin, style);
        label.setFontScale(scale);
        return label;
    }

    static TextButton button(MenuSkin skin, String text, String style, Runnable action) {
        var button = new TextButton(text, skin, style);
        button.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                action.run();
            }
        });
        return button;
    }

    static Dialog dialog(MenuSkin skin, String title, String message) {
        Dialog dialog = new Dialog(title, skin) {
            @Override
            public void hide() {
                hide(null);
            }
        };
        dialog.setMovable(false);
        dialog.getContentTable().pad(14);
        dialog.getButtonTable().defaults().minWidth(102).minHeight(44).pad(4);
        Label text = new Label(message, skin);
        text.setWrap(true);
        dialog.getContentTable().add(text).width(310);
        return dialog;
    }

    @Override
    public final void show() {
        if (!Main.isAndroid()) Gdx.input.setCursorCatched(false);
        Gdx.input.setInputProcessor(stage);
    }

    @Override
    public void hide() {
        pause();
    }

    @Override
    public void pause() {
        if (Gdx.input.getInputProcessor() == stage) {
            if (Main.isAndroid() && stage.getKeyboardFocus() instanceof TextField) {
                Gdx.input.setOnscreenKeyboardVisible(false);
            }
            Gdx.input.setInputProcessor(null);
        }
        stage.unfocusAll();
    }

    @Override
    public void resume() {
        show();
    }

    @Override
    public final void resize(int width, int height) {
        resizeStage(stage, width, height);
    }

    static void resizeStage(Stage stage, int width, int height) {
        if (width <= 0 || height <= 0) return;
        stage.getViewport().update(width, height, true);
        for (Actor actor : stage.getActors()) {
            if (actor instanceof Dialog dialog) {
                dialog.setPosition((stage.getWidth() - dialog.getWidth()) / 2,
                        (stage.getHeight() - dialog.getHeight()) / 2);
            }
        }
    }

    @Override
    public void render(float delta) {
        Gdx.gl.glClearColor(0.08f, 0.11f, 0.09f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        Gdx.gl.glDisable(GL20.GL_DEPTH_TEST);
        stage.getViewport().apply();
        stage.act(Math.min(delta, 0.05f));
        stage.draw();
    }

    @Override
    public void dispose() {
        if (disposed) return;
        disposed = true;
        stage.dispose();
    }
}
