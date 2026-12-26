package dev.blizzard.app.folders;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Recognizes the folders of Minecraft, and which versions use them, whatever launcher they belong to. */
public final class GameFolder {
    /** Prism Launcher and MultiMC describe an instance next to its folder. */
    private static final String PRISM_FILE = "mmc-pack.json";
    private static final String CURSEFORGE_FILE = "minecraftinstance.json";
    private static final List<String> NAMES = List.of(".minecraft", "minecraft");
    private static final List<String> CONTENTS = List.of("options.txt", "saves", "versions", "mods", "resourcepacks",
            "logs/latest.log", CURSEFORGE_FILE);
    private static final Map<String, String> PRISM_LOADERS = Map.of(
            "net.fabricmc.fabric-loader", GameVersion.FABRIC,
            "org.quiltmc.quilt-loader", GameVersion.QUILT,
            "net.neoforged", "NeoForge",
            "net.minecraftforge", "Forge");
    private static final Map<String, String> CURSEFORGE_LOADERS = Map.of("fabric", GameVersion.FABRIC,
            "quilt", GameVersion.QUILT, "neoforge", "NeoForge", "forge", "Forge");
    private static final Map<String, String> LIBRARIES = Map.of(
            "net.fabricmc:fabric-loader", GameVersion.FABRIC,
            "org.quiltmc:quilt-loader", GameVersion.QUILT,
            "net.neoforged.fancymodloader:loader", "NeoForge",
            "net.minecraftforge:fmlloader", "Forge",
            "net.minecraftforge:forge", "Forge");
    /** Each loader says which version it opens at the beginning of the log. */
    private static final int LOG_START = 1 << 16;
    private static final Pattern FABRIC_LOG = Pattern.compile(
            "Loading Minecraft (\\S+) with (Fabric|Quilt) Loader (\\S+)");
    private static final Pattern FORGE_LOG = Pattern.compile("--fml\\.(neoForge|forge)Version, ([^,\\]\\s]+)");
    private static final Pattern FORGE_MINECRAFT_LOG = Pattern.compile("--fml\\.mcVersion, ([^,\\]\\s]+)");
    private static final Pattern OLD_FORGE_LOG = Pattern.compile(
            "Forge Mod Loader version (\\S+) for Minecraft (\\S+) loading");

    private record Read(FileTime time, List<GameVersion> versions) {
    }

    @FunctionalInterface
    private interface Reader {
        List<GameVersion> read(Path file) throws IOException;
    }

    /** These files can be large, and are looked at every few seconds. */
    private final Map<Path, Read> read = new HashMap<>();

    /** The folder of the game: the chosen one, or the one inside it. */
    public static Optional<Path> locate(Path chosen) {
        if (!Files.isDirectory(chosen)) {
            return Optional.empty();
        }
        boolean prism = Files.exists(chosen.resolve(PRISM_FILE));
        boolean insidePrism = NAMES.contains(String.valueOf(chosen.getFileName()))
                && Files.exists(chosen.resolveSibling(PRISM_FILE));
        if (!prism && (insidePrism || isGame(chosen))) {
            return Optional.of(chosen);
        }
        Optional<Path> inside = NAMES.stream().map(chosen::resolve).filter(Files::isDirectory)
                .filter(folder -> prism || isGame(folder)).findFirst();
        return inside.isEmpty() && prism ? Optional.of(chosen.resolve("minecraft")) : inside;
    }

    private static boolean isGame(Path folder) {
        return CONTENTS.stream().anyMatch(name -> Files.exists(folder.resolve(name)));
    }

    /** Every version that uses a folder, those with a loader first. Empty if nothing says it. */
    public List<GameVersion> versions(Path gameDir) {
        Path parent = gameDir.toAbsolutePath().getParent();
        return Stream.<Supplier<List<GameVersion>>>of(
                () -> parent == null ? List.of() : read(parent.resolve(PRISM_FILE), GameFolder::readPrism),
                () -> read(gameDir.resolve(CURSEFORGE_FILE), GameFolder::readCurseForge),
                () -> readInstalled(gameDir.resolve("versions")),
                () -> read(gameDir.resolve("logs/latest.log"), GameFolder::readLog))
                .map(Supplier::get).filter(versions -> !versions.isEmpty()).findFirst()
                .orElse(List.of());
    }

    /** Empty if the file does not exist or does not say it. */
    private List<GameVersion> read(Path file, Reader reader) {
        try {
            if (!Files.isRegularFile(file)) {
                return List.of();
            }
            FileTime time = Files.getLastModifiedTime(file);
            Read known = read.get(file);
            if (known == null || !known.time().equals(time)) {
                known = new Read(time, reader.read(file));
                read.put(file, known);
            }
            return known.versions();
        } catch (IOException | RuntimeException e) {
            return List.of();
        }
    }

