package com.juaneuse.voxel.screen;

import java.util.Locale;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ProgressBar;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.juaneuse.voxel.Main;
import com.juaneuse.voxel.core.GameConfig;
import com.juaneuse.voxel.rendering.GraphicsDisposal;
import com.juaneuse.voxel.rendering.WorldRenderer;
import com.juaneuse.voxel.world.WorldLoadingTask;
import com.juaneuse.voxel.world.WorldSettings;

import static com.juaneuse.voxel.world.WorldLoadingTask.Stage.*;

final class LoadingScreen extends MenuScreen {
    private final CreateWorldScreen.Draft draft;
    private final WorldLoadingTask<WorldRenderer, GameScreen> task;
    private final Label status;
    private final Label percentage;
    private final ProgressBar progress;
    private final TextButton cancel;
    private boolean presented;
    private boolean leaving;
    private boolean failed;
    private boolean disposed;
    private int shownPercent = -1;
    private long loadStart;

    LoadingScreen(Main game, WorldSettings settings, CreateWorldScreen.Draft draft) {
        super(game);
        this.draft = draft;
        try {
            task = new WorldLoadingTask<>(settings, world -> world.streaming() == null ? new WorldRenderer(world.renderAccess(), settings.seed())
                            : new WorldRenderer(world.streaming(), settings.seed()),
                    (world, renderer, spawn) -> new GameScreen(game, settings, world, renderer, spawn),
                    GameConfig.LOAD_COLUMNS_PER_FRAME, GameConfig.LOAD_MESHES_PER_FRAME,
                    GameConfig.LOAD_BUDGET_NS, System::nanoTime);
            if (settings.infinite()) task.useJobs(game.jobs());
            var panel = card();
            panel.defaults().width(380).left().padBottom(8);
            panel.add(label(GameConfig.TITLE, "accent", 2.4f)).padBottom(16).row();
            var worldName = label(settings.name(), "default", 1.3f);
            worldName.setWrap(true);
            panel.add(worldName).row();
            panel.add(label("Semilla " + settings.seed(), "muted", 1f)).row();
            status = label("Preparando el mundo...", "default", 1);
            panel.add(status).padTop(6).row();
            progress = new ProgressBar(0, 100, 1, false, skin);
            panel.add(progress).height(12).row();
            percentage = label("0 %", "muted", 1);
            panel.add(percentage).row();
            cancel = button(skin, "Cancelar", "default", this::back);
            panel.add(cancel).width(130).height(44).padTop(8);
        } catch (RuntimeException | Error failure) {
            GraphicsDisposal.release(failure, super::dispose);
            throw failure;
        }
    }

    @Override
    public void render(float delta) {
        if (Main.backPressed()) back();
        if (!presented || leaving || failed) {
            super.render(delta);
            presented = true;
            return;
        }
        try {
            if (loadStart == 0) loadStart = System.nanoTime();
            task.update();
        } catch (RuntimeException failure) {
            failed = true;
            Gdx.app.error("Stratawild", "World initialization failed", failure);
            cancel.setText("Volver");
        }
        status.setText(failed ? "No se pudo cargar el mundo." : switch (task.stage()) {
            case PREPARE -> "Preparando el mundo...";
            case TERRAIN -> "Generando terreno...";
            case SPAWN -> "Buscando un punto de aparición...";
            case GRAPHICS -> "Preparando los recursos gráficos...";
            case MESHES -> "Construyendo las mallas...";
            case SESSION -> "Preparando la partida...";
            case READY -> "Mundo listo";
            default -> "";
        });
        if (!failed) {
            int value = (int) (task.progress() * 100);
            if (value != shownPercent) {
                shownPercent = value;
                percentage.setText(value + " %");
                progress.setValue(value);
            }
        }
        super.render(delta);
        if (!failed && task.stage() == WorldLoadingTask.Stage.READY) {
            Gdx.app.debug("Stratawild", String.format(Locale.ROOT,
                    "Load %.1f ms, prepare %.1f, terrain stage %.1f, spawn %.1f, graphics %.1f, mesh stage %.1f"
                            + " | geometry elapsed %.1f, upload observed %.1f, max update %.1f ms",
                    (System.nanoTime() - loadStart) / 1e6, task.stageNs(PREPARE) / 1e6, task.terrainNs() / 1e6,
                    task.stageNs(SPAWN) / 1e6, task.stageNs(GRAPHICS) / 1e6, task.meshNs() / 1e6,
                    task.geometryNs() / 1e6, task.uploadNs() / 1e6, task.maxUpdateNs() / 1e6));
            leaving = game.requestScreen(task::takeSession);
        }
    }

    private void back() {
        if (leaving) return;
        leaving = game.requestScreen(() -> new CreateWorldScreen(game, draft,
                failed ? "No se pudo cargar el mundo. Revisa la configuración." : ""));
    }

    @Override
    public void dispose() {
        if (disposed) return;
        disposed = true;
        Throwable failure = GraphicsDisposal.release(null, task);
        GraphicsDisposal.rethrow(GraphicsDisposal.release(failure, super::dispose));
    }
}
