package dev.blizzard.app.ui;

import dev.blizzard.app.FoldersModel.Folder;
import dev.blizzard.app.Pictures;
import dev.blizzard.app.WorldsModel;
import dev.blizzard.app.WorldsModel.Candidate;
import dev.blizzard.app.WorldsModel.Icon;
import dev.blizzard.app.WorldsModel.Item;
import dev.blizzard.app.WorldsModel.Place;
import dev.blizzard.app.WorldsModel.Reason;
import dev.blizzard.app.WorldsModel.Refused;
import dev.blizzard.hub.Backup;
import dev.blizzard.hub.HasLinks;
import dev.blizzard.hub.InUse;
import dev.blizzard.hub.NoSpace;
import dev.blizzard.hub.Progress;
import dev.blizzard.hub.World;
import dev.blizzard.hub.Worlds;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

/** The worlds that every folder with the mod can play. */
final class WorldsView extends ListSection<Item> implements WorldRow.Actions {
    /** Something that takes time. */
    private interface Copy<R> {
        R run(Progress progress) throws IOException;
    }

    private static final class Cancelled extends IOException {
        private static final long serialVersionUID = 1;
    }

    private static final int PERCENT = 100;

    private final WorldsModel model;
    /** Copies may take long, and the rest can be used meanwhile. */
    private final FileWork copies = new FileWork();
    private final Thumbnails<Icon> pictures = new Thumbnails<>(Pictures::open);
    private final Label progress = new Label();
    private final HBox progressLine;
    private Future<?> copying = CompletableFuture.completedFuture(null);
    /** How many copies are being made or waiting. */
    private int pending;
    /** Whether the user has stopped those that are pending. */
    private AtomicBoolean stopped = new AtomicBoolean();
    /** What to do when nothing is being copied, because the program is going to be closed. Otherwise null. */
    private Runnable leaving;
    /** Whether any folder sees shared worlds, when the list was read. */
    private volatile boolean seen = true;

    WorldsView(WorldsModel model, Texts texts, FileWork files) {
        super(texts, files, "worlds");
        this.model = model;
        progress.setId("progress");
        progressLine = new HBox(progress, Dialog.button("stop", texts.get("cancel"), () -> {
            stopped.set(true);
            stopped = new AtomicBoolean();
        }));
        progressLine.getStyleClass().addAll("footer", "location");
        progressLine.managedProperty().bind(progressLine.visibleProperty());
        progress.visibleProperty().bind(progressLine.visibleProperty());
        progressLine.setVisible(false);
        content.setBottom(new VBox(progressLine, content.getBottom()));
    }

    /** What the player reads in the game, where some characters give the color to those that follow. */
    static String name(World world) {
        return name(world.name(), world.folder().getFileName().toString());
    }

    static String name(String name, String folder) {
        String plain = name.replaceAll("§.?", "").strip();
        return plain.isEmpty() ? folder : plain;
    }

    @Override
    List<Item> read() throws IOException {
        List<Item> items = model.read();
        seen = items.stream().anyMatch(item -> !item.seenBy().isEmpty())
                || model.places().stream().anyMatch(place -> place.reason() == null);
        return items;
    }

    @Override
    ListRow<Item> createRow() {
        return new WorldRow(texts, pictures, this);
    }

    @Override
    Object key(Item item) {
        return item.world().id();
    }

    @Override
    String advice(List<Item> items) {
        return items.isEmpty() || seen ? "" : texts.get("worlds.nobody");
    }

    @Override
    boolean press(KeyEvent event, ListRow<Item> row) {
        if (event.getCode() == KeyCode.DELETE && row.item.user() == null) {
            delete(row.item);
        } else if (event.getCode() == KeyCode.ENTER && row.isFocused()) {
            reveal(row.item);
        } else {
            return false;
        }
        return true;
    }

    @Override
    String problem(Exception e) {
        return switch (e) {
            case InUse used -> inUse(used.owner());
            case NoSpace space -> texts.get("worlds.noSpace", texts.size(space.needed()));
            case HasLinks links -> reason(Reason.LINKS);
            case Refused refused -> reason(refused.reason());
            default -> super.problem(e);
        };
    }

    private String inUse(String owner) {
        if (owner.isEmpty()) {
            // A game without the mod, which does not say who it is.
            return reason(Reason.OPEN);
        }
        return owner.equals(Worlds.PROGRAM) ? texts.get("worlds.wait") : texts.get("worlds.close", owner);
    }

    private String reason(Reason reason) {
        return texts.get("worlds.not." + reason);
    }

    // What takes time.

    /** Does something in its turn, while the rest of the window can be used. */
    private <R> void copy(String text, Copy<R> action, Consumer<R> onDone, Consumer<Exception> onError) {
        AtomicBoolean stop = stopped;
        if (pending++ == 0) {
            progress.setText(text);
            progressLine.setVisible(true);
        }
        copying = copies.run(() -> {
            int[] last = {-1};
            Progress shown = (done, total) -> {
                if (stop.get()) {
                    throw new Cancelled();
                }
                int percent = total == 0 ? PERCENT : (int) (PERCENT * done / total);
                if (percent != last[0]) {
                    last[0] = percent;
                    tell(text + " " + texts.get("percent", percent));
                }
            };
            shown.at(0, 1);
            return action.run(shown);
        }, result -> {
            finish();
            onDone.accept(result);
            refresh();
        }, e -> {
            finish();
            onError.accept(e);
            refresh();
        });
    }

