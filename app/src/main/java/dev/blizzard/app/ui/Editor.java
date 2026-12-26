package dev.blizzard.app.ui;

import dev.blizzard.app.options.KeyNames;
import dev.blizzard.app.options.OptionCatalog;
import dev.blizzard.app.options.OptionCatalog.Section;
import dev.blizzard.app.options.Setting;
import dev.blizzard.hub.OptionsFile;
import dev.blizzard.hub.OptionsMerge;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

/** The options of a state by sections, each with its control, and all of them as text. */
final class Editor extends BorderPane {
    private static final String ALL = "ALL";
    private static final String KEY_PREFIX = "key_";
    /** They are pressed together with F3, and so can repeat others. */
    private static final String DEBUG_KEY = ".debug.";
    private static final double CONTROL_WIDTH = 230;

    /** An option on the screen. */
    private final class Row extends VBox {
        private final String option;
        private final Label name;
        private final Label hint = new Label();

        private Row(String option, String text, Node... controls) {
            this.option = option;
            name = new Label(text);
            name.setMinWidth(0);
            Region space = new Region();
            HBox.setHgrow(space, Priority.ALWAYS);
            HBox line = new HBox(name, space);
            line.getChildren().addAll(controls);
            line.getStyleClass().add("setting-line");
            hint.getStyleClass().addAll("hint", "dim");
            hint.managedProperty().bind(hint.visibleProperty());
            setUserData(option);
            getStyleClass().add("setting");
            getChildren().addAll(line, hint);
            showHint("");
        }

        private void showHint(String text) {
            hint.setText(text);
            hint.setVisible(!text.isEmpty());
        }
    }

    private final Texts texts;
    private final Runnable onChange;
    private final ToggleGroup tabs = new ToggleGroup();
    private final TextField search = new TextField();
    private final VBox settings = new VBox();
    private final ScrollPane list = new ScrollPane(settings);
    private final Label changes = new Label();
    private final List<Row> rows = new ArrayList<>();
    private Edits edits = new Edits(new OptionsFile(Map.of()));

    Editor(Texts texts, Runnable onChange, Runnable onSave) {
        this.texts = texts;
        this.onChange = onChange;
        HBox bar = new HBox();
        bar.getStyleClass().add("tabs");
        for (Section section : Section.values()) {
            bar.getChildren().add(tab(section.name()));
        }
        bar.getChildren().add(tab(ALL));
        tabs.getToggles().getFirst().setSelected(true);

        search.setId("search");
        search.setPromptText(texts.get("editor.search"));
        search.textProperty().addListener((property, was, text) -> filter());
        VBox searchBox = new VBox(search);
        searchBox.getStyleClass().add("search");
        searchBox.visibleProperty().bind(search.visibleProperty());
        searchBox.managedProperty().bind(search.visibleProperty());
        settings.setId("settings");
        settings.getStyleClass().add("settings");
        list.setFitToWidth(true);
        list.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        VBox.setVgrow(list, Priority.ALWAYS);

        changes.setId("changes");
        Region space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        Button discard = Dialog.button("discard", texts.get("editor.discard"), this::discard);
        Button save = Dialog.button("saveAs", texts.get("editor.saveAs"), onSave);
        save.getStyleClass().add("primary");
        HBox footer = new HBox(changes, space, discard, save);
        footer.getStyleClass().addAll("footer", "location");
        footer.managedProperty().bind(footer.visibleProperty());
        footer.setVisible(false);
        setTop(bar);
        setCenter(new VBox(searchBox, list));
        setBottom(footer);
    }

    private ToggleButton tab(String name) {
        ToggleButton tab = new ToggleButton(texts.get("tab." + name));
        tab.setId("tab-" + name);
        tab.setUserData(name);
        tab.getStyleClass().add("tab-button");
        tab.setToggleGroup(tabs);
        tab.setOnAction(event -> {
            tab.setSelected(true);
            showTab();
        });
        return tab;
    }

    void show(OptionsFile options) {
        edits = new Edits(options);
        showTab();
        showChanges();
    }

    boolean hasChanges() {
        return edits.count() > 0;
    }

    OptionsFile edited() {
        return edits.edited();
    }

    void discard() {
        edits.discard();
        showTab();
        showChanges();
    }

    private void showChanges() {
        changes.setText(texts.get("editor.changes", edits.count()));
        changes.getParent().setVisible(hasChanges());
        for (Row row : rows) {
            row.name.getStyleClass().removeAll("on");
            if (edits.isChanged(row.option)) {
                row.name.getStyleClass().add("on");
            }
        }
        onChange.run();
    }

    private void set(String option, String value) {
        edits.set(option, value);
        showChanges();
    }

    private void showTab() {
        String tab = (String) tabs.getSelectedToggle().getUserData();
        search.setVisible(tab.equals(ALL));
        rows.clear();
        if (tab.equals(ALL)) {
            edits.edited().values().keySet().stream().filter(OptionsMerge::isPreference).map(this::textRow)
                    .forEach(rows::add);
        } else {
            for (Setting setting : OptionCatalog.settings(Section.valueOf(tab))) {
                String value = edits.get(setting.name());
                if (value != null && setting.supports(value)) {
                    rows.add(row(setting, value));
                }
            }
        }
        if (rows.isEmpty()) {
            Label none = new Label(texts.get("editor.none"));
            none.getStyleClass().add("dim");
            none.setWrapText(true);
            settings.getChildren().setAll(none);
        } else {
            settings.getChildren().setAll(rows);
        }
        list.setVvalue(0);
        showRepeatedKeys();
        filter();
        showChanges();
    }

