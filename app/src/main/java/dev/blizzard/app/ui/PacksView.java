package dev.blizzard.app.ui;

import dev.blizzard.app.PackPicture;
import dev.blizzard.app.PacksModel;
import dev.blizzard.app.PacksModel.Item;
import dev.blizzard.hub.Pack;
import dev.blizzard.hub.Packs;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.TransferMode;
import javafx.stage.FileChooser;

/** The resource packs of every folder. */
final class PacksView extends ListSection<Item> implements PackRow.Actions {
    private final PacksModel model;
    /** Copies may take long, and the rest can be used meanwhile. */
    private final FileWork copies = new FileWork();
    private final Thumbnails<Pack> pictures = new Thumbnails<>(PackPicture::open);
    private Future<?> adding = CompletableFuture.completedFuture(null);

    PacksView(PacksModel model, Texts texts, FileWork files) {
        super(texts, files, "packs");
        this.model = model;
        content.setOnDragOver(event -> {
            if (event.getDragboard().hasFiles()) {
                event.acceptTransferModes(TransferMode.COPY);
            }
            event.consume();
        });
        content.setOnDragDropped(event -> {
            add(event.getDragboard().getFiles().stream().map(File::toPath).toList());
            event.setDropCompleted(true);
            event.consume();
        });
    }

    static String name(String file) {
        return file.replaceFirst("\\.zip$", "");
    }

    @Override
    List<Item> read() throws IOException {
        return model.read();
    }

    @Override
    ListRow<Item> createRow() {
        return new PackRow(texts, pictures, this);
    }

    @Override
    Object key(Item item) {
        return item.pack().name();
    }

    @Override
    boolean press(KeyEvent event, ListRow<Item> row) {
        if (event.getCode() == KeyCode.DELETE) {
            delete(row.item);
        } else if (event.getCode() == KeyCode.ENTER && row.isFocused()) {
            reveal(row.item.pack());
        } else {
            return false;
        }
        return true;
    }

    @Override
    void add() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(texts.get("packs.choose"));
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(texts.get("packs.title"), "*.zip"));
        List<File> chosen = chooser.showOpenMultipleDialog(getScene().getWindow());
        if (chosen != null) {
            add(chosen.stream().map(File::toPath).toList());
        }
    }

    void add(List<Path> chosen) {
        showNotice(texts.get("packs.adding"), false);
        adding = copies.run(() -> model.add(chosen), others -> {
            if (!others.isEmpty()) {
                showNotice(texts.get("packs.not", others.stream().map(file -> file.getFileName().toString())
                        .collect(Collectors.joining(", "))), true);
            } else {
                showNotice(chosen.size() == 1 ? texts.get("packs.added", name(chosen.get(0).getFileName().toString()))
                        : texts.get("packs.addedSeveral", chosen.size()), false);
            }
            refresh();
        }, e -> {
            showNotice(texts.error(e), true);
            refresh();
        });
    }

    /** The last files that have been added, once they are. */
    Future<?> adding() {
        return adding;
    }

    @Override
    public void reveal(Pack pack) {
        run(() -> {
            model.showInFolder(pack);
            return null;
        }, done -> { });
    }

    @Override
    public void delete(Item item) {
        String name = name(item.pack().name());
        if (item.activeIn().isEmpty()) {
            run(() -> model.delete(item.pack()), deleted -> offerUndo(name, deleted));
            return;
        }
        open(new ConfirmDialog(texts, texts.get("packs.delete", name),
                texts.get("packs.delete.active", String.join(", ", item.activeIn())), texts.get("options.delete"),
                () -> runAnyway(() -> model.delete(item.pack()), deleted -> offerUndo(name, deleted)), closer()));
    }

    private void offerUndo(String name, Packs.Deleted deleted) {
        offerUndo(texts.get("options.deleted", name), () -> {
            model.restore(deleted);
            return null;
        });
    }

    @Override
    void showDeleted() {
        run(model::deleted, deleted -> open(new DeletedDialog(texts, deleted.stream().map(old -> new DeletedDialog.Item(
                name(old.name()), texts.size(old.size()) + " · " + texts.day(old.time()), old)).toList(),
                item -> runAnyway(() -> {
                    model.restore((Packs.Deleted) item.value());
                    return null;
                }, done -> { }), closer())));
    }
}
