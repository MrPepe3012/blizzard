package dev.blizzard.app.folders;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GameFolderTest {
    private static final GameVersion FABRIC = new GameVersion("26.3", "Fabric", "0.19.5");

    @TempDir
    private Path temp;

    private Path write(String file, String text) throws IOException {
        Path path = temp.resolve(file);
        Files.createDirectories(path.getParent());
        return Files.writeString(path, text);
    }

    private List<GameVersion> versions(String folder) {
        return new GameFolder().versions(temp.resolve(folder));
    }

    @Test
    void acceptsTheFolderOfTheGameAndTheOneAroundIt() throws IOException {
        write("a/.minecraft/options.txt", "");
        write("b/minecraft/saves/x/level.dat", "");
        write("prism/mmc-pack.json", "{}");
        write("perfil/mods/x.jar", "");
        write("fotos/perro.png", "");
        assertEquals(Optional.of(temp.resolve("a/.minecraft")), GameFolder.locate(temp.resolve("a/.minecraft")));
        assertEquals(Optional.of(temp.resolve("a/.minecraft")), GameFolder.locate(temp.resolve("a")));
        assertEquals(Optional.of(temp.resolve("b/minecraft")), GameFolder.locate(temp.resolve("b")));
        assertEquals(Optional.of(temp.resolve("perfil")), GameFolder.locate(temp.resolve("perfil")));
        // Prism creates it when the instance is opened for the first time.
        assertEquals(Optional.of(temp.resolve("prism/minecraft")), GameFolder.locate(temp.resolve("prism")));
        Files.createDirectories(temp.resolve("prism/minecraft"));
        assertEquals(Optional.of(temp.resolve("prism/minecraft")),
                GameFolder.locate(temp.resolve("prism/minecraft")));
        assertEquals(Optional.empty(), GameFolder.locate(temp.resolve("fotos")));
        assertEquals(Optional.empty(), GameFolder.locate(temp.resolve("no existe")));
        assertEquals(Optional.empty(), GameFolder.locate(temp.resolve("fotos/perro.png")));
    }

    @Test
    void readsInstancesOfPrismAndMultiMc() throws IOException {
        write("i/mmc-pack.json", """
                {"components":[{"uid":"net.minecraft","version":"26.3"},{"uid":"org.lwjgl3","version":"3"},
                {"uid":"net.minecraftforge","version":"1","disabled":true},
                {"uid":"net.fabricmc.fabric-loader","version":"0.19.5"}]}""");
        Files.createDirectories(temp.resolve("i/minecraft"));
        write("i/minecraft/logs/latest.log", "Loading Minecraft 1.20.1 with Fabric Loader 0.15.0\n");
        assertEquals(List.of(FABRIC), versions("i/minecraft"));
        write("i/mmc-pack.json", "{\"components\":[{\"uid\":\"net.minecraft\",\"version\":\"1.8.9\"}]}");
        assertEquals(List.of(new GameVersion("1.8.9", "", "")), versions("i/minecraft"));
    }

    @Test
    void readsInstancesOfCurseForge() throws IOException {
        write("i/minecraftinstance.json", """
                {"gameVersion":"26.3","baseModLoader":{"name":"fabric-0.19.5-26.3","minecraftVersion":"26.3"}}""");
        assertEquals(List.of(FABRIC), versions("i"));
        write("i/minecraftinstance.json", """
                {"gameVersion":"1.20.1","baseModLoader":{"name":"forge-47.2.0","minecraftVersion":"1.20.1"}, "x": 1}""");
        assertEquals(List.of(new GameVersion("1.20.1", "Forge", "47.2.0")), versions("i"));
        write("i/minecraftinstance.json", "{\"gameVersion\":\"1.21\",\"baseModLoader\":null}");
        assertEquals(List.of(new GameVersion("1.21", "", "")), versions("i"));
    }

    @Test
    void readsEveryVersionOfTheOfficialLauncher() throws IOException {
        write("m/versions/26.3/26.3.json", "{\"id\":\"26.3\",\"libraries\":[{\"name\":\"a:b:1\"}]}");
        write("m/versions/Mi Fabric/Mi Fabric.json", """
                {"id":"Mi Fabric","inheritsFrom":"26.3","libraries":[{"name":"net.fabricmc:fabric-loader:0.19.5"}]}""");
        write("m/versions/viejo/viejo.json", """
                {"id":"viejo","inheritsFrom":"1.20.1","libraries":[{"name":"net.minecraftforge:fmlloader:1.20.1-47.2.0"}]}""");
        write("m/versions/roto/roto.json", "{");
        write("m/versions/suelto.txt", "");
        assertEquals(List.of(FABRIC, new GameVersion("1.20.1", "Forge", "1.20.1-47.2.0"),
                new GameVersion("26.3", "", "")), versions("m"));
    }

    @Test
    void readsWhatWasLastOpened() throws IOException {
        write("i/logs/latest.log", "[14:07:52] [main/INFO] (FabricLoader/GameProvider) Loading Minecraft 26.3 with"
                + " Fabric Loader 0.19.5\nmás\n");
        assertEquals(List.of(FABRIC), versions("i"));
        write("i/logs/latest.log", "ModLauncher running: args [--version, 1.20.1-forge-47.2.0, --fml.forgeVersion,"
                + " 47.2.0, --fml.mcVersion, 1.20.1, --fml.forgeGroup, x]\n");
        assertEquals(List.of(new GameVersion("1.20.1", "Forge", "47.2.0")), versions("i"));
        write("i/logs/latest.log", "args [--fml.neoForgeVersion, 21.1.5, --fml.mcVersion, 1.21.1]\n");
        assertEquals(List.of(new GameVersion("1.21.1", "NeoForge", "21.1.5")), versions("i"));
        write("i/logs/latest.log", "Forge Mod Loader version 14.23.5.2859 for Minecraft 1.12.2 loading\n");
        assertEquals(List.of(new GameVersion("1.12.2", "Forge", "14.23.5.2859")), versions("i"));
        write("i/logs/latest.log", "[main/INFO]: Setting user: Juan\n");
        assertEquals(List.of(new GameVersion("", "", "")), versions("i"));
    }

    @Test
    void doesNotGuess() throws IOException {
        write("i/options.txt", "version:5023\n");
        write("i/minecraftinstance.json", "[]");
        write("mmc-pack.json", "null");
        assertEquals(List.of(), versions("i"));
        assertEquals(List.of(), versions("nada"));
    }
}
