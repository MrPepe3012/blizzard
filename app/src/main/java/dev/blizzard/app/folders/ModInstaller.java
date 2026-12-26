package dev.blizzard.app.folders;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.blizzard.hub.HubFolder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Puts the mod, and Fabric API if it is missing, in the folders that can have them. */
public final class ModInstaller {
    /** Whether the mod works in a folder. */
    public enum Support {
        READY,
        /** Its Fabric Loader is too old. */
        OLD_LOADER,
        /** It works, but another version that uses the same folder would no longer open. */
        SHARED,
        /** It has another version or another loader. */
        OTHER,
        /** Nothing says which version it has, because it has not been opened yet. */
        UNKNOWN
    }

    private static final String BLIZZARD = "blizzard";
    private static final String FABRIC_API = "fabric-api";
    private static final String JAR = ".jar";
    /** Launchers add it to turn a mod off. */
    private static final String DISABLED = ".jar.disabled";
    /** The mods in the app have another extension, so that Java does not take them for a part of it. */
    private static final String BUNDLED = ".jar.mod";
    private static final String MEMORY = "config/blizzard-mod.json";
    private static final String FILES = "files";

    /** What a mod says about itself. The ID is empty if it says nothing. */
    private record Mod(Path file, String id, String version, String minecraft, String fabricLoader) {
    }

    private record Read(FileTime time, long size, Mod mod) {
    }

    private final Path bundle;
    /** There can be hundreds, which are looked at every few seconds. */
    private final Map<Path, Read> read = new HashMap<>();

    /** The folder of the app that has both mods. */
    public ModInstaller(Path bundle) {
        this.bundle = bundle;
    }

    private Optional<Mod> bundled(String id) {
        try {
            return mods(bundle, BUNDLED).stream().filter(mod -> mod.id().equals(id)).findFirst();
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    private List<Mod> mods(Path folder, String extension) throws IOException {
        List<Mod> mods = new ArrayList<>();
        if (!Files.isDirectory(folder)) {
            return mods;
        }
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "*" + extension)) {
            for (Path file : files) {
                mods.add(read(file));
            }
        }
        return mods;
    }

    private Mod read(Path file) throws IOException {
        FileTime time = Files.getLastModifiedTime(file);
        long size = Files.size(file);
        Read known = read.get(file);
        if (known == null || !known.time().equals(time) || known.size() != size) {
            known = new Read(time, size, describe(file));
            read.put(file, known);
        }
        return known.mod();
    }

    private static Mod describe(Path file) {
        try (ZipFile jar = new ZipFile(file.toFile())) {
            ZipEntry entry = jar.getEntry("fabric.mod.json");
            JsonObject json = new Gson().fromJson(new String(jar.getInputStream(entry).readAllBytes(),
                    StandardCharsets.UTF_8), JsonObject.class);
            JsonObject depends = json.has("depends") ? json.getAsJsonObject("depends") : new JsonObject();
            return new Mod(file, json.get("id").getAsString(), json.get("version").getAsString(),
                    requirement(depends, "minecraft"), requirement(depends, "fabricloader"));
        } catch (IOException | RuntimeException e) {
            // Another kind of file, or a mod for another loader.
            return new Mod(file, "", "", "", "");
        }
    }

    /** The number in a requirement such as "~26.3-" or ">=0.19.3". */
    private static String requirement(JsonObject depends, String name) {
        return depends.has(name) && depends.get(name).isJsonPrimitive()
                ? depends.get(name).getAsString().replaceAll("^[~>=^ ]+|-$", "") : "";
    }

    /** What the mod works with, such as "Fabric 26.3". */
    public String requirement() {
        return (GameVersion.FABRIC + " " + bundled(BLIZZARD).map(Mod::minecraft).orElse("")).strip();
    }

    /** Whether the mod would stop every version that uses a folder from opening. */
    public boolean prevents(List<GameVersion> versions) {
        Optional<Mod> mod = bundled(BLIZZARD);
        return mod.isPresent() && versions.stream().anyMatch(version -> !version.loader().isEmpty())
                && versions.stream().noneMatch(version -> isFor(version, mod.get())
                && (version.loader().equals(GameVersion.FABRIC) || version.loader().equals(GameVersion.QUILT)));
    }

    private static boolean isFor(GameVersion version, Mod mod) {
        return (version.minecraft() + ".").startsWith(mod.minecraft() + ".");
    }

    public Support support(List<GameVersion> versions) {
        if (versions.isEmpty()) {
            return Support.UNKNOWN;
        }
        Optional<Mod> mod = bundled(BLIZZARD);
        List<GameVersion> ready = versions.stream().filter(version -> mod.isPresent()
                && version.loader().equals(GameVersion.FABRIC) && isFor(version, mod.get())).toList();
        if (ready.isEmpty()) {
            return Support.OTHER;
        }
        // Without a loader, the game ignores the mods.
        if (versions.stream().anyMatch(version -> !version.loader().isEmpty() && !ready.contains(version))) {
            return Support.SHARED;
        }
        String api = bundled(FABRIC_API).map(Mod::fabricLoader).orElse("");
        boolean old = ready.stream().map(GameVersion::loaderVersion).filter(version -> !version.isEmpty())
                .anyMatch(version -> compare(version, mod.get().fabricLoader()) < 0 || compare(version, api) < 0);
        return old ? Support.OLD_LOADER : Support.READY;
    }

