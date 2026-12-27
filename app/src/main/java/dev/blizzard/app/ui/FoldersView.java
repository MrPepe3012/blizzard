package dev.blizzard.app.ui;

import dev.blizzard.app.FoldersModel;
import dev.blizzard.app.FoldersModel.Added;
import dev.blizzard.app.FoldersModel.Folder;
import dev.blizzard.app.FoldersModel.Row;
import dev.blizzard.hub.Shared;
import java.io.File;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;

/** The Minecraft folders that the user has added. */
final class FoldersView extends Section implements FolderRow.Actions {
    private final FoldersModel model;
    private final Texts texts;
    private final FileWork files;
    private final Label empty = label("empty", "dim");
    /** What is wrong until it is solved, unlike the message, which is about the last action. */
    private final Label problem = label("problem", "error");
    private final Label message = label("message", "on");
    private final VBox rows = new VBox();
    /** It never changes, and reading it takes time. */
    private final String requirement;
    private List<Row> shown = List.of();

    FoldersView(FoldersModel model, Texts texts, FileWork files) {
        this.model = model;
        this.texts = texts;
        this.files = files;
        requirement = model.requirement();
        Label help = label("help", "dim");
        help.setText(texts.get("help"));
        empty.setText(texts.get("empty"));
        for (Label label : List.of(empty, problem, message, help)) {
            label.setWrapText(true);
            label.setMinHeight(Region.USE_PREF_SIZE);
        }
        for (Label label : List.of(empty, problem, message)) {
            label.managedProperty().bind(label.visibleProperty());
            label.setVisible(false);
        }
        rows.getStyleClass().add("instances");

        Label title = label("title", "title");
        title.setText(texts.get("title"));
        Region space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        Button add = new Button(texts.get("add"));
        add.setId("add");
        add.getStyleClass().add("primary");
        add.setOnAction(event -> choose());
        Button choices = new Button(texts.get("choices"));
        choices.setId("choices");
        choices.setOnAction(event -> chooseForAll());
        HBox header = new HBox(title, space, choices, add);
        header.getStyleClass().add("header");
        ScrollPane list = new ScrollPane(new VBox(empty, rows));
        list.setFitToWidth(true);
        list.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        VBox footer = new VBox(problem, message, help);
        footer.getStyleClass().add("footer");
        content.setTop(header);
        content.setCenter(list);
        content.setBottom(footer);

        content.setOnDragOver(event -> {
            if (event.getDragboard().hasFiles()) {
                event.acceptTransferModes(TransferMode.LINK, TransferMode.COPY, TransferMode.MOVE);
            }
            event.consume();
        });
        content.setOnDragDropped(event -> {
            event.getDragboard().getFiles().forEach(file -> add(file.toPath()));
            event.setDropCompleted(true);
            event.consume();
        });
    }

    private static Label label(String id, String styleClass) {
        Label label = new Label();
        label.setId(id);
        label.getStyleClass().add(styleClass);
        return label;
    }

    @Override
    Future<?> refresh() {
        return files.run(model::read, this::show, e -> showIn(problem, texts.error(e)));
    }

    private void show(List<Row> folders) {
        showIn(problem, "");
        if (!ids(folders).equals(ids(shown))) {
            rows.getChildren().setAll(folders.stream().map(row -> new FolderRow(texts, requirement, this))
                    .toList());
        }
        shown = folders;
        for (int i = 0; i < folders.size(); i++) {
            ((FolderRow) rows.getChildren().get(i)).show(folders.get(i));
        }
        empty.setVisible(folders.isEmpty());
    }

    private static List<String> ids(List<Row> rows) {
        return rows.stream().map(row -> row.folder().id()).toList();
    }

    /** Also refreshes after a failure: the switch goes back to what is on the disk. */
    private <T> void run(Callable<T> action, Consumer<T> onDone) {
        showMessage("", false);
        files.run(action, onDone, e -> showMessage(texts.error(e), true));
        refresh();
    }

