package dev.blizzard.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.blizzard.app.WorldsModel.Candidate;
import dev.blizzard.app.WorldsModel.Item;
import dev.blizzard.app.WorldsModel.Reason;
import dev.blizzard.app.folders.TestMods;
import dev.blizzard.hub.HubFolder;
import dev.blizzard.hub.Progress;
import dev.blizzard.hub.Shared;
import dev.blizzard.hub.World;
import dev.blizzard.hub.WorldUse;
import dev.blizzard.hub.Worlds;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WorldsModelTest {
    @TempDir
    Path temp;
    private final Set<Path> open = new HashSet<>();
    private final List<Path> shown = new ArrayList<>();
    private HubFolder hub;
    private FoldersModel folders;
    private WorldsModel model;

    @BeforeEach
    void setUp() throws IOException {
        hub = new HubFolder(temp.resolve("hub"));
        folders = new FoldersModel(hub, TestMods.installer(temp.resolve("bundle")), open::contains);
        model = new WorldsModel(hub, folders, open::contains, shown::add);
    }

    private Path folder(String name, String version, boolean fabric) throws IOException {
        Path gameDir = Files.createDirectories(temp.resolve(name).resolve("minecraft"));
        Files.writeString(gameDir.resolveSibling("instance.cfg"), "[General]\nname=" + name + "\n");
        Files.writeString(gameDir.resolveSibling("mmc-pack.json"), "{\"components\":[{\"uid\":\"net.minecraft\","
                + "\"version\":\"" + version + "\"}" + (fabric
                        ? ",{\"uid\":\"net.fabricmc.fabric-loader\",\"version\":\"0.19.5\"}" : "") + "]}");
        folders.add(gameDir);
        folders.synchronize();
        return gameDir;
    }

    private String id(Path gameDir) throws IOException {
        return folders.find(gameDir).orElseThrow().id();
    }

    private World share(String name) throws IOException {
        Candidate candidate = model.candidates().stream().filter(found -> found.name().equals(name)).findFirst()
                .orElseThrow();
        return model.share(candidate, Progress.NONE);
    }

    @Test
    void readsThem() throws IOException {
        Path pvp = folder("PvP", "26.3", true);
        Path other = folder("Survival", "26.3", true);
        folder("Vieja", "1.20.1", false);
        TestWorlds.create(pvp, "Casa", 5, 3000);
        World world = share("Casa");
        assertFalse(Files.exists(pvp.resolve("saves/Casa")));
        Item item = model.read().getFirst();
        assertEquals("Casa", item.world().name());
        assertTrue(item.size() > 3000 && item.size() < 4000, item.size() + "");
        assertEquals(List.of("PvP", "Survival"), item.seenBy());
        assertNull(item.user());
        assertNull(item.icon());

        new Worlds(hub).setHidden(world, id(other), true);
        folders.choices().turnOff(id(pvp), Set.of(Shared.WORLDS));
        assertEquals(List.of(), model.read().getFirst().seenBy());

        Files.write(world.folder().resolve("icon.png"), TestImages.png(64, 64));
        try (WorldUse use = new Worlds(hub).use(world, "Survival")) {
            assertEquals("Survival", model.read().getFirst().user());
        }
        assertEquals(world.folder().resolve("icon.png"), model.read().getFirst().icon().file());
    }

    /** The size is not measured each time, but only when the game saves the world. */
    @Test
    void sizesFollowTheWorld() throws IOException {
        Path pvp = folder("PvP", "26.3", true);
        TestWorlds.create(pvp, "Casa", 5, 3000);
        World world = share("Casa");
        long before = model.read().getFirst().size();
        Files.write(world.folder().resolve("region/r.1.0.mca"), new byte[1000]);
        assertEquals(before, model.read().getFirst().size());
        Files.copy(TestWorlds.create(temp, "Casa", 6, 0).resolve("level.dat"), world.folder().resolve("level.dat"),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        assertTrue(model.read().getFirst().size() >= before + 1000);
    }

    /** Looking at all the files of a world while the game moves them would get in its way. */
    @Test
    void doesNotMeasureAWorldInUse() throws IOException {
        Path pvp = folder("PvP", "26.3", true);
        TestWorlds.create(pvp, "Casa", 5, 3000);
        World world = share("Casa");
        try (WorldUse use = new Worlds(hub).use(world, "PvP")) {
            assertEquals(WorldsModel.UNKNOWN, model.read().getFirst().size());
        }
        long before = model.read().getFirst().size();
        assertTrue(before > 3000, before + "");
        try (WorldUse use = new Worlds(hub).use(world, "PvP")) {
            Files.write(world.folder().resolve("region/r.1.0.mca"), new byte[1000]);
            Files.write(world.folder().resolve("level.dat"), new byte[1]);
            assertEquals(before, model.read().getFirst().size());
        }
        assertTrue(model.read().getFirst().size() > before);
    }

    @Test
    void saysWhyAWorldCannotBeShared() throws IOException {
        Path pvp = folder("PvP", "26.3", true);
        Path playing = folder("Jugando", "26.3", true);
        Path old = folder("Vieja", "1.20.1", false);
        Path off = folder("Aparte", "26.3", true);
        folders.choices().turnOff(id(off), Set.of(Shared.WORLDS));
        open.add(playing);
        TestWorlds.create(pvp, "Buena", 9, 10);
        TestWorlds.create(pvp, "Anterior", 3, 10);
        Files.createSymbolicLink(TestWorlds.create(pvp, "Enlazada", 1, 10).resolve("datapacks"), temp);
        TestWorlds.create(playing, "Abierta", 1, 10);
        TestWorlds.create(old, "Antigua", 1, 10);
        TestWorlds.create(off, "Suya", 1, 10);
        Files.createDirectories(pvp.resolve("saves/No es un mundo"));
        assertEquals(List.of("Aparte/Suya OFF", "Jugando/Abierta OPEN", "PvP/Buena null", "PvP/Anterior null",
                "PvP/Enlazada LINKS", "Vieja/Antigua NO_MOD"), model.candidates().stream()
                .map(found -> found.folder().name() + "/" + found.name() + " " + found.reason()).toList());
        assertEquals(List.of("Aparte OFF", "Jugando null", "PvP null", "Vieja NO_MOD"), model.places().stream()
                .map(place -> place.folder().name() + " " + place.reason()).toList());

        // It has been opened since the list was shown.
        Candidate good = model.candidates().get(2);
        open.add(pvp);
        WorldsModel.Refused refused = assertThrows(WorldsModel.Refused.class, () -> model.share(good, Progress.NONE));
        assertEquals(Reason.OPEN, refused.reason());
        assertTrue(Files.exists(pvp.resolve("saves/Buena/level.dat")));
    }

    /** Some players already share their worlds with a link: they would be there twice. */
    @Test
    void theSameWorldIsOnlyOnce() throws IOException {
        Path pvp = folder("PvP", "26.3", true);
        Path other = folder("Survival", "26.3", true);
        TestWorlds.create(pvp, "Casa", 5, 10);
        Files.createSymbolicLink(other.resolve("saves"), pvp.resolve("saves"));
        assertEquals(1, model.candidates().size());
        assertNull(model.candidates().getFirst().reason());
        open.add(other);
        assertEquals(Reason.OPEN, model.candidates().getFirst().reason());
    }

    @Test
    void choosesWhoSeesThem() throws IOException {
        Path pvp = folder("PvP", "26.3", true);
        Path other = folder("Survival", "26.3", true);
        TestWorlds.create(pvp, "Casa", 5, 10);
        World world = share("Casa");
        model.hide(world, Set.of(id(other)), Set.of(id(pvp)));
        assertEquals(List.of("PvP"), model.read().getFirst().seenBy());
        model.hide(world, Set.of(), Set.of(id(other)));
        assertEquals(List.of("PvP", "Survival"), model.read().getFirst().seenBy());
    }

    @Test
    void showsItsFolder() throws IOException {
        TestWorlds.create(folder("PvP", "26.3", true), "Casa", 5, 10);
        World world = share("Casa");
        model.showInFolder(world);
        Files.delete(world.folder().resolve("level.dat"));
        model.showInFolder(world);
        assertEquals(List.of(world.folder().resolve("level.dat"), world.folder()), shown);
    }

    @Test
    void countsWhatAFolderSees() throws IOException {
        Path pvp = folder("PvP", "26.3", true);
        Path old = folder("Vieja", "1.20.1", false);
        assertEquals(0, folders.worlds(folders.find(pvp).orElseThrow()));
        TestWorlds.create(pvp, "Casa", 5, 10);
        World world = share("Casa");
        assertEquals(1, folders.worlds(folders.find(pvp).orElseThrow()));
        assertEquals(0, folders.worlds(folders.find(old).orElseThrow()));
        new Worlds(hub).setHidden(world, id(pvp), true);
        assertEquals(0, folders.worlds(folders.find(pvp).orElseThrow()));
    }
}
