package dev.blizzardmod.crosshair;

import dev.blizzardmod.gui.PercentSlider;
import dev.blizzardmod.gui.Theme;
import dev.blizzardmod.gui.TileButton;
import java.util.OptionalInt;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.Layout;
import net.minecraft.client.gui.layouts.LayoutSettings;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.network.chat.Component;

/** The crosshair's options: shape, color and opacity. */
final class CrosshairSettings {
    private static final int SHAPE_COLUMNS = 7;
    private static final int SHAPE_TILE = 25;
    private static final int SPRITE = 15;
    private static final int COLOR_TILE = 18;
    private static final int GAP = 3;

    private final CrosshairModule module;
    private final Font font;
    private StringWidget shapeLabel;
    private StringWidget colorLabel;
    private EditBox htmlBox;

    CrosshairSettings(CrosshairModule module, Font font) {
        this.module = module;
        this.font = font;
    }

    Layout createLayout(int width) {
        LinearLayout content = LinearLayout.vertical().spacing(6);

        shapeLabel = content.addChild(new StringWidget(width, 9, Component.empty(), font));
        GridLayout shapes = content.addChild(new GridLayout().spacing(GAP));
        for (CrosshairShape shape : CrosshairShape.values()) {
            int index = shape.ordinal();
            shapes.addChild(new TileButton(SHAPE_TILE, SHAPE_TILE, shape.label(),
                    () -> module.shape() == shape,
                    () -> {
                        module.setShape(shape);
                        updateLabels();
                    },
                    (graphics, x, y) -> {
                        int inset = (SHAPE_TILE - SPRITE) / 2;
                        module.draw(graphics, shape, x + inset, y + inset, SPRITE, SPRITE);
                    }), index / SHAPE_COLUMNS, index % SHAPE_COLUMNS);
        }

        colorLabel = content.addChild(new StringWidget(width, 9, Component.empty(), font));
        LinearLayout colors = content.addChild(LinearLayout.horizontal().spacing(GAP));
        for (CrosshairColor color : CrosshairColor.values()) {
            colors.addChild(new TileButton(COLOR_TILE, COLOR_TILE, color.label(),
                    () -> module.color() == color,
                    () -> {
                        module.setColor(color);
                        updateLabels();
                    },
                    (graphics, x, y) -> {
                        graphics.fill(x + 3, y + 3, x + COLOR_TILE - 3, y + COLOR_TILE - 3,
                                0xFF000000 | module.rgb(color));
                        if (color == CrosshairColor.CUSTOM) {
                            graphics.text(font, "#", x + 6, y + 5, contrast(module.customRgb()), false);
                        }
                    }));
        }

        LinearLayout html = content.addChild(LinearLayout.horizontal().spacing(6));
        Component htmlName = Component.translatable("blizzardmod.crosshair.html");
        html.addChild(new StringWidget(htmlName.copy().withStyle(ChatFormatting.GRAY), font), LayoutSettings::alignVerticallyMiddle);
        htmlBox = html.addChild(new EditBox(font, 60, 16, htmlName));
        htmlBox.setMaxLength(7);
        htmlBox.setValue(CrosshairColor.toHtml(module.customRgb()));
        // Set after the initial value, so that opening the screen does not select the custom color.
        htmlBox.setResponder(this::onHtmlTyped);

        content.addChild(new PercentSlider(width, Component.translatable("blizzardmod.crosshair.opacity"),
                CrosshairModule.MIN_OPACITY, module.opacity(), module::setOpacity));

        updateLabels();
        return content;
    }

    private void onHtmlTyped(String text) {
        OptionalInt rgb = CrosshairColor.parseHtml(text);
        htmlBox.setTextColor(rgb.isPresent() ? Theme.TEXT : Theme.TEXT_INVALID);
        if (rgb.isPresent()) {
            module.setCustomRgb(rgb.getAsInt());
            module.setColor(CrosshairColor.CUSTOM);
            updateLabels();
        }
    }

    private void updateLabels() {
        shapeLabel.setMessage(Component.translatable("blizzardmod.crosshair.shape", module.shape().label()));
        colorLabel.setMessage(Component.translatable("blizzardmod.crosshair.color", module.color().label()));
    }

    private static int contrast(int rgb) {
        int luma = 299 * (rgb >> 16 & 0xFF) + 587 * (rgb >> 8 & 0xFF) + 114 * (rgb & 0xFF);
        return luma > 128_000 ? 0xFF000000 : 0xFFFFFFFF;
    }
}
