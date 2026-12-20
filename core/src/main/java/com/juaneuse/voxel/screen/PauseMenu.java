package com.juaneuse.voxel.screen;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Dialog;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.viewport.ExtendViewport;
import com.juaneuse.voxel.rendering.GraphicsDisposal;

/** Session-owned modal Stage. It receives input exclusively while the game is paused. */
final class PauseMenu implements Disposable {
    private final Stage stage;
    private final MenuSkin skin;
    private final Runnable leave;
    private final Label notice;
    private Dialog confirmation;
    private boolean disposed;

    PauseMenu(MenuSkin skin, String worldName, Runnable continueGame, Runnable leave) {
        this.skin = skin;
        this.leave = leave;
        stage = new Stage(new ExtendViewport(640, 360));
        try {
            Table root = new Table();
            root.setFillParent(true);
            root.setBackground(skin.getDrawable("scrim"));
            Table panel = new Table();
            panel.setBackground(skin.getDrawable("panel"));
            panel.pad(22);
            panel.defaults().width(252).padBottom(8);
            var title = new Label("Pausa", skin);
            title.setFontScale(2f);
            panel.add(title).left().row();
            Label world = new Label(worldName, skin, "muted");
            world.setWrap(true);
            panel.add(world).left().padBottom(16).row();
            notice = new Label("", skin, "error");
            notice.setWrap(true);
            panel.add(notice).left().row();
            panel.add(MenuScreen.button(skin, "Continuar", "primary", continueGame)).height(48).row();
            panel.add(MenuScreen.button(skin, "Volver al menú principal", "default", this::confirm)).height(44);
            root.add(panel);
            stage.addActor(root);
        } catch (RuntimeException | Error failure) {
            GraphicsDisposal.release(failure, stage);
            throw failure;
        }
    }

    void notice(String message) {
        notice.setText(message);
    }

    private void confirm() {
        confirmation = MenuScreen.dialog(skin, "¿Volver al menú?",
                "Este mundo no tiene guardado permanente. Los cambios se perderán al salir.");
        confirmation.button("Cancelar");
        confirmation.button(MenuScreen.button(skin, "Salir del mundo", "primary", leave));
        confirmation.show(stage, null);
    }

    boolean dismissConfirmation() {
        if (confirmation == null || confirmation.getStage() == null) return false;
        confirmation.hide(null);
        return true;
    }

    void activate() {
        Gdx.input.setInputProcessor(stage);
    }

    void deactivate() {
        if (Gdx.input.getInputProcessor() == stage) Gdx.input.setInputProcessor(null);
        stage.cancelTouchFocus();
    }

    void resize(int width, int height) {
        MenuScreen.resizeStage(stage, width, height);
    }

    void render(float delta) {
        Gdx.gl.glDisable(GL20.GL_DEPTH_TEST);
        stage.getViewport().apply();
        stage.act(Math.min(delta, 0.05f));
        stage.draw();
    }

    @Override
    public void dispose() {
        if (disposed) return;
        disposed = true;
        GraphicsDisposal.rethrow(GraphicsDisposal.release(GraphicsDisposal.release(null, this::deactivate), stage));
    }
}
