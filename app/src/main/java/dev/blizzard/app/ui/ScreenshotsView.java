package dev.blizzard.app.ui;

import dev.blizzard.app.ScreenshotsModel;
import dev.blizzard.hub.Screenshot;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.Future;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;

/** The screenshots of every folder. */
final class ScreenshotsView extends Section implements ScreenshotViewer.Actions {
    /** The screenshots of a folder, or of all of them if it is null. */
    private record Filter(Path folder, String name) {
        boolean includes(Screenshot screenshot) {
            return folder == null || folder.equals(screenshot.file().getParent());
        }

        @Override
        public String toString() {
            return name;
        }
    }

    private final ScreenshotsModel model;
    private final Texts texts;
    private final FileWork files;
    private final Thumbnails<Screenshot> thumbnails =
            new Thumbnails<>(screenshot -> Files.newInputStream(screenshot.file()));
    private final ScreenshotGrid grid;
    private final ComboBox<Filter> filter = new ComboBox<>();
    private final Label empty = new Label();
    private final Label notice = new Label();
    private final Button undo = new Button();
    private final HBox header;
    private final StackPane body;
    private final ScreenshotViewer viewer;
    private List<Screenshot> all;
    /** Whether what is shown below is that they cannot be read. */
    private boolean unreadable;
    /** Those of the chosen folder. */
    private List<Screenshot> chosen = List.of();

    ScreenshotsView(ScreenshotsModel model, Texts texts, FileWork files) {
        this.model = model;
        this.texts = texts;
        this.files = files;
        grid = new ScreenshotGrid(texts, thumbnails, this::open);
        viewer = new ScreenshotViewer(texts, thumbnails, this);
        Label title = new Label(texts.get("screenshots.title"));
        title.getStyleClass().add("title");
        Region space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        filter.setId("filter");
        filter.getItems().add(new Filter(null, texts.get("screenshots.all")));
        filter.getSelectionModel().selectFirst();
        filter.valueProperty().addListener((property, before, chosen) -> showChosen());
        header = new HBox(title, space, filter);
        header.getStyleClass().add("header");
        empty.setId("empty");
        empty.getStyleClass().add("dim");
        empty.setWrapText(true);
        empty.setText(texts.get("screenshots.empty"));
        empty.setVisible(false);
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
        grid.visibleProperty().bind(empty.visibleProperty().not());
        content.setTop(header);
        body = new StackPane(grid, empty);
        content.setCenter(body);
        content.setBottom(footer);
    }

    @Override
    Future<?> refresh() {
        return files.run(model::read, screenshots -> {
            if (unreadable) {
                showNotice("", false);
            }
            show(screenshots);
        }, e -> {
            showNotice(texts.error(e), true);
            unreadable = true;
        });
    }

    private void show(List<Screenshot> screenshots) {
        if (!screenshots.equals(all)) {
            all = screenshots;
            showFilters();
        }
        showChosen();
    }

    private void showFilters() {
        Map<Path, String> names = new TreeMap<>();
        Map<String, Integer> times = new HashMap<>();
        for (Screenshot screenshot : all) {
            if (names.put(screenshot.file().getParent(), screenshot.instanceName()) == null) {
                times.merge(screenshot.instanceName(), 1, Integer::sum);
            }
        }
        List<Filter> filters = new ArrayList<>();
        // Those with the same name are told apart by their folders, such as "PvP (2)".
        names.forEach((folder, name) -> filters.add(new Filter(folder,
                times.get(name) == 1 ? name : folder.getFileName().toString())));
        filters.sort(Comparator.comparing(Filter::name, String.CASE_INSENSITIVE_ORDER));
        filters.addFirst(filter.getItems().getFirst());
        if (!filters.equals(filter.getItems())) {
            Filter chosen = filter.getValue();
            filter.getItems().setAll(filters);
            filter.setValue(filters.stream().filter(other -> Objects.equals(other.folder(), chosen.folder()))
                    .findFirst().orElse(filters.getFirst()));
        }
    }

