package dev.blizzardmod.crosshair;

import com.google.gson.JsonObject;
import dev.blizzardmod.core.Module;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;

public final class CrosshairModule extends Module {
    /** Percent. The minimum is above 0 so that a faint crosshair cannot be mistaken for a missing one. */
    public static final int MIN_OPACITY = 5;
    public static final int MAX_OPACITY = 100;

    private CrosshairShape shape = CrosshairShape.PLUS_DOT;
    private CrosshairColor color = CrosshairColor.GREEN;
    private int customRgb = CrosshairColor.CUSTOM.rgb();
    private int opacity = MAX_OPACITY;

    public CrosshairModule() {
        super("crosshair", true);
    }

    public CrosshairShape shape() {
        return shape;
    }

    public void setShape(CrosshairShape shape) {
        this.shape = shape;
    }

    public CrosshairColor color() {
        return color;
    }

    public void setColor(CrosshairColor color) {
        this.color = color;
    }

    public int customRgb() {
        return customRgb;
    }

    public void setCustomRgb(int rgb) {
        this.customRgb = rgb;
    }

    public int opacity() {
        return opacity;
    }

    public void setOpacity(int percent) {
        this.opacity = Math.clamp(percent, MIN_OPACITY, MAX_OPACITY);
    }

    public int rgb(CrosshairColor choice) {
        return choice == CrosshairColor.CUSTOM ? customRgb : choice.rgb();
    }

    /**
     * Draws a shape in the chosen color and opacity. Vanilla uses RenderPipelines.CROSSHAIR, which
     * inverts the background; GUI_TEXTURED shows the color itself, fully solid at 100 % opacity.
     */
    public void draw(GuiGraphicsExtractor graphics, CrosshairShape shape, int x, int y, int width, int height) {
        if (shape != CrosshairShape.NONE) {
            int alpha = Math.round(opacity * 255 / 100f);
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, shape.sprite(), x, y, width, height,
                    alpha << 24 | rgb(color));
        }
    }

    @Override
    public boolean hasSettings() {
        return true;
    }

    @Override
    public Screen createSettingsScreen(Screen parent) {
        return new CrosshairScreen(parent, this);
    }

    @Override
    protected void read(JsonObject saved) {
        if (saved.has("shape")) {
            String id = saved.get("shape").getAsString();
            for (CrosshairShape value : CrosshairShape.values()) {
                if (value.id().equals(id)) {
                    shape = value;
                }
            }
        }
        if (saved.has("color")) {
            String id = saved.get("color").getAsString();
            for (CrosshairColor value : CrosshairColor.values()) {
                if (value.id().equals(id)) {
                    color = value;
                }
            }
        }
        if (saved.has("customColor")) {
            customRgb = CrosshairColor.parseHtml(saved.get("customColor").getAsString()).orElse(customRgb);
        }
        if (saved.has("opacity")) {
            setOpacity(saved.get("opacity").getAsInt());
        }
    }

    @Override
    protected void write(JsonObject saved) {
        saved.addProperty("shape", shape.id());
        saved.addProperty("color", color.id());
        saved.addProperty("customColor", CrosshairColor.toHtml(customRgb));
        saved.addProperty("opacity", opacity);
    }
}
