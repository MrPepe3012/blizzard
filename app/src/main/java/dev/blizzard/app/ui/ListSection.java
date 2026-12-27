package dev.blizzard.app.ui;

import java.nio.file.NoSuchFileException;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import javafx.geometry.Bounds;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** A list that every folder shares, where things can be added, deleted and restored. */
abstract class ListSection<T> extends Section {
    final Texts texts;
    final FileWork files;
    /** The name of the list in the texts. */
    private final String name;
    private final VBox rows = new VBox();
    private final ScrollPane list;
    private final Label empty = new Label();
    private final Label advice = new Label();
    private final Label notice = new Label();
    private final Button undo = new Button();
    private List<T> shown = List.of();
    /** Whether what is shown below is that the list cannot be read. */
    private boolean unreadable;
    /** So that pressing twice does not do something to the one that comes next. */
    private boolean working;

    ListSection(Texts texts, FileWork files, String name) {
        this.texts = texts;
        this.files = files;
        this.name = name;
        Label title = new Label(texts.get(name + ".title"));
        title.getStyleClass().add("title");
        Region space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        Button deleted = Dialog.button("deleted", texts.get("deleted"), this::showDeleted);
        Button add = Dialog.button("add", texts.get(name + ".add"), this::add);
        add.getStyleClass().add("primary");
        HBox header = new HBox(title, space, deleted, add);
        header.getStyleClass().add("header");
        empty.setId("empty");
        empty.getStyleClass().add("dim");
        empty.setWrapText(true);
        empty.setMinHeight(USE_PREF_SIZE);
        empty.setText(texts.get(name + ".empty"));
        empty.managedProperty().bind(empty.visibleProperty());
        empty.setVisible(false);
        advice.setId("advice");
        advice.getStyleClass().add("dim");
        advice.setWrapText(true);
        advice.setMinHeight(USE_PREF_SIZE);
        advice.managedProperty().bind(advice.visibleProperty());
        advice.visibleProperty().bind(advice.textProperty().isNotEmpty());
        rows.getStyleClass().add("instances");
        list = new ScrollPane(new VBox(empty, advice, rows));
        list.setFitToWidth(true);
        list.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        list.setFocusTraversable(false);
        notice.setId("notice");
        notice.setWrapText(true);
        undo.setId("undo");
        undo.setText(texts.get("options.undo"));
        undo.managedProperty().bind(undo.visibleProperty());
        undo.setVisible(false);
        HBox footer = new HBox(notice, undo);
        footer.getStyleClass().addAll("footer", "location");
        footer.managedProperty().bind(footer.visibleProperty());
        footer.visibleProperty().bind(notice.textProperty().isNotEmpty());
        content.setTop(header);
        content.setCenter(list);
        content.setBottom(footer);
    }

    /** Runs outside the thread of the window. */
    abstract List<T> read() throws Exception;

    abstract ListRow<T> createRow();

    /** What the user should know about the whole list, or empty. */
    String advice(List<T> items) {
        return "";
    }

    /** What is said about an error. */
    String problem(Exception e) {
        return e instanceof NoSuchFileException ? texts.get(name + ".gone") : texts.error(e);
    }

    /** Two things with the same key are the same one, whatever else has changed. */
    abstract Object key(T item);

    abstract void add();

    abstract void showDeleted();

    /** Handles a key that is pressed in a row. Returns whether it has done something with it. */
    abstract boolean press(KeyEvent event, ListRow<T> row);

    @Override
    final Future<?> refresh() {
        return files.run(this::read, this::show, e -> {
            showNotice(texts.error(e), true);
            unreadable = true;
        });
    }

    private void show(List<T> items) {
        working = false;
        if (unreadable) {
            showNotice("", false);
        }
        empty.setVisible(items.isEmpty());
        advice.setText(advice(items));
        if (items.equals(shown)) {
            return;
        }
        int focused = focusedRow();
        int part = focused < 0 ? -1 : row(focused).focusedPart();
        Object key = focused < 0 ? null : key(shown.get(focused));
        shown = items;
        while (rows.getChildren().size() < items.size()) {
            ListRow<T> row = createRow();
            row.addEventFilter(KeyEvent.KEY_PRESSED, event -> pressed(event, row));
            row.focusWithinProperty().addListener((property, before, now) -> {
                if (now) {
                    scrollTo(row);
                }
            });
            rows.getChildren().add(row);
        }
        rows.getChildren().remove(items.size(), rows.getChildren().size());
        for (int i = 0; i < items.size(); i++) {
            row(i).item = items.get(i);
            row(i).show(items.get(i), i == 0, i == items.size() - 1);
        }
        if (focused >= 0 && !items.isEmpty()) {
            // The same one or, if it is gone, the one that takes its place.
            int same = items.stream().map(this::key).toList().indexOf(key);
            row(same >= 0 ? same : Math.min(focused, items.size() - 1)).focus(part);
        }
    }

    @SuppressWarnings("unchecked")
    private ListRow<T> row(int index) {
        return (ListRow<T>) rows.getChildren().get(index);
    }

    private int focusedRow() {
        for (int i = 0; i < rows.getChildren().size(); i++) {
            if (rows.getChildren().get(i).isFocusWithin()) {
                return i;
            }
        }
        return -1;
    }

    private void pressed(KeyEvent event, ListRow<T> row) {
        int index = rows.getChildren().indexOf(row);
        boolean plain = !event.isAltDown() && !event.isControlDown();
        if (press(event, row)) {
            event.consume();
        } else if (plain && (event.getCode() == KeyCode.UP || event.getCode() == KeyCode.DOWN)) {
            int next = index + (event.getCode() == KeyCode.UP ? -1 : 1);
            if (next >= 0 && next < shown.size()) {
                row(next).focus(row.focusedPart());
            }
            event.consume();
        }
    }

    private void scrollTo(Region row) {
        Bounds visible = list.getViewportBounds();
        double hidden = list.getContent().getLayoutBounds().getHeight() - visible.getHeight();
        if (hidden <= 0) {
            return;
        }
        double top = rows.getLayoutY() + row.getLayoutY();
        double above = list.getVvalue() * hidden;
        if (top < above) {
            list.setVvalue(top / hidden);
        } else if (top + row.getHeight() > above + visible.getHeight()) {
            list.setVvalue((top + row.getHeight() - visible.getHeight()) / hidden);
        }
    }

    /** Does something with files and shows the result, unless it is already doing something. */
    final <R> void run(Callable<R> action, Consumer<R> onDone) {
        if (!working) {
            runAnyway(action, onDone);
        }
    }

    /** For what the user has finished, which cannot be a press too many. */
    final <R> void runAnyway(Callable<R> action, Consumer<R> onDone) {
        working = true;
        showNotice("", false);
        files.run(action, onDone, e -> showNotice(problem(e), true));
        files.run(this::read, this::show, e -> {
            working = false;
            showNotice(texts.error(e), true);
            unreadable = true;
        });
    }

    /** The row that has the focus, for when a dialog is closed. */
    final Runnable closer() {
        int focused = focusedRow();
        int part = focused < 0 ? -1 : row(focused).focusedPart();
        return () -> {
            closeDialog();
            if (focused >= 0 && focused < shown.size()) {
                row(focused).focus(part);
            }
        };
    }

    final void showNotice(String text, boolean error) {
        unreadable = false;
        notice.setText(text);
        notice.getStyleClass().setAll("label", error ? "error" : "on");
        undo.setVisible(false);
    }

    final void offerUndo(String text, Callable<?> action) {
        showNotice(text, false);
        undo.setOnAction(event -> run(action, done -> { }));
        undo.setVisible(true);
    }
}
