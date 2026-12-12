package com.juaneuse.voxel.screen;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.scenes.scene2d.ui.Dialog;
import com.juaneuse.voxel.Main;
import com.juaneuse.voxel.core.GameConfig;
import com.juaneuse.voxel.rendering.GraphicsDisposal;

public final class MainMenuScreen extends MenuScreen {
    private Dialog credits;

    public MainMenuScreen(Main game) {
        super(game);
        try {
            var panel = card();
            panel.defaults().width(270).padBottom(8);
            panel.add(label(GameConfig.TITLE, "default", 3.3f)).left().row();
            panel.add(label("A world that lives", "accent", 1.25f)).left().row();
            panel.add(label("Versión prealfa", "muted", 0.95f)).left().padBottom(18).row();
            panel.add(button(skin, "Jugar", "primary", () -> game.requestScreen(() -> new CreateWorldScreen(game))))
                    .height(48).row();
            panel.add(button(skin, "Créditos", "default", this::showCredits)).height(44).row();
            if (!Main.isAndroid()) {
                panel.add(button(skin, "Salir", "default", Gdx.app::exit)).height(44);
            }
        } catch (RuntimeException | Error failure) {
            GraphicsDisposal.release(failure, this);
            throw failure;
        }
    }

    private void showCredits() {
        credits = dialog(skin, "Créditos", "Stratawild · Proyecto de juaneuse\nDesarrollado con LibGDX.");
        credits.button("Cerrar");
        credits.show(stage, null);
    }

    @Override
    public void render(float delta) {
        if (Main.backPressed()) {
            if (credits != null && credits.getStage() != null) credits.hide(null);
            else if (Main.isAndroid()) Gdx.app.exit();
        }
        super.render(delta);
    }
}
