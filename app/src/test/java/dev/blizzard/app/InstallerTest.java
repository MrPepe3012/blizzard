package dev.blizzard.app;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.blizzard.app.folders.OpenGamesTest;
import dev.blizzard.hub.HubFolder;
import dev.blizzard.hub.Instances;
import dev.blizzard.hub.OptionsSync;
import dev.blizzard.hub.Progress;
import dev.blizzard.hub.Screenshot;
import dev.blizzard.hub.Screenshots;
import dev.blizzard.hub.Server;
import dev.blizzard.hub.Servers;
import dev.blizzard.hub.World;
import dev.blizzard.hub.Worlds;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.Toolkit;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Installs the app and uses the installed program with sample folders of Minecraft. */
@Tag("installer")
class InstallerTest {
    private static final String OPTIONS = "version:1343\nfov:0.0\nkey_key.jump:57\n";
    private static final String LOADED = "version:1343\nfov:0.5\nkey_key.jump:57\n";
    private static final String HEADER = "[General]\nConfigVersion=1.3\n";

    @TempDir
    private Path temp;
    private Path program;
    private HubFolder hub;

    private static void msiexec(String action, Path msi, String... properties) throws Exception {
        Path log = Path.of(System.getProperty("blizzard.screenshots")).resolveSibling("msi.log");
        String command = "msiexec " + action + " \"" + msi + "\" /qn /norestart /l*v \"" + log + "\" "
                + String.join(" ", properties);
        // Its arguments need quotes in the middle, which only cmd leaves alone.
        Path script = Files.createTempFile("msi", ".bat");
        Files.writeString(script, "@chcp 65001 >nul\r\n@start \"\" /wait " + command + "\r\n@exit /b %errorlevel%\r\n");
        assertEquals(0, new ProcessBuilder("cmd", "/d", "/c", script.toString()).inheritIO().start().waitFor(),
                command);
    }

