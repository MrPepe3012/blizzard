package dev.blizzard.hub;

import java.io.IOException;

/** Told how much of something that takes time is done, in bytes. It can stop it by failing. */
@FunctionalInterface
public interface Progress {
    Progress NONE = (done, total) -> { };

    void at(long done, long total) throws IOException;
}
