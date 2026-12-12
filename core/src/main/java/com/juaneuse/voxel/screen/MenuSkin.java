package com.juaneuse.voxel.screen;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.PixmapTextureData;
import com.badlogic.gdx.scenes.scene2d.ui.Label.LabelStyle;
import com.badlogic.gdx.scenes.scene2d.ui.ProgressBar.ProgressBarStyle;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton.TextButtonStyle;
import com.badlogic.gdx.scenes.scene2d.ui.TextField.TextFieldStyle;
import com.badlogic.gdx.scenes.scene2d.ui.Window.WindowStyle;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import com.juaneuse.voxel.rendering.GraphicsDisposal;

/** Application-owned Scene2D resources. Generated textures retain their context-restoration data. */
public final class MenuSkin extends Skin {
    private static final Color TEXT = Color.valueOf("f3efdf");
    private static final Color MUTED = Color.valueOf("c3caba");
    private static final Color ACCENT = Color.valueOf("d9b97b");
    private static final Color PANEL = Color.valueOf("202b25");
    private static final Color FIELD = Color.valueOf("121c18");

    public MenuSkin() {
        try {
            var font = new BitmapFont();
            add("menuFont", font);
            createTexture("white", Color.WHITE, Color.WHITE, 1);
            createTexture("landscape", Color.valueOf("3a5546"), Color.valueOf("141d19"), 128);
            add("panel", newDrawable("white", PANEL), Drawable.class);
            add("scrim", newDrawable("white", new Color(0.04f, 0.07f, 0.06f, 0.67f)), Drawable.class);
            add("default", new LabelStyle(font, TEXT));
            add("muted", new LabelStyle(font, MUTED));
            add("accent", new LabelStyle(font, ACCENT));
            add("error", new LabelStyle(font, Color.valueOf("ffbd9f")));

            var button = new TextButtonStyle(newDrawable("white", Color.valueOf("344138")),
                    newDrawable("white", FIELD), newDrawable("white", Color.valueOf("52634b")), font);
            button.over = newDrawable("white", Color.valueOf("44584a"));
            button.disabled = newDrawable("white", FIELD);
            button.fontColor = TEXT;
            button.disabledFontColor = MUTED;
            add("default", button);
            var primary = new TextButtonStyle(button);
            primary.up = newDrawable("white", Color.valueOf("516844"));
            primary.over = newDrawable("white", Color.valueOf("617951"));
            add("primary", primary);

            var field = new TextFieldStyle(font, TEXT, newDrawable("white", ACCENT),
                    newDrawable("white", Color.valueOf("586848")), newDrawable("white", FIELD));
            field.focusedBackground = newDrawable("white", Color.valueOf("29382e"));
            field.background.setLeftWidth(12);
            field.background.setRightWidth(12);
            field.focusedBackground.setLeftWidth(12);
            field.focusedBackground.setRightWidth(12);
            field.cursor.setMinWidth(2);
            field.messageFontColor = MUTED;
            add("default", field);

            var progress = new ProgressBarStyle(newDrawable("white", FIELD), null);
            progress.background.setMinHeight(12);
            progress.knobBefore = newDrawable("white", ACCENT);
            progress.knobBefore.setMinHeight(12);
            add("default-horizontal", progress);

            var window = new WindowStyle(font, TEXT, newDrawable("white", PANEL));
            window.background.setTopHeight(32);
            window.background.setBottomHeight(12);
            window.background.setLeftWidth(16);
            window.background.setRightWidth(16);
            window.stageBackground = getDrawable("scrim");
            add("default", window);
        } catch (RuntimeException | Error failure) {
            GraphicsDisposal.release(failure, this);
            throw failure;
        }
    }

    private void createTexture(String name, Color top, Color bottom, int rows) {
        var pixels = new Pixmap(1, rows, Pixmap.Format.RGBA8888);
        add(name, pixels);
        Color color = new Color();
        for (int y = 0; y < rows; y++) {
            color.set(top).lerp(bottom, (float) y / Math.max(1, rows - 1));
            pixels.drawPixel(0, y, Color.rgba8888(color));
        }
        var texture = new Texture(new PixmapTextureData(pixels, null, false, false, true));
        add(name, texture);
        texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        add(name, new TextureRegionDrawable(new TextureRegion(texture)), Drawable.class);
    }
}
