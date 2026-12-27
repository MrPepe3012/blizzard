package dev.blizzard.hub;

import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

/**
 * A world that is shared.
 *
 * @param folder     where it is
 * @param info       what it says about itself, or null if it is damaged
 * @param hiddenFrom the instances that do not see it
 * @param last       how it was opened the last time, or null if it is not known
 */
public record World(String id, Path folder, WorldInfo info, Set<String> hiddenFrom, Opened last) {
    /**
     * An instance that has opened a world.
     *
     * @param content the namespaces of the content that its mods added, with the name of each mod. It is null
     *                if only the instance is known, because it has not been opened since it is shared
     */
    public record Opened(String instance, String name, int dataVersion, String version,
            Map<String, String> content) {
    }

    /** The name that the player sees. */
    public String name() {
        return info == null ? folder.getFileName().toString() : info.name();
    }
}
