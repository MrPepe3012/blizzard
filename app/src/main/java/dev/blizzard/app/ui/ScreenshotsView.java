package dev.blizzard.app.ui;

import dev.blizzard.app.ScreenshotsModel;
import dev.blizzard.hub.Screenshot;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.concurrent.Future;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;

/** The screenshots of every folder. */
final class ScreenshotsView extends Section {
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
    private final Thumbnails thumbnails = new Thumbnails();
    private final ScreenshotGrid grid;
    private final ComboBox<Filter> filter = new ComboBox<>();
    private final Label empty = new Label();
    private final Label notice = new Label();
    private final HBox header;
    private List<Screenshot> all;

    ScreenshotsView(ScreenshotsModel model, Texts texts, FileWork files) {
        this.model = model;
        this.texts = texts;
        this.files = files;
        grid = new ScreenshotGrid(texts, thumbnails, screenshot -> { });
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
        HBox footer = new HBox(notice);
        footer.getStyleClass().addAll("footer", "location");
        footer.managedProperty().bind(footer.visibleProperty());
        footer.visibleProperty().bind(notice.textProperty().isNotEmpty());
        grid.visibleProperty().bind(empty.visibleProperty().not());
        content.setTop(header);
        content.setCenter(new StackPane(grid, empty));
        content.setBottom(footer);
    }

    @Override
    Future<?> refresh() {
        return files.run(model::read, this::show, e -> showNotice(texts.error(e), true));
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
        grid.show(all.stream().filter(filter.getValue()::includes).toList());
        empty.setVisible(all.isEmpty());
    }

    private void showNotice(String text, boolean error) {
        notice.setText(text);
        notice.getStyleClass().setAll("label", error ? "error" : "on");
    }
}
