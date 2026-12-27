package dev.blizzard.hub;

import static dev.blizzard.hub.OptionsFile.parse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.blizzard.hub.OptionsMerge.Difference;
import java.util.List;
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

    /** Minecraft 1.13 replaced the key numbers with names, and upgrades the whole file at once. */
    @Test
    void newerStatesDoNotChangeTheKeysOfVersionsBefore1_13() {
        OptionsFile state = parse("version:5023\nmouseSensitivity:0.2\nkey_key.jump:key.keyboard.j\n"
                + "soundCategory_master:0.5\nrenderClouds:\"fancy\"\nfullscreen:true\n");
        OptionsFile current = parse("version:1343\nmouseSensitivity:0.5\nkey_key.jump:57\nsoundCategory_master:1.0\n"
                + "renderClouds:true\nfullscreenResolution:800x600\n");
        assertEquals(Map.of("version", "1343", "mouseSensitivity", "0.2", "key_key.jump", "57",
                "soundCategory_master", "0.5", "renderClouds", "true", "fullscreenResolution", "800x600"),
                OptionsMerge.apply(current, state, 1343).values());
    }

    @Test
    void statesFromBefore1_13DoNotChangeTheKeysOfNewerVersions() {
        OptionsFile state = parse("version:1343\nfov:0.5\nkey_key.jump:57\n");
        assertEquals(Map.of("version", "5023", "fov", "0.5", "key_key.jump", "key.keyboard.space"),
                OptionsMerge.apply(parse("version:5023\nfov:0.0\nkey_key.jump:key.keyboard.space\n"), state, GAME)
                        .values());
    }

    @Test
    void optionsWithoutVersionAreFromBefore1_13() {
        assertEquals(Map.of("fov", "0.5", "key_key.jump", "57"),
                OptionsMerge.apply(parse("fov:0.0\nkey_key.jump:57\n"),
                        parse("version:5023\nfov:0.5\ngamma:1.0\nkey_key.jump:key.keyboard.j\n"), 0).values());
    }

    @Test
    void versionsBefore1_13ShareEverything() {
        assertEquals("30", OptionsMerge.apply(parse("key_key.jump:57\n"),
                parse("version:1343\nkey_key.jump:30\n"), 0).values().get("key_key.jump"));
    }

    @Test
    void keysOfTheOtherFormatAreNotInherited() {
        assertEquals(Map.of("version", "1343", "fov", "0.0"), OptionsMerge.inheritKeys(
                parse("version:1343\nfov:0.0\n"), parse("version:5023\nkey_mod.zoom:key.keyboard.c\n")).values());
    }

    @Test
    void optionsThatAreNotSharedAreNotUnsavedChanges() {
        OptionsFile old = parse("version:1343\nfov:0.0\nkey_key.jump:57\nrenderClouds:true\n");
        OptionsFile recent = parse("version:5023\nfov:0.0\nkey_key.jump:key.keyboard.j\nrenderClouds:\"fast\"\n");
        assertFalse(OptionsMerge.differ(old, recent, Shared.OPTIONS));
        assertTrue(OptionsMerge.differ(parse("version:1343\nfov:0.7\n"), recent, Shared.OPTIONS));
    }

    /** An older version would not understand them and would use its defaults. */
    @Test
    void newerStateKeepsOptionsWhoseFormatChanged() {
        OptionsFile current = parse("version:2586\nrenderClouds:fast\nao:2\nfullscreenResolution:800x600@60:24\n"
                + "fov:0\nmainHand:\"right\"\n");
        OptionsFile state = parse("version:5023\nrenderClouds:\"false\"\nao:false\n"
                + "fullscreenResolution:{\"width\":800}\nfov:0.5\nmainHand:\"left\"\n");
        assertEquals(Map.of("version", "2586", "renderClouds", "fast", "ao", "2", "fullscreenResolution",
                "800x600@60:24", "fov", "0.5", "mainHand", "\"left\""),
                OptionsMerge.apply(current, state, 2586).values());
        assertFalse(OptionsMerge.differ(parse("version:2586\nrenderClouds:fast\nao:2\n"), state, Shared.OPTIONS));
    }

    @Test
    void differencesAreThoseOfThePlayer() {
        assertEquals(List.of(new Difference("fov", "0.0", "0.5"), new Difference("solo_a", "1", null),
                new Difference("solo_b", null, "2")), OptionsMerge.differences(
                parse("version:5023\nfov:0.0\ngamma:1.0\nsolo_a:1\nlastServer:x\n"),
                parse("version:5024\nsolo_b:2\ngamma:1.0\nfov:0.5\nlastServer:y\n")));
    }
}
