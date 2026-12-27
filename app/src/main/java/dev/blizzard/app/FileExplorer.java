package dev.blizzard.app;

import java.awt.Desktop;
import java.io.IOException;
import java.nio.file.Path;

/** Shows a file in the program that the system has for that. */
final class FileExplorer {
    private FileExplorer() {
    }

    static void show(Path file) throws IOException {
        if (System.getProperty("os.name").startsWith("Windows")) {
            // Java cannot select the file there. The quotes are needed for paths with commas, and with short names,
            // such as "RUNNER~1", the folder is opened but the file is not selected.
            new ProcessBuilder("explorer.exe", "/select,", "\"" + file.toRealPath() + "\"").start();
        } else if (Desktop.isDesktopSupported()) {
            Desktop desktop = Desktop.getDesktop();
            if (desktop.isSupported(Desktop.Action.BROWSE_FILE_DIR)) {
                desktop.browseFileDirectory(file.toFile());
            } else {
                desktop.open(file.getParent().toFile());
            }
        } else {
            throw new IOException("This system cannot show " + file);
        }
    }
}
