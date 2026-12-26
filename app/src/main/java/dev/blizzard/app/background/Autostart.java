package dev.blizzard.app.background;

import dev.blizzard.app.AppSettings;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Starts the app with Windows, next to the clock, unless the user turns it off. */
public final class Autostart {
    /** The argument that starts the app without its window. */
    public static final String BACKGROUND = "--background";

    /** Applies a file for the registry of Windows, which unlike a command has no trouble with quotes or accents. */
    @FunctionalInterface
    interface Registry {
        void apply(String file) throws IOException;
    }

    private static final String SETTING = "startWithWindows";

    private final AppSettings settings;
    private final String program;
    private final Registry registry;

    Autostart(AppSettings settings, String program, Registry registry) {
        this.settings = settings;
        this.program = program;
        this.registry = registry;
    }

    public Autostart(AppSettings settings, String program) {
        this(settings, program, Autostart::importFile);
    }

    public boolean isOn() {
        return settings.get(SETTING, true);
    }

    public void set(boolean value) throws IOException {
        registry.apply(file(value));
        settings.set(SETTING, value);
    }

    /** The program may have been installed somewhere else since the last time. */
    public void apply() throws IOException {
        if (isOn()) {
            registry.apply(file(true));
        }
    }

    private String file(boolean value) {
        String command = '"' + program + "\" " + BACKGROUND;
        return "Windows Registry Editor Version 5.00\r\n\r\n"
                + "[HKEY_CURRENT_USER\\Software\\Microsoft\\Windows\\CurrentVersion\\Run]\r\n\"Blizzard\"="
                + (value ? '"' + command.replace("\\", "\\\\").replace("\"", "\\\"") + '"' : "-") + "\r\n";
    }

    private static void importFile(String text) throws IOException {
        Path file = Files.createTempFile("blizzard", ".reg");
        try {
            Files.writeString(file, "\ufeff" + text, StandardCharsets.UTF_16LE);
            Process process = new ProcessBuilder("reg", "import", file.toString())
                    .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            if (process.waitFor() != 0) {
                throw new IOException("Windows did not accept " + file);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted", e);
        } finally {
            Files.deleteIfExists(file);
        }
    }
}
