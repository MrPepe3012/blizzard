package dev.blizzard.hub;

import java.io.IOException;

/** Another program, or this one, is using a world. */
public final class InUse extends IOException {
    private static final long serialVersionUID = 1;

    private final String owner;

    InUse(String world, String owner) {
        super("\"" + world + "\" is in use by " + owner);
        this.owner = owner;
    }

    /** The name of the instance that uses it. */
    public String owner() {
        return owner;
    }
}
