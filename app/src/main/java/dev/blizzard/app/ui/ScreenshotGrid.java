package dev.blizzard.app.ui;

import dev.blizzard.hub.Screenshot;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javafx.scene.Node;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;

/** Every screenshot, in rows. Only those on the screen exist, as there may be thousands. */
final class ScreenshotGrid extends ListView<List<Screenshot>> {
    private static final double TILE = 190;
    private static final double GAP = 12;
    private static final double MARGINS = 16 + 16 + 12;
    /** The folder and the date below each one, and the space between rows. */
    private static final double TEXTS = 58;

    private final Texts texts;
    private final Thumbnails<Screenshot> thumbnails;
    private final Consumer<Screenshot> onOpen;
    private List<Screenshot> screenshots = List.of();
    private LocalDate day;
    private int columns = 1;
    private double tileWidth = TILE;

    ScreenshotGrid(Texts texts, Thumbnails<Screenshot> thumbnails, Consumer<Screenshot> onOpen) {
        this.texts = texts;
        this.thumbnails = thumbnails;
        this.onOpen = onOpen;
        setId("grid");
        getStyleClass().add("grid");
        setFocusTraversable(false);
        setCellFactory(list -> new Row());
        widthProperty().addListener((property, before, width) -> fit(width.doubleValue()));
        addEventFilter(KeyEvent.KEY_PRESSED, this::move);
        fit(0);
    }

    private void fit(double width) {
        double space = Math.max(TILE, width - MARGINS);
        int fitting = Math.max(1, (int) ((space + GAP) / (TILE + GAP)));
        tileWidth = Math.floor((space - GAP * (fitting - 1)) / fitting);
        setFixedCellSize(Math.floor(tileWidth * 9 / 16) + TEXTS);
        if (fitting != columns) {
            columns = fitting;
            fill();
        } else {
            refresh();
        }
    }

    void show(List<Screenshot> latest) {
        if (!latest.equals(screenshots)) {
            screenshots = latest;
            fill();
        } else if (!texts.today().equals(day)) {
            // What was "today" is not any more.
            refresh();
        }
        day = texts.today();
    }

    /** What was at the top stays there, unless it was the first one: then the new ones are shown. */
    private void fill() {
        Screenshot top = rows().stream().filter(row -> row.getIndex() > 0 && !row.isEmpty())
                .filter(row -> rows().stream().noneMatch(other -> !other.isEmpty()
                        && other.getIndex() < row.getIndex() && isInside(other)) && isInside(row))
                .map(row -> row.getItem().getFirst()).findFirst().orElse(null);
        Screenshot focused = getScene() != null && getScene().getFocusOwner() instanceof ScreenshotTile tile
                ? tile.shown() : null;
        List<List<Screenshot>> rows = new ArrayList<>();
        for (int i = 0; i < screenshots.size(); i += columns) {
            rows.add(screenshots.subList(i, Math.min(i + columns, screenshots.size())));
        }
        getItems().setAll(rows);
        if (top != null && screenshots.contains(top)) {
            scrollTo(screenshots.indexOf(top) / columns);
        }
        if (focused != null) {
            focus(focused);
        }
    }

    private List<Row> rows() {
        return lookupAll(".list-cell").stream().filter(Row.class::isInstance).map(Row.class::cast)
                .filter(Node::isVisible).toList();
    }

    /** Whether at least half of a row is on the screen. */
    private boolean isInside(Row row) {
        double top = sceneToLocal(row.localToScene(0, 0)).getY();
        return top > -getFixedCellSize() / 2 && top < getHeight();
    }

    /** Puts the keyboard on a screenshot, if it is on the screen or can be. */
    void focus(Screenshot screenshot) {
        int index = screenshots.indexOf(screenshot);
        if (index < 0) {
            return;
        }
        layout();
        if (rows().stream().noneMatch(row -> row.getIndex() == index / columns && isWhole(row))) {
            scrollTo(index / columns);
            layout();
        }
        lookupAll(".shot").stream().map(ScreenshotTile.class::cast)
                .filter(tile -> screenshot.equals(tile.shown())).findFirst().ifPresent(Node::requestFocus);
    }

    private boolean isWhole(Row row) {
        double top = sceneToLocal(row.localToScene(0, 0)).getY();
        return top >= 0 && top + getFixedCellSize() <= getHeight();
    }

    private void move(KeyEvent event) {
        if (!(event.getTarget() instanceof ScreenshotTile tile)) {
            return;
        }
        if (event.getCode() == KeyCode.ENTER) {
            tile.fire();
            event.consume();
            return;
        }
        int index = screenshots.indexOf(tile.shown());
        int next = switch (event.getCode()) {
            case LEFT -> index - 1;
            case RIGHT -> index + 1;
            case UP -> index - columns;
            case DOWN -> Math.min(index + columns, Math.max(index, screenshots.size() - 1));
            case HOME -> 0;
            case END -> screenshots.size() - 1;
            default -> -2;
        };
        if (next == -2 || event.isShortcutDown()) {
            return;
        }
        if (next >= 0 && next < screenshots.size()) {
            focus(screenshots.get(next));
        }
        event.consume();
    }

    private final class Row extends ListCell<List<Screenshot>> {
        private final HBox tiles = new HBox(GAP);

        @Override
        protected void updateItem(List<Screenshot> row, boolean empty) {
            super.updateItem(row, empty);
            while (tiles.getChildren().size() > columns) {
                tiles.getChildren().removeLast();
            }
            while (tiles.getChildren().size() < columns) {
                tiles.getChildren().add(new ScreenshotTile(texts, thumbnails, onOpen));
            }
            for (int i = 0; i < columns; i++) {
                ScreenshotTile tile = (ScreenshotTile) tiles.getChildren().get(i);
                tile.resize(tileWidth);
                tile.show(empty || i >= row.size() ? null : row.get(i));
            }
            setGraphic(empty ? null : tiles);
        }
    }
}
