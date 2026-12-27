package dev.blizzard.app.folders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.blizzard.app.folders.ModInstaller.Support;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModInstallerTest {
    @TempDir
    private Path temp;
    private Path game;
    private ModInstaller installer;

    @BeforeEach
    void setUp() throws IOException {
        game = Files.createDirectories(temp.resolve("juego"));
        installer = TestMods.installer(temp.resolve("bundle"));
    }

    private void mod(String file, String id, String version) throws IOException {
        TestMods.jar(game.resolve("mods").resolve(file), id, version, "~26.3", ">=0.18.4");
    }

    private List<String> mods() throws IOException {
        if (!Files.exists(game.resolve("mods"))) {
            return List.of();
        }
        try (var files = Files.list(game.resolve("mods"))) {
            return files.map(file -> file.getFileName().toString()).sorted().toList();
        }
    }

    private static GameVersion fabric(String minecraft) {
        return new GameVersion(minecraft, "Fabric", "0.19.5");
    }

    @Test
    void knowsWhereTheModWorks() {
        GameVersion vanilla = new GameVersion("1.21", "", "");
        assertEquals(Support.READY, installer.support(List.of(fabric("26.3"))));
        assertEquals(Support.READY, installer.support(List.of(fabric("26.3.1"), vanilla)));
        assertEquals(Support.OTHER, installer.support(List.of(fabric("26.31"))));
        assertEquals(Support.OTHER, installer.support(List.of(vanilla)));
        assertEquals(Support.OTHER, installer.support(List.of(new GameVersion("26.3", "NeoForge", "26.3.1"))));
        assertEquals(Support.OTHER, installer.support(List.of(new GameVersion("26.3", "Quilt", "0.30.0"))));
        assertEquals(Support.SHARED, installer.support(List.of(fabric("26.3"), fabric("1.20.1"))));
        assertEquals(Support.SHARED, installer.support(List.of(new GameVersion("1.20.1", "Forge", "47"),
                fabric("26.3"))));
        assertEquals(Support.UNKNOWN, installer.support(List.of()));
        // Fabric API needs 0.19.3.
        assertEquals(Support.OLD_LOADER, installer.support(List.of(new GameVersion("26.3", "Fabric", "0.19.2"))));
        assertEquals(Support.READY, installer.support(List.of(new GameVersion("26.3", "Fabric", "0.19.10"))));
        assertEquals(Support.READY, installer.support(List.of(new GameVersion("26.3", "Fabric", ""))));
        // Updating it leaves the old one there, but its profile uses the new one.
        assertEquals(Support.READY, installer.support(List.of(new GameVersion("26.3", "Fabric", "0.19.0"),
                fabric("26.3"))));
    }

    @Test
    void installsBothMods() throws IOException {
        assertEquals(Optional.empty(), installer.installed(game));
        assertTrue(installer.isNew(game));
        installer.install(game);
        assertEquals(List.of("Blizzard-1.7.0+26.3.jar", "fabric-api-0.161.0+26.3.jar"), mods());
        assertEquals(Optional.of("1.7.0+26.3"), installer.installed(game));
        assertFalse(installer.isNew(game));
        installer.uninstall(game);
        assertEquals(List.of(), mods());
        assertTrue(installer.isNew(game));
    }

    @Test
    void keepsTheFabricApiThatIsThere() throws IOException {
        mod("otro nombre.jar", "fabric-api", "0.170.0+26.3");
        installer.install(game);
        assertEquals(List.of("Blizzard-1.7.0+26.3.jar", "otro nombre.jar"), mods());
        installer.uninstall(game);
        assertEquals(List.of("otro nombre.jar"), mods());
    }

    @Test
    void keepsItsFabricApiIfOtherModsMayNeedIt() throws IOException {
        installer.install(game);
        mod("sodium.jar", "sodium", "1");
        Files.writeString(game.resolve("mods/roto.jar"), "x");
        installer.uninstall(game);
        assertEquals(List.of("fabric-api-0.161.0+26.3.jar", "roto.jar", "sodium.jar"), mods());
    }

    @Test
    void replacesItsFabricApiIfItWasTurnedOff() throws IOException {
        mod("fabric-api-0.161.0+26.3.jar.disabled", "fabric-api", "0.161.0+26.3");
        mod("fabric-api-0.100.0+1.21.jar.disabled", "fabric-api", "0.100.0+1.21");
        installer.install(game);
        assertEquals(List.of("Blizzard-1.7.0+26.3.jar", "fabric-api-0.100.0+1.21.jar.disabled",
                "fabric-api-0.161.0+26.3.jar"), mods());
    }

    @Test
    void replacesOlderCopiesOfTheMod() throws IOException {
        mod("Blizzard-1.6.0+26.3.jar", "blizzard", "1.6.0+26.3");
        mod("copia.jar.disabled", "blizzard", "1.5.0+26.3");
        assertTrue(installer.isOutdated(game));
        installer.install(game);
        assertEquals(List.of("Blizzard-1.7.0+26.3.jar", "fabric-api-0.161.0+26.3.jar"), mods());
        assertFalse(installer.isOutdated(game));
    }

    @Test
    void keepsANewerMod() throws IOException {
        mod("b.jar", "blizzard", "1.10.0+26.3");
        assertFalse(installer.isOutdated(game));
        installer.install(game);
        assertEquals(List.of("b.jar", "fabric-api-0.161.0+26.3.jar"), mods());
    }

    /** As text, 1.10 goes before 1.9. */
    @Test
    void updatesToAVersionWithMoreDigits() throws IOException {
        TestMods.jar(temp.resolve("next/Blizzard-1.10.0+26.3.jar.mod"), "blizzard", "1.10.0+26.3", "~26.3",
                ">=0.18.4");
        TestMods.jar(temp.resolve("next/fabric-api-0.161.0+26.3.jar.mod"), "fabric-api", "0.161.0+26.3", "~26.3-",
                ">=0.19.3");
        ModInstaller next = new ModInstaller(temp.resolve("next"));
        mod("Blizzard-1.9.0+26.3.jar", "blizzard", "1.9.0+26.3");
        assertTrue(next.isOutdated(game));
        next.install(game);
        assertEquals(List.of("Blizzard-1.10.0+26.3.jar", "fabric-api-0.161.0+26.3.jar"), mods());
    }

    @Test
    void remembersThatTheUserRemovedItOrDidNotWantIt() throws IOException {
        installer.install(game);
        Files.delete(game.resolve("mods/Blizzard-1.7.0+26.3.jar"));
        assertEquals(Optional.empty(), installer.installed(game));
        assertFalse(installer.isNew(game));
        installer.forget(game);
        assertTrue(installer.isNew(game));
        installer.decline(game);
        assertFalse(installer.isNew(game));
        installer.uninstall(game);
        assertTrue(installer.isNew(game));
    }

    @Test
    void noticesChangesInTheFolder() throws IOException {
        mod("b.jar", "blizzard", "1.6.0+26.3");
        assertEquals(Optional.of("1.6.0+26.3"), installer.installed(game));
        mod("b.jar", "blizzard", "1.7.0+26.3");
        Files.setLastModifiedTime(game.resolve("mods/b.jar"), FileTime.fromMillis(5000));
        assertEquals(Optional.of("1.7.0+26.3"), installer.installed(game));
    }

    /** As when it is run without having been installed. */
    @Test
    void worksWithoutTheMods() throws IOException {
        ModInstaller none = new ModInstaller(temp.resolve("nada"));
        assertEquals(Support.OTHER, none.support(List.of(fabric("26.3"))));
        assertFalse(none.isOutdated(game));
        mod("b.jar", "blizzard", "1.7.0+26.3");
        assertEquals(Optional.of("1.7.0+26.3"), none.installed(game));
        none.uninstall(game);
        assertEquals(List.of(), mods());
    }
}
