package dev.blizzard.app.prism;

import dev.blizzard.hub.HubFolder;
import java.util.function.BooleanSupplier;

/** Hooks that do not depend on whether Prism Launcher is open on this computer. */
public final class TestHooks {
    private TestHooks() {
    }

    public static LaunchHook create(PrismFolder prism, HubFolder hub, BooleanSupplier prismOpen) {
        return new LaunchHook(prism, hub, "C:\\Blizzard\\Blizzard Sync.exe", prismOpen);
    }
}
