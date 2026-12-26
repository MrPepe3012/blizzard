package dev.blizzard.app.prism;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import dev.blizzard.hub.HubFolder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

/** Removes the command that version 1.6 added to the settings of Prism Launcher. */
public final class PrismCleanup {
    private static final String COMMAND = "PreLaunchCommand";
    private static final String SHELL = "cmd /d /c ";
    /** A command that the user already had goes first. */
    private static final String CALL = "call ";
    private static final String AND = " && ";
    private static final Pattern RUN = Pattern.compile(
            "if exist \"([^\"]*Blizzard Sync\\.exe)\" \"\\1\" pre \\|\\| exit 0$");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss");

    private final HubFolder hub;
    private final Map<String, String> env;
    private final String system;
    private final Path home;
    private final BooleanSupplier prismOpen;

    PrismCleanup(HubFolder hub, Map<String, String> env, String system, Path home, BooleanSupplier prismOpen) {
        this.hub = hub;
        this.env = env;
        this.system = system;
        this.home = home;
        this.prismOpen = prismOpen;
    }

    public PrismCleanup(HubFolder hub, Map<String, String> env, String system, Path home) {
        this(hub, env, system, home, PrismCleanup::isPrismRunning);
    }

    private static boolean isPrismRunning() {
        return ProcessHandle.allProcesses().flatMap(process -> process.info().command().stream())
                .map(command -> command.substring(Math.max(command.lastIndexOf('/'), command.lastIndexOf('\\')) + 1))
                .map(name -> name.toLowerCase(Locale.ROOT))
                .anyMatch(name -> name.equals("prismlauncher.exe") || name.equals("prismlauncher"));
    }

    /** False if Prism has to be closed first: it writes its settings while it is open, and would undo any change. */
    public boolean run() throws IOException {
        Path backup = hub.root().resolve("backups/prism").resolve(TIME.format(LocalDateTime.now()));
        int number = 0;
        for (PrismFolder prism : folders()) {
            for (Path file : prism.settings()) {
                byte[] content = Files.readAllBytes(file);
                IniFile settings = new IniFile(content);
                String before = settings.get(COMMAND).orElse("");
                String after = remove(before);
                if (after.equals(before)) {
                    continue;
                }
                if (prismOpen.getAsBoolean()) {
                    return false;
                }
                HubFolder.write(backup.resolve(number++ + " " + file.getParent().getFileName() + " "
                        + file.getFileName()), content);
                HubFolder.write(file, settings.with(COMMAND, after).bytes());
            }
        }
        return true;
    }

    /** Gives back the command that Blizzard was added to. */
    private static String remove(String command) {
        var run = RUN.matcher(command);
        if (!command.startsWith(SHELL) || !run.find()) {
            return command;
        }
        String original = command.substring(SHELL.length(), Math.max(SHELL.length(), run.start()));
        return original.startsWith(CALL) && original.endsWith(AND)
                ? original.substring(CALL.length(), original.length() - AND.length()) : "";
    }

    private Set<PrismFolder> folders() {
        Set<PrismFolder> folders = new LinkedHashSet<>();
        PrismFolder.locate(env, system, home).ifPresent(folders::add);
        try {
            // Where version 1.6 kept the folder that the user had chosen.
            PrismFolder chosen = new PrismFolder(Path.of(new Gson().fromJson(
                    Files.readString(hub.root().resolve("prism.json")), JsonObject.class).get("path").getAsString()));
            if (chosen.exists()) {
                folders.add(chosen);
            }
        } catch (IOException | RuntimeException e) {
            // None was chosen.
        }
        return folders;
    }
}
