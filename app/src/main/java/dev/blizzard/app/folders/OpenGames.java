package dev.blizzard.app.folders;

import com.sun.nio.file.ExtendedOpenOption;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.function.Predicate;

/** Tells whether the game of a folder is open. */
public final class OpenGames implements Predicate<Path> {
    private static final boolean WINDOWS = System.getProperty("os.name").toLowerCase(Locale.ROOT)
            .startsWith("windows");

    @Override
    public boolean test(Path gameDir) {
        return isOpen(gameDir);
    }

    public boolean isOpen(Path gameDir) {
        return Files.isDirectory(gameDir)
                && (WINDOWS ? isLogOpen(gameDir.resolve("logs/latest.log")) : isFolderOfAProcess(gameDir));
    }

    /** The game writes its log all the time, and Windows says so to whoever wants to be the only one that can. */
    private static boolean isLogOpen(Path log) {
        if (!Files.exists(log)) {
            // Very old versions have another log. It is better to wait for no reason than to disturb them.
            return isJavaRunning();
        }
        try (FileChannel ignored = FileChannel.open(log, StandardOpenOption.READ,
                ExtendedOpenOption.NOSHARE_WRITE)) {
            return false;
        } catch (IOException e) {
            return Files.exists(log);
        }
    }

    private static boolean isJavaRunning() {
        return ProcessHandle.allProcesses().flatMap(process -> process.info().command().stream())
                .map(command -> command.substring(command.lastIndexOf('\\') + 1).toLowerCase(Locale.ROOT))
                .anyMatch(name -> name.equals("javaw.exe") || name.equals("java.exe"));
    }

    /** Every launcher opens the game in its folder. */
    private static boolean isFolderOfAProcess(Path gameDir) {
        return ProcessHandle.allProcesses().anyMatch(process -> {
            try {
                return Files.isSameFile(Path.of("/proc", Long.toString(process.pid()), "cwd"), gameDir)
                        && process.info().command().filter(command -> command.endsWith("java")).isPresent();
            } catch (IOException e) {
                return false;
            }
        });
    }
}
