package dev.blizzard.hub;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * The list of servers that every folder shares. For each folder it remembers the list that it knows that is in its
 * file, so that a server that the folder has not received yet does not look like one that was deleted there.
 */
public final class Servers {
    /** A server that is no longer in any folder. */
    public record Deleted(Server server, Instant time) {
    }

    @FunctionalInterface
    private interface Change {
        void apply(List<Server> servers) throws IOException;
    }

    /** The app looks every ten seconds when it has no window. */
    private static final Duration BETWEEN_LOOKS = Duration.ofSeconds(30);
    private static final String FILE = "servers.dat";
    private static final String TIME_DELETED = "blizzardDeleted";
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss.SSS");

    private final HubFolder folder;

    public Servers(HubFolder folder) {
        this.folder = folder;
    }

    /**
     * Joins the list of a folder with the common one. The file of the folder does not change while its game is open, as
     * the game would not see it and would write its own one again.
     *
     * @param isOpen whether the game is open, which is only asked if the file has to change
     * @return the list that the folder has now
     */
    public List<Server> sync(InstanceRecord instance, BooleanSupplier isOpen) throws IOException {
        Optional<List<Server>> settled = settled(instance, isOpen);
        if (settled.isPresent()) {
            return settled.get();
        }
        return folder.locked(() -> {
            List<Server> common = common();
            Path file = file(instance);
            ServerFile local = ServerFile.readOrNull(file);
            if (local == null) {
                // Missing or damaged. Nobody has deleted its servers.
                if (common.isEmpty() || isOpen.getAsBoolean()) {
                    return List.of();
                }
                backUp(instance, file);
                HubFolder.write(file, ServerFile.of(common).format());
                setKnown(instance, common);
                return common;
            }
            List<Server> had = local.servers();
            List<Server> merged = ServerMerge.merge(believable(instance, had, common, isOpen), had, common);
            setCommon(common, merged);
            byte[] content = local.with(merged).format();
            if (!Arrays.equals(content, local.format())) {
                if (isOpen.getAsBoolean()) {
                    setKnown(instance, had);
                    return had;
                }
                if (!Files.exists(knownFile(instance)) || !hasBackup(instance)) {
                    backUp(instance, file);
                }
                HubFolder.write(file, content);
            }
            setKnown(instance, merged);
            return merged;
        });
    }

    /**
     * What a folder has, if there is nothing to do for now. It does not lock the shared folder, so as not to wait for
     * another program in vain.
     */
    private Optional<List<Server>> settled(InstanceRecord instance, BooleanSupplier isOpen) throws IOException {
        ServerFile common = ServerFile.readOrNull(commonFile());
        ServerFile known = ServerFile.readOrNull(knownFile(instance));
        ServerFile local = ServerFile.readOrNull(file(instance));
        if (local == null) {
            return common == null || common.servers().isEmpty() ? Optional.of(List.of()) : Optional.empty();
        }
        List<Server> had = local.servers();
        if (common == null || known == null || !known.servers().equals(had)
                || !ServerMerge.merge(had, had, common.servers()).equals(common.servers())) {
            return Optional.empty();
        }
        return Arrays.equals(local.with(common.servers()).format(), local.format()) || isOpen.getAsBoolean()
                ? Optional.of(had) : Optional.empty();
    }

    /**
     * Sends the list that the game of a folder has just saved, from a screen that had read {@code last}.
     *
     * @return the list that the folder has now
     */
    public List<Server> send(InstanceRecord instance, List<Server> last) throws IOException {
        return folder.locked(() -> {
            ServerFile local = ServerFile.read(file(instance));
            List<Server> common = common();
            setCommon(common, ServerMerge.merge(last, local.servers(), common));
            setKnown(instance, local.servers());
            return local.servers();
        });
    }

    /** The next time that the folder is synchronized, it will be as if it had just been added. */
    public void forget(InstanceRecord instance) throws IOException {
        if (Files.exists(knownFile(instance))) {
            folder.locked(() -> Files.deleteIfExists(knownFile(instance)));
        }
    }

