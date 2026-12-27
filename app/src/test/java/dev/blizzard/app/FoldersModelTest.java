package dev.blizzard.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.blizzard.app.FoldersModel.Added;
import dev.blizzard.app.FoldersModel.Folder;
import dev.blizzard.app.FoldersModel.ModState;
import dev.blizzard.app.FoldersModel.Row;
import dev.blizzard.app.FoldersModel.Status;
import dev.blizzard.app.folders.TestMods;
import dev.blizzard.hub.HubFolder;
import dev.blizzard.hub.Instances;
import dev.blizzard.hub.OptionsSync;
import dev.blizzard.hub.Pack;
import dev.blizzard.hub.Packs;
import dev.blizzard.hub.Screenshots;
import dev.blizzard.hub.Server;
import dev.blizzard.hub.Servers;
import dev.blizzard.hub.Shared;
import dev.blizzard.hub.StateStore;
import dev.blizzard.hub.SyncChoices;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FoldersModelTest {
    private static final String OPTIONS = "version:5023\nfov:0.0\n";
    private static final String JAR = "mods/Blizzard-1.7.0+26.3.jar";

    @TempDir
    private Path temp;
    private HubFolder hub;
    private FoldersModel model;
    private final Set<Path> open = new HashSet<>();

    @BeforeEach
    void setUp() throws IOException {
        hub = new HubFolder(temp.resolve("hub"));
        model = new FoldersModel(hub, TestMods.installer(temp.resolve("bundle")), open::contains);
    }

    /** A folder that was last opened with a version, such as "26.3 with Fabric Loader 0.19.5". */
    private Path folder(String name, String version) throws IOException {
        Path folder = Files.createDirectories(temp.resolve(name).resolve(".minecraft"));
        Files.writeString(folder.resolve("options.txt"), OPTIONS);
        open(folder, version);
        return folder;
    }

    private static void open(Path folder, String version) throws IOException {
        Files.createDirectories(folder.resolve("logs"));
        Files.writeString(folder.resolve("logs/latest.log"), "Loading Minecraft " + version + "\n");
    }

    private Path fabric(String name) throws IOException {
        return folder(name, "26.3 with Fabric Loader 0.19.5");
    }

    private Path old(String name) throws IOException {
        return folder(name, "1.20.1 with Fabric Loader 0.15.0");
    }

    private void save(String name, String fov) throws IOException {
        Path other = Files.createDirectories(temp.resolve("otra parte"));
        Files.writeString(other.resolve("options.txt"), "version:5023\nfov:" + fov + "\n");
        OptionsSync.connect(hub, other, 5023).save(name);
        model.remove(row("otra parte").folder());
    }

    private Row row(String name) throws IOException {
        return model.read().stream().filter(row -> row.folder().name().equals(name)).findFirst().orElseThrow();
    }

    private static String options(Path folder) throws IOException {
        return Files.readString(folder.resolve("options.txt"));
    }

    private static boolean hasMod(Path folder) {
        return Files.exists(folder.resolve(JAR));
    }

    @Test
    void addingAFolderInstallsTheMod() throws IOException {
        Path folder = fabric("PvP");
        assertEquals(Added.DONE, model.add(folder.getParent()));
        model.synchronize();
        assertTrue(hasMod(folder));
        assertEquals(ModState.INSTALLED, row("PvP").mod());
        assertEquals(Status.WAITING, row("PvP").status());
        assertTrue(row("PvP").isSynchronized());
        assertEquals(folder, row("PvP").folder().gameDir());
        try (var copies = Files.list(hub.root().resolve("backups/options"))) {
            assertEquals(OPTIONS, Files.readString(copies.findFirst().orElseThrow()));
        }
        assertEquals(1, model.read().size());
        model.add(folder);
        assertEquals(1, model.read().size());
    }

    @Test
    void rejectsOtherFolders() throws IOException {
        Files.createDirectories(temp.resolve("fotos"));
        assertEquals(Added.NOT_MINECRAFT, model.add(temp.resolve("fotos")));
        assertEquals(List.of(), model.read());
    }

    /** The game may also be opened without Fabric, and then without the mod. */
    @Test
    void theModDoesNotHaveToRunToLoadTheOptions() throws IOException {
        Path folder = fabric("PvP");
        model.add(folder);
        open.add(folder);
        save("Mis controles", "0.5");
        model.synchronize();
        assertTrue(hasMod(folder));
        assertEquals(OPTIONS, options(folder));
        assertEquals(Status.PENDING, row("PvP").status());
        assertEquals("Mis controles", row("PvP").save());
        open.clear();
        model.synchronize();
        assertTrue(options(folder).contains("fov:0.5"));
        assertEquals(Status.UP_TO_DATE, row("PvP").status());
    }

    @Test
    void acceptsTheRootOfADisk() throws IOException {
        Path root = temp.getRoot();
        assertEquals("", FoldersModel.backupName(root));
        assertEquals("PvP", FoldersModel.backupName(temp.resolve("PvP/.minecraft")));
    }

    @Test
    void withoutTheModItWaitsUntilTheGameIsClosed() throws IOException {
        Path folder = old("Survival");
        model.add(folder);
        open.add(folder);
        save("Mis controles", "0.5");
        model.synchronize();
        assertEquals(OPTIONS, options(folder));
        assertEquals(Status.PENDING, row("Survival").status());
        assertEquals(ModState.OTHER, row("Survival").mod());
        open.clear();
        model.synchronize();
        assertEquals("version:5023\nfov:0.5\n", options(folder));
        assertEquals(Status.UP_TO_DATE, row("Survival").status());
        assertFalse(hasMod(folder));
        // What it had is kept.
        assertTrue(new StateStore(hub).list().stream().anyMatch(state -> state.automatic()
                && state.instanceName().equals("Survival")));
    }

    @Test
    void followsTheVersionOfTheFolder() throws IOException {
        Path folder = old("Cambia");
        model.add(folder);
        model.synchronize();
        assertFalse(hasMod(folder));
        open(folder, "26.3 with Fabric Loader 0.19.5");
        model.synchronize();
        assertTrue(hasMod(folder));
        open(folder, "26.4 with Fabric Loader 0.19.5");
        open.add(folder);
        model.synchronize();
        assertTrue(hasMod(folder));
        open.clear();
        model.synchronize();
        assertFalse(hasMod(folder));
    }

    /** Without a loader it does no harm, and it will be needed again. */
    @Test
    void aGameWithoutLoaderDoesNotRemoveTheMod() throws IOException {
        Path folder = fabric("PvP");
        model.add(folder);
        model.synchronize();
        Files.writeString(folder.resolve("logs/latest.log"), "Setting user: x\n");
        model.synchronize();
        assertTrue(hasMod(folder));
    }

    @Test
    void updatesTheModOnceTheGameIsClosed() throws IOException {
        Path folder = fabric("PvP");
        Path before = folder.resolve("mods/viejo.jar");
        TestMods.jar(before, "blizzard", "1.6.0+26.3", "~26.3", ">=0.18.4");
        OptionsSync.connect(hub, folder, 5023);
        open.add(folder);
        model.synchronize();
        assertTrue(Files.exists(before));
        open.clear();
        model.synchronize();
        assertFalse(Files.exists(before));
        assertTrue(hasMod(folder));
    }

    @Test
    void doesNotInstallAgainWhatTheUserRemoved() throws IOException {
        Path folder = fabric("PvP");
        model.add(folder);
        model.synchronize();
        Files.delete(folder.resolve(JAR));
        model.synchronize();
        assertFalse(hasMod(folder));
        assertEquals(ModState.REMOVED, row("PvP").mod());
        model.setSynchronized(row("PvP").folder(), false);
        model.synchronize();
        assertFalse(hasMod(folder));
        assertEquals(Status.OFF, row("PvP").status());
        model.setSynchronized(row("PvP").folder(), true);
        model.synchronize();
        assertTrue(hasMod(folder));
    }

    @Test
    void asksIfOtherVersionsWouldStopWorking() throws IOException {
        Path folder = Files.createDirectories(temp.resolve("Roaming/.minecraft"));
        for (String version : List.of("26.3", "1.20.1")) {
            Files.createDirectories(folder.resolve("versions/f" + version));
            Files.writeString(folder.resolve("versions/f" + version + "/f" + version + ".json"), "{\"inheritsFrom\":\""
                    + version + "\",\"libraries\":[{\"name\":\"net.fabricmc:fabric-loader:0.19.5\"}]}");
        }
        assertEquals(Added.ASK, model.add(folder));
        model.synchronize();
        assertFalse(hasMod(folder));
        Row row = row("Minecraft");
        assertEquals(ModState.SHARED, row.mod());
        model.decline(row.folder());
        model.synchronize();
        assertFalse(hasMod(folder));
        assertEquals(Added.ASK, model.setSynchronized(row.folder(), true));
        model.install(row.folder());
        model.synchronize();
        assertTrue(hasMod(folder));
    }

    private static void version(Path folder, String minecraft, String loader) throws IOException {
        Path file = folder.resolve("versions/f" + loader + "-" + minecraft + "/f" + loader + "-" + minecraft + ".json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "{\"inheritsFrom\":\"" + minecraft
                + "\",\"libraries\":[{\"name\":\"net.fabricmc:fabric-loader:" + loader + "\"}]}");
    }

    @Test
    void aVersionThatIsAddedLaterStillOpens() throws IOException {
        Path folder = Files.createDirectories(temp.resolve("Roaming/.minecraft"));
        version(folder, "26.3", "0.19.5");
        assertEquals(Added.DONE, model.add(folder));
        model.synchronize();
        assertTrue(hasMod(folder));
        version(folder, "1.21.1", "0.19.5");
        open.add(folder);
        model.synchronize();
        assertTrue(hasMod(folder));
        open.clear();
        model.synchronize();
        assertEquals(List.of(), mods(folder));
        assertEquals(ModState.SHARED, row("Minecraft").mod());
        // Until the user says that they want it.
        assertEquals(Added.ASK, model.setSynchronized(row("Minecraft").folder(), true));
        model.install(row("Minecraft").folder());
        model.synchronize();
        assertTrue(hasMod(folder));
    }

    /** They already knew what they were doing. */
    @Test
    void keepsTheModThatTheUserPutInASharedFolder() throws IOException {
        Path folder = Files.createDirectories(temp.resolve("Roaming/.minecraft"));
        version(folder, "26.3", "0.19.5");
        version(folder, "1.21.1", "0.19.5");
        TestMods.jar(folder.resolve("mods/viejo.jar"), "blizzard", "1.6.0+26.3", "~26.3", ">=0.18.4");
        assertEquals(Added.DONE, model.add(folder));
        model.synchronize();
        assertTrue(hasMod(folder));
        model.synchronize();
        assertTrue(hasMod(folder));
    }

    /** Fabric API is also for one version only. */
    @Test
    void nothingStaysThatWouldStopAnotherVersion() throws IOException {
        Path folder = fabric("Cambia");
        model.add(folder);
        model.synchronize();
        TestMods.jar(folder.resolve("mods/sodium.jar"), "sodium", "1", "*", "*");
        open(folder, "1.21.1 with Fabric Loader 0.19.5");
        model.synchronize();
        assertEquals(List.of("sodium.jar"), mods(folder));
        // Also if the user had deleted the mod, which then does not come back.
        open(folder, "26.3 with Fabric Loader 0.19.5");
        model.synchronize();
        Files.delete(folder.resolve(JAR));
        open(folder, "1.21.1 with Fabric Loader 0.19.5");
        model.synchronize();
        assertEquals(List.of("sodium.jar"), mods(folder));
        open(folder, "26.3 with Fabric Loader 0.19.5");
        model.synchronize();
        assertFalse(hasMod(folder));
    }

    @Test
    void anOlderLoaderStillOpens() throws IOException {
        Path folder = fabric("PvP");
        model.add(folder);
        model.synchronize();
        open(folder, "26.3 with Fabric Loader 0.18.0");
        model.synchronize();
        assertEquals(List.of(), mods(folder));
        assertEquals(ModState.OLD_LOADER, row("PvP").mod());
        open(folder, "26.3 with Fabric Loader 0.19.5");
        model.synchronize();
        assertTrue(hasMod(folder));
    }

    @Test
    void finishesAnUpdateThatFailed() throws IOException {
        Path folder = fabric("PvP");
        model.add(folder);
        model.synchronize();
        Files.delete(folder.resolve(JAR));
        TestMods.jar(folder.resolve("mods/viejo.jar"), "blizzard", "1.6.0+26.3", "~26.3", ">=0.18.4");
        // Something is in the way.
        Files.createDirectories(folder.resolve(JAR).resolve("x"));
        model.synchronize();
        assertFalse(row("PvP").error().isEmpty());
        Files.delete(folder.resolve(JAR).resolve("x"));
        Files.delete(folder.resolve(JAR));
        model.synchronize();
        assertTrue(Files.isRegularFile(folder.resolve(JAR)));
        assertFalse(Files.exists(folder.resolve("mods/viejo.jar")));
        assertEquals("", row("PvP").error());
    }

    /** Otherwise nothing would know who put Fabric API there. */
    @Test
    void remembersWhatItPutAfterTurningItOffAndOn() throws IOException {
        Path folder = fabric("PvP");
        model.add(folder);
        model.synchronize();
        Files.delete(folder.resolve(JAR));
        model.setSynchronized(row("PvP").folder(), false);
        model.setSynchronized(row("PvP").folder(), true);
        model.synchronize();
        assertTrue(model.remove(row("PvP").folder()));
        assertEquals(List.of(), mods(folder));
    }

    private static List<String> mods(Path folder) throws IOException {
        try (var files = Files.list(folder.resolve("mods"))) {
            return files.map(file -> file.getFileName().toString()).sorted().toList();
        }
    }

    private static void takeScreenshot(Path folder, String name) throws IOException {
        Files.createDirectories(folder.resolve("screenshots"));
        Files.write(folder.resolve("screenshots").resolve(name), TestImages.png(4, 4));
    }

    private List<String> screenshots() throws IOException {
        return new Screenshots(hub).list().stream().map(shot -> shot.instanceName() + "/" + shot.file().getFileName())
                .sorted().toList();
    }

    @Test
    void collectsScreenshotsWithTheGameOpen() throws IOException {
        Path one = fabric("PvP");
        Path other = old("Survival");
        model.add(one);
        model.add(other);
        open.addAll(List.of(one, other));
        takeScreenshot(one, "a.png");
        takeScreenshot(other, "a.png");
        assertFalse(model.bringFiles());
        assertEquals(List.of("PvP/a.png", "Survival/a.png"), screenshots());
        for (int i = 0; i < 60; i++) {
            takeScreenshot(one, i + ".png");
        }
        assertTrue(model.bringFiles());
        assertFalse(model.bringFiles());
        assertEquals(62, screenshots().size());
    }

    @Test
    void doesNotCollectFromAFolderThatIsOff() throws IOException {
        Path folder = old("PvP");
        model.add(folder);
        model.setSynchronized(row("PvP").folder(), false);
        takeScreenshot(folder, "a.png");
        model.bringFiles();
        assertEquals(List.of(), screenshots());
        model.setSynchronized(row("PvP").folder(), true);
        model.bringFiles();
        assertEquals(List.of("PvP/a.png"), screenshots());
    }

    @Test
    void aFailureWithScreenshotsDoesNotStopTheOptions() throws IOException {
        Path folder = old("PvP");
        model.add(folder);
        save("Mis controles", "0.5");
        takeScreenshot(folder, "a.png");
        Path inTheWay = Files.writeString(hub.root().resolve("screenshots"), "x");
        model.bringFiles();
        model.synchronize();
        assertTrue(options(folder).contains("fov:0.5"));
        assertFalse(row("PvP").error().isEmpty());
        model.setSynchronized(row("PvP").folder(), false);
        model.bringFiles();
        assertEquals("", row("PvP").error());
        model.setSynchronized(row("PvP").folder(), true);
        Files.delete(inTheWay);
        model.bringFiles();
        assertEquals("", row("PvP").error());
        assertEquals(List.of("PvP/a.png"), screenshots());
    }

    private static List<String> servers(Path folder) throws IOException {
        List<String> servers = new ArrayList<>();
        // The addresses follow the name of their field, with their length in two bytes.
        String content = new String(Files.readAllBytes(folder.resolve("servers.dat")), StandardCharsets.ISO_8859_1);
        for (int at = content.indexOf("\2ip"); at >= 0; at = content.indexOf("\2ip", at + 1)) {
            servers.add(content.substring(at + 5, at + 5 + content.charAt(at + 4)));
        }
        return servers;
    }

    @Test
    void sharesTheServers() throws IOException {
        Path one = fabric("PvP");
        Path other = old("Survival");
        model.add(one);
        model.add(other);
        Servers servers = new Servers(hub);
        servers.add(new Server("A", "a.example", null, null));
        model.synchronize();
        assertEquals(List.of("a.example"), servers(one));
        assertEquals(List.of("a.example"), servers(other));

        // Its game would not see the change.
        open.add(other);
        servers.add(new Server("B", "b.example", null, null));
        model.synchronize();
        assertEquals(List.of("a.example", "b.example"), servers(one));
        assertEquals(List.of("a.example"), servers(other));
        open.clear();

        // It is off, and nothing that is done meanwhile is deleted when it is on again.
        Folder folder = model.find(other).orElseThrow();
        model.setSynchronized(folder, false);
        model.synchronize();
        assertEquals(List.of("a.example"), servers(other));
        Files.copy(one.resolve("servers.dat"), other.resolve("servers.dat"), StandardCopyOption.REPLACE_EXISTING);
        servers.delete(servers.list().get(0));
        model.setSynchronized(folder, true);
        model.synchronize();
        assertEquals(2, servers(other).size());

        // Neither if it is removed.
        assertTrue(model.remove(folder));
        servers.delete(servers.list().get(0));
        model.add(other);
        model.synchronize();
        assertEquals(2, servers(other).size());
    }

    @Test
    void aFailureWithServersDoesNotStopTheOthers() throws IOException {
        Path one = fabric("PvP");
        Path other = fabric("Survival");
        model.add(one);
        model.add(other);
        new Servers(hub).add(new Server("A", "a.example", null, null));
        Files.createDirectories(one.resolve("servers.dat"));
        save("S", "0.5");
        model.synchronize();
        assertEquals(List.of("a.example"), servers(other));
        assertTrue(Files.readString(one.resolve("options.txt")).contains("fov:0.5"));
        assertFalse(model.read().get(0).error().isEmpty());
        assertEquals("", model.read().get(1).error());
        Files.delete(one.resolve("servers.dat"));
        model.synchronize();
        assertEquals("", model.read().get(0).error());
        assertEquals(List.of("a.example"), servers(one));
    }

    private static Path pack(Path folder, String name) throws IOException {
        Path file = Files.createDirectories(folder.resolve("resourcepacks")).resolve(name);
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(file))) {
            zip.putNextEntry(new ZipEntry("pack.mcmeta"));
            zip.write(name.getBytes(StandardCharsets.UTF_8));
        }
        return file;
    }

    private static List<String> packs(Path folder) throws IOException {
        if (!Files.exists(folder.resolve("resourcepacks"))) {
            return List.of();
        }
        try (var files = Files.list(folder.resolve("resourcepacks"))) {
            return files.map(file -> file.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void sharesThePacks() throws IOException {
        Path one = fabric("PvP");
        Path other = old("Survival");
        model.add(one);
        model.add(other);
        open.add(one);
        Path a = pack(one, "A.zip");
        pack(other, "B.zip");
        model.bringFiles();
        model.bringFiles();
        assertEquals(List.of("A.zip", "B.zip"), packs(one));
        assertEquals(List.of("A.zip", "B.zip"), packs(other));

        // Its game may be using it.
        Files.delete(other.resolve("resourcepacks/A.zip"));
        model.bringFiles();
        assertEquals(List.of("B.zip"), packs(other));
        assertTrue(Files.exists(a));
        open.clear();
        model.bringFiles();
        assertFalse(Files.exists(a));
    }

    @Test
    void aFolderThatIsOffKeepsItsPacks() throws IOException {
        Path one = fabric("PvP");
        Path other = old("Survival");
        model.add(one);
        model.add(other);
        pack(one, "A.zip");
        pack(one, "B.zip");
        model.bringFiles();
        Folder folder = model.find(other).orElseThrow();
        model.setSynchronized(folder, false);
        pack(other, "C.zip");
        model.bringFiles();
        assertEquals(List.of("A.zip", "B.zip"), packs(one));
        // Nothing that is done meanwhile is deleted when it is on again, nor when it is added again.
        Files.delete(other.resolve("resourcepacks/A.zip"));
        model.setSynchronized(folder, true);
        model.bringFiles();
        model.bringFiles();
        assertEquals(List.of("A.zip", "B.zip", "C.zip"), packs(one));
        assertEquals(List.of("A.zip", "B.zip", "C.zip"), packs(other));
        assertTrue(model.remove(folder));
        Files.delete(other.resolve("resourcepacks/A.zip"));
        model.bringFiles();
        model.add(other);
        model.bringFiles();
        assertEquals(List.of("A.zip", "B.zip", "C.zip"), packs(one));
        assertEquals(List.of("A.zip", "B.zip", "C.zip"), packs(other));
    }

    /** Reinstalling a modpack deletes its folder, with the ID that Blizzard put there, and creates it again. */
    @Test
    void aFolderThatIsCreatedAgainDeletesNothing() throws IOException {
        Path one = fabric("PvP");
        Path other = old("Modpack");
        model.add(one);
        model.add(other);
        pack(one, "A.zip");
        pack(one, "B.zip");
        model.bringFiles();
        model.bringFiles();
        try (var files = Files.walk(other)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(file);
            }
        }
        old("Modpack");
        pack(other, "C.zip");
        // They run at the same time, so either can be the first.
        model.bringFiles();
        assertEquals(List.of("A.zip", "B.zip"), packs(one));
        model.synchronize();
        model.bringFiles();
        model.bringFiles();
        assertEquals(List.of("A.zip", "B.zip", "C.zip"), packs(one));
        assertEquals(List.of("A.zip", "B.zip", "C.zip"), packs(other));
        assertEquals(List.of(), new Packs(hub).deleted());
    }

    @Test
    void aFailureWithPacksDoesNotStopTheRest() throws IOException {
        Path one = fabric("PvP");
        Path other = fabric("Survival");
        model.add(one);
        model.add(other);
        // The folder of Blizzard cannot be used.
        Path inTheWay = Files.writeString(hub.root().resolve("resourcepacks"), "x");
        pack(one, "A.zip");
        takeScreenshot(one, "a.png");
        model.bringFiles();
        assertEquals(List.of("PvP/a.png"), screenshots());
        assertFalse(row("PvP").error().isEmpty());
        Files.delete(inTheWay);
        model.bringFiles();
        assertEquals("", row("PvP").error());
        assertEquals(List.of("A.zip"), packs(other));
    }

    @Test
    void removingAFolderLeavesItAsItWas() throws IOException {
        Path folder = fabric("PvP");
        TestMods.jar(folder.resolve("mods/sodium.jar"), "sodium", "1", "*", "*");
        model.add(folder);
        model.synchronize();
        open.add(folder);
        assertFalse(model.remove(row("PvP").folder()));
        assertTrue(hasMod(folder));
        open.clear();
        assertTrue(model.remove(row("PvP").folder()));
        assertFalse(hasMod(folder));
        assertTrue(Files.exists(folder.resolve("mods/sodium.jar")));
        assertEquals(OPTIONS, options(folder));
        assertEquals(List.of(), model.read());
        model.synchronize();
        assertEquals(List.of(), model.read());
    }

    @Test
    void savesFromAFolderWithoutTheMod() throws IOException {
        Path one = old("Uno");
        Path other = old("Otro");
        model.add(one);
        model.add(other);
        Files.writeString(one.resolve("options.txt"), "version:3465\nfov:0.75\n");
        model.save(row("Uno").folder(), "De Uno");
        model.synchronize();
        assertEquals("De Uno", new StateStore(hub).latestSave().orElseThrow().name());
        assertTrue(options(other).contains("fov:0.75"), options(other));
        assertEquals(Status.UP_TO_DATE, row("Uno").status());
    }

    @Test
    void aFolderThatIsGoneCanBeRemoved() throws IOException {
        Path folder = old("Externo");
        model.add(folder);
        Path aside = temp.resolve("aside");
        Files.move(folder.getParent(), aside);
        model.synchronize();
        assertEquals(Status.MISSING, row("Externo").status());
        Files.move(aside, folder.getParent());
        assertEquals(Status.WAITING, row("Externo").status());
        Files.move(folder.getParent(), aside);
        assertTrue(model.remove(row("Externo").folder()));
        assertEquals(List.of(), model.read());
    }

    /** Some people delete the whole folder to start again. */
    @Test
    void survivesLosingItsConfigFolder() throws IOException {
        Path folder = old("PvP");
        model.add(folder);
        model.setSynchronized(row("PvP").folder(), false);
        Files.delete(folder.resolve("config/blizzard-instance.json"));
        model.synchronize();
        assertEquals(1, model.read().size());
        assertEquals(Status.OFF, row("PvP").status());
        Files.delete(folder.resolve("config/blizzard-instance.json"));
        OptionsSync.connect(hub, folder, 5023);
        model.synchronize();
        assertEquals(1, model.read().size());
    }

    @Test
    void oneFailureDoesNotStopTheOthers() throws IOException {
        Path broken = fabric("A roto");
        Path fine = fabric("B bien");
        model.add(broken);
        model.add(fine);
        Files.writeString(broken.resolve("mods"), "no es una carpeta");
        model.synchronize();
        assertTrue(hasMod(fine));
        assertFalse(row("A roto").error().isEmpty());
        Files.delete(broken.resolve("mods"));
        model.synchronize();
        assertTrue(hasMod(broken));
        assertEquals("", row("A roto").error());
    }

    @Test
    void requestsReachEveryActiveFolder() throws IOException {
        Path on = old("Activa");
        Path off = old("Apagada");
        model.add(on);
        model.add(off);
        model.setSynchronized(row("Apagada").folder(), false);
        save("Mis controles", "0.5");
        model.requestEverywhere(new StateStore(hub).latestSave().orElseThrow());
        model.synchronize();
        assertTrue(options(on).contains("fov:0.5"));
        assertEquals(OPTIONS, options(off));
        // Asked for by hand, even if it is off.
        OptionsSync.peek(hub, off).orElseThrow().requestLoad(new StateStore(hub).latestSave().orElseThrow());
        assertEquals(Status.PENDING, row("Apagada").status());
        model.synchronize();
        assertTrue(options(off).contains("fov:0.5"));
        assertEquals(Status.OFF, row("Apagada").status());
    }

    /** What is turned off neither leaves a folder nor arrives, and nothing is deleted when it is turned on again. */
    @Test
    void sharesOnlyWhatIsChosen() throws IOException {
        Path pvp = fabric("PvP");
        Path old = old("Viejo");
        model.add(pvp);
        model.add(old);
        SyncChoices choices = new SyncChoices(hub);
        String id = new Instances(hub).find(old).orElseThrow().id;
        choices.turnOff(id, Set.of(Shared.SERVERS, Shared.PACKS, Shared.SCREENSHOTS));
        Servers servers = new Servers(hub);
        servers.add(new Server("Uno", "uno.example", null, null));
        Files.createDirectories(old.resolve("screenshots"));
        Files.write(old.resolve("screenshots/a.png"), new byte[] {1});
        zip(old.resolve("resourcepacks/Suyo.zip"), "suyo");
        zip(pvp.resolve("resourcepacks/De todos.zip"), "de todos");
        settle();
        assertEquals(List.of("De todos.zip"), new Packs(hub).list().stream().map(Pack::name).toList());
        assertFalse(Files.exists(old.resolve("resourcepacks/De todos.zip")));
        assertFalse(Files.exists(old.resolve("servers.dat")));
        assertTrue(Files.exists(pvp.resolve("servers.dat")));
        assertEquals(0, new Screenshots(hub).list().size());

        choices.turnOff(id, Set.of());
        settle();
        assertEquals(List.of("De todos.zip", "Suyo.zip"), new Packs(hub).list().stream().map(Pack::name).toList());
        assertTrue(Files.exists(old.resolve("resourcepacks/De todos.zip")));
        assertTrue(Files.exists(old.resolve("servers.dat")));

        // For all of them: what each one has stays there, although it is deleted in another.
        choices.turnOff(Set.of(Shared.PACKS));
        settle();
        Files.delete(old.resolve("resourcepacks/De todos.zip"));
        settle();
        assertTrue(Files.exists(pvp.resolve("resourcepacks/De todos.zip")));
        choices.turnOff(Set.of());
        settle();
        assertTrue(Files.exists(old.resolve("resourcepacks/De todos.zip")));
    }

    private void settle() throws IOException {
        model.synchronize();
        for (int i = 0; i < 3; i++) {
            while (model.bringFiles()) {
                // The rest.
            }
        }
    }

    private static void zip(Path file, String content) throws IOException {
        Files.createDirectories(file.getParent());
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(file))) {
            out.putNextEntry(new ZipEntry("pack.mcmeta"));
            out.write(content.getBytes(StandardCharsets.UTF_8));
        }
    }

    @Test
    void aFolderSaysWhatItDoesNotShare() throws IOException {
        Path pvp = fabric("PvP");
        model.add(pvp);
        Folder folder = model.find(pvp).orElseThrow();
        assertEquals(Set.of(), model.read().get(0).unshared());
        model.choices().turnOff(Set.of(Shared.VIDEO));
        model.choices().turnOff(folder.id(), Set.of(Shared.PACKS));
        assertEquals(Set.of(Shared.VIDEO, Shared.PACKS), model.read().get(0).unshared());
        model.remove(folder);
        assertEquals(Set.of(), model.choices().off(folder.id()));
    }

    @Test
    void saysThatTheChoicesAreDamaged() throws IOException {
        Path pvp = fabric("PvP");
        model.add(pvp);
        save("Uno", "0.5");
        Files.writeString(hub.root().resolve("sync.json"), "{");
        model.synchronize();
        assertEquals("version:5023\nfov:0.0\n", Files.readString(pvp.resolve("options.txt")));
        assertTrue(model.read().get(0).error().contains("sync.json"), model.read().get(0).error());
        model.choices().turnOff(Set.of());
        model.synchronize();
        assertEquals("", model.read().get(0).error());
    }

    @Test
    void aFolderWithANewIdKeepsItsChoices() throws IOException {
        Path pvp = fabric("PvP");
        model.add(pvp);
        model.choices().turnOff(model.find(pvp).orElseThrow().id(), Set.of(Shared.VIDEO));
        Files.delete(pvp.resolve("config/blizzard-instance.json"));
        model.synchronize();
        assertEquals(Set.of(Shared.VIDEO), model.choices().off(model.find(pvp).orElseThrow().id()));
    }

    @Test
    void aFolderThatTakesNoOptionsWaitsForNone() throws IOException {
        Path pvp = fabric("PvP");
        model.add(pvp);
        model.choices().turnOff(model.find(pvp).orElseThrow().id(), Shared.OPTIONS);
        assertEquals(Status.UP_TO_DATE, model.read().get(0).status());
        save("Uno", "0.5");
        assertEquals(Status.UP_TO_DATE, model.read().get(0).status());
        model.requestEverywhere(new StateStore(hub).latestSave().orElseThrow());
        assertEquals(Status.UP_TO_DATE, model.read().get(0).status());
        model.synchronize();
        assertEquals(OPTIONS, Files.readString(pvp.resolve("options.txt")));
    }
}
