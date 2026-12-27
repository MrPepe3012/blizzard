package dev.blizzard.app;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import dev.blizzard.hub.HubFolder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** What the app remembers about itself. */
public final class AppSettings {
    private final Path file;

    public AppSettings(Path file) {
        this.file = file;
    }

    public boolean get(String name, boolean byDefault) {
        try {
            return read().get(name).getAsBoolean();
        } catch (IOException | RuntimeException e) {
            return byDefault;
        }
    }

    public void set(String name, boolean value) throws IOException {
        JsonObject json;
        try {
            json = read();
        } catch (IOException | RuntimeException e) {
            json = null;
        }
        if (json == null) {
            json = new JsonObject();
        }
        json.addProperty(name, value);
        HubFolder.write(file, new Gson().toJson(json));
    }

    private JsonObject read() throws IOException {
        return new Gson().fromJson(Files.readString(file), JsonObject.class);
    }
}
