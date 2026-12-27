package dev.blizzard.hub;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** A list of servers as the game saves it, with everything that Blizzard does not know about. */
final class ServerFile {
    private static final String LIST = "servers";
    private static final String NAME = "name";
    private static final String ADDRESS = "ip";
    private static final String ACCEPTS_PACK = "acceptTextures";
    private static final String ICON = "icon";
    /** Those of Direct Connection, since 1.19. */
    private static final String HIDDEN = "hidden";
    private static final long MAX_SIZE = 1 << 26;

    private final Map<String, Object> root;
    private final List<Map<String, Object>> entries;

    private ServerFile(Map<String, Object> root, List<Map<String, Object>> entries) {
        this.root = root;
        this.entries = entries;
    }

    static ServerFile read(Path file) throws IOException {
        return parse(content(file));
    }

    /** Null if it is missing or damaged. Fails if it is there, but it cannot be read now. */
    static ServerFile readOrNull(Path file) throws IOException {
        byte[] content;
        try {
            content = content(file);
        } catch (NoSuchFileException e) {
            return null;
        }
        try {
            return parse(content);
        } catch (IOException e) {
            return null;
        }
    }

    private static byte[] content(Path file) throws IOException {
        if (Files.size(file) > MAX_SIZE) {
            throw new IOException("Too large for a list of servers: " + file);
        }
        return Files.readAllBytes(file);
    }

    /** Fails if it is damaged, as the game would take that for an empty list. */
    private static ServerFile parse(byte[] content) throws IOException {
        Map<String, Object> root = Nbt.read(content);
        if (!(root.get(LIST) instanceof Nbt.Items items)) {
            throw new IOException("Not a list of servers");
        }
        List<Map<String, Object>> entries = new ArrayList<>();
        for (Object item : items.values()) {
            if (!(item instanceof Map<?, ?> entry)) {
                throw new IOException("Not a list of servers");
            }
            Map<String, Object> copy = new LinkedHashMap<>();
            entry.forEach((name, value) -> copy.put((String) name, value));
            entries.add(copy);
        }
        return new ServerFile(root, entries);
    }

    static ServerFile of(List<Server> servers) {
        return new ServerFile(new LinkedHashMap<>(), List.of()).with(servers);
    }

    List<Map<String, Object>> entries() {
        return entries;
    }

    byte[] format() throws IOException {
        Map<String, Object> content = new LinkedHashMap<>(root);
        content.put(LIST, new Nbt.Items(Nbt.COMPOUND, new ArrayList<>(entries)));
        return Nbt.write(content);
    }

    /** Those that are shared. */
    List<Server> servers() {
        return entries.stream().filter(entry -> !isHidden(entry)).map(ServerFile::server).toList();
    }

    static Server server(Map<String, Object> entry) {
        return new Server(text(entry, NAME, ""), text(entry, ADDRESS, ""),
                entry.get(ACCEPTS_PACK) instanceof Byte accepts ? (Boolean) (accepts != 0) : null,
                text(entry, ICON, null));
    }

    private static String text(Map<String, Object> entry, String name, String otherwise) {
        return entry.get(name) instanceof String text ? text : otherwise;
    }

    private static boolean isHidden(Map<String, Object> entry) {
        return entry.get(HIDDEN) instanceof Byte hidden && hidden != 0;
    }

    /** The same file with other shared servers. Those that it already has keep everything else. */
    ServerFile with(List<Server> servers) {
        Map<ServerMerge.Id, Map<String, Object>> shown = new HashMap<>();
        List<Map<String, Object>> visible = entries.stream().filter(entry -> !isHidden(entry)).toList();
        int position = 0;
        for (ServerMerge.Id id : ServerMerge.byId(servers()).keySet()) {
            shown.put(id, visible.get(position++));
        }
        List<Map<String, Object>> hidden = new ArrayList<>(entries.stream().filter(ServerFile::isHidden).toList());

        List<Map<String, Object>> changed = new ArrayList<>();
        ServerMerge.byId(servers).forEach((id, server) -> {
            Map<String, Object> known = shown.get(id);
            if (known == null) {
                known = hidden.stream().filter(entry -> server(entry).key().equals(server.key())).findFirst()
                        .orElse(null);
            }
            changed.add(known == null ? entry(server) : update(known, server));
        });
        hidden.removeIf(entry -> servers.stream().anyMatch(server -> server.key().equals(server(entry).key())));
        changed.addAll(hidden);
        return new ServerFile(root, changed);
    }

    private static Map<String, Object> entry(Server server) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put(NAME, server.name());
        entry.put(ADDRESS, server.address());
        if (server.icon() != null) {
            entry.put(ICON, server.icon());
        }
        if (server.acceptsPack() != null) {
            entry.put(ACCEPTS_PACK, (byte) (server.acceptsPack() ? 1 : 0));
        }
        return entry;
    }

    private static Map<String, Object> update(Map<String, Object> known, Server server) {
        Map<String, Object> entry = new LinkedHashMap<>(known);
        entry.put(NAME, server.name());
        entry.put(ADDRESS, server.address());
        if (!Objects.equals(server(known).acceptsPack(), server.acceptsPack())) {
            if (server.acceptsPack() == null) {
                entry.remove(ACCEPTS_PACK);
            } else {
                entry.put(ACCEPTS_PACK, (byte) (server.acceptsPack() ? 1 : 0));
            }
        }
        if (isHidden(known)) {
            entry.put(HIDDEN, (byte) 0);
            if (server.icon() != null) {
                entry.putIfAbsent(ICON, server.icon());
            }
        }
        return entry;
    }
}
