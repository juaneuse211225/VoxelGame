package com.juaneuse.voxel.screen;

import java.util.concurrent.ThreadLocalRandom;

import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.juaneuse.voxel.Main;
import com.juaneuse.voxel.core.GameConfig;
import com.juaneuse.voxel.rendering.GraphicsDisposal;
import com.juaneuse.voxel.world.WorldSettings;

final class CreateWorldScreen extends MenuScreen {
    record Draft(String name, String seed, boolean collisionTest) {}

    private final TextField name;
    private final TextField seed;
    private final Label error;
    private boolean collisionTest;
    private TextButton mode;
    private boolean leaving;

    CreateWorldScreen(Main game) {
        this(game, new Draft(WorldSettings.DEFAULT_NAME, Long.toString(GameConfig.WORLD_SEED), false), "");
    }

    CreateWorldScreen(Main game, Draft draft, String message) {
        super(game);
        try {
            collisionTest = draft.collisionTest();
            var panel = card();
            panel.defaults().padBottom(6);
            panel.add(label("Crear mundo", "default", 2f)).colspan(2).left().padBottom(12).row();
            panel.add(label("Nombre", "muted", 1)).colspan(2).left().row();
            name = new TextField("", skin);
            name.setOnlyFontChars(false);
            name.setText(draft.name());
            panel.add(name).width(394).height(40).colspan(2).row();
            panel.add(label("Semilla · 742019 reproduce el mundo de referencia", "muted", 1)).colspan(2).left().row();
            seed = new TextField("", skin);
            seed.setOnlyFontChars(false);
            seed.setText(draft.seed());
            seed.setMessageText("Vacía = aleatoria");
            panel.add(seed).width(258).height(40);
            panel.add(button(skin, "Aleatoria", "default",
                    () -> seed.setText(Long.toString(ThreadLocalRandom.current().nextLong()))))
                    .width(126).height(40).padLeft(10).row();
            mode = button(skin, modeText(), "default", () -> {
                collisionTest = !collisionTest;
                mode.setText(modeText());
            });
            panel.add(mode).colspan(2).growX().height(38).row();
            error = label(message, "error", 1);
            panel.add(error).colspan(2).left().minHeight(20).row();
            panel.add(button(skin, "Volver", "default", this::back)).width(112).height(44).left();
            panel.add(button(skin, "Crear mundo", "primary", this::create)).width(126).height(44).padLeft(10);
        } catch (RuntimeException | Error failure) {
            GraphicsDisposal.release(failure, this);
            throw failure;
        }
    }

    private String modeText() {
        return collisionTest ? "Terreno: prueba de colisiones" : "Terreno: infinito procedural";
    }

    private void create() {
        if (leaving) return;
        var draft = new Draft(name.getText(), seed.getText(), collisionTest);
        try {
            var settings = WorldSettings.fromForm(draft.name(), draft.seed(), draft.collisionTest(),
                    () -> ThreadLocalRandom.current().nextLong());
            leaving = game.requestScreen(() -> new LoadingScreen(game, settings, draft));
        } catch (IllegalArgumentException invalid) {
            error.setText(invalid.getMessage());
        }
    }

    private void back() {
        if (!leaving) leaving = game.requestScreen(() -> new MainMenuScreen(game));
    }

    @Override
    public void render(float delta) {
        if (Main.backPressed()) back();
        super.render(delta);
    }
}
