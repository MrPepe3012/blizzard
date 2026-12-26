package dev.blizzard.app.ui;

import dev.blizzard.app.InstancesModel;
import dev.blizzard.app.InstancesModel.Row;
import dev.blizzard.app.InstancesModel.Snapshot;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;

/** The instances of Prism Launcher, and whether each one takes the saved options. */
final class InstancesView extends BorderPane {
    @FunctionalInterface
    private interface Action {
        void run() throws IOException;
    }

    private final InstancesModel model;
    private final Texts texts;
    /** Reads and changes files one at a time, and never makes the window wait. */
    private final ExecutorService files = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().daemon().name("Files").factory());
    private final Label connection = label("connection", "connection");
    private final Label hint = label("hint", "dim");
    private final Button connect = new Button();
    private final Label empty = label("empty", "dim");
    /** What is wrong until it is solved, unlike the message, which is about the last action. */
    private final Label problem = label("problem", "error");
    private final Label message = label("message", "error");
    private final Label folder = label("folder", "dim");
    private final Button change = new Button();
    private final Label help = label("help", "dim");
    private final VBox rows = new VBox();
    private Snapshot shown;

    InstancesView(InstancesModel model, Texts texts) {
        this.model = model;
        this.texts = texts;
        connect.setId("connect");
        connect.setOnAction(event -> pressConnect());
        change.setId("change");
        change.setText(texts.get("change"));
        change.setOnAction(event -> pressChoose());
        empty.setText(texts.get("empty"));
        for (Label label : List.of(problem, message, help)) {
            label.setWrapText(true);
            label.setMinHeight(USE_PREF_SIZE);
        }
        for (Node node : List.of(hint, connect, empty, problem, message, change)) {
            node.managedProperty().bind(node.visibleProperty());
            node.setVisible(false);
        }
        rows.getStyleClass().add("instances");

        Label title = label("title", "title");
        title.setText(texts.get("title"));
        Region space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        HBox header = new HBox(title, connection, space, hint, connect);
        header.getStyleClass().add("header");
        ScrollPane list = new ScrollPane(new VBox(empty, rows));
        list.setFitToWidth(true);
        list.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        HBox location = new HBox(folder, change);
        location.getStyleClass().add("location");
        VBox footer = new VBox(problem, message, help, location);
        footer.getStyleClass().add("footer");
        setTop(header);
        setCenter(list);
        setBottom(footer);
        getStylesheets().add(InstancesView.class.getResource("blizzard.css").toExternalForm());
    }

    private static Label label(String id, String styleClass) {
        Label label = new Label();
        label.setId(id);
        label.getStyleClass().add(styleClass);
        return label;
    }

    /** Shows what has changed on the disk. The result is done once it is on the screen. */
    Future<?> refresh() {
        CompletableFuture<Void> done = new CompletableFuture<>();
        files.execute(() -> read(done));
        return done;
    }

    private void read(CompletableFuture<Void> done) {
        try {
            Snapshot snapshot = model.read();
            Platform.runLater(() -> {
                show(snapshot);
                done.complete(null);
            });
        } catch (IOException | RuntimeException e) {
            Platform.runLater(() -> {
                showIn(problem, texts.get("error", describe(e)));
                done.complete(null);
            });
        }
    }

    private void run(Action action) {
        showMessage("");
        files.execute(() -> {
            try {
                action.run();
            } catch (IOException | RuntimeException e) {
                Platform.runLater(() -> showMessage(texts.get("error", describe(e))));
            }
            // Also after a failure: the switch goes back to what is on the disk.
            read(new CompletableFuture<>());
        });
    }

    private static String describe(Exception e) {
        String type = e.getClass().getSimpleName();
        return e.getMessage() == null ? type : e.getMessage() + " (" + type + ")";
    }

    private void show(Snapshot snapshot) {
        boolean newRows = shown == null || !instances(shown).equals(instances(snapshot));
        shown = snapshot;
        connection.setText(texts.get(!snapshot.found() ? "notFound"
                : snapshot.connected() ? "connected" : "disconnected"));
        connect.setText(texts.get(!snapshot.found() ? "choose" : snapshot.connected() ? "disconnect" : "connect"));
        connect.setVisible(true);
        connect.setDisable(snapshot.prismOpen());
        hint.setText(texts.get("closePrism"));
        hint.setVisible(snapshot.prismOpen());
        showIn(problem, snapshot.conflict().map(command -> texts.get("generalConflict", command)).orElse(""));
        folder.setText(snapshot.folder().map(Path::toString).orElse(""));
        change.setVisible(snapshot.found());
        empty.setVisible(snapshot.found() && snapshot.rows().isEmpty());
        help.setText(!snapshot.found() ? texts.get("help.notFound")
                : texts.get("help") + (snapshot.connected() ? "" : " " + texts.get("help.disconnected")));
        if (newRows) {
            rows.getChildren().setAll(snapshot.rows().stream().map(row -> new InstanceRow(texts, this::toggle))
                    .toList());
        }
        for (int i = 0; i < snapshot.rows().size(); i++) {
            ((InstanceRow) rows.getChildren().get(i)).show(snapshot.rows().get(i));
        }
    }

    private static List<Path> instances(Snapshot snapshot) {
        return snapshot.rows().stream().map(row -> row.instance().root()).toList();
    }

    private void showMessage(String text) {
        showIn(message, text);
    }

    private static void showIn(Label label, String text) {
        label.setText(text);
        label.setVisible(!text.isEmpty());
    }

    private void toggle(Row row, boolean value) {
        run(() -> model.setSynchronized(row.instance(), value));
    }

    private void pressConnect() {
        if (!shown.found()) {
            pressChoose();
        } else if (shown.connected()) {
            run(model::disconnect);
        } else {
            run(model::connect);
        }
    }

    private void pressChoose() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle(texts.get("choose"));
        File chosen = chooser.showDialog(getScene().getWindow());
        if (chosen != null) {
            choose(chosen.toPath());
        }
    }

    void choose(Path folder) {
        run(() -> {
            if (!model.choose(folder)) {
                Platform.runLater(() -> showMessage(texts.get("notPrism")));
            }
        });
    }
}
