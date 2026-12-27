package dev.blizzard.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.blizzard.hub.HubFolder;
import dev.blizzard.hub.Instances;
import dev.blizzard.hub.Progress;
import dev.blizzard.hub.Shared;
import dev.blizzard.hub.SyncChoices;
import dev.blizzard.hub.World;
import dev.blizzard.hub.Worlds;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldSelectionList;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource;

/** The shared worlds, which are played where they are. */
public class WorldSyncTest implements FabricClientGameTest {
    private static final long WAIT_NS = 30_000_000_000L;
    private static final int LOAD_TICKS = 2400;
    private static final List<String> BUTTONS = List.of("Play Selected World", "Edit", "Delete", "Re-Create");
    private static final BlockPos MARK = new BlockPos(0, 100, 0);

    private Client client;
    private HubFolder hub;
    private Worlds worlds;
    private Path saves;
    private Path other;
    private String here;

    @Override
    public void runTest(ClientGameTestContext context) {
        client = new Client(context);
        try {
            client.language("en_us");
            hub = OptionsStatesTest.folder();
            worlds = new Worlds(hub);
            saves = client.get(game -> game.getLevelSource().getBaseDir()).toAbsolutePath().normalize();
            here = new Instances(hub).find(FabricLoader.getInstance().getGameDir()).orElseThrow().name;
            other = Files.createDirectories(hub.root().resolveSibling("other/.minecraft/saves"));
            new Instances(hub).connect(other.getParent(), 5023);

            Path made = create("Mundo");
            Files.move(made, other.resolve("Mundo"));
            World world = worlds.share(other.resolve("Mundo"), Progress.NONE);
            String id = "Mundo." + world.id().substring(0, 8);
            Path own = create("Mundo");
            client.check("a new one with the same name is made in this instance: " + own,
                    own.equals(saves.resolve("Mundo")) && worlds.list().size() == 1);

            listsPlaysAndEdits(world, id);
            sharesItWithOthers(world, id);
            keepsTheOwnOnes(world, id);
            convertsOldOnes();
            hidesThem(world, id);
            warns(world, id);
            asksBeforeDeleting(world, id);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        client.finish();
    }

    private void listsPlaysAndEdits(World world, String id) throws IOException {
        openList();
        client.check("the shared one is next to the own one: " + ids(), Set.copyOf(ids()).equals(Set.of("Mundo", id)));
        String line = line(id, "idAndLastPlayedText");
        client.check("and says that it is shared: " + line, line.startsWith("Shared ("));
        client.check("but the own one does not", line("Mundo", "idAndLastPlayedText").startsWith("Mundo ("));
        client.context.takeScreenshot("worlds");

        select(id);
        client.click("Play Selected World");
        client.check("the first time in another instance, nobody knows its mods: " + texts(),
                client.screen().equals("WorldWarningScreen") && texts().contains("does not know which mods")
                && texts().contains("may change it"));
        client.context.takeScreenshot("world-warning-unknown");
        client.click("Back Up and Play");
        waitForWorld();
        client.check("it is played where it is: " + root(), root().equals(world.folder()));
        client.check("while nobody else can use it", worlds.usedBy(world).equals(Optional.of(here)));
        client.check("and that is remembered: " + find(world).last(), waitFor(() ->
                find(world).last().name().equals(here)) && find(world).last().version().equals("26.3")
                && find(world).last().content().equals(Map.of()));
        client.context.runOnClient(game -> game.getSingleplayerServer().execute(() -> game.getSingleplayerServer()
                .getLevel(Level.OVERWORLD).setBlockAndUpdate(MARK, Blocks.DIAMOND_BLOCK.defaultBlockState())));
        client.context.waitTicks(5);
        leaveWorld();
        client.check("until it is left", worlds.usedBy(world).isEmpty());
        client.check("and nothing of it stays here", !Files.exists(saves.resolve(id)));

        openList();
        select(id);
        client.click("Edit");
        client.check("it is edited: " + client.screen(), client.screen().equals("EditWorldScreen"));
        client.check("while nobody else can use it, either", worlds.usedBy(world).isPresent());
        client.context.runOnClient(game -> game.gui.screen().children().stream().filter(EditBox.class::isInstance)
                .map(EditBox.class::cast).findFirst().orElseThrow().setValue("Otro nombre"));
        client.click("Save");
        client.check("and its name changes for everyone", waitFor(() -> find(world).name().equals("Otro nombre")
                && ids().contains(id) && line(id, "worldNameText").equals("Otro nombre")));
        client.check("and it is free again", worlds.usedBy(world).isEmpty());

        select(id);
        client.click("Re-Create");
        waitFor(() -> client.screen().equals("CreateWorldScreen"));
        client.check("it can be recreated without keeping it", worlds.usedBy(world).isEmpty());
    }

    private void sharesItWithOthers(World world, String id) throws IOException {
        openList();
        select(id);
        try (WorldHolder pvp = new WorldHolder(hub, "PvP")) {
            client.check("another one takes it", pvp.take(world.id()).equals("ok"));
            client.check("the open list says who has it: " + line(id, "infoText"), waitFor(() ->
                    line(id, "infoText").equals("In use in “PvP”")));
            client.check("the selection is kept", selected().equals(id));
            client.check("and it cannot be touched: " + active(), active().isEmpty());
            client.context.takeScreenshot("worlds-in-use");
            pvp.release();
            client.check("until it is free: " + active(), waitFor(() -> active().equals(BUTTONS)));
            pvp.take(world.id());
            client.check("again", waitFor(() -> active().isEmpty()));
        }
        client.check("or the other one crashes", waitFor(() -> active().equals(BUTTONS)));

        for (String action : List.of("play", "edit", "delete")) {
            openList();
            try (WorldHolder pvp = new WorldHolder(hub, "PvP")) {
                WorldSelectionList.WorldListEntry entry = entry(id);
                boolean free = entry.getLevelSummary().primaryActionActive();
                pvp.take(world.id());
                client.context.runOnClient(game -> {
                    switch (action) {
                        case "play" -> entry.joinWorld();
                        case "edit" -> entry.editWorld();
                        default -> entry.doDeleteWorld();
                    }
                });
                client.context.waitTicks(10);
                client.check("one that has just been taken does not " + action + ", but goes back to the list: "
                        + client.screen(), free && client.screen().equals("SelectWorldScreen")
                        && client.get(game -> game.level) == null && Files.exists(world.folder().resolve("level.dat")));
                client.check("which says it", waitFor(() -> line(id, "infoText").equals("In use in “PvP”")));
            }
        }
    }

    private void keepsTheOwnOnes(World world, String id) throws IOException {
        client.check("the own one is deleted alone", delete("Mundo") && !Files.exists(saves.resolve("Mundo"))
                && find(world) != null);
        String gone = "Mundo.0a0a0a0a";
        client.check("one that is not there is not made", !delete(gone) && !Files.exists(saves.resolve(gone)));
        Path dotted = Files.createDirectories(saves.resolve("Mundo.0b0b0b0b"));
        Files.copy(world.folder().resolve("level.dat"), dotted.resolve("level.dat"));
        client.check("an own one that looks shared is still an own one",
                client.get(game -> game.getLevelSource().getLevelPath("Mundo.0b0b0b0b")).normalize().equals(dotted)
                        && delete("Mundo.0b0b0b0b") && !Files.exists(dotted));
    }

    private void convertsOldOnes() throws IOException {
        Path folder = Files.createDirectories(other.resolve("Viejo/region")).getParent();
        old(folder.resolve("level.dat"));
        World world = worlds.share(folder, Progress.NONE);
        String id = "Viejo." + world.id().substring(0, 8);
        openList();
        select(id);
        AtomicBoolean converting = new AtomicBoolean(true);
        AtomicBoolean free = new AtomicBoolean();
        client.click("Upgrade and Play");
        client.check("a world of 1.20.1 is taken before asking: " + client.screen(),
                worlds.usedBy(world).isPresent());
        Thread watcher = Thread.startVirtualThread(() -> {
            while (converting.get()) {
                try {
                    if (worlds.usedBy(world).isEmpty()) {
                        free.set(true);
                    }
                } catch (IOException e) {
                    free.set(true);
                }
            }
        });
        client.check("and asked once, with what changes: " + texts(), client.screen().equals("WorldWarningScreen")
                && texts().contains("1.20.1") && texts().contains("does not know which mods")
                && worlds.backups(world).size() == 1);
        client.context.takeScreenshot("world-warning-version");
        client.click("Back Up and Play");
        waitFor(() -> client.screen().equals("ConfirmScreen"));
        client.click("Yes");
        waitForWorld();
        converting.set(false);
        try {
            watcher.join();
        } catch (InterruptedException e) {
            throw new AssertionError(e);
        }
        client.check("there is a copy of the old one", worlds.backups(world).size() == 2);
        client.check("and is in use all the time while it is converted", !free.get());
        client.check("and played where it was: " + root(), root().equals(world.folder()));
        leaveWorld();
        client.check("it is still shared, in the new version", find(world).info().version().equals("26.3")
                && find(world).folder().equals(world.folder()));
        try (var files = Files.list(world.folder().getParent())) {
            client.check("with nothing left next to it",
                    files.map(file -> file.getFileName().toString()).filter(name -> !name.startsWith(".")).toList()
                            .equals(List.of("Viejo")));
        }
        client.check("and deleting it from the code of the game moves it to the trash", delete(id)
                && worlds.deleted().stream().anyMatch(deleted -> deleted.id().equals(world.id()))
                && !Files.exists(world.folder()) && !Files.exists(saves.resolve(id)));
    }

    private void hidesThem(World world, String id) throws IOException {
        Path own = Files.createDirectories(saves.resolve("Propio"));
        Files.copy(world.folder().resolve("level.dat"), own.resolve("level.dat"));
        openList();
        client.check("both are there: " + ids(), Set.copyOf(ids()).equals(Set.of("Propio", id)));
        String instance = new Instances(hub).find(FabricLoader.getInstance().getGameDir()).orElseThrow().id;
        worlds.setHidden(world, instance, true);
        client.check("one that is hidden here goes away", waitFor(() -> ids().equals(List.of("Propio"))));
        client.check("and cannot be opened", !delete(id) && find(world) != null);
        worlds.setHidden(world, instance, false);
        client.check("until it is shown", waitFor(() -> ids().contains(id)));
        SyncChoices choices = new SyncChoices(hub);
        choices.turnOff(Set.of(Shared.WORLDS));
        client.check("and so do all if worlds are not shared", waitFor(() -> ids().equals(List.of("Propio"))));
        choices.turnOff(Set.of());
        Path file = hub.root().resolve("sync.json");
        Files.writeString(file, "{");
        openList();
        client.check("the own ones are there if the Blizzard folder cannot be read: " + ids(),
                ids().equals(List.of("Propio")));
        Files.delete(file);
        client.check("and all of them when it can", waitFor(() -> ids().contains(id)));
        delete("Propio");
    }

    private void warns(World world, String id) throws IOException {
        lastOpened(world, 5023, Map.of("create", "Create", "farmersdelight", "Farmer's Delight"));
        int copies = worlds.backups(world).size();
        openList();
        select(id);
        client.click("Play Selected World");
        client.check("mods that are not here are said: " + texts(), client.screen().equals("WorldWarningScreen")
                && texts().contains("Create, Farmer's Delight"));
        client.context.takeScreenshot("world-warning-mods");
        client.click("Cancel");
        client.check("cancelling goes back to the list and frees the world",
                client.screen().equals("SelectWorldScreen") && worlds.usedBy(world).isEmpty());

        Path big = world.folder().resolve("big.bin");
        try (RandomAccessFile file = new RandomAccessFile(big.toFile(), "rw")) {
            file.setLength(4L << 30);
        }
        waitFor(() -> !ids().isEmpty());
        select(id);
        client.click("Play Selected World");
        client.click("Back Up and Play");
        client.check("the copy of a big one says how much is done: " + texts(), waitFor(() ->
                texts().matches(".*Making a copy… [1-9][0-9]? %.*")));
        client.context.takeScreenshot("world-warning-copying");
        client.click("Cancel");
        client.check("and can be cancelled", waitFor(() -> client.screen().equals("SelectWorldScreen"))
                && worlds.usedBy(world).isEmpty() && worlds.backups(world).size() == copies);
        Files.delete(big);

        // Its copies cannot be made if their folder is a file.
        Path backups = hub.root().resolve("backups/worlds").resolve(world.id());
        Path aside = hub.root().resolve("aside");
        Files.move(backups, aside);
        Files.writeString(backups, "");
        waitFor(() -> !ids().isEmpty());
        select(id);
        client.click("Play Selected World");
        client.click("Back Up and Play");
        client.check("if the copy fails, it is said: " + texts(), waitFor(() ->
                client.find("Play Without Backup") != null) && texts().contains("could not be copied"));
        client.context.takeScreenshot("world-warning-failed");
        client.click("Play Without Backup");
        waitForWorld();
        client.check("and it can be played", root().equals(world.folder()));
        client.check("and now it has been opened without those mods", waitFor(() ->
                find(world).last().content().isEmpty()));
        leaveWorld();
        Files.delete(backups);
        Files.move(aside, backups);
        client.check("the copies that there were are still there", worlds.backups(world).size() == copies);

        openList();
        select(id);
        client.click("Play Selected World");
        waitForWorld();
        client.check("there is no question if nothing changes", true);
        leaveWorld();

        Path level = world.folder().resolve("level.dat");
        byte[] now = Files.readAllBytes(level);
        change(level, 9999, "main");
        openList();
        select(id);
        client.click("Play Selected World");
        client.check("one of a newer version is dangerous: " + texts(), client.screen().equals("WorldWarningScreen")
                && texts().contains("26.9") && texts().contains("older"));
        client.press(InputConstants.KEY_ESCAPE);
        client.check("escape cancels", client.screen().equals("SelectWorldScreen")
                && worlds.usedBy(world).isEmpty());
        change(level, 9999, "april");
        openList();
        client.check("one of another series is not opened", !entry(id).getLevelSummary().primaryActionActive());
        Files.write(level, now);
    }

    private void lastOpened(World world, int dataVersion, Map<String, String> content) throws IOException {
        worlds.opened(world, new World.Opened("other", "PvP", dataVersion, "26.3", content));
    }

    private static void change(Path level, int dataVersion, String series) throws IOException {
        CompoundTag root = NbtIo.readCompressed(level, NbtAccounter.unlimitedHeap());
        CompoundTag data = root.getCompoundOrEmpty("Data");
        data.putInt("DataVersion", dataVersion);
        CompoundTag version = data.getCompoundOrEmpty("Version");
        version.putInt("Id", dataVersion);
        version.putString("Name", "26.9");
        version.putString("Series", series);
        NbtIo.writeCompressed(root, level);
    }

    private void asksBeforeDeleting(World world, String id) throws IOException {
        Path own = Files.createDirectories(saves.resolve("Propio"));
        Files.copy(world.folder().resolve("level.dat"), own.resolve("level.dat"));
        openList();
        select("Propio");
        client.click("Delete");
        client.check("the question of the game is for the own ones", client.screen().equals("ConfirmScreen"));
        client.click("Cancel");

        waitFor(() -> ids().contains(id));
        select(id);
        client.click("Delete");
        client.check("a shared one has its own: " + client.screen(), client.screen().equals("DeleteWorldScreen"));
        client.context.takeScreenshot("world-delete");
        client.click("Cancel");
        client.check("which can be cancelled", waitFor(() -> ids().contains(id)));
        select(id);
        client.click("Delete");
        client.click("Remove from This Minecraft");
        client.check("removed from here, it is still shared", waitFor(() -> ids().equals(List.of("Propio")))
                && find(world) != null && find(world).hiddenFrom().size() == 1);
        worlds.setHidden(world, find(world).hiddenFrom().iterator().next(), false);
        waitFor(() -> ids().contains(id));
        select(id);
        client.click("Delete");
        client.click("Delete Everywhere");
        client.check("deleted everywhere, it is in the trash", waitFor(() -> ids().equals(List.of("Propio")))
                && find(world) == null
                && worlds.deleted().stream().anyMatch(deleted -> deleted.id().equals(world.id())));

        client.language("es_es");
        World other = worlds.restore(worlds.deleted().stream().filter(deleted -> deleted.id().equals(world.id()))
                .findFirst().orElseThrow());
        lastOpened(other, 5023, Map.of("create", "Create"));
        openList();
        WorldSelectionList.WorldListEntry deleted = entry(id);
        client.context.runOnClient(game -> deleted.deleteWorld());
        client.context.waitTicks(2);
        client.context.takeScreenshot("world-delete-es");
        client.click("Cancelar");
        waitFor(() -> ids().contains(id));
        WorldSelectionList.WorldListEntry joined = entry(id);
        client.context.runOnClient(game -> joined.joinWorld());
        client.context.waitTicks(2);
        client.check("everything is also in Spanish: " + texts(), texts().contains("Create")
                && client.find("Copiar y jugar") != null);
        client.context.takeScreenshot("world-warning-es");
        client.click("Cancelar");
        client.language("en_us");
        delete("Propio");
    }

    /** All that the screen says. */
    private String texts() {
        return client.widgets().stream().map(widget -> widget.getMessage().getString())
                .collect(Collectors.joining(" | "));
    }

    /** As Minecraft 1.20.1 saves it, with only what the game needs. */
    private static void old(Path file) throws IOException {
        CompoundTag version = new CompoundTag();
        version.putInt("Id", 3465);
        version.putString("Name", "1.20.1");
        version.putString("Series", "main");
        version.putBoolean("Snapshot", false);
        CompoundTag dimensions = new CompoundTag();
        dimensions.put("minecraft:overworld", dimension("overworld", "overworld", "multi_noise"));
        dimensions.put("minecraft:the_nether", dimension("the_nether", "nether", "multi_noise"));
        dimensions.put("minecraft:the_end", dimension("the_end", "end", "the_end"));
        CompoundTag generation = new CompoundTag();
        generation.putLong("seed", 1);
        generation.putBoolean("generate_features", true);
        generation.putBoolean("bonus_chest", false);
        generation.put("dimensions", dimensions);
        CompoundTag data = new CompoundTag();
        data.putInt("DataVersion", 3465);
        data.putInt("version", 19133);
        data.put("Version", version);
        data.put("WorldGenSettings", generation);
        data.putString("LevelName", "Viejo");
        data.putLong("LastPlayed", 1_690_000_000_000L);
        data.putInt("GameType", 1);
        data.putInt("SpawnY", 100);
        data.putBoolean("allowCommands", true);
        data.putBoolean("initialized", true);
        CompoundTag root = new CompoundTag();
        root.put("Data", data);
        NbtIo.writeCompressed(root, file);
    }

    private static CompoundTag dimension(String type, String settings, String source) {
        CompoundTag biomes = new CompoundTag();
        biomes.putString("type", "minecraft:" + source);
        if (source.equals("multi_noise")) {
            biomes.putString("preset", "minecraft:" + settings);
        }
        CompoundTag generator = new CompoundTag();
        generator.putString("type", "minecraft:noise");
        generator.putString("settings", "minecraft:" + settings);
        generator.put("biome_source", biomes);
        CompoundTag dimension = new CompoundTag();
        dimension.putString("type", "minecraft:" + type);
        dimension.put("generator", generator);
        return dimension;
    }

    private Path create(String name) {
        try (TestSingleplayerContext made = client.context.worldBuilder()
                .adjustSettings(settings -> settings.setName(name)).create()) {
            return root();
        }
    }

    private Path root() {
        return client.get(game -> game.getSingleplayerServer().getWorldPath(LevelResource.ROOT)).toAbsolutePath()
                .normalize();
    }

    private void waitForWorld() {
        if (!waitFor(() -> client.get(game -> game.level != null && game.player != null
                && game.gui.screen() == null))) {
            throw new AssertionError("Still in " + client.screen());
        }
        client.context.waitTicks(5);
    }

    private void leaveWorld() {
        client.context.runOnClient(game -> {
            game.level.disconnect(Component.literal("Test"));
            game.disconnectWithSavingScreen();
        });
        client.context.waitFor(game -> game.level == null && game.getSingleplayerServer() == null, LOAD_TICKS);
        client.context.waitTicks(5);
    }

    private void openList() {
        client.open(game -> new SelectWorldScreen(new TitleScreen()));
        waitFor(() -> !ids().isEmpty());
    }

    private WorldSelectionList list() {
        return client.get(game -> game.gui.screen() == null ? null : game.gui.screen().children().stream()
                .filter(WorldSelectionList.class::isInstance).map(WorldSelectionList.class::cast).findFirst()
                .orElse(null));
    }

    private List<WorldSelectionList.WorldListEntry> entries() {
        WorldSelectionList list = list();
        return list == null ? List.of() : client.get(game -> list.children().stream()
                .filter(WorldSelectionList.WorldListEntry.class::isInstance)
                .map(WorldSelectionList.WorldListEntry.class::cast).toList());
    }

    private List<String> ids() {
        return entries().stream().map(entry -> entry.getLevelSummary().getLevelId()).toList();
    }

    private WorldSelectionList.WorldListEntry entry(String id) {
        return entries().stream().filter(entry -> entry.getLevelSummary().getLevelId().equals(id)).findFirst()
                .orElseThrow(() -> new AssertionError(id + " is not in " + ids()));
    }

    /** What one of the lines of a world says. */
    private String line(String id, String field) {
        try {
            var text = WorldSelectionList.WorldListEntry.class.getDeclaredField(field);
            text.setAccessible(true);
            return ((StringWidget) text.get(entry(id))).getMessage().getString();
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private void select(String id) {
        WorldSelectionList.WorldListEntry entry = entry(id);
        client.click(entry.getContentX() + 100, entry.getContentY() + 5);
        client.check(id + " is selected", selected().equals(id));
    }

    private String selected() {
        WorldSelectionList list = list();
        return client.get(game -> list.getSelectedOpt().map(entry -> entry.getLevelSummary().getLevelId())
                .orElse("none"));
    }

    private List<String> active() {
        return BUTTONS.stream().filter(name -> {
            AbstractWidget button = client.find(name);
            return button != null && button.active;
        }).toList();
    }

    /** As any code of the game would. */
    private boolean delete(String id) {
        return client.get(game -> {
            try (LevelStorageSource.LevelStorageAccess access = game.getLevelSource().createAccess(id)) {
                access.deleteLevel();
                return true;
            } catch (IOException e) {
                return false;
            }
        });
    }

    private World find(World world) {
        try {
            return worlds.find(world.id()).orElse(null);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private boolean waitFor(BooleanSupplier condition) {
        long end = System.nanoTime() + WAIT_NS;
        while (System.nanoTime() < end) {
            if (condition.getAsBoolean()) {
                return true;
            }
            client.context.waitTicks(1);
        }
        return false;
    }
}
