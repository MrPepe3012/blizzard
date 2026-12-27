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
        StringBuilder text = new StringBuilder();
        Path other = file.resolveSibling("otra.png");
        for (Path shown : new Path[] {file.toRealPath(), file, other.toRealPath(), other}) {
            new ProcessBuilder("explorer.exe", "/select,", "\"" + shown + "\"").start();
            Thread.sleep(8_000);
            text.append("DIAG ").append(shown).append(": ").append(InstallerTest.powershell(WINDOWS
                    + "'window count ' + $_.Document.SelectedItems().Count + ' focused ' + $_.Document.FocusedItem.Name }")
                    .replaceAll("\\R", " | ")).append("\n");
        }
        org.junit.jupiter.api.Assertions.fail(text.toString());
    }
}
