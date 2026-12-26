package dev.blizzard.app.prism;

import dev.blizzard.hub.HubFolder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.UnaryOperator;

/** Adds the command of Blizzard to the settings of Prism Launcher, and removes it. */
public final class LaunchHook {
    private static final String COMMAND = "PreLaunchCommand";
    /** Prism still reads it if the current one is missing. */
    private static final String OLD_COMMAND = "PreLaunchCmd";
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss");

    private final PrismFolder prism;
    private final HubFolder hub;
    private final String program;
    private final BooleanSupplier prismOpen;

    LaunchHook(PrismFolder prism, HubFolder hub, String program, BooleanSupplier prismOpen) {
        this.prism = prism;
        this.hub = hub;
        this.program = program;
        this.prismOpen = prismOpen;
    }

    public LaunchHook(PrismFolder prism, HubFolder hub, Path program) {
        this(prism, hub, program.toString(), LaunchHook::isPrismRunning);
    }

    private static boolean isPrismRunning() {
        return ProcessHandle.allProcesses().flatMap(process -> process.info().command().stream())
                .map(command -> command.substring(Math.max(command.lastIndexOf('/'), command.lastIndexOf('\\')) + 1))
                .map(name -> name.toLowerCase(Locale.ROOT))
                .anyMatch(name -> name.equals("prismlauncher.exe") || name.equals("prismlauncher"));
    }

    /** Prism writes its settings while it is open, and would undo any change. */
    public boolean isPrismOpen() {
        return prismOpen.getAsBoolean();
    }

    /** Whether every command that can have Blizzard has it. */
    public boolean isInstalled() throws IOException {
        boolean installed = false;
        for (Path file : settingsWithCommand()) {
            String command = command(file);
            if (HookCommand.contains(command, program)) {
                installed = true;
            } else if (HookCommand.add(command, program).isPresent()) {
                return false;
            }
        }
        return installed;
    }

    /** The command for every instance, if Blizzard cannot be added to it. */
    public Optional<String> generalConflict() throws IOException {
        return Optional.of(command(prism.config())).filter(command -> HookCommand.add(command, program).isEmpty());
    }

    /** The instances with a command of their own that Blizzard cannot be added to. */
    public List<PrismInstance> conflicts() throws IOException {
        List<PrismInstance> conflicts = new ArrayList<>();
        for (PrismInstance instance : prism.instances()) {
            Path settings = settings(instance);
            if (hasOwnCommand(settings) && HookCommand.add(command(settings), program).isEmpty()) {
                conflicts.add(instance);
            }
        }
        return conflicts;
    }

    public void install() throws IOException {
        change(command -> HookCommand.add(command, program).orElse(command));
    }

    public void uninstall() throws IOException {
        change(HookCommand::remove);
    }

    private void change(UnaryOperator<String> change) throws IOException {
        Path backup = hub.root().resolve("backups/prism").resolve(TIME.format(LocalDateTime.now()));
        int number = 0;
        for (Path file : settingsWithCommand()) {
            String before = command(file);
            String after = change.apply(before);
            if (after.equals(before)) {
                continue;
            }
            if (isPrismOpen()) {
                throw new IOException("Prism Launcher is open");
            }
            byte[] content = Files.readAllBytes(file);
            HubFolder.write(backup.resolve(number++ + " " + file.getParent().getFileName() + " " + file.getFileName()),
                    content);
            HubFolder.write(file, new IniFile(content).with(COMMAND, after).bytes());
        }
    }

    private List<Path> settingsWithCommand() throws IOException {
        List<Path> files = new ArrayList<>(List.of(prism.config()));
        for (PrismInstance instance : prism.instances()) {
            if (hasOwnCommand(settings(instance))) {
                files.add(settings(instance));
            }
        }
        return files;
    }

    private static Path settings(PrismInstance instance) {
        return instance.root().resolve("instance.cfg");
    }

    /** Without a value of its own, an instance uses the command of the general settings. */
    private static boolean hasOwnCommand(Path settings) throws IOException {
        IniFile file = new IniFile(Files.readAllBytes(settings));
        Optional<String> overrides = file.get("OverrideCommands").or(() -> file.get("OverrideLaunchCmd"));
        return overrides.filter("true"::equals).isPresent() && command(file).isPresent();
    }

    private static String command(Path settings) throws IOException {
        return command(new IniFile(Files.readAllBytes(settings))).orElse("");
    }

    private static Optional<String> command(IniFile settings) {
        return settings.get(COMMAND).or(() -> settings.get(OLD_COMMAND));
    }
}
