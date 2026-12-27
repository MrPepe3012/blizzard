package dev.blizzard.test;

import dev.blizzard.hub.HubFolder;
import dev.blizzard.hub.InUse;
import dev.blizzard.hub.WorldUse;
import dev.blizzard.hub.Worlds;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/** Another program that uses a shared world, as another Minecraft would. */
final class WorldHolder implements AutoCloseable {
    private final Process process;
    private final BufferedReader answers;

    WorldHolder(HubFolder hub, String owner) throws IOException {
        process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-cp",
                System.getProperty("java.class.path"), WorldHolder.class.getName(), hub.root().toString(), owner)
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        answers = process.inputReader(StandardCharsets.UTF_8);
    }

    /** "ok", or who has it. */
    String take(String id) throws IOException {
        return ask(id);
    }

    void release() throws IOException {
        ask("release");
    }

    private String ask(String line) throws IOException {
        process.getOutputStream().write((line + "\n").getBytes(StandardCharsets.UTF_8));
        process.getOutputStream().flush();
        return answers.readLine();
    }

    /** As if it crashed. */
    @Override
    public void close() {
        process.destroyForcibly().onExit().join();
    }

    public static void main(String[] args) throws IOException {
        Worlds worlds = new Worlds(new HubFolder(Path.of(args[0])));
        WorldUse use = null;
        BufferedReader lines = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        for (String line = lines.readLine(); line != null; line = lines.readLine()) {
            try {
                if (line.equals("release")) {
                    use.close();
                } else {
                    use = worlds.use(worlds.find(line).orElseThrow(), args[1]);
                }
                out.println("ok");
            } catch (InUse e) {
                out.println(e.owner());
            }
        }
    }
}
