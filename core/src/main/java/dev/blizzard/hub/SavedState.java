package dev.blizzard.hub;

import java.time.Instant;
import java.util.Set;

/**
 * A copy of an instance's options.
 *
 * @param order     greater in later states
 * @param automatic whether it was made to keep unsaved changes, rather than by the player
 * @param unshared  the parts that it has, but that its instance does not share with the others
 */
public record SavedState(String id, String name, String instanceId, String instanceName, Instant time, long order,
        boolean automatic, Set<Shared> unshared) {
    SavedState withName(String newName) {
        return new SavedState(id, newName, instanceId, instanceName, time, order, automatic, unshared);
    }

    /** The player wants all of it in every instance. */
    SavedState asSave(long newOrder) {
        return new SavedState(id, name, instanceId, instanceName, time, newOrder, false, Set.of());
    }
}
