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
        // The first window of a new Windows opens the folder, but does not select anything.
        FileExplorer.show(file);
        InstallerTest.await("the folder is open", () -> InstallerTest.powershell(
                WINDOWS + "$_.Document.FocusedItem.Path }").endsWith("José Ángel, y Ana\\2026-12-27_10.00.00.png"));
        FileExplorer.show(file);
        InstallerTest.await("the file is selected", () -> InstallerTest.powershell(
                WINDOWS + "$_.Document.SelectedItems() | ForEach-Object { $_.Path } }")
                .endsWith("José Ángel, y Ana\\2026-12-27_10.00.00.png"));
        InstallerTest.powershell(WINDOWS + "if ($_.LocationName -eq 'José Ángel, y Ana') { $_.Quit() } }");
    }
}
