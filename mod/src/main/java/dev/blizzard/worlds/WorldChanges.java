package dev.blizzard.worlds;

import dev.blizzard.hub.World;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * What will change in a world if it is opened here.
 *
 * @param fromVersion the Minecraft that saved it if it is another one, or null. It is empty if it is not known
 * @param newer       whether that Minecraft is newer than this one
 * @param missingMods the names of the mods whose content it has, and that are not here
 */
record WorldChanges(String fromVersion, boolean newer, List<String> missingMods) {
    /** {@code hasContent} says whether there is a mod with the content of a namespace. */
    static WorldChanges between(World world, int dataVersion, Predicate<String> hasContent) {
        boolean other = world.info() != null && world.info().dataVersion() != dataVersion;
        List<String> missing = world.last() == null ? List.of() : world.last().content().entrySet().stream()
                .filter(content -> !hasContent.test(content.getKey())).map(Map.Entry::getValue).distinct().sorted()
                .toList();
        return new WorldChanges(other ? world.info().version() : null, other
                && world.info().dataVersion() > dataVersion, missing);
    }

    boolean isEmpty() {
        return fromVersion == null && missingMods.isEmpty();
    }
}
