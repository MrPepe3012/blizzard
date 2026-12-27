package dev.blizzard.app;

import dev.blizzard.hub.HubFolder;
import dev.blizzard.hub.InstanceRecord;
import dev.blizzard.hub.Instances;
import dev.blizzard.hub.Pack;
import dev.blizzard.hub.PackNames;
import dev.blizzard.hub.Packs;
import dev.blizzard.hub.Shared;
import dev.blizzard.hub.SyncChoices;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** What the packs section shows and does. */
public class PacksModel {
    private static final Duration IN_THE_TRASH = Duration.ofDays(30);

    /** {@code activeIn} has the names of the folders that have it turned on. */
    public record Item(Pack pack, List<String> activeIn) {
    }

    private final Packs packs;
    /** Adding may take long, so it can run at the same time as the rest. */
    private final Packs adding;
    private final Instances instances;
    private final SyncChoices choices;
    private final ScreenshotsModel.Explorer explorer;

    public PacksModel(HubFolder hub) {
        this(hub, FileExplorer::show);
    }

    public PacksModel(HubFolder hub, ScreenshotsModel.Explorer explorer) {
        packs = new Packs(hub);
        adding = new Packs(hub);
        instances = new Instances(hub);
        choices = new SyncChoices(hub);
        this.explorer = explorer;
    }

    public final List<Item> read() throws IOException {
        Map<String, List<String>> folders = new HashMap<>();
        for (InstanceRecord record : instances.list()) {
            try {
                if (!choices.shares(record, Shared.PACKS)) {
                    continue;
                }
                for (String name : PackNames.active(Path.of(record.path, "options.txt"))) {
                    folders.computeIfAbsent(name, key -> new ArrayList<>()).add(record.name);
                }
            } catch (IOException e) {
                // The others can still be read.
            }
        }
        return packs.list().stream().map(pack -> new Item(pack,
                folders.getOrDefault(pack.name(), List.of()).stream().distinct().sorted().toList())).toList();
    }

    /** Adds copies of some files, and returns those that are not packs. */
    public List<Path> add(List<Path> files) throws IOException {
        List<Path> others = new ArrayList<>();
        for (Path file : files) {
            try {
                adding.add(file);
            } catch (Packs.NotAPack e) {
                others.add(file);
            }
        }
        return others;
    }

    public final Packs.Deleted delete(Pack pack) throws IOException {
        return packs.delete(pack);
    }

    public final List<Packs.Deleted> deleted() throws IOException {
        return packs.deleted();
    }

    public final void restore(Packs.Deleted deleted) throws IOException {
        packs.restore(deleted);
    }

    public final void showInFolder(Pack pack) throws IOException {
        if (!Files.exists(pack.file())) {
            throw new NoSuchFileException(pack.file().toString());
        }
        explorer.show(pack.file());
    }

    /** Deletes for good those that were deleted a month ago. */
    public final void emptyTrash() throws IOException {
        packs.emptyTrash(Instant.now().minus(IN_THE_TRASH));
    }
}
