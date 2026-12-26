package dev.blizzard.app.ui;

import java.util.concurrent.Future;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.Toggle;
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
        button.setUserData(view);
        button.setOnAction(event -> {
            if (view == getCenter()) {
                // Pressing it again would leave none selected.
                button.setSelected(true);
                return;
            }
            sections.selectToggle(current());
            leave(() -> {
                sections.selectToggle(button);
                setCenter(view);
                refresh();
            });
        });
        return button;
    }

    private Toggle current() {
        return sections.getToggles().stream().filter(section -> section.getUserData() == getCenter()).findFirst()
                .orElseThrow();
    }

    /** Asks before losing changes that are not saved. */
    void leave(Runnable next) {
        options.leave(next);
    }

    /** Shows what has changed on the disk in the current section. */
    Future<?> refresh() {
        return getCenter() == options ? options.refresh() : instances.refresh();
    }
}