    private void showMessage(String text, boolean error) {
        showIn(message, text);
        message.getStyleClass().setAll("label", error ? "error" : "on");
    }

    private static void showIn(Label label, String text) {
        label.setText(text);
        label.setVisible(!text.isEmpty());
    }

    private void choose() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle(texts.get("add.title"));
        File chosen = chooser.showDialog(getScene().getWindow());
        if (chosen != null) {
            add(chosen.toPath());
        }
    }

    /** What happened with the chosen folder, which is null if it was not one of Minecraft. */
    private record Answer(Added added, Folder folder) {
    }

    void add(Path chosen) {
        run(() -> {
            Added added = model.add(chosen);
            return new Answer(added, added == Added.NOT_MINECRAFT ? null : model.find(chosen).orElseThrow());
        }, answer -> {
            if (answer.added() == Added.NOT_MINECRAFT) {
                showMessage(texts.get("notMinecraft", chosen), true);
            } else {
                askIfNeeded(answer.added(), answer.folder());
            }
        });
    }

    private void askIfNeeded(Added added, Folder folder) {
        if (added == Added.ASK) {
            open(new ShareDialog(texts, folder.name(), install -> run(() -> {
                if (install) {
                    model.install(folder);
                } else {
                    model.decline(folder);
                }
                return null;
            }, done -> { }), this::closeDialog));
        }
    }

    private void chooseForAll() {
        files.run(() -> model.off(null), off -> open(new ChoicesDialog(texts, texts.get("choices.all"),
                texts.get("choices.help"), Set.of(), off, chosen -> run(() -> {
                    model.choices().turnOff(chosen);
                    return null;
                }, done -> { }), this::closeDialog)), e -> showMessage(texts.error(e), true));
    }

    /** What is off, for every folder and for one of them. */
    private record Off(Set<Shared> everywhere, Set<Shared> here) {
    }

    @Override
    public void choose(Row row) {
        Folder folder = row.folder();
        files.run(() -> new Off(model.off(null), model.off(folder)), off -> open(new ChoicesDialog(texts,
                texts.get("choices.of", folder.name()), texts.get(off.everywhere().isEmpty() ? "choices.help"
                        : "choices.helpFixed"), off.everywhere(), off.here(), chosen -> run(() -> {
                            model.choices().turnOff(folder.id(), chosen);
                            return null;
                        }, done -> { }), this::closeDialog)), e -> showMessage(texts.error(e), true));
    }

    /** Does something that hides the shared worlds from a folder, but asks first if it sees any. */
    private <T> void hidingWorlds(Folder folder, String text, Callable<T> action, Consumer<T> onDone) {
        run(() -> {
            int worlds = model.worlds(folder);
            T result = worlds == 0 ? action.call() : null;
            return (Runnable) () -> {
                if (worlds == 0) {
                    onDone.accept(result);
                } else {
                    open(new ConfirmDialog(texts, texts.get(text, folder.name()), texts.get("worlds.lost", worlds),
                            texts.get(text + ".confirm"), () -> run(action, onDone), this::closeDialog));
                }
            };
        }, Runnable::run);
    }

    @Override
    public void toggle(Row row, boolean value) {
        if (value) {
            run(() -> model.setSynchronized(row.folder(), true), added -> askIfNeeded(added, row.folder()));
        } else {
            hidingWorlds(row.folder(), "turnOff", () -> model.setSynchronized(row.folder(), false), done -> { });
        }
    }

    @Override
    public void remove(Row row) {
        hidingWorlds(row.folder(), "removing", () -> model.remove(row.folder()), removed -> showMessage(
                texts.get(removed ? "removed" : "closeGame", row.folder().name()), !removed));
    }

    @Override
    public void save(Row row) {
        String suggested = texts.time(Instant.now()) + " · " + row.folder().name();
        open(new SaveDialog(texts, suggested, texts.get("save.helpFolder"), name -> run(() -> {
            model.save(row.folder(), name);
            return null;
        }, done -> showMessage(texts.get("save.done", name), false)), this::closeDialog));
    }
}