    /** Compares the numbers of two versions, up to the "+" that says which Minecraft they are for. */
    private static int compare(String one, String other) {
        return Arrays.compare(numbers(one), numbers(other));
    }

    private static int[] numbers(String version) {
        return Arrays.stream(version.split("[+-]")[0].split("\\."))
                .mapToInt(number -> number.matches("[0-9]{1,9}") ? Integer.parseInt(number) : 0).toArray();
    }

    /** The version of the mod in a folder. */
    public Optional<String> installed(Path gameDir) throws IOException {
        return mods(gameDir.resolve("mods"), JAR).stream().filter(mod -> mod.id().equals(BLIZZARD)).map(Mod::version)
                .findFirst();
    }

    public boolean isOutdated(Path gameDir) throws IOException {
        Optional<String> installed = installed(gameDir);
        return installed.isPresent()
                && bundled(BLIZZARD).filter(mod -> compare(installed.get(), mod.version()) < 0).isPresent();
    }

    /** False if the mod was installed before, and so the user has removed it, or if the user did not want it. */
    public boolean isNew(Path gameDir) {
        return !Files.exists(gameDir.resolve(MEMORY));
    }

    /** Lets the mod be installed again. */
    public void forget(Path gameDir) throws IOException {
        Files.deleteIfExists(gameDir.resolve(MEMORY));
    }

    public void decline(Path gameDir) throws IOException {
        remember(gameDir, List.of());
    }

    private void remember(Path gameDir, List<String> files) throws IOException {
        JsonObject json = new JsonObject();
        JsonArray names = new JsonArray();
        files.forEach(names::add);
        json.add(FILES, names);
        HubFolder.write(gameDir.resolve(MEMORY), new Gson().toJson(json));
    }

    /** The files that were put there, other than those that the user had. */
    private static List<String> remembered(Path gameDir) {
        try {
            List<String> files = new ArrayList<>();
            new Gson().fromJson(Files.readString(gameDir.resolve(MEMORY)), JsonObject.class).getAsJsonArray(FILES)
                    .forEach(name -> files.add(name.getAsString()));
            return files;
        } catch (IOException | RuntimeException e) {
            return List.of();
        }
    }

    /** Installs or updates the mod, unless the folder has a newer one. */
    public void install(Path gameDir) throws IOException {
        Path folder = Files.createDirectories(gameDir.resolve("mods"));
        List<String> files = new ArrayList<>(remembered(gameDir));
        if (mods(folder, JAR).stream().noneMatch(mod -> mod.id().equals(FABRIC_API))) {
            files.add(copy(bundled(FABRIC_API), folder, List.of()));
        }
        if (installed(gameDir).isEmpty() || isOutdated(gameDir)) {
            files.add(copy(bundled(BLIZZARD), folder, copies(folder)));
        }
        remember(gameDir, files.stream().distinct().toList());
    }

    private List<Path> copies(Path folder) throws IOException {
        List<Mod> mods = new ArrayList<>(mods(folder, JAR));
        mods.addAll(mods(folder, DISABLED));
        return mods.stream().filter(mod -> mod.id().equals(BLIZZARD)).map(Mod::file).toList();
    }

    /** The old ones go first: with two, the game would not know which one to use, or would not open. */
    private static String copy(Optional<Mod> bundled, Path folder, List<Path> replaced) throws IOException {
        Path mod = bundled.orElseThrow(() -> new IOException("This copy of Blizzard does not include the mod")).file();
        String name = mod.getFileName().toString();
        name = name.substring(0, name.length() - BUNDLED.length()) + JAR;
        Path temp = folder.resolve(name + ".tmp");
        try {
            Files.copy(mod, temp, StandardCopyOption.REPLACE_EXISTING);
            for (Path old : replaced) {
                Files.deleteIfExists(old);
            }
            Files.move(temp, folder.resolve(name), StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
        return name;
    }

    /** Removes the mod, and Fabric API if it was put there for it and no other mod is left. */
    public void uninstall(Path gameDir) throws IOException {
        Path folder = gameDir.resolve("mods");
        for (Path copy : copies(folder)) {
            Files.deleteIfExists(copy);
        }
        List<Mod> left = mods(folder, JAR);
        if (left.size() == 1 && left.getFirst().id().equals(FABRIC_API)
                && remembered(gameDir).contains(left.getFirst().file().getFileName().toString())
                && mods(folder, DISABLED).isEmpty()) {
            Files.deleteIfExists(left.getFirst().file());
        }
        forget(gameDir);
    }
}
