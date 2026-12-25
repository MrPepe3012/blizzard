package dev.blizzardmod.crosshair;

import dev.blizzardmod.core.Modules;
import dev.blizzardmod.gui.ModScreen;
import dev.blizzardmod.gui.TileButton;
import java.util.OptionalInt;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.LayoutSettings;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class CrosshairScreen extends ModScreen {
    private static final int SHAPE_COLUMNS = 7;
    private static final int SHAPE_TILE = 25;
    private static final int SPRITE = 15;
    private static final int COLOR_TILE = 20;
    private static final int LABEL_WIDTH = 220;
    private static final int SLIDER_WIDTH = 200;
    private static final int VALID_TEXT = 0xFFE0E0E0;
    private static final int INVALID_TEXT = 0xFFFF5555;

    private final CrosshairModule module;
    private StringWidget shapeLabel;
    private StringWidget colorLabel;
    private EditBox htmlBox;

    CrosshairScreen(Screen parent, CrosshairModule module) {
        super(module.name(), parent);
        this.module = module;
    }

    @Override
    protected LinearLayout createContent() {
        LinearLayout content = LinearLayout.vertical().spacing(5);
        content.defaultCellSetting().alignHorizontallyCenter();

        shapeLabel = content.addChild(new StringWidget(LABEL_WIDTH, 9, Component.empty(), font));
        GridLayout shapes = content.addChild(new GridLayout().spacing(4));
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

        colorLabel = content.addChild(new StringWidget(LABEL_WIDTH, 9, Component.empty(), font));
        LinearLayout colors = content.addChild(LinearLayout.horizontal().spacing(4));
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
                            graphics.text(font, "#", x + 7, y + 6, contrast(module.customRgb()), false);
                        }
                    }));
        }

        LinearLayout html = content.addChild(LinearLayout.horizontal().spacing(6));
        Component htmlName = Component.translatable("blizzardmod.crosshair.html");
        html.addChild(new StringWidget(htmlName, font), LayoutSettings::alignVerticallyMiddle);
        htmlBox = html.addChild(new EditBox(font, 70, 18, htmlName));
        htmlBox.setMaxLength(7);
        htmlBox.setValue(CrosshairColor.toHtml(module.customRgb()));
        // Set after the initial value, so that opening the screen does not select the custom color.
        htmlBox.setResponder(this::onHtmlTyped);

        content.addChild(new OpacitySlider(SLIDER_WIDTH, 20, module));

        updateLabels();
        return content;
    }

    private void onHtmlTyped(String text) {
        OptionalInt rgb = CrosshairColor.parseHtml(text);
        htmlBox.setTextColor(rgb.isPresent() ? VALID_TEXT : INVALID_TEXT);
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

    @Override
    public void removed() {
        Modules.save();
    }
}
