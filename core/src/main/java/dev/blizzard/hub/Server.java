package dev.blizzard.hub;

import java.util.Locale;

/**
 * A server as every folder shares it.
 *
 * @param acceptsPack whether its resource pack is used, or null to ask
 * @param icon        an image as the game saves it, in Base64, or null
 */
public record Server(String name, String address, Boolean acceptsPack, String icon) {
    private static final String DEFAULT_PORT = ":25565";

    /** Two servers with the same key are the same one, whatever they are called. */
    public String key() {
        String key = address.strip().toLowerCase(Locale.ROOT);
        return key.endsWith(DEFAULT_PORT) ? key.substring(0, key.length() - DEFAULT_PORT.length()) : key;
    }
}
