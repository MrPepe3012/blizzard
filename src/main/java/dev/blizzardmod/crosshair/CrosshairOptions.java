package dev.blizzardmod.crosshair;

import dev.blizzardmod.gui.OptionList;
import dev.blizzardmod.gui.TileButton;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** The crosshair's part of the menu. Every shape is drawn in the chosen color and opacity. */
final class CrosshairOptions {
    private static final int SHAPE_COLUMNS = 7;
    private static final int SHAPE_HEIGHT = 22;
    private static final int SPRITE = 15;
    private static final int COLOR_HEIGHT = 18;
    private static final int SWATCH = 10;
    private static final int NONE_WIDTH = 7;
    private static final int NONE_COLOR = 0xFF7D8792;

    private CrosshairOptions() {
    }

    static void add(CrosshairModule module, OptionList options) {
        options.tiles("blizzardmod.crosshair.shape", () -> module.shape().label(), SHAPE_COLUMNS, shapes(module));
        options.gap();
        options.tiles("blizzardmod.crosshair.color", () -> module.color().label(), CrosshairColor.values().length,
                colors(module));
        options.text("blizzardmod.crosshair.html", CrosshairColor.toHtml(module.customRgb()),
                text -> CrosshairColor.parseHtml(text).isPresent(),
                text -> {
                    module.setCustomRgb(CrosshairColor.parseHtml(text).getAsInt());
                    module.setColor(CrosshairColor.CUSTOM);
                });
        options.slider("blizzardmod.crosshair.opacity", CrosshairModule.MIN_OPACITY, CrosshairModule.MAX_OPACITY,
                module.opacity(), module::setOpacity,
                percent -> Component.translatable("blizzardmod.crosshair.opacity.value", percent));
    }

    private static List<TileButton> shapes(CrosshairModule module) {
        List<TileButton> tiles = new ArrayList<>();
        for (CrosshairShape shape : CrosshairShape.values()) {
            tiles.add(new TileButton(SHAPE_HEIGHT, shape.label(), () -> module.shape() == shape,
                    () -> module.setShape(shape),
                    (graphics, x, y, width, height) -> {
                        if (shape == CrosshairShape.NONE) {
                            int left = x + (width - NONE_WIDTH) / 2;
                            int top = y + height / 2 - 1;
                            graphics.fill(left, top, left + NONE_WIDTH, top + 1, NONE_COLOR);
                        } else {
                            module.draw(graphics, shape, x + (width - SPRITE) / 2, y + (height - SPRITE) / 2,
                                    SPRITE, SPRITE);
                        }
                    }));
        }
        return tiles;
    }

    private static List<TileButton> colors(CrosshairModule module) {
        List<TileButton> tiles = new ArrayList<>();
        for (CrosshairColor color : CrosshairColor.values()) {
            tiles.add(new TileButton(COLOR_HEIGHT, color.label(), () -> module.color() == color,
                    () -> module.setColor(color),
                    (graphics, x, y, width, height) -> {
                        int left = x + (width - SWATCH) / 2;
                        int top = y + (height - SWATCH) / 2 - 1;
                        graphics.fill(left, top, left + SWATCH, top + SWATCH, 0xFF000000 | module.rgb(color));
                        if (color == CrosshairColor.CUSTOM) {
                            graphics.text(Minecraft.getInstance().font, "#", left + 3, top + 2,
                                    contrast(module.customRgb()), false);
                        }
                    }));
        }
        return tiles;
    }

    private static int contrast(int rgb) {
        int luma = 299 * (rgb >> 16 & 0xFF) + 587 * (rgb >> 8 & 0xFF) + 114 * (rgb & 0xFF);
        return luma > 128_000 ? 0xFF000000 : 0xFFFFFFFF;
    }
}