    private void showChosen() {
        if (all == null || filter.getValue() == null) {
            return;
        }
        int viewed = isViewing() ? chosen.indexOf(viewer.shown()) : 0;
        chosen = all.stream().filter(filter.getValue()::includes).toList();
        grid.show(chosen);
        empty.setVisible(all.isEmpty());
        if (isViewing()) {
            Path file = viewer.shown().file();
            Screenshot same = chosen.stream().filter(screenshot -> screenshot.file().equals(file)).findFirst()
                    .orElse(null);
            if (same != null) {
                view(same);
            } else if (chosen.isEmpty()) {
                close();
            } else {
                // The one that takes its place.
                view(chosen.get(Math.clamp(viewed, 0, chosen.size() - 1)));
            }
        }
    }

    private boolean isViewing() {
        return viewer.shown() != null;
    }

    private void view(Screenshot screenshot) {
        int index = chosen.indexOf(screenshot);
        viewer.show(screenshot, index <= 0, index == chosen.size() - 1);
    }

    private void open(Screenshot screenshot) {
        view(screenshot);
        content.setTop(null);
        content.setCenter(viewer);
        viewer.requestFocus();
    }

    @Override
    public void close() {
        Screenshot last = viewer.shown();
        viewer.clear();
        content.setTop(header);
        content.setCenter(body);
        applyCss();
        layout();
        grid.focus(last);
    }

    @Override
    public void previous() {
        move(-1);
    }

    @Override
    public void next() {
        move(1);
    }

    private void move(int step) {
        int index = chosen.indexOf(viewer.shown()) + step;
        if (index >= 0 && index < chosen.size()) {
            view(chosen.get(index));
        }
    }

    /** As an image, for chats, and as a file, for folders. */
    @Override
    public void copy(Screenshot screenshot) {
        showNotice("", false);
        files.run(() -> {
            try (InputStream file = Files.newInputStream(screenshot.file())) {
                Image image = new Image(file);
                return Optional.of(image).filter(read -> !read.isError());
            } catch (OutOfMemoryError e) {
                return Optional.<Image>empty();
            }
        }, image -> {
            boolean whole = image.isPresent() && copy(screenshot, image.get());
            if (!whole) {
                copy(screenshot, null);
            }
            showNotice(texts.get(whole ? "screenshots.copied" : "screenshots.copiedFile"), false);
        }, this::showError);
    }

    /** Whether there was enough memory: the system needs its own copy of the image, which may be null. */
    private static boolean copy(Screenshot screenshot, Image image) {
        ClipboardContent copied = new ClipboardContent();
        copied.putFiles(List.of(screenshot.file().toFile()));
        if (image != null) {
            copied.putImage(image);
        }
        try {
            Clipboard.getSystemClipboard().setContent(copied);
            return true;
        } catch (OutOfMemoryError e) {
            return false;
        }
    }

    @Override
    public void showInFolder(Screenshot screenshot) {
        showNotice("", false);
        files.run(() -> {
            model.showInFolder(screenshot);
            return null;
        }, done -> { }, this::showError);
    }

    @Override
    public void delete(Screenshot screenshot) {
        showNotice("", false);
        // It leaves at once, so that the next press is not for the same one.
        if (chosen.size() == 1) {
            close();
        }
        all = all.stream().filter(other -> !other.equals(screenshot)).toList();
        showFilters();
        showChosen();
        files.run(() -> model.delete(screenshot), deleted -> {
            showNotice(texts.get("screenshots.deleted"), false);
            undo.setOnAction(event -> restore(screenshot, deleted));
            undo.setVisible(true);
        }, this::showError);
        refresh();
    }

    private void restore(Screenshot screenshot, Path deleted) {
        showNotice("", false);
        files.run(() -> {
            model.restore(screenshot, deleted);
            return model.read();
        }, screenshots -> {
            show(screenshots);
            if (isViewing() && chosen.contains(screenshot)) {
                view(screenshot);
                viewer.requestFocus();
            }
        }, this::showError);
    }

    private void showError(Exception e) {
        showNotice(e instanceof NoSuchFileException ? texts.get("screenshots.gone") : texts.error(e), true);
    }

    private void showNotice(String text, boolean error) {
        unreadable = false;
        notice.setText(text);
        notice.getStyleClass().setAll("label", error ? "error" : "on");
        undo.setVisible(false);
    }
}