    /**
     * The game deletes servers one by one. When several are missing, another program has replaced the file, so it is
     * as if the folder had never had them. An open game may have deleted several since the last time, though.
     */
    private List<Server> believable(InstanceRecord instance, List<Server> local, List<Server> common,
            BooleanSupplier isOpen) throws IOException {
        List<Server> known = known(instance);
        Map<ServerMerge.Id, Server> locals = ServerMerge.byId(local);
        Map<ServerMerge.Id, Server> commons = ServerMerge.byId(common);
        Map<ServerMerge.Id, Server> lasts = ServerMerge.byId(known);
        Set<ServerMerge.Id> missing = new HashSet<>(lasts.keySet());
        missing.removeAll(locals.keySet());
        missing.retainAll(commons.keySet());
        if (missing.size() > 1 && !(isRecent(file(instance)) && isOpen.getAsBoolean())) {
            lasts.keySet().removeAll(missing);
        }
        return List.copyOf(lasts.values());
    }

    /** Whether it has changed since somebody could look at it, more or less. */
    private static boolean isRecent(Path file) throws IOException {
        return Files.getLastModifiedTime(file).toInstant().isAfter(Instant.now().minus(BETWEEN_LOOKS));
    }

    private static Path file(InstanceRecord instance) {
        return Path.of(instance.path, FILE);
    }

    private Path commonFile() {
        return folder.servers().resolve(FILE);
    }

    private Path knownFile(InstanceRecord instance) {
        return folder.servers().resolve(instance.id + ".dat");
    }

    private Path deletedFile() {
        return folder.servers().resolve("deleted.dat");
    }

    private static String backupEnd(InstanceRecord instance) {
        return " " + instance.id.substring(0, Math.min(8, instance.id.length())) + ".dat";
    }

    private boolean hasBackup(InstanceRecord instance) throws IOException {
        Path backups = folder.root().resolve("backups/servers");
        if (!Files.isDirectory(backups)) {
            return false;
        }
        try (DirectoryStream<Path> files = Files.newDirectoryStream(backups,
                file -> file.getFileName().toString().endsWith(backupEnd(instance)))) {
            return files.iterator().hasNext();
        }
    }

    private void backUp(InstanceRecord instance, Path file) throws IOException {
        if (Files.exists(file)) {
            HubFolder.write(folder.root().resolve("backups/servers").resolve(TIME.format(LocalDateTime.now()) + " "
                    + Screenshots.folderName(instance.name) + backupEnd(instance)), Files.readAllBytes(file));
        }
    }

    /** Without a common list, what each folder had says nothing about what has been deleted since. */
    private List<Server> common() throws IOException {
        ServerFile common = ServerFile.readOrNull(commonFile());
        if (common != null) {
            return common.servers();
        }
        if (Files.exists(folder.servers())) {
            try (DirectoryStream<Path> files = Files.newDirectoryStream(folder.servers(), "*.dat")) {
                for (Path file : files) {
                    if (!file.equals(deletedFile())) {
                        Files.deleteIfExists(file);
                    }
                }
            }
        }
        return List.of();
    }

    private void setCommon(List<Server> before, List<Server> servers) throws IOException {
        Set<ServerMerge.Id> stay = ServerMerge.byId(servers).keySet();
        List<Server> gone = new ArrayList<>();
        ServerMerge.byId(before).forEach((id, server) -> {
            if (!stay.contains(id)) {
                gone.add(server);
            }
        });
        if (!gone.isEmpty()) {
            List<Deleted> deleted = new ArrayList<>(readDeleted());
            for (Server server : gone) {
                deleted.removeIf(other -> isSame(other.server(), server));
                deleted.add(0, new Deleted(server, Instant.now()));
            }
            writeDeleted(deleted);
        }
        if (!servers.equals(before) || !Files.exists(commonFile())) {
            HubFolder.write(commonFile(), ServerFile.of(servers).format());
        }
    }

    private static boolean isSame(Server one, Server other) {
        return one.key().equals(other.key()) && one.name().equals(other.name());
    }

    /** What the folder is known to have, or nothing if it is new. */
    private List<Server> known(InstanceRecord instance) throws IOException {
        ServerFile known = ServerFile.readOrNull(knownFile(instance));
        return known == null ? List.of() : known.servers();
    }

