package dev.blizzard.hub;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.io.RandomAccessFile;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** Another program that uses worlds. It obeys what it reads, and answers each line with another one. */
final class WorldProcess implements AutoCloseable {
    private final Process process;
    private final BufferedReader answers;

    WorldProcess(Path hub, String owner) throws IOException {
        process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-cp",
                System.getProperty("java.class.path"), WorldProcess.class.getName(), hub.toString(), owner)
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        answers = process.inputReader(StandardCharsets.UTF_8);
    }

    /** "use ID", "release", "lock FILE", "open FILE", "close" or "repeat ID": 200 times, one after another. */
    String ask(String line) throws IOException {
        tell(line);
        return answers.readLine();
    }

    void tell(String line) throws IOException {
        process.getOutputStream().write((line + "\n").getBytes(StandardCharsets.UTF_8));
        process.getOutputStream().flush();
    }

    String answer() throws IOException {
        return answers.readLine();
    }

    void kill() throws InterruptedException {
        process.destroyForcibly().waitFor();
    }

    @Override
    public void close() {
        // Its locks last until it has ended.
        process.destroyForcibly().onExit().join();
    }

    public static void main(String[] args) throws IOException {
        Worlds worlds = new Worlds(new HubFolder(Path.of(args[0])));
        WorldUse use = null;
        RandomAccessFile open = null;
        BufferedReader lines = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        for (String line = lines.readLine(); line != null; line = lines.readLine()) {
            String[] words = line.split(" ");
            try {
                switch (words[0]) {
                    case "use" -> use = worlds.use(worlds.find(words[1]).orElseThrow(), args[1]);
                    case "release" -> use.close();
                    // On Windows, nobody can move or delete it meanwhile.
                    case "open" -> open = new RandomAccessFile(line.substring(5), "r");
                    case "close" -> open.close();
                    case "lock" -> {
                        // As the game does while it plays a world.
                        if (FileChannel.open(Path.of(line.substring(5)), StandardOpenOption.WRITE).tryLock() == null) {
                            throw new IOException("locked");
                        }
                    }
                    default -> {
                        World world = worlds.find(words[1]).orElseThrow();
                        for (int i = 0; i < 200; i++) {
                            worlds.use(world, args[1]).close();
                        }
                    }
                }
                out.println("ok");
            } catch (InUse e) {
                out.println("in use by " + e.owner());
            } catch (IOException e) {
                out.println(e);
            }
        }
    }
}
