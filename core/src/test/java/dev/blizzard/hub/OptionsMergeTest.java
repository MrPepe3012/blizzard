package dev.blizzard.hub;

import static dev.blizzard.hub.OptionsFile.parse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class OptionsMergeTest {
    private static final int GAME = 5023;

    @Test
    void stateReplacesValuesButKeepsUnknownModKeys() {
        OptionsFile result = OptionsMerge.apply(parse("version:5023\nfov:0.0\nkey_mod.zoom:key.keyboard.c\n"),
                parse("version:5023\nfov:0.5\nkey_key.jump:key.keyboard.space\n"), GAME);
        assertEquals("0.5", result.values().get("fov"));
        assertEquals("key.keyboard.c", result.values().get("key_mod.zoom"));
        assertEquals("key.keyboard.space", result.values().get("key_key.jump"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"startedCleanly", "lastServer", "resourcePacks", "incompatibleResourcePacks"})
    void instanceOnlyValuesAreNotApplied(String option) {
        OptionsFile state = parse("version:5023\nfov:0.5\n" + option + ":theirs\n");
        assertEquals("mine", OptionsMerge.apply(parse("version:5023\n" + option + ":mine\n"), state, GAME)
                .values().get(option));
        assertFalse(OptionsMerge.apply(parse("version:5023\n"), state, GAME).values().containsKey(option));
    }

    @Test
    void olderStateLetsTheGameUpgradeIt() {
        assertEquals(4000, OptionsMerge.apply(parse("version:5023\nfov:0.0\n"), parse("version:4000\nfov:0.5\n"),
                GAME).version());
    }

    @Test
    void newerStateOnlyChangesOptionsTheInstanceHas() {
        OptionsFile result = OptionsMerge.apply(parse("version:5023\nfov:0.0\n"),
                parse("version:6000\nfov:0.5\nnuevo:1\n"), GAME);
        assertEquals(Map.of("version", "5023", "fov", "0.5"), result.values());
    }

    @Test
    void savingInheritsOnlyMissingKeys() {
        OptionsFile result = OptionsMerge.inheritKeys(parse("fov:0.0\nkey_a:1\n"),
                parse("old:1\nkey_a:2\nkey_mod.zoom:3\n"));
        assertEquals(Map.of("fov", "0.0", "key_a", "1", "key_mod.zoom", "3"), result.values());
    }

    private static Map<String, String> applied(String current, String state) {
        return OptionsMerge.apply(OptionsFile.parse("version:5023\n" + current),
                OptionsFile.parse("version:5023\n" + state), 5023).values();
    }

    /** The game makes this option work with a resource pack, the only one that is applied. */
    @Test
    void highContrastBringsItsPack() {
        assertEquals("[\"file/a.zip\",\"high_contrast\"]", applied(
                "highContrast:false\nresourcePacks:[\"file/a.zip\"]\n",
                "highContrast:true\nresourcePacks:[\"file/b.zip\",\"high_contrast\"]\n").get("resourcePacks"));
        assertEquals("[\"high_contrast\"]", applied("", "highContrast:true\n").get("resourcePacks"));
    }

    @Test
    void highContrastTakesItsPackAway() {
        assertEquals("[\"file/a.zip\"]", applied(
                "highContrast:true\nresourcePacks:[\"high_contrast\",\"file/a.zip\"]\n",
                "highContrast:false\nresourcePacks:[\"file/b.zip\"]\n").get("resourcePacks"));
    }

    @Test
    void packsStayUntouchedWhenHighContrastAlreadyMatches() {
        String packs = "[ \"high_contrast\", \"file/a.zip\" ]";
        assertEquals(packs, applied("resourcePacks:" + packs + "\n", "highContrast:true\n").get("resourcePacks"));
        assertEquals("roto", applied("resourcePacks:roto\n", "highContrast:true\n").get("resourcePacks"));
    }

    @Test
    void missingResolutionMeansTheCurrentOne() {
        String current = "fullscreen:true\nfullscreenResolution:800x600@60:24\n";
        assertFalse(applied(current, "fullscreen:true\n").containsKey("fullscreenResolution"));
        assertEquals("800x600@60:24", applied(current, "fov:0.0\n").get("fullscreenResolution"));
    }
}
