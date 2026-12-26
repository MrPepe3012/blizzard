package dev.blizzard.hub;

import java.time.Instant;

/**
 * A copy of an instance's options.
 *
 * @param order     greater in later states
 * @param automatic whether it was made to keep unsaved changes, rather than by the player
 */
public record SavedState(String id, String name, String instanceId, String instanceName, Instant time, long order,
        boolean automatic) {
}
