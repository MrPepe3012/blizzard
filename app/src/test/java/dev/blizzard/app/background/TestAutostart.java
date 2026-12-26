package dev.blizzard.app.background;

import dev.blizzard.app.AppSettings;
import java.util.function.Consumer;

/** One that does not touch the registry of this computer. */
public final class TestAutostart {
    private TestAutostart() {
    }

    public static Autostart create(AppSettings settings, Consumer<String> changes) {
        return new Autostart(settings, "C:\\Blizzard\\Blizzard.exe", changes::accept);
    }
}
