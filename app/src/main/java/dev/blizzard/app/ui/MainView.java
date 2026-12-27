package dev.blizzard.app.ui;

import dev.blizzard.app.FoldersModel;
import dev.blizzard.app.background.Autostart;
import java.util.concurrent.Future;
import javafx.scene.Node;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.Toggle;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** The sections of the app, with a sidebar to choose one. */
final class MainView extends BorderPane {
    private final OptionsView options;
    private final FoldersModel model;
    private final FileWork files;
    private final WorldsView worlds;
    /** Copies from another disk take long, and nothing else should wait for them. */
    private final FileWork others = new FileWork();
    private final Texts texts;
    private final VBox sidebar = new VBox();
    private final ToggleGroup sections = new ToggleGroup();
    private boolean bringing;

    MainView(FoldersView folders, OptionsView options, PacksView packs, WorldsView worlds,
            ServersView servers, ScreenshotsView images, FoldersModel model, Texts texts, FileWork files) {
        this.model = model;
        this.files = files;
        this.texts = texts;
        this.options = options;
        this.worlds = worlds;
        Label title = new Label("Blizzard");
        title.getStyleClass().add("title");
        sidebar.getChildren().addAll(title, section("nav-folders", texts.get("title"), folders),
                section("nav-options", texts.get("options.title"), options),
                section("nav-packs", texts.get("packs.nav"), packs),
                section("nav-worlds", texts.get("worlds.title"), worlds),
                section("nav-servers", texts.get("servers.title"), servers),
                section("nav-screenshots", texts.get("screenshots.title"), images));
        sidebar.getStyleClass().add("sidebar");
        setLeft(sidebar);
        sections.getToggles().getFirst().setSelected(true);
        setCenter(folders);
        getStylesheets().add(MainView.class.getResource("blizzard.css").toExternalForm());
    }

    /** Lets the user choose whether the app starts with Windows. */
    void addStartOption(Autostart autostart) {
        CheckBox start = new CheckBox(texts.get("startWithWindows"));
        start.setId("start");
        start.getStyleClass().addAll("target", "start");
        start.setSelected(autostart.isOn());
        start.setOnAction(event -> {
            boolean value = start.isSelected();
            files.run(() -> {
                autostart.set(value);
                return null;
            }, done -> { }, e -> start.setSelected(!value));
        });
        Region space = new Region();
        VBox.setVgrow(space, Priority.ALWAYS);
        sidebar.getChildren().addAll(space, start);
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

    /** Asks before losing anything if the program is closed. */
    void quit(Runnable next) {
        leave(() -> {
            if (worlds.isCopying()) {
                // There is where it asks.
                sections.getToggles().stream().filter(section -> section.getUserData() == worlds)
                        .forEach(sections::selectToggle);
                setCenter(worlds);
            }
            worlds.leave(next);
        });
    }

    /** Does what is pending in the folders, and then shows what has changed on the disk in the current section. */
    Future<?> refresh() {
        synchronize();
        return ((Section) getCenter()).refresh();
    }

    /** For when nobody is looking. A failure is shown by the next refresh. */
    Future<?> synchronize() {
        Future<?> synchronizing = files.run(() -> {
            model.synchronize();
            return null;
        }, done -> { }, e -> { });
        if (!bringing) {
            bringing = true;
            others.run(() -> {
                while (model.bringFiles()) {
                    // The rest.
                }
                return null;
            }, done -> bringing = false, e -> bringing = false);
        }
        return synchronizing;
    }
}
