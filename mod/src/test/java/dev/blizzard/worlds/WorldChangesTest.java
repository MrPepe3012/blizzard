package dev.blizzard.worlds;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.blizzard.hub.World;
import dev.blizzard.hub.WorldInfo;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class WorldChangesTest {
    private static final int HERE = 5023;

    private static World world(int dataVersion, String version, Map<String, String> content) {
        return new World("id", Path.of("Mundo"), new WorldInfo("Mundo", 1, dataVersion, version), Set.of(),
                content == null ? null : new World.Opened("pvp", "PvP", dataVersion, version, content));
    }

    private static WorldChanges changes(World world, String... loaded) {
        return WorldChanges.between(world, HERE, List.of(loaded)::contains);
    }

    @Test
    void nothingChanges() {
        assertTrue(changes(world(HERE, "26.3", Map.of())).isEmpty());
        assertTrue(changes(world(HERE, "26.3", Map.of("create", "Create")), "create").isEmpty());
    }

    @Test
    void anOlderWorld() {
        assertEquals(new WorldChanges("1.20.1", false, List.of()), changes(world(3465, "1.20.1", Map.of())));
    }

    @Test
    void aNewerWorld() {
        assertEquals(new WorldChanges("26.4", true, List.of()), changes(world(5100, "26.4", Map.of())));
    }

    @Test
    void modsThatAreNotHere() {
        WorldChanges changes = changes(world(HERE, "26.3", Map.of("create", "Create", "farmersdelight",
                "Farmer's Delight", "fd_extra", "Farmer's Delight", "sodium_blocks", "Bloques")), "sodium_blocks");
        assertEquals(new WorldChanges(null, false, List.of("Create", "Farmer's Delight")), changes);
        assertFalse(changes.isEmpty());
    }

    @Test
    void neverOpenedWithTheMod() {
        assertTrue(changes(world(HERE, "26.3", null)).isEmpty());
        assertEquals("1.20.1", changes(world(3465, "1.20.1", null)).fromVersion());
    }

    @Test
    void aWorldThatCannotBeRead() {
        assertTrue(changes(new World("id", Path.of("Mundo"), null, Set.of(), null)).isEmpty());
    }

    /** Before 1.9, worlds did not say their version. */
    @Test
    void aWorldWithoutVersion() {
        assertEquals(new WorldChanges("", false, List.of()), changes(world(0, "", null)));
    }
}
