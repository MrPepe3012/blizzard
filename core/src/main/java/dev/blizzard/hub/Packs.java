package dev.blizzard.hub;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import dev.blizzard.hub.PackPlan.Known;
import dev.blizzard.hub.PackPlan.Step;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.CharacterCodingException;
import java.nio.file.FileSystemException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

/**
 * The resource packs that every folder shares. Each folder has its own files, which are links to the common ones where
 * the disk allows it. Not for several threads.
 */
public final class Packs {
    /** What the user has chosen is not a resource pack in a zip file. */
    public static final class NotAPack extends IOException {
        private static final long serialVersionUID = 1;

        NotAPack(Path file) {
            super(file.toString());
        }
    }

    /** A pack that is no longer in any folder, or that has been replaced by another one with its name. */
    public record Deleted(String id, String name, long size, Instant time) {
    }

    /** What is known about the packs, by {@link PackPlan#key}. Saved as JSON, field by field. */
    private static final class State {
        Map<String, Known> packs = new TreeMap<>();
        List<Gone> deleted = new ArrayList<>();
        /** What each folder has received or sent, by the ID of its instance. */
        Map<String, Map<String, Known>> folders = new TreeMap<>();
    }

    private static final class Gone {
        String id;
        String name;
        String hash;
        long size;
        long time;
        /** Its name in the trash, or null if it could not be moved yet, as some game is using it. */
        String file;
        /** The name that it will have there. */
        String target;
    }

    private record Found(Path file, long size, long time) {
        boolean isLike(Known known) {
            return known != null && known.size() == size && known.time() == time;
        }
    }

    private record Pause(Found found, long end) {
    }

    /** The files of a folder. {@code others} are the names that are taken by something else. */
    private record Listing(Map<String, Found> zips, Set<String> others) {
    }

    /** The packs of a folder and of Blizzard as they are now. */
    private record View(Map<String, Known> common, Map<String, Known> seen, Map<String, Known> local,
            Set<String> occupied) {
    }

    /** A file that cannot be linked in the folder where it is needed. */
    private record Copy(String hash, Path folder) {
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String STATE = ".blizzard.json";
    private static final String ZIP = ".zip";
    private static final String TEMP = ".blizzard-";
    private static final String TEMP_END = ".tmp";
    private static final String FOLDER = "resourcepacks";
    /** So that whoever asks for them can do something else in between. */
    private static final int AT_A_TIME = 20;
    /** Each one may allow others, such as when a name becomes free. */
    private static final int ROUNDS = 6;
    /** One that is not a pack may be still arriving. */
    private static final Duration ARRIVING = Duration.ofMinutes(1);
    private static final Duration UNFINISHED = Duration.ofHours(1);
    /** How long to leave alone one that could not be read, unless it changes. */
    private static final Duration PAUSE = Duration.ofSeconds(5);

    private final HubFolder hub;
    private final Instances instances;
    private final Screenshots.Transfer link;
    private final Screenshots.Transfer copy;
    /** Moves the files of Blizzard, which may be in use. */
    Screenshots.Transfer mover = (source, target) -> Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
    /** What has been read, which is without a hash if it is not a pack. */
    private final Map<Path, Known> read = new HashMap<>();
    /** Those that cannot be read yet, and when to try again. */
    private final Map<Path, Pause> pauses = new HashMap<>();

    public Packs(HubFolder hub) {
        this(hub, (source, target) -> Files.createLink(target, source), Screenshots::copy);
    }

    Packs(HubFolder hub, Screenshots.Transfer link, Screenshots.Transfer copy) {
        this.hub = hub;
        this.instances = new Instances(hub);
        this.link = link;
        this.copy = copy;
    }

    // What there is.

    private Path file(String name) {
        return hub.packs().resolve(name);
    }

