package dev.blizzard.hub;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;

/** Worlds as the game saves them. */
final class TestWorlds {
    /** The level.dat of a new world of Minecraft 26.3. */
    static final byte[] REAL = Base64.getDecoder().decode("H4sIAAAAAAAA/01RwW4TMRScZTfJ7oaqQmlB3Dj1FiSKhChHKEKgUlVq1IjT6mX90lj12ivb2RA+hGsl1F9A"
            + "nDjBhyDxIcG7KQJfbI+f583My4EcyTF5yjEScj6X5VL5deHYe6kvXYr8H4q+NrYiFSFdkBWlsYwIfWXKKxbA"
            + "EPdc+KO4VrRmWyyXMqBIDia/f+zvPJ/eHAz3Hny++ZUgmciKsV1HGXYbtk4aXSyk88au4wBHwOg6RvqGKp6s"
            + "6646w91ztqH4pSUtgra2rD+nmZVljMEtC/Due4L8hJw/a4UEDdGXr8sP33L0XE0rPURcGxc+t32w2Wx+tnsP"
            + "vVr6ctGeU2QiKNQd3aiSmktLc//ChBYrY5XoIV7TqtOfY3CxbRxiOddUu4XxgaEfpEp2SCqSOsadt6J1lCI5"
            + "DY6QHD57/LTtc8INqw7KTnn1aNqyRxhKLb0kJT+xiCJkU3LvjRDhEmPYTuvir9fRdYQdUsqsXpmqamMJirK2"
            + "5IzKK5dh8FrTTLFIO8ODhrRUivBwG9u4NLph7QPX2NOlGzeHuH/7dBlUeXZ+TLUcN08ypMfS/ce13wVD1hey"
            + "qm3IJiTmHfYsizBGzQV/rEMGW3TXWxJcWJ6RIl228/wDOzXfWXwCAAA=");

    private TestWorlds() {
    }

    /** One of a version, with a region that has some content. */
    static Path create(Path world, String name, int dataVersion, String version, long lastPlayed)
            throws IOException {
        Files.createDirectories(world.resolve("region"));
        write(world.resolve("level.dat"), level(name, dataVersion, version, lastPlayed));
        Files.writeString(world.resolve("region/r.0.0.mca"), "bloques de " + name);
        Files.writeString(world.resolve("session.lock"), "\u2603");
        return world;
    }

    static Path create(Path world) throws IOException {
        return create(world, world.getFileName().toString(), 5023, "26.3", 1);
    }

    /** With other data before and after, like that of a real one. */
    static Map<String, Object> level(String name, int dataVersion, String version, long lastPlayed) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("Player", Map.of("Pos", new Nbt.Items((byte) 6, List.of(1.0, 2.0, 3.0)), "UUID", new int[] {1, 2},
                "Name", "Otro", "Data", new long[] {1}));
        data.put("DataVersion", dataVersion);
        if (version != null) {
            data.put("Version", new LinkedHashMap<>(Map.of("Id", dataVersion, "Name", version, "Snapshot", (byte) 0)));
        }
        data.put("LevelName", name);
        data.put("LastPlayed", lastPlayed);
        data.put("Heights", new byte[] {1, 2, 3});
        return new LinkedHashMap<>(Map.of("Data", data, "fml", Map.of("LevelName", "no")));
    }

    static void write(Path file, Map<String, Object> level) throws IOException {
        try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(file))) {
            out.write(Nbt.write(level));
        }
    }

    /** Every file with its content, and every folder. */
    static List<String> content(Path world) throws IOException {
        try (Stream<Path> files = Files.walk(world)) {
            List<String> lines = new ArrayList<>();
            for (Path file : files.sorted().toList()) {
                lines.add(world.relativize(file).toString().replace('\\', '/')
                        + (Files.isDirectory(file) ? "/" : " " + Arrays.hashCode(Files.readAllBytes(file))));
            }
            return lines;
        }
    }
}
