package dev.blizzard.app.prism;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.blizzard.hub.HubFolder;
import dev.blizzard.hub.Instances;
import dev.blizzard.hub.OptionsSync;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.Toolkit;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Installs the app and lets the installed program do what Prism Launcher would ask of it. */
@Tag("installer")
class InstallerTest {
    private static final String OPTIONS = "version:1343\nfov:0.0\nkey_key.jump:57\n";
    private static final String LOADED = "version:1343\nfov:0.5\nkey_key.jump:57\n";

    @TempDir
    private Path temp;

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

    @Test
    void installsWorksAndUninstalls() throws Exception {
        Path msi;
        try (var files = Files.list(Path.of(System.getProperty("blizzard.installer")))) {
            msi = files.filter(file -> file.toString().endsWith(".msi")).findFirst().orElseThrow();
        }
        Path folder = Files.createDirectories(temp.resolve("José Ángel")).resolve("Blizzard");
        HubFolder hub = new HubFolder(temp.resolve("José Ángel/hub"));
        PrismFolder prism = new PrismFolder(Files.createDirectories(temp.resolve("José Ángel/PrismLauncher")));
        Path gameDir = sample(prism, hub);

        msiexec("/i", msi, "INSTALLDIR=\"" + folder + "\"");
        try {
            Path program = folder.resolve(HookCommand.PROGRAM_NAME);
            assertTrue(Files.exists(program), program.toString());
            new LaunchHook(prism, hub, program.toString(), () -> false).install();

            runWindow(folder.resolve("Blizzard.exe"), prism, hub);

            long time = runHook(prism, hub, gameDir);
            assertEquals(LOADED, Files.readString(gameDir.resolve("options.txt")));
            time = Math.min(time, runHook(prism, hub, gameDir));
            System.out.println("Blizzard Sync took " + time + " ms");
            assertTrue(time < 2000, time + " ms");

            Path java = folder.resolve("runtime/bin/server");
            Path aside = folder.resolve("runtime/bin/aside");
            Files.move(java, aside);
            runHook(prism, hub, gameDir);
            Files.move(aside, java);
        } finally {
            msiexec("/x", msi);
        }
        assertFalse(Files.exists(folder.resolve(HookCommand.PROGRAM_NAME)));
        Files.writeString(gameDir.resolve("options.txt"), OPTIONS);
        runHook(prism, hub, gameDir);
        assertEquals(OPTIONS, Files.readString(gameDir.resolve("options.txt")));
    }

    private Path sample(PrismFolder prism, HubFolder hub) throws Exception {
        String header = "[General]\nConfigVersion=1.3\n";
        Files.writeString(prism.config(), header + "PreLaunchCommand=\n");
        Path root = Files.createDirectories(prism.root().resolve("instances/Año 1.12"));
        Files.writeString(root.resolve("instance.cfg"), header + "name=Mi 1.12\n");
        Files.writeString(root.resolve("mmc-pack.json"),
                "{\"components\":[{\"uid\":\"net.minecraft\",\"version\":\"1.12.2\"}]}");
        Path gameDir = Files.createDirectories(root.resolve("minecraft"));
        Files.writeString(gameDir.resolve("options.txt"), OPTIONS);
        Path recent = Files.createDirectories(temp.resolve("nueva"));
        Files.writeString(recent.resolve("options.txt"), "version:5023\nfov:0.5\nkey_key.jump:key.keyboard.j\n");
        OptionsSync.connect(hub, recent, 5023).save("nuevo");
        new Instances(hub).connect(gameDir, 1343);
        return gameDir;
    }

    /** Runs the command exactly as it is in the settings of Prism, and returns how long it took. */
    private static long runHook(PrismFolder prism, HubFolder hub, Path gameDir) throws Exception {
        String command = new IniFile(Files.readAllBytes(prism.config())).get("PreLaunchCommand").orElseThrow();
        List<String> arguments = HookCommandTest.split(command);
        ProcessBuilder builder = new ProcessBuilder(arguments).redirectErrorStream(true).directory(gameDir.toFile());
        builder.environment().put("BLIZZARD_HOME", hub.root().toString());
        builder.environment().put("INST_MC_DIR", gameDir.toString());
        long start = System.nanoTime();
        Process process = builder.start();
        String output = new String(process.getInputStream().readAllBytes());
        assertEquals(0, process.waitFor(), output);
        System.out.println(output);
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
    }

    /** The window opens and stays open. The picture is for a person to look at. */
    private static void runWindow(Path program, PrismFolder prism, HubFolder hub) throws Exception {
        ProcessBuilder builder = new ProcessBuilder(program.toString()).inheritIO();
        builder.environment().put("BLIZZARD_HOME", hub.root().toString());
        builder.environment().put("PRISMLAUNCHER_DATA_DIR", prism.root().toString());
        Process process = builder.start();
        try {
            String title = "";
            for (int i = 0; i < 30 && !title.contains("Blizzard"); i++) {
                assertFalse(process.waitFor(1, TimeUnit.SECONDS), "it closed");
                title = new String(new ProcessBuilder("powershell", "-NoProfile", "-Command",
                        "(Get-Process Blizzard -ErrorAction SilentlyContinue).MainWindowTitle").start()
                        .getInputStream().readAllBytes());
            }
            assertTrue(title.contains("Blizzard"), "there is no window");
            Thread.sleep(3000);
            File picture = new File(System.getProperty("blizzard.screenshots"), "installed.png");
            picture.getParentFile().mkdirs();
            ImageIO.write(new Robot().createScreenCapture(
                    new Rectangle(Toolkit.getDefaultToolkit().getScreenSize())), "png", picture);
        } finally {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
            process.destroyForcibly().waitFor();
        }
    }
}
