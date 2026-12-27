package dev.blizzard.hub;

import java.io.IOException;
import java.nio.file.Path;

/** There is no room for a copy. */
public final class NoSpace extends IOException {
    private static final long serialVersionUID = 1;

    private final long needed;

    NoSpace(Path folder, long needed) {
        super(needed + " more bytes are needed in " + folder);
        this.needed = needed;
    }

    /** How many bytes have to be freed. */
    public long needed() {
        return needed;
    }
}
