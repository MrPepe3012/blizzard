package dev.blizzard.hub;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/** Temporary: writes down how Windows treats the folders of worlds, with the Java of several Minecraft versions. */
class WindowsWorldFactsTest {
    private static final String PROBE = """
            import java.nio.*; import java.nio.channels.*; import java.nio.file.*; import java.nio.file.attribute.*;
            import java.io.*;
            public class Probe {
              static void delete(Path root) throws IOException {
                Files.walkFileTree(root, new SimpleFileVisitor<Path>() {
                  public FileVisitResult visitFile(Path f, BasicFileAttributes a) throws IOException {
                    Files.deleteIfExists(f); return FileVisitResult.CONTINUE; }
                  public FileVisitResult postVisitDirectory(Path d, IOException e) throws IOException {
                    Files.deleteIfExists(d); return FileVisitResult.CONTINUE; }});
              }
              static Path world(Path dir) throws IOException {
                Files.createDirectories(dir.resolve("region")); Files.writeString(dir.resolve("level.dat"), "x");
                Files.writeString(dir.resolve("region/r.mca"), "x"); return dir; }
              interface Act { Object run() throws Exception; }
              static void say(String name, Act act) {
                Object r; try { r = act.run(); } catch (Throwable e) { r = e.getClass().getSimpleName()+": "+e.getMessage(); }
                System.out.println("  " + name + " = " + r); }
              public static void main(String[] a) throws Exception {
                Path t = Files.createTempDirectory("probe");
                System.out.println("java " + System.getProperty("java.version"));
                Path real = world(t.resolve("real & 100% ñ")); Path link = t.resolve("unión");
                ProcessBuilder b = new ProcessBuilder("cmd", "/c", "mklink", "/J", "\\"%L%\\"", "\\"%T%\\"");
                b.environment().put("L", link.toString()); b.environment().put("T", real.toString());
                System.out.println("  mklink = " + b.redirectErrorStream(true).start().waitFor());
                BasicFileAttributes at = Files.readAttributes(link, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                System.out.println("  junction dir=" + at.isDirectory() + " link=" + at.isSymbolicLink() + " other=" + at.isOther());
                say("delete junction", () -> { delete(link); return "done"; });
                System.out.println("  junction left=" + Files.exists(link, LinkOption.NOFOLLOW_LINKS) + " real level.dat left=" + Files.exists(real.resolve("level.dat")));
                Path s = world(t.resolve("s")); Path sl = t.resolve("sl");
                say("symlink", () -> { Files.createSymbolicLink(sl, s); delete(sl); return "real left=" + Files.exists(s.resolve("level.dat")); });
                Path w = world(t.resolve("w/World")); Path lock = t.resolve("w/.in-use");
                try (FileChannel c = FileChannel.open(lock, StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
                  FileLock l = c.tryLock(Long.MAX_VALUE - 1, 1, false); c.write(ByteBuffer.wrap("id".getBytes())); c.force(true);
                  say("read while locked", () -> Files.readString(lock));
                  say("move parent while lock open", () -> Files.move(t.resolve("w"), t.resolve("w2"), StandardCopyOption.ATOMIC_MOVE));
                  say("move world while sibling lock open", () -> Files.move(w, t.resolve("w/World OUTDATED"), StandardCopyOption.ATOMIC_MOVE));
                  say("move back", () -> Files.move(t.resolve("w/World OUTDATED"), w, StandardCopyOption.ATOMIC_MOVE));
                }
                try (FileChannel c = FileChannel.open(w.resolve("region/r.mca"), StandardOpenOption.READ, StandardOpenOption.WRITE)) {
                  say("move world with an open region", () -> Files.move(w, t.resolve("w/other"), StandardCopyOption.ATOMIC_MOVE));
                }
                say("move closed world", () -> Files.move(w, t.resolve("moved"), StandardCopyOption.ATOMIC_MOVE));
              }
            }
            """;

    @TempDir
    Path dir;

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void writesThemDown() throws Exception {
        Path source = dir.resolve("Probe.java");
        Files.writeString(source, PROBE);
        List<String> homes = new ArrayList<>(List.of(System.getProperty("java.home")));
        System.getenv().forEach((name, value) -> {
            if (name.matches("JAVA_HOME_\\d+_X64") && !name.equals("JAVA_HOME_8_X64")) {
                homes.add(value);
            }
        });
        StringBuilder text = new StringBuilder();
        for (String home : homes) {
            Process process = new ProcessBuilder(home + "\\bin\\java", "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8",
                    source.toString()).redirectErrorStream(true).start();
            text.append(new String(process.getInputStream().readAllBytes(), "UTF-8")).append('\n');
        }
        Path out = Path.of("../app/build/screenshots/diag.txt");
        Files.createDirectories(out.getParent());
        Files.writeString(out, text);
    }
}
