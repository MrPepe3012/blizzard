package dev.blizzard.app.prism;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PrismFolderTest {
    @TempDir
    private Path temp;

    private Path prism(String name, String config) throws IOException {
        Path root = Files.createDirectories(temp.resolve(name));
        Files.writeString(root.resolve("prismlauncher.cfg"), "[General]\nConfigVersion=1.3\n" + config);
        return root;
    }

    private static Path instance(Path folder, String id, String name, String components) throws IOException {
        Path root = Files.createDirectories(folder.resolve(id));
        Files.writeString(root.resolve("instance.cfg"), "[General]\nConfigVersion=1.3\nname=" + name + "\n");
        if (components != null) {
            Files.writeString(root.resolve("mmc-pack.json"), "{\"components\":[" + components + "],\"formatVersion\":1}");
        }
        return root;
    }

    private static String component(String uid, String version) {
        return "{\"uid\":\"" + uid + "\",\"version\":\"" + version + "\"}";
    }

    private static Optional<PrismFolder> locate(Map<String, String> env, String os, Path home) {
        return PrismFolder.locate(env, os, home);
    }

    @Test
    void findsPrism() throws IOException {
        Path root = prism("Roaming/PrismLauncher", "");
        Path linux = prism("home/.local/share/PrismLauncher", "");
        Path other = prism("otro", "");
        Map<String, String> env = Map.of("APPDATA", temp.resolve("Roaming").toString());
        assertEquals(root, locate(env, "Windows 11", temp).orElseThrow().root());
        assertEquals(linux, locate(Map.of(), "Linux", temp.resolve("home")).orElseThrow().root());
        assertEquals(other, locate(Map.of("PRISMLAUNCHER_DATA_DIR", other.toString()), "Windows 11", temp)
                .orElseThrow().root());
        assertTrue(locate(Map.of("APPDATA", temp.resolve("nada").toString()), "Windows 11", temp).isEmpty());
    }

    @Test
    void readsInstancesFromEveryFolder() throws IOException {
        Path second = temp.resolve("disco D/más");
        Path root = prism("p", "InstanceDir=mis\nAdditionalInstanceDirs=\"[\\\""
                + second.toString().replace("\\", "/") + "\\\"]\"\n");
        Path pvp = instance(root.resolve("mis"), "pvp", "b PvP",
                component("net.minecraft", "26.3") + "," + component("net.fabricmc.fabric-loader", "0.19.5"));
        Files.createDirectories(pvp.resolve("minecraft"));
        Path sky = instance(second, "sky", "A\\xf1o",
                component("net.minecraft", "1.8.9") + "," + component("net.minecraftforge", "11.15"));
        Files.createDirectories(sky.resolve(".minecraft"));
        Files.createDirectories(root.resolve("mis/no es una instancia"));
        assertEquals(List.of(
                new PrismInstance(sky, sky.resolve(".minecraft"), "Año", "1.8.9", "Forge"),
                new PrismInstance(pvp, pvp.resolve("minecraft"), "b PvP", "26.3", "Fabric")),
                new PrismFolder(root).instances());
    }

    @Test
    void namesEveryLoader() throws IOException {
        Path root = prism("p", "");
        Path folder = root.resolve("instances");
        String minecraft = component("net.minecraft", "1.21") + ",";
        instance(folder, "1", "1", minecraft + component("org.quiltmc.quilt-loader", "1"));
        instance(folder, "2", "2", minecraft + component("net.neoforged", "1"));
        instance(folder, "3", "3", minecraft
                + "{\"uid\":\"net.fabricmc.fabric-loader\",\"version\":\"1\",\"disabled\":true}");
        assertEquals(List.of("Quilt", "NeoForge", ""),
                new PrismFolder(root).instances().stream().map(PrismInstance::loader).toList());
    }

    /** The game folder may not exist before the first start; Prism then creates "minecraft". */
    @Test
    void choosesTheGameFolderAsPrismDoes() throws IOException {
        Path root = prism("p", "");
        Path both = instance(root.resolve("instances"), "a", "a", null);
        Files.createDirectories(both.resolve("minecraft"));
        Files.createDirectories(both.resolve(".minecraft"));
        Path none = instance(root.resolve("instances"), "b", "b", null);
        assertEquals(List.of(both.resolve("minecraft"), none.resolve("minecraft")),
                new PrismFolder(root).instances().stream().map(PrismInstance::gameDir).toList());
    }

    @Test
    void damagedInstancesDoNotHideTheOthers() throws IOException {
        Path root = prism("p", "");
        Path folder = root.resolve("instances");
        Path damaged = instance(folder, "a", "a", null);
        Files.writeString(damaged.resolve("mmc-pack.json"), "{");
        Files.createDirectories(folder.resolve("b/instance.cfg"));
        instance(folder, "c", "c", component("net.minecraft", "1.21"));
        List<PrismInstance> instances = new PrismFolder(root).instances();
        assertEquals(List.of("a", "c"), instances.stream().map(PrismInstance::name).toList());
        assertEquals("", instances.get(0).minecraft());
    }

    @Test
    void hasNoInstancesWithoutTheirFolder() throws IOException {
        assertEquals(List.of(), new PrismFolder(prism("p", "InstanceDir=E:/no/existe\n")).instances());
    }
}