    private State state() throws IOException {
        State state = null;
        try {
            state = GSON.fromJson(Files.readString(file(STATE)), State.class);
        } catch (NoSuchFileException | JsonParseException | CharacterCodingException e) {
            // Everything will be as if it were new. Nothing is deleted because of that.
        }
        State valid = new State();
        if (state != null) {
            valid.packs.putAll(valid(state.packs));
            if (state.folders != null) {
                state.folders.forEach((id, packs) -> valid.folders.put(id, valid(packs)));
            }
            if (state.deleted != null) {
                state.deleted.stream().filter(gone -> gone != null && gone.id != null && isName(gone.name)
                        && gone.hash != null && (gone.file == null || isName(gone.file))
                        && (gone.target == null || isName(gone.target))).forEach(valid.deleted::add);
            }
        }
        return valid;
    }

    private static Map<String, Known> valid(Map<String, Known> packs) {
        Map<String, Known> valid = new TreeMap<>();
        if (packs != null) {
            packs.forEach((key, pack) -> {
                if (pack != null && isName(pack.name()) && key.equals(PackPlan.key(pack.name()))
                        && pack.hash() != null) {
                    valid.put(key, pack);
                }
            });
        }
        return valid;
    }

    /** Someone may have changed the file, and nothing outside of the folders of Blizzard can be touched. */
    private static boolean isName(String name) {
        return name != null && name.length() > ZIP.length() && name.endsWith(ZIP)
                && name.chars().noneMatch(character -> character == '/' || character == '\\' || character == ':'
                        || character == 0);
    }

    private void write(State state) throws IOException {
        String text = GSON.toJson(state);
        try {
            if (Files.readString(file(STATE)).equals(text)) {
                return;
            }
        } catch (NoSuchFileException | CharacterCodingException e) {
            // It is new, or damaged.
        }
        HubFolder.write(file(STATE), text);
    }

    private static Listing list(Path folder) throws IOException {
        Listing listing = new Listing(new TreeMap<>(), new HashSet<>());
        if (!Files.isDirectory(folder)) {
            return listing;
        }
        Path real = folder.toRealPath();
        Files.walkFileTree(real, Set.of(), 1, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes listed) {
                BasicFileAttributes attributes = listed;
                String name = file.getFileName().toString();
                String key = PackPlan.key(name);
                Path found = folder.resolve(name);
                // The game does not accept links to files, nor other endings.
                if (attributes.isRegularFile() && name.endsWith(ZIP)) {
                    try {
                        // On Windows, a folder does not know yet what has changed through a link in another one.
                        attributes = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                    } catch (IOException e) {
                        return visitFileFailed(key);
                    }
                    if (listing.zips().putIfAbsent(key, new Found(found, attributes.size(),
                            attributes.lastModifiedTime().toMillis())) != null) {
                        listing.others().add(key);
                    }
                } else if (key.endsWith(ZIP)) {
                    listing.others().add(key);
                } else if (name.startsWith(TEMP) && name.endsWith(TEMP_END)) {
                    deleteIfOld(found);
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException e) throws IOException {
                if (file.equals(real)) {
                    throw e;
                }
                return visitFileFailed(PackPlan.key(file.getFileName().toString()));
            }

            private FileVisitResult visitFileFailed(String key) {
                listing.others().add(key);
                return FileVisitResult.CONTINUE;
            }
        });
        return listing;
    }

    private static Path temp(Path folder) {
        return folder.resolve(TEMP + System.currentTimeMillis() + "-" + UUID.randomUUID() + TEMP_END);
    }

    /** Something that was interrupted has left it there. */
    private static void deleteIfOld(Path temp) {
        String started = temp.getFileName().toString().substring(TEMP.length()).split("-")[0];
        if (started.matches("[0-9]{1,18}")
                && Long.parseLong(started) < System.currentTimeMillis() - UNFINISHED.toMillis()) {
            deleteIfPossible(temp);
        }
    }

