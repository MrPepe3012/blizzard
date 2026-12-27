package dev.blizzard.app;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.CleanupMode;
import org.junit.jupiter.api.io.TempDir;

class FileExplorerTest {
    private static final String WINDOWS = "(New-Object -ComObject Shell.Application).Windows() | ForEach-Object { ";

    // The window may still have the folder open.
    @TempDir(cleanup = CleanupMode.NEVER)
    private Path temp;

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void selectsTheFile() throws Exception {
        Path folder = Files.createDirectories(temp.resolve("José Ángel, y Ana"));
        Files.write(folder.resolve("otra.png"), new byte[1]);
        Path file = Files.write(folder.resolve("2026-12-27_10.00.00.png"), new byte[1]);
        FileExplorer.show(file);
        Thread.sleep(15_000);
        String text = look("short path");
        FileExplorer.show(file.toRealPath());
        Thread.sleep(8_000);
        text += look("real path");
        new ProcessBuilder("explorer.exe", "/select,\"" + file.toRealPath() + "\"").start();
        Thread.sleep(8_000);
        text += look("together");
        org.junit.jupiter.api.Assertions.fail(file + "\n" + text);
    }

    private static String look(String name) throws Exception {
        return "DIAG " + name + ": " + InstallerTest.powershell(WINDOWS
                + "'window ' + $_.LocationURL; 'items ' + $_.Document.Folder.Items().Count; "
                + "'count ' + $_.Document.SelectedItems().Count; 'focused ' + $_.Document.FocusedItem.Path; "
                + "$_.Document.SelectedItems() | ForEach-Object { 'selected ' + $_.Path } }")
                .replaceAll("\\R", " | ") + "\n";
    }
}
