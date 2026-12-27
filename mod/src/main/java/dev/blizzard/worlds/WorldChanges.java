package dev.blizzard.worlds;

import dev.blizzard.hub.World;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;

/**
 * What will change in a world if it is opened here.
 *
 * @param fromVersion the Minecraft that saved it if it is another one, or null. It is empty if it is not known
 * @param newer       whether that Minecraft is newer than this one
 * @param missingMods the names of the mods whose content it has, and that are not here
 * @param unknownMods whether it comes from another instance, and nobody knows yet the mods of its content
 */
record WorldChanges(String fromVersion, boolean newer, List<String> missingMods, boolean unknownMods) {
    /** {@code isHere} says whether the content of a namespace, which a mod with some name added, is also here. */
    static WorldChanges between(World world, int dataVersion, String instance, BiPredicate<String, String> isHere) {
        boolean other = world.info() != null && world.info().dataVersion() != dataVersion;
        Map<String, String> content = world.last() == null ? null : world.last().content();
        List<String> missing = content == null ? List.of() : content.entrySet().stream()
                .filter(added -> !isHere.test(added.getKey(), added.getValue())).map(Map.Entry::getValue).distinct()
                .sorted().toList();
        return new WorldChanges(other ? world.info().version() : null, other
                && world.info().dataVersion() > dataVersion, missing,
                world.info() != null && isUnknown(world.last(), instance));
    }

    /** The instance that a world comes from has what it needs. */
    private static boolean isUnknown(World.Opened last, String instance) {
        return last == null || last.content() == null && !last.instance().equals(instance);
    }

    boolean isEmpty() {
        return fromVersion == null && missingMods.isEmpty() && !unknownMods;
    }
}