    private void tell(String text) {
        Platform.runLater(() -> progress.setText(text));
    }

    private void finish() {
        if (--pending == 0) {
            progressLine.setVisible(false);
            if (leaving != null) {
                leaving.run();
            }
        }
    }

    /** The last copy that was asked for, once it is done. */
    Future<?> copying() {
        return copying;
    }

    /** Asks before stopping what is being copied, and waits until it has stopped. */
    void leave(Runnable next) {
        if (!isCopying()) {
            next.run();
            return;
        }
        open(new ConfirmDialog(texts, texts.get("worlds.leave"), texts.get("worlds.leave.help"),
                texts.get("worlds.leave.confirm"), () -> {
                    if (!isCopying()) {
                        next.run();
                        return;
                    }
                    leaving = next;
                    stopped.set(true);
                    progress.setText(texts.get("worlds.leaving"));
                }, closer()));
    }

    boolean isCopying() {
        return pending > 0;
    }

    private void showProblem(Exception e) {
        if (e instanceof Cancelled) {
            showNotice(texts.get("worlds.cancelled"), false);
        } else {
            showNotice(problem(e), true);
        }
    }

    // What the buttons do.

    @Override
    void add() {
        run(model::candidates, candidates -> open(new ShareWorldDialog(texts, candidates, this::share, closer())));
    }

    /** What has happened with several worlds. */
    private static final class Shared {
        private final List<String> names = new ArrayList<>();
        private final List<String> problems = new ArrayList<>();
        private boolean cancelled;
    }

    private void share(List<Candidate> chosen) {
        showNotice("", false);
        Shared result = new Shared();
        int[] left = {chosen.size()};
        for (Candidate candidate : chosen) {
            String name = name(candidate.name(), candidate.world().getFileName().toString());
            Runnable next = () -> {
                if (--left[0] == 0) {
                    show(result);
                }
            };
            copy(texts.get("worlds.sharing", name), progress -> model.share(candidate, progress), world -> {
                result.names.add(name);
                next.run();
            }, e -> {
                if (e instanceof Cancelled) {
                    result.cancelled = true;
                } else {
                    result.problems.add(texts.get("worlds.failed", name, problem(e)));
                }
                next.run();
            });
        }
    }

    private void show(Shared result) {
        List<String> lines = new ArrayList<>();
        if (!result.names.isEmpty()) {
            lines.add(result.names.size() == 1 ? texts.get("worlds.shared", result.names.getFirst())
                    : texts.get("worlds.sharedSeveral", result.names.size()));
        }
        lines.addAll(result.problems);
        if (result.cancelled) {
            lines.add(texts.get("worlds.cancelled"));
        }
        showNotice(String.join("\n", lines), !result.problems.isEmpty());
    }

    @Override
    public void backups(Item item) {
        run(() -> model.backups(item.world()), backups -> open(new BackupsDialog(texts, name(item.world()), backups,
                item.user() == null ? "" : inUse(item.user()), backup -> restore(item.world(), backup), closer())));
    }

    private void restore(World world, Backup backup) {
        showNotice("", false);
        copy(texts.get("worlds.restoring", name(world)), progress -> model.restore(world, backup, progress),
                restored -> showNotice(texts.get("worlds.restored", name(restored), texts.time(backup.time())), false),
                this::showProblem);
    }

    @Override
    public void folders(Item item) {
        run(model::places, places -> open(new WorldFoldersDialog(texts, name(item.world()), places,
                item.world().hiddenFrom(), (hidden, visible) -> runAnyway(() -> {
                    model.hide(item.world(), hidden, visible);
                    return null;
                }, done -> { }), closer())));
    }

    @Override
    public void giveBack(Item item) {
        run(() -> model.places().stream().map(Place::folder).toList(), folders -> open(new GiveBackDialog(texts,
                item.world(), folders, folder -> giveBack(item.world(), folder), closer())));
    }

    private void giveBack(World world, Folder folder) {
        showNotice("", false);
        copy(texts.get("worlds.returning", name(world)), progress -> {
                    model.giveBack(world, folder, progress);
                    return model.backups(world);
                }, left -> showNotice(texts.get("worlds.returned", name(world), folder.name()) + (left.isEmpty() ? ""
                        : " " + texts.get("worlds.returned.copies", left.getFirst().file().getParent())), false),
                this::showProblem);
    }

    @Override
    public void reveal(Item item) {
        run(() -> {
            model.showInFolder(item.world());
            return null;
        }, done -> { });
    }

    @Override
    public void delete(Item item) {
        String name = name(item.world());
        String where = item.seenBy().isEmpty() ? "" : texts.get("worlds.delete.where",
                String.join(", ", item.seenBy())) + " ";
        open(new ConfirmDialog(texts, texts.get("packs.delete", name), where + texts.get("worlds.delete.help"),
                texts.get("options.delete"), () -> runAnyway(() -> model.delete(item.world()),
                        deleted -> offerUndo(texts.get("options.deleted", name), () -> {
                            model.restore(deleted);
                            return null;
                        })), closer()));
    }

    @Override
    void showDeleted() {
        run(model::deleted, deleted -> open(new DeletedDialog(texts, deleted.stream().map(old -> new DeletedDialog.Item(
                name(old.name(), old.name()), texts.size(old.size()) + " · " + texts.day(old.time()), old)).toList(),
                item -> runAnyway(() -> {
                    model.restore((Worlds.Deleted) item.value());
                    return null;
                }, done -> { }), closer())));
    }
}
