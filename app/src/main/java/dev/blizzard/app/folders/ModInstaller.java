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
    private static final String ACCEPTED = "accepted";
    private static final String UNFINISHED = "unfinished";

    /** What a mod says about itself. The ID is empty if it says nothing. */
    private record Mod(Path file, String id, String version, String minecraft, String fabricLoader,
            boolean needsFabricApi) {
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
                    requirement(depends, "minecraft"), requirement(depends, "fabricloader"),
                    depends.has(FABRIC_API) || depends.has("fabric"));
        } catch (IOException | RuntimeException e) {
            // Another kind of file, or a mod for another loader.
            return new Mod(file, "", "", "", "", false);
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
    private boolean prevents(List<GameVersion> versions) {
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
        // Updating the loader leaves the old one there, but the game is opened with the new one.
        boolean recent = ready.stream().map(GameVersion::loaderVersion).anyMatch(version -> version.isEmpty()
                || compare(version, mod.get().fabricLoader()) >= 0 && compare(version, api) >= 0);
        return recent ? Support.READY : Support.OLD_LOADER;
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
        return !Files.exists(gameDir.resolve(MEMORY)) || memory(gameDir).unfinished();
    }

    /** Whether the mod was being installed or updated when something went wrong. */
    public boolean isUnfinished(Path gameDir) {
        return memory(gameDir).unfinished();
    }

    /** Whether the user wants the mod although other versions that use the folder do not open with it. */
    public boolean isAccepted(Path gameDir) {
        return memory(gameDir).accepted();
    }

    /** Lets the mod be installed again. */
    public void forget(Path gameDir) throws IOException {
        remember(gameDir, new Memory(memory(gameDir).files(), false, true));
    }

    public void decline(Path gameDir) throws IOException {
        remember(gameDir, new Memory(memory(gameDir).files(), false, false));
    }

    /**
     * What was done in a folder.
     *
     * @param files the ones that were put there, other than those that the user had
     */
    private record Memory(List<String> files, boolean accepted, boolean unfinished) {
    }

    private static void remember(Path gameDir, Memory memory) throws IOException {
        JsonObject json = new JsonObject();
        JsonArray names = new JsonArray();
        memory.files().stream().distinct().forEach(names::add);
        json.add(FILES, names);
        json.addProperty(ACCEPTED, memory.accepted());
        json.addProperty(UNFINISHED, memory.unfinished());
        HubFolder.write(gameDir.resolve(MEMORY), new Gson().toJson(json));
    }

    private static Memory memory(Path gameDir) {
        try {
            JsonObject json = new Gson().fromJson(Files.readString(gameDir.resolve(MEMORY)), JsonObject.class);
            List<String> files = new ArrayList<>();
            json.getAsJsonArray(FILES).forEach(name -> files.add(name.getAsString()));
            return new Memory(files, json.get(ACCEPTED).getAsBoolean(), json.get(UNFINISHED).getAsBoolean());
        } catch (IOException | RuntimeException e) {
            return new Memory(List.of(), false, false);
        }
    }

    /** The mods with an ID that were put in a folder, rather than by the user. */
    private List<Path> own(Path gameDir, String id) throws IOException {
        List<String> files = memory(gameDir).files();
        return mods(gameDir.resolve("mods"), JAR).stream().filter(mod -> mod.id().equals(id)).map(Mod::file)
                .filter(file -> files.contains(file.getFileName().toString())).toList();
    }

    /** Installs or updates the mod, unless the folder has a newer one. */
    public void install(Path gameDir) throws IOException {
        install(gameDir, false);
    }

    /** If the user has accepted it, the mod stays although other versions that use the folder do not open with it. */
    public void install(Path gameDir, boolean accepted) throws IOException {
        Path folder = Files.createDirectories(gameDir.resolve("mods"));
        Mod mod = bundled(BLIZZARD).orElseThrow(ModInstaller::notIncluded);
        Mod api = bundled(FABRIC_API).orElseThrow(ModInstaller::notIncluded);
        boolean needsMod = installed(gameDir).isEmpty() || isOutdated(gameDir);
        boolean needsApi = mods(folder, JAR).stream().noneMatch(other -> other.id().equals(FABRIC_API));
        Memory before = memory(gameDir);
        List<String> files = new ArrayList<>(before.files());
        if (needsMod) {
            files.add(name(mod));
        }
        if (needsApi) {
            files.add(name(api));
        }
        // If it does not get to the end, it will be done again.
        remember(gameDir, new Memory(files, accepted || before.accepted(), true));
        if (needsApi) {
            copy(api, folder, mods(folder, DISABLED).stream().filter(other -> other.id().equals(FABRIC_API)
                    && other.version().equals(api.version())).map(Mod::file).toList());
        }
        if (needsMod) {
            copy(mod, folder, copies(folder));
        }
        remember(gameDir, new Memory(files, accepted || before.accepted(), false));
    }

    private static IOException notIncluded() {
        return new IOException("This copy of Blizzard does not include the mod");
    }

    private List<Path> copies(Path folder) throws IOException {
        List<Mod> mods = new ArrayList<>(mods(folder, JAR));
        mods.addAll(mods(folder, DISABLED));
        return mods.stream().filter(mod -> mod.id().equals(BLIZZARD)).map(Mod::file).toList();
    }

    /** The name that a mod of the app has in a folder. */
    private static String name(Mod bundled) {
        String name = bundled.file().getFileName().toString();
        return name.substring(0, name.length() - BUNDLED.length()) + JAR;
    }

    /** The old ones go first: with two, the game would not know which one to use, or would not open. */
    private static void copy(Mod bundled, Path folder, List<Path> replaced) throws IOException {
        Path temp = folder.resolve(name(bundled) + ".tmp");
        try {
            Files.copy(bundled.file(), temp, StandardCopyOption.REPLACE_EXISTING);
            for (Path old : replaced) {
                Files.deleteIfExists(old);
            }
            Files.move(temp, folder.resolve(name(bundled)), StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /** Whether something that was put in a folder stops a game that uses it from opening. */
    public boolean isInTheWay(Path gameDir, List<GameVersion> versions) throws IOException {
        boolean own = !own(gameDir, BLIZZARD).isEmpty() || !own(gameDir, FABRIC_API).isEmpty();
        if (prevents(versions)) {
            return own || installed(gameDir).isPresent();
        }
        Support support = support(versions);
        return own && (support == Support.OLD_LOADER || support == Support.SHARED && !isAccepted(gameDir));
    }

    /** Removes what is in the way. It comes back when it can, unless the user had already removed the mod. */
    public void withdraw(Path gameDir, List<GameVersion> versions) throws IOException {
        boolean removedByUser = installed(gameDir).isEmpty() && !isNew(gameDir);
        Path folder = gameDir.resolve("mods");
        for (Path copy : copies(folder)) {
            Files.deleteIfExists(copy);
        }
        // Where the version that it is for is still used, other mods may need it.
        if (support(versions) != Support.SHARED || mods(folder, JAR).stream().noneMatch(Mod::needsFabricApi)) {
            for (Path file : own(gameDir, FABRIC_API)) {
                Files.deleteIfExists(file);
            }
        }
        remember(gameDir, new Memory(memory(gameDir).files(), false, !removedByUser));
    }

    /** Removes the mod, and Fabric API if it was put there for it and no other mod is left. */
    public void uninstall(Path gameDir) throws IOException {
        Path folder = gameDir.resolve("mods");
        for (Path copy : copies(folder)) {
            Files.deleteIfExists(copy);
        }
        List<Path> api = own(gameDir, FABRIC_API);
        if (api.size() == mods(folder, JAR).size() && mods(folder, DISABLED).isEmpty()) {
            for (Path file : api) {
                Files.deleteIfExists(file);
            }
        }
        Files.deleteIfExists(gameDir.resolve(MEMORY));
    }
}
