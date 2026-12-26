package dev.blizzard.gui;

import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.layouts.FrameLayout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.layouts.SpacerElement;
import net.minecraft.network.chat.Component;

/**
 * The options of a module, from top to bottom. An option with the lang key "foo" has its description
 * under "foo.description".
 */
public final class OptionList {
    private static final int GAP = 5;

    private final Font font;
    private final int width;
    private final LinearLayout layout = LinearLayout.vertical();

    OptionList(Font font, int width) {
        this.font = font;
        this.width = width;
    }

    LinearLayout layout() {
        return layout;
    }

    /** Separates two groups of options. */
    public void gap() {
        layout.addChild(SpacerElement.height(GAP));
    }

    public void toggle(String key, BooleanSupplier getter, BooleanConsumer setter) {
        toggle(Component.translatable(key), description(key), getter, setter);
    }

    void toggle(Component name, Component description, BooleanSupplier getter, BooleanConsumer setter) {
        add(new ToggleRow(font, name, description, getter, setter));
    }

    public void choice(String key, Supplier<Component> value, Runnable next) {
        add(new ChoiceRow(font, Component.translatable(key), description(key), value, next));
    }

    public void slider(String key, int min, int max, int initial, IntConsumer setter, IntFunction<Component> format) {
        add(new SliderRow(font, Component.translatable(key), description(key), min, max, initial, setter, format));
    }

    /** A heading that names the selected tile, followed by the tiles in rows of the given number of columns. */
    public void tiles(String key, Supplier<Component> value, int columns, List<TileButton> tiles) {
        add(new LabelRow(font, Component.translatable(key), description(key), value));
        LinearLayout row = null;
        for (int i = 0; i < tiles.size(); i++) {
            int column = i % columns;
            if (column == 0) {
                row = layout.addChild(LinearLayout.horizontal());
            }
            TileButton tile = tiles.get(i);
            // Spreads the pixels left over by the division, so that the row is exactly as wide as the others.
            tile.setWidth((column + 1) * width / columns - column * width / columns);
            row.addChild(tile);
        }
        int used = tiles.size() % columns;
        if (used > 0) {
            // Continues the background to the end of an incomplete row.
            LabelRow rest = new LabelRow(font, Component.empty(), description(key), Component::empty);
            rest.setSize(width - used * width / columns, tiles.getLast().getHeight());
            row.addChild(rest);
        }
    }

    /** A text field for values as long as the initial one. Only valid values are passed on. */
    public void text(String key, String initial, Predicate<String> isValid, Consumer<String> onValid) {
        Component name = Component.translatable(key);
        Component description = description(key);
        LabelRow background = new LabelRow(font, name, description, Component::empty);
        background.setWidth(width);
        FrameLayout row = layout.addChild(new FrameLayout(width, Theme.ROW_HEIGHT));
        row.addChild(background);
        row.addChild(new FlatTextField(font, name, description, initial, isValid, onValid),
                settings -> settings.alignHorizontallyRight().alignVerticallyTop()
                        .paddingRight(Theme.PADDING).paddingTop(Theme.TEXT_Y));
    }

    private void add(AbstractWidget row) {
        row.setWidth(width);
        layout.addChild(row);
    }

    private static Component description(String key) {
        return Component.translatable(key + ".description");
    }
}
