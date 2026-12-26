package dev.blizzard.app.ui;

import java.util.concurrent.Future;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.VBox;

/** The sections of the app, with a sidebar to choose one. */
final class MainView extends BorderPane {
    private final InstancesView instances;
    private final OptionsView options;
    private final ToggleGroup sections = new ToggleGroup();

    MainView(InstancesView instances, OptionsView options, Texts texts) {
        this.instances = instances;
        this.options = options;
        Label title = new Label("Blizzard");
        title.getStyleClass().add("title");
        VBox sidebar = new VBox(title, section("nav-instances", texts.get("title"), instances),
                section("nav-options", texts.get("options.title"), options));
        sidebar.getStyleClass().add("sidebar");
        setLeft(sidebar);
        sections.getToggles().getFirst().setSelected(true);
        setCenter(instances);
        getStylesheets().add(MainView.class.getResource("blizzard.css").toExternalForm());
    }

    private ToggleButton section(String id, String name, Node view) {
        ToggleButton button = new ToggleButton(name);
        button.setId(id);
        button.getStyleClass().add("section");
        button.setMaxWidth(Double.MAX_VALUE);
        button.setToggleGroup(sections);
        button.setOnAction(event -> {
            // Pressing the current section would leave none selected.
            button.setSelected(true);
            setCenter(view);
            refresh();
        });
        return button;
    }

    /** Shows what has changed on the disk in the current section. */
    Future<?> refresh() {
        return getCenter() == options ? options.refresh() : instances.refresh();
    }
}
