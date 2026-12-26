package dev.blizzard.app;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import dev.blizzard.app.prism.PrismFolder;
import dev.blizzard.hub.HubFolder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/** The folder of Prism Launcher: the one that the user chose or, without it, the default one. */
public final class PrismLocation {
    private static final String KEY = "path";

    private final HubFolder hub;
    private final Optional<PrismFolder> byDefault;

    public PrismLocation(HubFolder hub, Optional<PrismFolder> byDefault) {
        this.hub = hub;
        this.byDefault = byDefault;
    }

    public Optional<PrismFolder> find() {
        try {
            JsonObject json = new Gson().fromJson(Files.readString(file()), JsonObject.class);
            PrismFolder chosen = new PrismFolder(Path.of(json.get(KEY).getAsString()));
            if (chosen.exists()) {
                return Optional.of(chosen);
            }
        } catch (IOException | RuntimeException e) {
            // Nothing valid was chosen.
        }
        return byDefault.filter(PrismFolder::exists);
    }

    /** Accepts the folder with the settings, and that of a portable Prism Launcher. */
    public boolean choose(Path folder) throws IOException {
        for (Path root : List.of(folder, folder.resolve("UserData"))) {
            if (new PrismFolder(root).exists()) {
                JsonObject json = new JsonObject();
                json.addProperty(KEY, root.toAbsolutePath().toString());
                HubFolder.write(file(), new Gson().toJson(json));
                return true;
            }
        }
        return false;
    }

    private Path file() {
        return hub.root().resolve("prism.json");
    }
}
