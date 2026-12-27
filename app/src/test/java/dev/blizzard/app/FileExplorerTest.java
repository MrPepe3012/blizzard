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
        look("quoted");
        new ProcessBuilder("explorer.exe", "/select," + file).start();
        Thread.sleep(8_000);
        look("one argument");
        new ProcessBuilder("explorer.exe", folder.toString()).start();
        Thread.sleep(8_000);
        look("folder");
        org.junit.jupiter.api.Assertions.fail("diagnosis");
    }

    private static void look(String name) throws Exception {
        String text = ("DIAG " + name + ": " + InstallerTest.powershell("Get-Process explorer | ForEach-Object {"
                + " 'process ' + $_.Id + ' ' + $_.SessionId + ' ' + $_.MainWindowTitle }; " + WINDOWS
                + "'window ' + $_.LocationURL; $_.Document.SelectedItems() | ForEach-Object { 'selected ' + $_.Path } }")
                .replaceAll("\\R", " | ") + "\n");
        java.awt.Dimension size = java.awt.Toolkit.getDefaultToolkit().getScreenSize();
        java.io.File picture = new java.io.File(System.getProperty("blizzard.screenshots"), "explorer-" + name + ".png");
        picture.getParentFile().mkdirs();
        Files.writeString(picture.toPath().resolveSibling("diag.txt"), text,
                java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        javax.imageio.ImageIO.write(new java.awt.Robot().createScreenCapture(new java.awt.Rectangle(size)), "png", picture);
    }
}
