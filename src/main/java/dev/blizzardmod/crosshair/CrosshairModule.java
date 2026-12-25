package dev.blizzardmod.crosshair;

import com.google.gson.JsonObject;
import dev.blizzardmod.core.Module;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.layouts.Layout;
import net.minecraft.client.renderer.RenderPipelines;

public final class CrosshairModule extends Module {
    /** Percent. The minimum is above 0 so that a faint crosshair cannot be mistaken for a missing one. */
    public static final int MIN_OPACITY = 5;
    public static final int MAX_OPACITY = 100;
    /** Screen pixels. */
    public static final int MIN_THICKNESS = 1;
    public static final int MAX_THICKNESS = 6;

    private CrosshairShape shape = CrosshairShape.VANILLA;
    private CrosshairColor color = CrosshairColor.VANILLA;
    private int customRgb = CrosshairColor.CUSTOM.rgb();
    private int opacity = MAX_OPACITY;
    private boolean outline;
    private int outlineThickness = 1;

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

    public boolean outline() {
        return outline;
    }

    public void setOutline(boolean outline) {
        this.outline = outline;
    }

    public int outlineThickness() {
        return outlineThickness;
    }

    public void setOutlineThickness(int pixels) {
        this.outlineThickness = Math.clamp(pixels, MIN_THICKNESS, MAX_THICKNESS);
    }

    private int alpha() {
        return Math.round(opacity * 255 / 100f);
    }

    public int rgb(CrosshairColor choice) {
        return choice == CrosshairColor.CUSTOM ? customRgb : choice.rgb();
    }

    /**
     * Draws a shape in the chosen color and opacity. RenderPipelines.CROSSHAIR, which the game uses, inverts
     * the background; GUI_TEXTURED shows the color itself, fully solid at 100 % opacity.
     */
    public void draw(GuiGraphicsExtractor graphics, CrosshairShape shape, int x, int y, int width, int height) {
        if (shape == CrosshairShape.NONE) {
            return;
        }
        if (color == CrosshairColor.VANILLA) {
            // This pipeline ignores alpha: the brighter the sprite, the more it inverts.
            graphics.blitSprite(RenderPipelines.CROSSHAIR, shape.sprite(), x, y, width, height,
                    0xFF000000 | alpha() * 0x010101);
        } else {
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, shape.sprite(), x, y, width, height,
                    alpha() << 24 | rgb(color));
        }
    }

    /** Draws the chosen shape, with its outline if enabled, where the game draws its own 15x15 crosshair. */
    public void drawInGame(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        if (outline && shape != CrosshairShape.NONE) {
            CrosshairOutline.draw(graphics, shape, x, y, width, outlineThickness, alpha());
        }
        draw(graphics, shape, x, y, width, height);
    }

    @Override
    public Layout createOptions(Font font, int width) {
        return new CrosshairSettings(this, font).createLayout(width);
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
        if (saved.has("outline")) {
            outline = saved.get("outline").getAsBoolean();
        }
        if (saved.has("outlineThickness")) {
            setOutlineThickness(saved.get("outlineThickness").getAsInt());
        }
    }

    @Override
    protected void write(JsonObject saved) {
        saved.addProperty("shape", shape.id());
        saved.addProperty("color", color.id());
        saved.addProperty("customColor", CrosshairColor.toHtml(customRgb));
        saved.addProperty("opacity", opacity);
        saved.addProperty("outline", outline);
        saved.addProperty("outlineThickness", outlineThickness);
    }
}