    private void setKnown(InstanceRecord instance, List<Server> servers) throws IOException {
        ServerFile known = ServerFile.readOrNull(knownFile(instance));
        if (known == null || !known.servers().equals(servers)) {
            HubFolder.write(knownFile(instance), ServerFile.of(servers).format());
        }
    }

    public List<Server> list() throws IOException {
        ServerFile common = ServerFile.readOrNull(commonFile());
        return common == null ? List.of() : common.servers();
    }

    private void change(Change change) throws IOException {
        folder.locked(() -> {
            List<Server> servers = new ArrayList<>(common());
            change.apply(servers);
            HubFolder.write(commonFile(), ServerFile.of(servers).format());
            return null;
        });
    }

    /** The place of a server, which may have changed since it was read. */
    private static int place(List<Server> servers, Server wanted) throws IOException {
        for (int i = 0; i < servers.size(); i++) {
            if (isSame(servers.get(i), wanted)) {
                return i;
            }
        }
        for (int i = 0; i < servers.size(); i++) {
            if (servers.get(i).key().equals(wanted.key())) {
                return i;
            }
        }
        throw new NoSuchFileException(wanted.address());
    }

    public void add(Server server) throws IOException {
        change(servers -> servers.add(server));
    }

    public void edit(Server server, Server changed) throws IOException {
        change(servers -> servers.set(place(servers, server), changed));
    }

    /** Moves a server some places down, or up if the number is negative. */
    public void move(Server server, int places) throws IOException {
        change(servers -> {
            int from = place(servers, server);
            int to = Math.max(0, Math.min(servers.size() - 1, from + places));
            servers.add(to, servers.remove(from));
        });
    }

    /** Deletes a server from every folder, and says where it was. */
    public int delete(Server server) throws IOException {
        return folder.locked(() -> {
            List<Server> before = common();
            List<Server> servers = new ArrayList<>(before);
            int place = place(servers, server);
            servers.remove(place);
            setCommon(before, servers);
            return place;
        });
    }

    /** Those that can be restored, the latest one first. */
    public List<Deleted> deleted() throws IOException {
        Set<String> present = new HashSet<>();
        list().forEach(server -> present.add(server.key()));
        return readDeleted().stream().filter(deleted -> !present.contains(deleted.server().key()))
                .sorted(Comparator.comparing(Deleted::time).reversed()).toList();
    }

    /** Brings a deleted server back to a place in the list, or to the end if it is shorter. */
    public void restore(Server server, int place) throws IOException {
        folder.locked(() -> {
            List<Server> servers = new ArrayList<>(common());
            if (servers.stream().noneMatch(other -> isSame(other, server))) {
                servers.add(Math.min(place, servers.size()), server);
                HubFolder.write(commonFile(), ServerFile.of(servers).format());
            }
            List<Deleted> deleted = new ArrayList<>(readDeleted());
            if (deleted.removeIf(other -> isSame(other.server(), server))) {
                writeDeleted(deleted);
            }
            return null;
        });
    }

    /** Forgets those that were deleted before a moment. */
    public void emptyTrash(Instant before) throws IOException {
        folder.locked(() -> {
            List<Deleted> deleted = new ArrayList<>(readDeleted());
            if (deleted.removeIf(server -> server.time().isBefore(before))) {
                writeDeleted(deleted);
            }
            return null;
        });
    }

    private List<Deleted> readDeleted() throws IOException {
        ServerFile file = ServerFile.readOrNull(deletedFile());
        return file == null ? List.of() : file.entries().stream().map(entry -> new Deleted(ServerFile.server(entry),
                Instant.ofEpochMilli(entry.get(TIME_DELETED) instanceof Long time ? time : 0))).toList();
    }

    private void writeDeleted(List<Deleted> deleted) throws IOException {
        ServerFile file = ServerFile.of(deleted.stream().map(Deleted::server).toList());
        for (int i = 0; i < deleted.size(); i++) {
            file.entries().get(i).put(TIME_DELETED, deleted.get(i).time().toEpochMilli());
        }
        HubFolder.write(deletedFile(), file.format());
    }
}
