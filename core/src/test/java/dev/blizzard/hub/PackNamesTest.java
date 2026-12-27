package dev.blizzard.hub;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PackNamesTest {
    @TempDir
    private Path temp;

    private String renamed(String options, String from, String to) throws IOException {
        Path file = temp.resolve("options.txt");
        Files.writeString(file, options);
        PackNames.rename(file, from, to);
        return Files.readString(file);
    }

    @Test
    void renamesInBothLists() throws IOException {
        assertEquals("version:5023\nresourcePacks:[\"vanilla\",\"file/A (2).zip\",\"file/B.zip\"]\n"
                        + "incompatibleResourcePacks:[\"file/A (2).zip\"]\nfov:0.0\n",
                renamed("version:5023\nresourcePacks:[\"vanilla\",\"file/A.zip\",\"file/B.zip\"]\n"
                        + "incompatibleResourcePacks:[\"file/A.zip\"]\nfov:0.0\n", "A.zip", "A (2).zip"));
        // Old versions do not say that it is a file.
        assertEquals("fov:0.0\r\nresourcePacks:[\"B.zip\",\"C.zip\"]\r\nlang:es_ES",
                renamed("fov:0.0\r\nresourcePacks:[\"A.zip\",\"C.zip\"]\r\nlang:es_ES", "A.zip", "B.zip"));
    }

    @Test
    void readsNamesAsTheGameWritesThem() throws IOException {
        assertEquals("resourcePacks:[\"file/Ñandú \\u0026 más.zip\"]\n",
                renamed("resourcePacks:[\"file/Steve\\u0027s \\\"pack\\\".zip\"]\n", "Steve's \"pack\".zip",
                        "Ñandú & más.zip"));
    }

    @Test
    void leavesTheRestAsItIs() throws IOException {
        for (String options : List.of("", "resourcePacks:roto\n", "resourcePacks:[\"file/B.zip\", \"x\"]\n",
                "resourcePacks:{}\n", "fov:0.0\n", "resourcePacks:[1,null]\n", "resourcePacks:\n")) {
            assertEquals(options, renamed(options, "A.zip", "C.zip"));
        }
        PackNames.rename(temp.resolve("missing.txt"), "A.zip", "B.zip");
        assertFalse(Files.exists(temp.resolve("missing.txt")));
        // Written in the character set of the system by an old version.
        Path file = temp.resolve("old.txt");
        byte[] before = "lastServer:Ñ\nresourcePacks:[\"A.zip\"]\n".getBytes(StandardCharsets.ISO_8859_1);
        Files.write(file, before);
        PackNames.rename(file, "A.zip", "B.zip");
        assertArrayEquals("lastServer:Ñ\nresourcePacks:[\"B.zip\"]\n".getBytes(StandardCharsets.ISO_8859_1),
                Files.readAllBytes(file));
    }

    @Test
    void tellsTheActiveOnes() throws IOException {
        Path file = temp.resolve("options.txt");
        assertEquals(List.of(), PackNames.active(file));
        Files.writeString(file, "resourcePacks:[\"vanilla\",\"file/A.zip\",\"B.zip\",\"file/Ñ \\u0027.zip\"]\n");
        assertEquals(List.of("A.zip", "B.zip", "Ñ '.zip"), PackNames.active(file).stream()
                .filter(name -> name.endsWith(".zip")).toList());
        Files.writeString(file, "resourcePacks:roto\n");
        assertEquals(List.of(), PackNames.active(file));
    }

    /** The name in the character set of the system of an old version, which is not the one of this program. */
    @Test
    void findsOldNamesWithAccents() throws IOException {
        Path file = temp.resolve("options.txt");
        Charset system = Charset.forName("windows-1252");
        Files.write(file, "resourcePacks:[\"Clásico.zip\"]\n".getBytes(system));
        PackNames.rename(file, "Clásico.zip", "Clásico (2).zip", system);
        assertArrayEquals("resourcePacks:[\"Clásico (2).zip\"]\n".getBytes(system), Files.readAllBytes(file));
    }

    @Test
    void doesNotCountAsUnsavedOptions() throws IOException {
        HubFolder hub = new HubFolder(temp.resolve("hub"));
        Path game = Files.createDirectories(temp.resolve("PvP/.minecraft"));
        Path options = Files.writeString(game.resolve("options.txt"),
                "version:5023\nfov:0.0\nresourcePacks:[\"file/A.zip\"]\n");
        OptionsSync sync = OptionsSync.connect(hub, game, 5023);
        SavedState first = sync.save("Uno");
        PackNames.rename(options, "A.zip", "B.zip");
        sync.load(first);
        assertEquals(1, sync.states().size());
        assertEquals(List.of("B.zip"), PackNames.active(options));
    }
}