    private static void deleteIfPossible(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            // Another day.
        }
    }

    /** What is known about a file, or null if it has to be read. */
    private Known known(Found found, Known before) {
        String name = found.file().getFileName().toString();
        if (found.isLike(before)) {
            return new Known(name, found.size(), found.time(), before.hash());
        }
        Known known = read.get(found.file());
        return found.isLike(known) ? known : null;
    }

    private boolean isPaused(Found found) {
        Pause pause = pauses.get(found.file());
        return pause != null && pause.found().equals(found) && System.nanoTime() - pause.end() < 0;
    }

    private void read(Found found) {
        pauses.remove(found.file());
        try {
            boolean isPack = isPack(found.file());
            boolean arriving = found.time() > System.currentTimeMillis() - ARRIVING.toMillis();
            if (!isPack && arriving) {
                pause(found);
                return;
            }
            String hash = isPack ? hash(found.file()) : null;
            if (Files.size(found.file()) == found.size()
                    && Files.getLastModifiedTime(found.file()).toMillis() == found.time()) {
                read.put(found.file(), new Known(found.file().getFileName().toString(), found.size(), found.time(),
                        hash));
            }
        } catch (IOException e) {
            // Gone, or not readable yet.
            pause(found);
        }
    }

    private void pause(Found found) {
        pauses.put(found.file(), new Pause(found, System.nanoTime() + PAUSE.toNanos()));
    }

    /** Fails if it cannot be read now, as another program may have it open. */
    static boolean isPack(Path file) throws IOException {
        try (ZipFile zip = new ZipFile(file.toFile())) {
            return zip.getEntry("pack.mcmeta") != null;
        } catch (ZipException | IllegalArgumentException e) {
            return false;
        }
    }

    private static String hash(Path file) throws IOException {
        try (InputStream content = Files.newInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[1 << 16];
            for (int length = content.read(buffer); length >= 0; length = content.read(buffer)) {
                digest.update(buffer, 0, length);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Looks at the files, and updates the state with what the user has done in the folder of Blizzard. Those that have
     * to be read and have not been read yet are left alone.
     */
    private View look(State state, String id, Path folder) throws IOException {
        Listing shared = list(hub.packs());
        Listing own = list(folder);
        Set<String> occupied = new HashSet<>(shared.others());
        occupied.addAll(own.others());
        for (Map.Entry<String, Found> entry : shared.zips().entrySet()) {
            Known before = state.packs.get(entry.getKey());
            Known known = known(entry.getValue(), before);
            if (isPending(state, entry.getKey())) {
                continue;
            }
            if (known == null || known.hash() == null) {
                occupied.add(entry.getKey());
            } else if (!known.equals(before)) {
                state.packs.put(entry.getKey(), known);
            }
        }
        for (String key : List.copyOf(state.packs.keySet())) {
            if (!shared.zips().containsKey(key)) {
                // Not by the user, who would have done it with Blizzard or in a folder of the game.
                state.packs.remove(key);
                state.folders.values().forEach(packs -> packs.remove(key));
            }
        }
        Map<String, Known> seen = state.folders.computeIfAbsent(id, key -> new TreeMap<>());
        Map<String, Known> local = new LinkedHashMap<>();
        own.zips().forEach((key, found) -> {
            Known known = known(found, seen.get(key));
            if (known == null || known.hash() == null) {
                occupied.add(key);
            } else {
                local.put(key, known);
            }
        });
        boolean isGone = seen.entrySet().stream().noneMatch(entry -> own.zips().containsKey(entry.getKey())
                || own.others().contains(entry.getKey()) || local.values().stream().anyMatch(entry.getValue()::isSame));
        if (isGone && (seen.size() > 1 || !Files.isDirectory(folder))) {
            // Something has replaced or emptied the folder. The user deletes some, not all of them.
            seen.clear();
        }
        return new View(state.packs, seen, local, occupied);
    }

    private static boolean isPending(State state, String key) {
        return state.deleted.stream().anyMatch(gone -> gone.file == null && PackPlan.key(gone.name).equals(key));
    }

    private static List<Step> plan(State state, View view) {
        return PackPlan.of(view.common(), view.seen(), view.local(), view.occupied(),
                hash -> state.deleted.stream().anyMatch(gone -> gone.hash.equals(hash)));
    }

    // Synchronizing.

    /**
     * Gives a folder the packs of the others, and the others its own. What its game may be using only changes while it
     * is closed.
     *
     * @param isOpen whether the game is open, which is only asked if there is something of that kind to do
     * @return whether there are more
     */
    public boolean sync(InstanceRecord instance, BooleanSupplier isOpen) throws IOException {
        Path gameDir = Path.of(instance.path);
        Path folder = gameDir.resolve(FOLDER);
        if (!new SyncChoices(hub).shares(instance, Shared.PACKS)) {
            forget(instance);
            return false;
        }
        if (!Files.isDirectory(gameDir) || !isCurrent(instance) || !isOwn(instance, gameDir, folder)) {
            return false;
        }
        boolean more = readNew(instance, folder);
        State state = state();
        View view = look(state, instance.id, folder);
        List<Step> steps = plan(state, view);
        boolean pending = state.deleted.stream().anyMatch(gone -> gone.file == null);
        if (!pending && (steps.isEmpty()
                || steps.stream().allMatch(step -> step.kind().needsClosedGame) && isOpen.getAsBoolean())) {
            return more;
        }
        return new Work(instance, folder, isOpen).run() || more;
    }

    /**
     * Another program may have created the folder again, and then it is a new one. It may also have been removed from
     * Blizzard.
     */
    private boolean isCurrent(InstanceRecord instance) throws IOException {
        return instances.find(Path.of(instance.path)).filter(found -> found.id.equals(instance.id)).isPresent();
    }

    /** Some people link the same folder from several instances, and one of them is enough. */
    private boolean isOwn(InstanceRecord instance, Path gameDir, Path folder) throws IOException {
        if (!Files.isDirectory(folder)) {
            return !Files.exists(folder, LinkOption.NOFOLLOW_LINKS);
        }
        Path real = folder.toRealPath();
        if (Files.isDirectory(hub.packs()) && real.equals(hub.packs().toRealPath())) {
            return false;
        }
        return real.equals(gameDir.toRealPath().resolve(FOLDER))
                || !instances.belongsToAnother(real, FOLDER, Shared.PACKS, instance);
    }

    /** Reads the packs that are new, without locking the shared folder. Returns whether there are more. */
    private boolean readNew(InstanceRecord instance, Path folder) throws IOException {
        State state = state();
        Map<String, Known> seen = state.folders.getOrDefault(instance.id, Map.of());
        List<Found> unknown = new ArrayList<>();
        list(hub.packs()).zips().forEach((key, found) -> {
            if (known(found, state.packs.get(key)) == null && !isPaused(found)) {
                unknown.add(found);
            }
        });
        list(folder).zips().forEach((key, found) -> {
            if (known(found, seen.get(key)) == null && !isPaused(found)) {
                unknown.add(found);
            }
        });
        unknown.stream().limit(AT_A_TIME).forEach(this::read);
        return unknown.size() > AT_A_TIME;
    }

    /** Everything that has to be done now in a folder. */
    private final class Work {
        private final InstanceRecord instance;
        private final Path folder;
        private final BooleanSupplier isOpen;
        private Boolean open;
        private State state;
        private View view;
        private final Map<Copy, Path> wanted = new LinkedHashMap<>();
        private final Map<Copy, Path> copies = new HashMap<>();
        private IOException failure;

        Work(InstanceRecord instance, Path folder, BooleanSupplier isOpen) {
            this.instance = instance;
            this.folder = folder;
            this.isOpen = isOpen;
        }

        /** Copies may take long, so the shared folder is not locked while they are made. */
        boolean run() throws IOException {
            try {
                hub.locked(this::change);
                boolean more = wanted.size() > AT_A_TIME;
                if (!wanted.isEmpty()) {
                    wanted.entrySet().stream().limit(AT_A_TIME).forEach(entry -> copy(entry.getKey(),
                            entry.getValue()));
                    hub.locked(this::change);
                }
                if (failure != null) {
                    throw failure;
                }
                return more;
            } finally {
                copies.values().forEach(Packs::deleteIfPossible);
            }
        }

        private void copy(Copy target, Path source) {
            Path temp = temp(target.folder());
            try {
                Files.createDirectories(target.folder());
                Known before = read.get(source);
                copy.run(source, temp);
                if (before == null || Files.size(temp) == before.size()) {
                    copies.put(target, temp);
                    return;
                }
            } catch (NoSuchFileException e) {
                // Deleted in the meantime.
            } catch (IOException e) {
                fail(e);
            }
            deleteIfPossible(temp);
        }

        private void fail(IOException e) {
            failure = failure == null ? e : failure;
        }

        private Void change() throws IOException {
            // Copies take long, and a lot may have changed since.
            if (!isCurrent(instance)) {
                return null;
            }
            state = state();
            finishDeleting(state);
            Set<Step> tried = new HashSet<>();
            boolean changed = true;
            for (int round = 0; round < ROUNDS && changed; round++) {
                view = look(state, instance.id, folder);
                changed = false;
                for (Step step : plan(state, view)) {
                    if (step.kind().needsClosedGame && isOpen() || !tried.add(step)) {
                        continue;
                    }
                    try {
                        changed |= change(step);
                    } catch (FileSystemException e) {
                        // This one is what Windows says when some game is using it. It will be possible later.
                        if (e.getClass() != FileSystemException.class) {
                            fail(e);
                        }
                    } catch (IOException e) {
                        fail(e);
                    }
                }
            }
            write(state);
            return null;
        }

        private boolean isOpen() {
            if (open == null) {
                open = isOpen.getAsBoolean();
            }
            return open;
        }

        /** Returns whether it has done it. */
        private boolean change(Step step) throws IOException {
            String key = step.key();
            Known local = view.local().get(key);
            Known shared = view.common().get(key);
            Map<String, Known> seen = view.seen();
            switch (step.kind()) {
                case FORGET -> seen.remove(key);
                case SETTLE -> {
                    Path file = folder.resolve(local.name());
                    if (!seen.containsKey(key) && !isOpen() && !Files.isSameFile(file, file(shared.name()))) {
                        exchange(file, () -> link(file(shared.name()), file));
                    }
                    seen.put(key, note(file, local.hash()));
                }
                case BRING -> {
                    Path target = file(local.name());
                    if (!place(folder.resolve(local.name()), local.hash(), target)) {
                        return false;
                    }
                    state.packs.put(key, note(target, local.hash()));
                    seen.put(key, local);
                }
                case UPDATE -> {
                    Path target = file(shared.name());
                    Path source = folder.resolve(local.name());
                    Path trash = trash(shared.name());
                    mover.run(target, trash);
                    if (!place(source, local.hash(), target)) {
                        mover.run(trash, target);
                        return false;
                    }
                    Gone gone = gone(shared);
                    gone.file = trash.getFileName().toString();
                    state.deleted.add(gone);
                    state.packs.put(key, note(target, local.hash()));
                    seen.put(key, local);
                }
                case GIVE -> {
                    Files.createDirectories(folder);
                    Path target = folder.resolve(shared.name());
                    if (!place(file(shared.name()), shared.hash(), target)) {
                        return false;
                    }
                    seen.put(key, note(target, shared.hash()));
                }
                case REPLACE -> {
                    Path target = folder.resolve(local.name());
                    if (!exchange(target, () -> place(file(shared.name()), shared.hash(), target))) {
                        return false;
                    }
                    seen.put(key, note(target, shared.hash()));
                }
                case RENAME_COMMON -> {
                    Path target = file(step.to());
                    if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                        return false;
                    }
                    mover.run(file(shared.name()), target);
                    state.packs.remove(key);
                    String renamed = PackPlan.key(step.to());
                    state.packs.put(renamed, note(target, shared.hash()));
                    seen.remove(key);
                    seen.put(renamed, view.local().get(renamed));
                    if (!isOpen()) {
                        PackNames.rename(options(), shared.name(), step.to());
                    }
                }
                case DELETE_COMMON -> {
                    seen.remove(key);
                    delete(state, shared);
                }
                case RENAME_LOCAL -> {
                    Path file = folder.resolve(local.name());
                    Path target = folder.resolve(step.to());
                    if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                        return false;
                    }
                    PackNames.rename(options(), local.name(), step.to());
                    try {
                        Files.move(file, target, StandardCopyOption.ATOMIC_MOVE);
                    } catch (IOException e) {
                        PackNames.rename(options(), step.to(), local.name());
                        throw e;
                    }
                    note(target, local.hash());
                    seen.remove(key);
                }
                case DELETE_LOCAL -> {
                    Files.deleteIfExists(folder.resolve(local.name()));
                    seen.remove(key);
                }
            }
            return true;
        }

        private Path options() {
            return Path.of(instance.path, "options.txt");
        }

        private boolean link(Path source, Path target) {
            try {
                link.run(source, target);
                return true;
            } catch (IOException | UnsupportedOperationException e) {
                // It is on another disk, or on one without links.
                return false;
            }
        }

        /** Puts a pack in another folder. If it has to be copied first, that is for later. */
        private boolean place(Path source, String hash, Path target) throws IOException {
            if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                return false;
            }
            // A link has its final name from the start, as it could not be changed while some game is using the pack.
            if (link(source, target)) {
                return true;
            }
            Copy needed = new Copy(hash, target.getParent());
            Path copied = copies.remove(needed);
            if (copied == null) {
                wanted.put(needed, source);
                return false;
            }
            Files.move(copied, target, StandardCopyOption.ATOMIC_MOVE);
            return true;
        }

        /** Puts another file in the place of one, which stays if that is not possible. */
        private boolean exchange(Path file, HubFolder.Action<Boolean> placing) throws IOException {
            Path aside = temp(file.getParent());
            Files.move(file, aside, StandardCopyOption.ATOMIC_MOVE);
            boolean placed = false;
            try {
                placed = placing.run();
            } finally {
                if (!placed) {
                    Files.move(aside, file, StandardCopyOption.ATOMIC_MOVE);
                }
            }
            deleteIfPossible(aside);
            return placed;
        }
    }

    /** Remembers what a file has, so as not to read it. */
    private Known note(Path file, String hash) throws IOException {
        Known known = new Known(file.getFileName().toString(), Files.size(file),
                Files.getLastModifiedTime(file).toMillis(), hash);
        read.put(file, known);
        return known;
    }

    private Path trash(String name) throws IOException {
        Files.createDirectories(hub.deletedPacks());
        return Screenshots.freeName(hub.deletedPacks(), name.substring(0, name.length() - ZIP.length()), ZIP);
    }

    private static Gone gone(Known pack) {
        Gone gone = new Gone();
        gone.id = UUID.randomUUID().toString();
        gone.name = pack.name();
        gone.hash = pack.hash();
        gone.size = pack.size();
        gone.time = System.currentTimeMillis();
        return gone;
    }

    /** First says it, and then moves the file, as that may have to wait until some game is closed. */
    private Gone delete(State state, Known pack) throws IOException {
        Gone gone = gone(pack);
        state.packs.remove(PackPlan.key(pack.name()));
        state.deleted.add(gone);
        write(state);
        finishDeleting(state);
        return gone;
    }

    private void finishDeleting(State state) throws IOException {
        for (Gone gone : List.copyOf(state.deleted)) {
            if (gone.file != null) {
                continue;
            }
            if (!Files.exists(file(gone.name))) {
                if (gone.target != null && Files.exists(hub.deletedPacks().resolve(gone.target))) {
                    // Blizzard was closed just after moving it.
                    gone.file = gone.target;
                } else {
                    state.deleted.remove(gone);
                }
                continue;
            }
            Path trash = trash(gone.name);
            gone.target = trash.getFileName().toString();
            write(state);
            try {
                mover.run(file(gone.name), trash);
                gone.file = gone.target;
            } catch (IOException e) {
                // Some game is using it.
            }
        }
    }

    /** The next time that the folder is synchronized, it will be as if it had just been added. */
    public void forget(InstanceRecord instance) throws IOException {
        if (state().folders.containsKey(instance.id)) {
            hub.locked(() -> {
                State state = state();
                state.folders.remove(instance.id);
                write(state);
                return null;
            });
        }
    }

    // For the app.

    /** Every pack, by name. */
    public List<Pack> list() throws IOException {
        return state().packs.values().stream().filter(pack -> Files.exists(file(pack.name())))
                .map(pack -> new Pack(pack.name(), file(pack.name()), pack.size(),
                        Instant.ofEpochMilli(pack.time())))
                .sorted(Comparator.comparing(Pack::name, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    /** Adds a copy of a pack, unless it is already there. */
    public void add(Path zip) throws IOException {
        if (!Files.isRegularFile(zip) || !zip.getFileName().toString().endsWith(ZIP) || !isPack(zip)) {
            throw new NotAPack(zip);
        }
        Files.createDirectories(hub.packs());
        Path temp = temp(hub.packs());
        try {
            copy.run(zip, temp);
            String hash = hash(temp);
            hub.locked(() -> {
                State state = state();
                if (state.packs.values().stream().noneMatch(pack -> pack.hash().equals(hash))) {
                    put(state, temp, zip.getFileName().toString(), hash);
                    write(state);
                }
                return null;
            });
        } finally {
            deleteIfPossible(temp);
        }
    }

    private void put(State state, Path file, String name, String hash) throws IOException {
        Path target = Screenshots.freeName(hub.packs(), name.substring(0, name.length() - ZIP.length()), ZIP);
        Files.move(file, target, StandardCopyOption.ATOMIC_MOVE);
        state.packs.put(PackPlan.key(target.getFileName().toString()), note(target, hash));
    }

    /** Deletes a pack from every folder, although those whose game is open keep it until it is closed. */
    public Deleted delete(Pack pack) throws IOException {
        return hub.locked(() -> {
            State state = state();
            Known known = state.packs.get(PackPlan.key(pack.name()));
            if (known == null || !Files.exists(file(known.name()))) {
                throw new NoSuchFileException(pack.name());
            }
            Gone gone = delete(state, known);
            write(state);
            return deleted(gone);
        });
    }

    private static Deleted deleted(Gone gone) {
        return new Deleted(gone.id, gone.name, gone.size, Instant.ofEpochMilli(gone.time));
    }

    /** Those that can be restored, the latest one first. */
    public List<Deleted> deleted() throws IOException {
        return state().deleted.stream().filter(gone -> Files.exists(place(gone))).map(Packs::deleted)
                .sorted(Comparator.comparing(Deleted::time).reversed()).toList();
    }

    private Path place(Gone gone) {
        return gone.file == null ? file(gone.name) : hub.deletedPacks().resolve(gone.file);
    }

    public void restore(Deleted deleted) throws IOException {
        hub.locked(() -> {
            State state = state();
            Gone gone = state.deleted.stream().filter(other -> Objects.equals(other.id, deleted.id())).findFirst()
                    .orElseThrow(() -> new NoSuchFileException(deleted.name()));
            Path file = place(gone);
            if (state.packs.values().stream().anyMatch(pack -> pack.hash().equals(gone.hash))) {
                Files.deleteIfExists(file);
            } else if (gone.file == null) {
                state.packs.put(PackPlan.key(gone.name), note(file, gone.hash));
            } else {
                put(state, file, gone.name, gone.hash);
            }
            state.deleted.remove(gone);
            write(state);
            return null;
        });
    }

    /** Deletes for good what was deleted before a moment. */
    public void emptyTrash(Instant before) throws IOException {
        hub.locked(() -> {
            State state = state();
            finishDeleting(state);
            for (Gone gone : List.copyOf(state.deleted)) {
                if (gone.file != null && gone.time < before.toEpochMilli()) {
                    try {
                        Files.deleteIfExists(place(gone));
                        state.deleted.remove(gone);
                    } catch (IOException e) {
                        // Another day.
                    }
                }
            }
            write(state);
            return null;
        });
    }
}