    static String powershell(String command) throws Exception {
        return new String(new ProcessBuilder("powershell", "-NoProfile", "-Command",
                "[Console]::OutputEncoding = [Text.Encoding]::UTF8; " + command).start()
                .getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
    }

    private static String title() throws Exception {
        return powershell("(Get-Process Blizzard -ErrorAction SilentlyContinue).MainWindowTitle");
    }

    private static boolean isRunning() throws Exception {
        return !powershell("Get-Process Blizzard -ErrorAction SilentlyContinue").isEmpty();
    }

    private static String autostart() throws Exception {
        return powershell("(Get-ItemProperty HKCU:\\Software\\Microsoft\\Windows\\CurrentVersion\\Run).Blizzard");
    }

    static void await(String what, Callable<Boolean> condition) throws Exception {
        long start = System.nanoTime();
        while (!condition.call()) {
            assertTrue(System.nanoTime() - start < 60_000_000_000L, "it has not happened: " + what);
            Thread.sleep(500);
        }
        System.out.println(what + " after " + (System.nanoTime() - start) / 1_000_000 + " ms");
    }

    private void open(String... arguments) throws Exception {
        List<String> command = new ArrayList<>(List.of(program.toString()));
        command.addAll(List.of(arguments));
        ProcessBuilder builder = new ProcessBuilder(command).inheritIO();
        builder.environment().put("BLIZZARD_HOME", hub.root().toString());
        builder.environment().put("PRISMLAUNCHER_DATA_DIR", temp.resolve("PrismLauncher").toString());
        builder.start();
    }

    /** An instance of Prism Launcher, which is in the list. */
    private Path folder(String name, String components, String options) throws Exception {
        Path folder = Files.createDirectories(temp.resolve("José Ángel").resolve(name).resolve(".minecraft"));
        Files.writeString(folder.resolveSibling("mmc-pack.json"), "{\"components\":[" + components + "]}");
        Files.writeString(folder.resolve("options.txt"), options);
        new Instances(hub).connect(folder, 1343);
        return folder;
    }

    @Test
    void installsWorksAndUninstalls() throws Exception {
        Path msi;
        try (var files = Files.list(Path.of(System.getProperty("blizzard.installer")))) {
            msi = files.filter(file -> file.toString().endsWith(".msi")).findFirst().orElseThrow();
        }
        hub = new HubFolder(temp.resolve("José Ángel/hub"));
        Path recent = Files.createDirectories(temp.resolve("nueva"));
        Files.writeString(recent.resolve("options.txt"), "version:5023\nfov:0.5\nkey_key.jump:key.keyboard.j\n");
        OptionsSync.connect(hub, recent, 5023).save("nuevo");
        Path old = folder("Año 1.12", "{\"uid\":\"net.minecraft\",\"version\":\"1.12.2\"}", OPTIONS);
        Path fabric = folder("PvP", "{\"uid\":\"net.minecraft\",\"version\":\"26.3\"},"
                + "{\"uid\":\"net.fabricmc.fabric-loader\",\"version\":\"0.19.5\"}", "version:5023\nfov:0.1\n");
        Path second = folder("Survival", "{\"uid\":\"net.minecraft\",\"version\":\"26.3\"},"
                + "{\"uid\":\"net.fabricmc.fabric-loader\",\"version\":\"0.19.5\"}", "version:5023\nfov:0.1\n");
        Path shared = null;
        Path prism = Files.createDirectories(temp.resolve("PrismLauncher")).resolve("prismlauncher.cfg");
        Files.writeString(prism, HEADER + "PreLaunchCommand=\"cmd /d /c if exist \\\"C:\\\\\\\\Blizzard Sync.exe\\\""
                + " \\\"C:\\\\\\\\Blizzard Sync.exe\\\" pre || exit 0\"\n");
        Path folder = temp.resolve("José Ángel/Blizzard");
        program = folder.resolve("Blizzard.exe");

        Path pack = zip(Files.createDirectories(fabric.resolve("resourcepacks")).resolve("Fácil 32x.zip"));
        Path sharedPack = old.resolve("resourcepacks/Fácil 32x.zip");
        Files.copy(servers("clásico.example"), fabric.resolve("servers.dat"));

        msiexec("/i", msi, "INSTALLDIR=\"" + folder + "\"");
        try {
            Path shortcut = Path.of(powershell("[Environment]::GetFolderPath('Desktop')")).resolve("Blizzard.lnk");
            assertTrue(Files.exists(shortcut), "there is nothing on the desktop");
            assertEquals(List.of("ff0c1014", "True"), icon());
            Process game = OpenGamesTest.open(old);
            open("--background");
            await("the mod is installed", () -> Files.exists(fabric.resolve("mods/Blizzard-1.10.1+26.3.jar")));
            assertTrue(Files.exists(fabric.resolve("mods/fabric-api-0.161.0+26.3.jar")));
            await("the command of Prism is removed", () -> !Files.readString(prism).contains("Sync"));
            await("it starts with Windows", () -> !autostart().isEmpty());
            String command = autostart();
            System.out.println(command);
            assertTrue(command.matches("\".*\" --background"), command);
            assertTrue(Files.isSameFile(program, Path.of(command.substring(1, command.lastIndexOf('"')))), command);
            assertEquals("", title());
            // Minecraft takes a while to write a screenshot, which already has its name.
            byte[] image = TestImages.png(640, 360);
            Path taken = Files.createDirectories(old.resolve("screenshots")).resolve("2026-12-27_10.00.00.png");
            Files.write(taken, Arrays.copyOf(image, image.length / 2));
            Thread.sleep(12_000);
            assertEquals(List.of(), collected());
            Files.write(taken, image);
            await("the screenshot is collected", () -> !collected().isEmpty());
            assertTrue(Files.isSameFile(taken, collected().getFirst()), collected().toString());
            await("the resource pack reaches the open game", () -> Files.exists(sharedPack));
            assertTrue(Files.isSameFile(pack, sharedPack));
            assertEquals(OPTIONS, Files.readString(old.resolve("options.txt")));
            assertFalse(Files.exists(old.resolve("servers.dat")));
            game.getOutputStream().close();
            game.waitFor();
            await("the options are loaded", () -> Files.readString(old.resolve("options.txt")).equals(LOADED));
            await("the server arrives", () -> hasServer(old, "clásico.example"));

            // The installed program does not touch the worlds that are shared while it is open.
            Worlds worlds = new Worlds(hub);
            Path saved = TestWorlds.create(fabric, "Año ñandú", 1, 1000);
            World world = worlds.share(saved, Progress.NONE);
            await("the folder with the mod sees the world", () -> seen(fabric).equals(List.of("Año ñandú")));
            assertEquals(List.of("Año ñandú"), seen(second));
            Thread.sleep(5000);
            Worlds.Deleted deleted = worlds.delete(world);
            assertEquals(List.of(), seen(second));
            worlds.giveBack(worlds.restore(deleted), second, Progress.NONE);
            assertTrue(Worlds.isWorld(second.resolve("saves/Año ñandú")));
            shared = worlds.share(TestWorlds.create(fabric, "Compartido", 2, 1000), Progress.NONE).folder();

            // As a double click does. The program that is already open shows its window.
            powershell("$env:BLIZZARD_HOME = '" + hub.root() + "'; Invoke-Item '" + shortcut + "'");
            await("the window is shown", () -> title().contains("Blizzard"));
            Thread.sleep(3000);
            screenshot("installed");
            powershell("Get-Process Blizzard | ForEach-Object { $_.CloseMainWindow() }");
            await("the window is closed", () -> title().isEmpty());
            Thread.sleep(3000);
            assertTrue(isRunning(), "it does not stay next to the clock");
            screenshot("background");

            msiexec("/fa", msi);
            assertFalse(isRunning());
            assertTrue(Files.exists(program));
            open("--background");
            await("it is open again", InstallerTest::isRunning);
            Thread.sleep(5000);
        } finally {
            msiexec("/x", msi);
        }
        assertFalse(isRunning());
        assertFalse(Files.exists(program));
        assertTrue(Worlds.isWorld(shared));
        assertEquals("", powershell("Get-ChildItem ([Environment]::GetFolderPath('Desktop')) -Filter Blizzard*"));
        assertEquals("", autostart());
        assertEquals(LOADED, Files.readString(old.resolve("options.txt")));
        assertTrue(Files.isSameFile(pack, sharedPack));
        assertTrue(hasServer(old, "clásico.example") && hasServer(fabric, "clásico.example"));
        assertEquals(1, collected().size());
        assertArrayEquals(TestImages.png(640, 360), Files.readAllBytes(collected().getFirst()));
    }

    private static Path zip(Path file) throws Exception {
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(file))) {
            zip.putNextEntry(new ZipEntry("pack.mcmeta"));
            zip.write("{}".getBytes(StandardCharsets.UTF_8));
        }
        return file;
    }

    /** A list as the game writes it. */
    private Path servers(String address) throws Exception {
        HubFolder other = new HubFolder(temp.resolve("other hub"));
        new Servers(other).add(new Server("Clásico", address, null, null));
        return other.root().resolve("servers/servers.dat");
    }

    private static boolean hasServer(Path folder, String address) throws Exception {
        Path file = folder.resolve("servers.dat");
        return Files.exists(file) && Files.readString(file, StandardCharsets.ISO_8859_1)
                .contains(new String(address.getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1));
    }

    /** The color of a corner of the icon of the program, and whether the color of the letters is in it. */
    private List<String> icon() throws Exception {
        return List.of(powershell("Add-Type -AssemblyName System.Drawing; "
                + "$b = [Drawing.Icon]::ExtractAssociatedIcon('" + program + "').ToBitmap(); $b.GetPixel(1, 1).Name; "
                + "$c = foreach ($x in 0..($b.Width - 1)) { foreach ($y in 0..($b.Height - 1)) { $b.GetPixel($x, $y).Name } }; "
                + "$c -contains 'ffa8dcf5'").split("\\R"));
    }

    /** The worlds that the mod of a folder adds to its list. */
    private List<String> seen(Path folder) throws Exception {
        return new Worlds(hub).visibleTo(new Instances(hub).find(folder).orElseThrow()).stream().map(World::name)
                .toList();
    }

    private List<Path> collected() throws Exception {
        return new Screenshots(hub).list().stream().map(Screenshot::file).toList();
    }

    /** For a person to look at. */
    private static void screenshot(String name) throws Exception {
        File picture = new File(System.getProperty("blizzard.screenshots"), name + ".png");
        picture.getParentFile().mkdirs();
        ImageIO.write(new Robot().createScreenCapture(new Rectangle(Toolkit.getDefaultToolkit().getScreenSize())),
                "png", picture);
    }
}