    private static JsonObject json(Path file) throws IOException {
        return new Gson().fromJson(Files.readString(file), JsonObject.class);
    }

    private static String text(JsonObject json, String name) {
        JsonElement value = json.get(name);
        return value == null || value.isJsonNull() ? "" : value.getAsString();
    }

    private static List<GameVersion> readPrism(Path file) throws IOException {
        Map<String, String> components = new LinkedHashMap<>();
        for (JsonElement element : json(file).getAsJsonArray("components")) {
            JsonObject component = element.getAsJsonObject();
            if (!component.has("disabled") || !component.get("disabled").getAsBoolean()) {
                components.put(text(component, "uid"), text(component, "version"));
            }
        }
        String minecraft = components.getOrDefault("net.minecraft", "");
        return List.of(components.entrySet().stream().filter(component -> PRISM_LOADERS.containsKey(component.getKey()))
                .map(component -> new GameVersion(minecraft, PRISM_LOADERS.get(component.getKey()),
                        component.getValue())).findFirst().orElse(new GameVersion(minecraft, "", "")));
    }

    private static List<GameVersion> readCurseForge(Path file) throws IOException {
        JsonObject json = json(file);
        String minecraft = text(json, "gameVersion");
        JsonElement loader = json.get("baseModLoader");
        if (loader == null || loader.isJsonNull()) {
            return List.of(new GameVersion(minecraft, "", ""));
        }
        // Such as "fabric-0.19.5-26.3" or "forge-47.2.0".
        String[] name = text(loader.getAsJsonObject(), "name").split("-");
        return List.of(new GameVersion(minecraft, CURSEFORGE_LOADERS.getOrDefault(name[0], name[0]),
                name.length > 1 ? name[1] : ""));
    }

    /** Those that the official launcher, and others that work in the same way, have installed. */
    private List<GameVersion> readInstalled(Path folder) {
        List<GameVersion> versions = new ArrayList<>();
        if (!Files.isDirectory(folder)) {
            return versions;
        }
        try (DirectoryStream<Path> children = Files.newDirectoryStream(folder)) {
            for (Path child : children) {
                read(child.resolve(child.getFileName() + ".json"), GameFolder::readVersion).stream()
                        .filter(version -> !versions.contains(version)).forEach(versions::add);
            }
        } catch (IOException e) {
            return List.of();
        }
        versions.sort(Comparator.comparing((GameVersion version) -> version.loader().isEmpty())
                .thenComparing(version -> !version.loader().equals(GameVersion.FABRIC))
                .thenComparing(GameVersion::minecraft, Comparator.reverseOrder()));
        return versions;
    }

    private static List<GameVersion> readVersion(Path file) throws IOException {
        JsonObject json = json(file);
        String minecraft = json.has("inheritsFrom") ? text(json, "inheritsFrom") : text(json, "id");
        for (JsonElement element : json.getAsJsonArray("libraries")) {
            // Such as "net.fabricmc:fabric-loader:0.19.5".
            String[] library = text(element.getAsJsonObject(), "name").split(":");
            if (library.length >= 3 && LIBRARIES.containsKey(library[0] + ":" + library[1])) {
                return List.of(new GameVersion(minecraft, LIBRARIES.get(library[0] + ":" + library[1]), library[2]));
            }
        }
        return List.of(new GameVersion(minecraft, "", ""));
    }

    private static List<GameVersion> readLog(Path file) throws IOException {
        String log;
        try (InputStream input = Files.newInputStream(file)) {
            log = new String(input.readNBytes(LOG_START), StandardCharsets.ISO_8859_1);
        }
        Matcher fabric = FABRIC_LOG.matcher(log);
        if (fabric.find()) {
            return List.of(new GameVersion(fabric.group(1), fabric.group(2), fabric.group(3)));
        }
        Matcher forge = FORGE_LOG.matcher(log);
        Matcher minecraft = FORGE_MINECRAFT_LOG.matcher(log);
        if (forge.find() && minecraft.find()) {
            return List.of(new GameVersion(minecraft.group(1),
                    forge.group(1).equals("forge") ? "Forge" : "NeoForge", forge.group(2)));
        }
        Matcher old = OLD_FORGE_LOG.matcher(log);
        if (old.find()) {
            return List.of(new GameVersion(old.group(2), "Forge", old.group(1)));
        }
        return List.of(new GameVersion("", "", ""));
    }
}
