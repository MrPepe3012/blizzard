package dev.blizzard.hub;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * What the player does not want to share, in general and for each instance. It is not in the record of the instance
 * because an older mod, whose game is still open, would drop it when it writes the record.
 */
public final class SyncChoices {
    /** Saved as JSON. Names of things that this version does not know are kept. */
    private static final class Saved {
        Set<String> off = new TreeSet<>();
        Map<String, Set<String>> instances = new TreeMap<>();
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final HubFolder folder;

    public SyncChoices(HubFolder folder) {
        this.folder = folder;
    }

    /** Whether an instance shares something. One that is off shares nothing. */
    public boolean shares(InstanceRecord instance, Shared thing) throws IOException {
        return shared(instance).contains(thing);
    }

    /** Everything that an instance shares. */
    public Set<Shared> shared(InstanceRecord instance) throws IOException {
        return instance.loadOnStart ? chosen(instance.id) : Set.of();
    }

    /** What an instance shares while it is on. */
    Set<Shared> chosen(String instance) throws IOException {
        Saved saved = read();
        Set<Shared> chosen = EnumSet.complementOf(Shared.known(saved.off));
        chosen.removeAll(Shared.known(saved.instances.get(instance)));
        return chosen;
    }

    /** What no instance shares. */
    public Set<Shared> off() throws IOException {
        return Shared.known(read().off);
    }

    /** What the player has turned off only for an instance. */
    public Set<Shared> off(String instance) throws IOException {
        return Shared.known(read().instances.get(instance));
    }

    /** Chooses everything that no instance shares. */
    public void turnOff(Set<Shared> things) throws IOException {
        change(saved -> replace(saved.off, things));
    }

    /** Chooses everything that an instance does not share, besides what none does. */
    public void turnOff(String instance, Set<Shared> things) throws IOException {
        change(saved -> {
            Set<String> off = saved.instances.computeIfAbsent(instance, id -> new TreeSet<>());
            replace(off, things);
            if (off.isEmpty()) {
                saved.instances.remove(instance);
            }
        });
    }

    /** Forgets what was chosen for an instance that is no longer in the list. */
    public void forget(String instance) throws IOException {
        if (Files.exists(file()) && !off(instance).isEmpty()) {
            change(saved -> saved.instances.remove(instance));
        }
    }

    /** For an instance that has been given another ID. */
    public void rename(String instance, String newId) throws IOException {
        if (!off(instance).isEmpty()) {
            change(saved -> saved.instances.put(newId, saved.instances.remove(instance)));
        }
    }

    /** Names that this version does not know stay. */
    private static void replace(Set<String> off, Set<Shared> things) {
        off.removeIf(name -> !Shared.known(Set.of(name)).isEmpty());
        things.forEach(thing -> off.add(thing.name()));
    }

    private interface Change {
        void apply(Saved saved);
    }

    private void change(Change change) throws IOException {
        folder.locked(() -> {
            Saved saved;
            try {
                saved = read();
            } catch (Damaged e) {
                // The player is choosing again.
                saved = new Saved();
            }
            change.apply(saved);
            HubFolder.write(file(), GSON.toJson(saved));
            return null;
        });
    }

    /** Until the player chooses again, nothing is shared: it could be what they did not want. */
    public static final class Damaged extends IOException {
        private static final long serialVersionUID = 1;

        private Damaged(Path file, Throwable cause) {
            super("Damaged file: " + file, cause);
        }
    }

    private Saved read() throws IOException {
        if (!Files.exists(file())) {
            return new Saved();
        }
        try {
            Saved saved = GSON.fromJson(Files.readString(file()), Saved.class);
            if (saved == null || saved.off == null || saved.instances == null) {
                throw new Damaged(file(), null);
            }
            return saved;
        } catch (JsonParseException | CharacterCodingException e) {
            throw new Damaged(file(), e);
        }
    }

    private Path file() {
        return folder.root().resolve("sync.json");
    }
}
