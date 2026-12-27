package dev.blizzard.hub;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SyncChoicesTest {
    @TempDir
    private Path temp;
    private SyncChoices choices;
    private final InstanceRecord pvp = instance("1");
    private final InstanceRecord survival = instance("2");

    @BeforeEach
    void setUp() {
        choices = new SyncChoices(new HubFolder(temp));
    }

    private static InstanceRecord instance(String id) {
        InstanceRecord record = new InstanceRecord();
        record.id = id;
        return record;
    }

    @Test
    void everythingIsSharedUntilThePlayerChooses() throws IOException {
        assertEquals(EnumSet.allOf(Shared.class), choices.shared(pvp));
        assertFalse(Files.exists(temp.resolve("sync.json")));
    }

    @Test
    void anInstanceCanOnlyShareLess() throws IOException {
        choices.turnOff(Set.of(Shared.VIDEO));
        choices.turnOff("1", Set.of(Shared.WORLDS));
        assertFalse(choices.shares(pvp, Shared.VIDEO));
        assertFalse(choices.shares(pvp, Shared.WORLDS));
        assertFalse(choices.shares(survival, Shared.VIDEO));
        assertTrue(choices.shares(survival, Shared.WORLDS));
                choices.turnOff(Set.of());
        assertTrue(choices.shares(pvp, Shared.VIDEO));
        assertEquals(Set.of(Shared.WORLDS), choices.off("1"));
        assertEquals(Set.of(), choices.off());
    }

    @Test
    void oneThatIsOffSharesNothing() throws IOException {
        pvp.loadOnStart = false;
        assertEquals(Set.of(), choices.shared(pvp));
    }

    @Test
    void forgetsAndRenames() throws IOException {
        choices.turnOff("1", Set.of(Shared.SOUND));
        choices.rename("1", "2");
        assertEquals(Set.of(), choices.off("1"));
        assertEquals(Set.of(Shared.SOUND), choices.off("2"));
        choices.forget("2");
        choices.rename("2", "3");
        assertEquals(Set.of(), choices.off("2"));
    }

    @Test
    void sharesNothingIfItIsDamaged() throws IOException {
        for (String text : List.of("", "{", "null", "{\"off\":null}", "{\"off\":3}")) {
            Files.writeString(temp.resolve("sync.json"), text);
            assertThrows(IOException.class, () -> choices.shares(pvp, Shared.PACKS), text);
        }
        choices.turnOff(Set.of(Shared.PACKS));
        assertFalse(choices.shares(pvp, Shared.PACKS));
        assertTrue(choices.shares(pvp, Shared.SERVERS));
    }

    @Test
    void keepsWhatALaterVersionHasTurnedOff() throws IOException {
        Files.writeString(temp.resolve("sync.json"), "{\"off\":[\"MAPS\"],\"instances\":{\"1\":[\"SKINS\"]}}");
        choices.turnOff(Set.of(Shared.PACKS));
        choices.turnOff("1", Set.of(Shared.PACKS));
        String saved = Files.readString(temp.resolve("sync.json"));
        assertTrue(saved.contains("MAPS") && saved.contains("SKINS"), saved);
        assertEquals(Set.of(Shared.PACKS), choices.off());
    }

    @Test
    void everyOptionHasItsPart() {
        assertEquals(Shared.CONTROLS, Shared.ofOption("key_key.jump"));
        assertEquals(Shared.CONTROLS, Shared.ofOption("key_mod.zoom"));
        assertEquals(Shared.CONTROLS, Shared.ofOption("mouseSensitivity"));
        assertEquals(Shared.SOUND, Shared.ofOption("soundCategory_master"));
        assertEquals(Shared.SOUND, Shared.ofOption("showSubtitles"));
        assertEquals(Shared.VIDEO, Shared.ofOption("renderDistance"));
        assertEquals(Shared.VIDEO, Shared.ofOption("fullscreenResolution"));
        assertEquals(Shared.VIDEO, Shared.ofOption("fancyGraphics"));
        assertEquals(Shared.OTHER_OPTIONS, Shared.ofOption("lang"));
        assertEquals(Shared.OTHER_OPTIONS, Shared.ofOption("chatScale"));
        assertEquals(Shared.OTHER_OPTIONS, Shared.ofOption("aNewOption"));
    }
}