    private void filter() {
        String text = search.isVisible() ? search.getText().strip().toLowerCase(Locale.ROOT) : "";
        for (Row row : rows) {
            boolean found = row.option.toLowerCase(Locale.ROOT).contains(text)
                    || texts.option(row.option).toLowerCase(Locale.ROOT).contains(text);
            row.setVisible(found);
            row.setManaged(found);
        }
    }

    private Row textRow(String option) {
        TextField field = new TextField(edits.get(option));
        field.setMinWidth(CONTROL_WIDTH);
        field.setMaxWidth(CONTROL_WIDTH);
        field.textProperty().addListener((property, was, text) -> set(option, text));
        String name = texts.option(option);
        Label clear = new Label(name.equals(option) ? "" : name);
        clear.getStyleClass().add("dim");
        clear.setMinWidth(0);
        return new Row(option, option, clear, field);
    }

    private Row row(Setting setting, String value) {
        return switch (setting) {
            case Setting.Toggle toggle -> toggleRow(toggle, value);
            case Setting.Slider slider -> sliderRow(slider, value);
            case Setting.Choice choice -> choiceRow(choice, value);
            case Setting.Key key -> keyRow(key, value);
        };
    }

    private Row toggleRow(Setting.Toggle setting, String value) {
        CheckBox box = new CheckBox();
        box.getStyleClass().add("switch");
        box.setAccessibleText(texts.option(setting.name()));
        box.setSelected(Boolean.parseBoolean(value));
        box.setOnAction(event -> set(setting.name(), Boolean.toString(box.isSelected())));
        return new Row(setting.name(), texts.option(setting.name()), box);
    }

    private Row sliderRow(Setting.Slider setting, String value) {
        Label text = new Label(texts.value(setting.name(), value));
        text.getStyleClass().add("slider-text");
        Slider slider = new Slider(setting.min(), setting.max(), setting.position(value));
        slider.setAccessibleText(texts.option(setting.name()));
        slider.setBlockIncrement(setting.step());
        slider.valueProperty().addListener((property, was, moved) -> {
            String chosen = value(setting, moved.doubleValue());
            text.setText(texts.value(setting.name(), chosen));
            set(setting.name(), chosen);
        });
        return new Row(setting.name(), texts.option(setting.name()), slider, text);
    }

    /** The original may be between two steps. In its place the slider means that one, not the nearest step. */
    private String value(Setting.Slider setting, double position) {
        long step = Math.round((position - setting.min()) / setting.step());
        String original = edits.original(setting.name());
        if (setting.supports(original)
                && step == Math.round((setting.position(original) - setting.min()) / setting.step())) {
            return original;
        }
        return setting.value(setting.min() + step * setting.step());
    }

    private Row choiceRow(Setting.Choice setting, String value) {
        ComboBox<String> box = new ComboBox<>();
        box.getItems().setAll(setting.values());
        box.setConverter(new StringConverter<>() {
            @Override
            public String toString(String item) {
                return item == null ? "" : texts.value(setting.name(), item);
            }

            @Override
            public String fromString(String text) {
                throw new UnsupportedOperationException();
            }
        });
        box.setValue(value);
        box.setMinWidth(CONTROL_WIDTH);
        box.setMaxWidth(CONTROL_WIDTH);
        box.setAccessibleText(texts.option(setting.name()));
        box.setOnAction(event -> set(setting.name(), box.getValue()));
        return new Row(setting.name(), texts.option(setting.name()), box);
    }

    private Row keyRow(Setting.Key setting, String value) {
        Row[] row = new Row[1];
        KeyField field = new KeyField(texts, value, key -> {
            set(setting.name(), key);
            showRepeatedKeys();
        }, () -> row[0].showHint(texts.get("key.unknown")));
        field.setMinWidth(CONTROL_WIDTH);
        field.setMaxWidth(CONTROL_WIDTH);
        row[0] = new Row(setting.name(), texts.option(setting.name()), field);
        return row[0];
    }

    private void showRepeatedKeys() {
        Map<String, List<String>> users = edits.edited().values().entrySet().stream()
                .filter(option -> option.getKey().startsWith(KEY_PREFIX) && !option.getKey().contains(DEBUG_KEY)
                        && !option.getValue().equals(KeyNames.NONE))
                .collect(Collectors.groupingBy(Map.Entry::getValue, LinkedHashMap::new,
                        Collectors.mapping(Map.Entry::getKey, Collectors.toList())));
        for (Row row : rows) {
            if (OptionCatalog.find(row.option).filter(Setting.Key.class::isInstance).isPresent()) {
                String others = users.getOrDefault(edits.get(row.option), List.of()).stream()
                        .filter(option -> !option.equals(row.option)).map(texts::option)
                        .collect(Collectors.joining(", "));
                row.showHint(others.isEmpty() ? "" : texts.get("key.repeated", others));
            }
        }
    }
}
