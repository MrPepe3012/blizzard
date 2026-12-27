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
        String text = look("quoted");
        new ProcessBuilder("explorer.exe", "/select," + file).start();
        Thread.sleep(8_000);
        text += look("one argument");
        new ProcessBuilder("explorer.exe", folder.toString()).start();
        Thread.sleep(8_000);
        text += look("folder");
        text += InstallerTest.powershell("Start-Process explorer.exe -ArgumentList '" + temp + "'; Start-Sleep 6; "
                + "whoami; query user; (Get-CimInstance Win32_Process -Filter \"name='explorer.exe'\").CommandLine");
        text += look("from powershell");
        org.junit.jupiter.api.Assertions.fail(text);
    }

    private static String look(String name) throws Exception {
        return "DIAG " + name + ": " + InstallerTest.powershell("Get-Process explorer | ForEach-Object {"
                + " 'process ' + $_.Id + ' ' + $_.SessionId + ' ' + $_.MainWindowTitle }; " + WINDOWS
                + "'window ' + $_.LocationURL; $_.Document.SelectedItems() | ForEach-Object { 'selected ' + $_.Path } }")
                .replaceAll("\\R", " | ") + "\n";
    }
}
