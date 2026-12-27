package dev.blizzard.hub;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Two instances, A and B, that share a folder. */
class OptionsSyncTest {
    private static final int GAME = 5023;

    @TempDir
    private Path temp;
    private OptionsSync a;
    private OptionsSync b;

    @BeforeEach
    void setUp() throws IOException {
        write("a", "version:5023\nfov:0.0\nkey_mod.zoom:key.keyboard.c\nresourcePacks:[\"a\"]\n");
        write("b", "version:5023\nfov:0.0\nresourcePacks:[\"b\"]\n");
        a = connect("a");
        b = connect("b");
    }

    private OptionsSync connect(String instance) throws IOException {
        return OptionsSync.connect(new HubFolder(temp.resolve("hub")), temp.resolve(instance), GAME);
    }

    private void write(String instance, String options) throws IOException {
        Files.writeString(Files.createDirectories(temp.resolve(instance)).resolve("options.txt"), options);
    }

    private Map<String, String> options(String instance) throws IOException {
        return OptionsFile.parse(Files.readString(temp.resolve(instance).resolve("options.txt"))).values();
    }

    private void set(String instance, String name, String value) throws IOException {
        write(instance, Files.readString(temp.resolve(instance).resolve("options.txt"))
                .replaceFirst("(?m)^" + name + ":.*$", name + ":" + value));
    }

    private List<SavedState> automatic() throws IOException {
        return a.states().stream().filter(SavedState::automatic).toList();
    }

    @Test
    void otherInstanceStartsWithTheLatestSave() throws IOException {
        set("a", "fov", "0.5");
        SavedState save = a.save("nuevo");
        assertEquals(save, b.loadOnStart().orElseThrow());
        assertEquals("0.5", options("b").get("fov"));
        assertEquals("[\"b\"]", options("b").get("resourcePacks"));
        assertTrue(connect("b").loadOnStart().isEmpty());
    }

    @Test
    void theInstanceThatSavedDoesNotLoadItsOwnSave() throws IOException {
        a.save("nuevo");
        assertTrue(connect("a").loadOnStart().isEmpty());
    }

    @Test
    void nothingHappensBeforeTheFirstSave() throws IOException {
        assertTrue(b.loadOnStart().isEmpty());
        assertEquals("0.0", options("b").get("fov"));
    }

    @Test
    void unsavedChangesSurviveWithoutANewSave() throws IOException {
        a.save("nuevo");
        b.loadOnStart();
        set("b", "fov", "0.9");
        assertTrue(connect("b").loadOnStart().isEmpty());
        assertEquals("0.9", options("b").get("fov"));
    }

    @Test
    void unsavedChangesAreKeptBeforeLoading() throws IOException {
        a.save("uno");
        b.loadOnStart();
        set("b", "fov", "0.9");
        a.save("dos");
        int before = automatic().size();
        b.loadOnStart();
        assertEquals("0.0", options("b").get("fov"));
        assertEquals(before + 1, automatic().size());
        SavedState kept = automatic().get(0);
        assertEquals("dos", kept.name());
        b.load(kept);
        assertEquals("0.9", options("b").get("fov"));
    }

    @Test
    void loadingWithoutChangesAddsNoAutomaticState() throws IOException {
        SavedState one = a.save("uno");
        set("a", "fov", "0.5");
        a.save("dos");
        a.load(one);
        assertEquals("0.0", options("a").get("fov"));
        assertTrue(automatic().isEmpty());
    }

    /** The game only writes the keys that it knows, so those of missing mods disappear from the file. */
    @Test
    void keysDroppedByTheGameAreNotUnsavedChanges() throws IOException {
        a.save("uno");
        b.loadOnStart();
        write("b", "version:5023\nfov:0.0\nresourcePacks:[\"otro\"]\n");
        a.save("dos");
        int before = automatic().size();
        assertTrue(b.loadOnStart().isPresent());
        assertEquals(before, automatic().size());
    }

    @Test
    void unsavedChangesAreKeptWhenTheLastStateIsGone() throws IOException {
        SavedState one = a.save("uno");
        a.save("dos");
        a.load(one);
        Files.delete(temp.resolve("hub/options/" + one.id() + ".json"));
        a.load(a.states().get(0));
        assertEquals(1, automatic().size());
    }

    @Test
    void loadingAnOldStateSticks() throws IOException {
        SavedState one = a.save("uno");
        set("a", "fov", "0.5");
        a.save("dos");
        b.load(one);
        assertTrue(connect("b").loadOnStart().isEmpty());
        assertEquals("0.0", options("b").get("fov"));

        set("a", "fov", "1.0");
        a.save("tres");
        assertTrue(connect("b").loadOnStart().isPresent());
        assertEquals("1.0", options("b").get("fov"));
    }

    @Test
    void saveKeepsKeysOfModsMissingHere() throws IOException {
        a.save("con el mod");
        b.save("sin el mod");
        set("a", "key_mod.zoom", "key.keyboard.z");
        a.loadOnStart();
        assertEquals("key.keyboard.c", options("a").get("key_mod.zoom"));
    }

    @Test
    void freshInstanceWithoutOptionsGetsTheSave() throws IOException {
        a.save("nuevo");
        Files.createDirectories(temp.resolve("c"));
        connect("c").loadOnStart();
        assertEquals(Map.of("version", "5023", "fov", "0.0", "key_mod.zoom", "key.keyboard.c"), options("c"));
        assertTrue(automatic().isEmpty());
    }

    @Test
    void disabledInstanceDoesNotLoadOnStart() throws IOException {
        assertTrue(b.loadsOnStart());
        b.setLoadsOnStart(false);
        set("a", "fov", "0.5");
        a.save("nuevo");
        OptionsSync again = connect("b");
        assertFalse(again.loadsOnStart());
        assertTrue(again.loadOnStart().isEmpty());
        assertEquals("0.0", options("b").get("fov"));
    }

    @Test
    void aDamagedSaveDoesNotStopTheOthers() throws IOException {
        SavedState one = a.save("uno");
        SavedState damaged = a.save("dañado");
        Files.write(temp.resolve("hub/options/" + damaged.id() + ".txt"), new byte[] {(byte) 0xFF});
        set("a", "fov", "0.7");

        assertEquals(one, b.loadOnStart().orElseThrow());
        a.load(one);
        assertEquals("0.0", options("a").get("fov"));
        assertEquals("0.7", OptionsFile.parse(Files.readString(
                temp.resolve("hub/options/" + automatic().get(0).id() + ".txt"))).values().get("fov"));
        assertEquals("tres", a.save("tres").name());
    }

    /** The game writes no resolution when it uses the current one. */
    @Test
    void changingTheResolutionToTheCurrentOneIsAnUnsavedChange() throws IOException {
        write("a", "version:5023\nfullscreen:true\nfullscreenResolution:800x600@60:24\n");
        SavedState state = a.save("uno");
        write("a", "version:5023\nfullscreen:true\n");
        a.load(state);
        assertEquals(1, automatic().size());
        a.load(automatic().get(0));
        assertFalse(options("a").containsKey("fullscreenResolution"));
    }

    /** The app and the game may both have the same instance open. */
    @Test
    void anotherProgramsChangesSurviveASave() throws IOException {
        OptionsSync app = OptionsSync.open(new HubFolder(temp.resolve("hub")), temp.resolve("a")).orElseThrow();
        app.setLoadsOnStart(false);
        a.save("nuevo");
        assertFalse(a.loadsOnStart());
        assertFalse(connect("a").loadsOnStart());
    }

    @Test
    void unregisteredInstancesAreNotOpened() throws IOException {
        write("c", "version:5023\nfov:0.0\n");
        assertTrue(OptionsSync.open(new HubFolder(temp.resolve("hub")), temp.resolve("c")).isEmpty());
        assertFalse(Files.exists(temp.resolve("c/config")));
    }

    /** Before its first start there is no telling which version it has, so it takes the save on the second one. */
    @Test
    void anInstanceOfUnknownVersionWaitsForItsOptions() throws IOException {
        SavedState save = a.save("nuevo");
        Files.createDirectories(temp.resolve("c"));
        HubFolder hub = new HubFolder(temp.resolve("hub"));
        new Instances(hub).connect(temp.resolve("c"), 0);
        assertTrue(OptionsSync.open(hub, temp.resolve("c")).orElseThrow().loadOnStart().isEmpty());
        assertFalse(Files.exists(temp.resolve("c/options.txt")));

        write("c", "version:5023\nfov:0.9\n");
        assertEquals(save, OptionsSync.open(hub, temp.resolve("c")).orElseThrow().loadOnStart().orElseThrow());
        assertEquals("0.0", options("c").get("fov"));
    }

    @Test
    void aSettingThatCannotBeSavedDoesNotChange() throws IOException {
        Files.move(temp.resolve("hub"), temp.resolve("aside"));
        Files.writeString(temp.resolve("hub"), "");
        assertThrows(IOException.class, () -> a.setLoadsOnStart(false));
        assertTrue(a.loadsOnStart());
    }

    private HubFolder hub() {
        return new HubFolder(temp.resolve("hub"));
    }

    /** Before 1.13 the game wrote its options in the character set of Windows. */
    @Test
    void optionsThatAreNotInUtf8KeepTheirBytes() throws IOException {
        Path file = Files.createDirectories(temp.resolve("c")).resolve("options.txt");
        String options = "fov:0.9\nkey_key.jump:57\nresourcePacks:[\"\u00a7bPvP \u00f1\u0080.zip\"]\n";
        Files.write(file, options.getBytes(StandardCharsets.ISO_8859_1));
        new Instances(hub()).connect(temp.resolve("c"), 0);
        a.save("nuevo");

        OptionsSync c = OptionsSync.open(hub(), temp.resolve("c")).orElseThrow();
        assertTrue(c.loadOnStart().isPresent());
        assertEquals(options.replace("0.9", "0.0"), Files.readString(file, StandardCharsets.ISO_8859_1));
        c.load(automatic().get(0));
        assertEquals(options, Files.readString(file, StandardCharsets.ISO_8859_1));
    }

    /** Some modpacks come with a few options and no version. Loading only those would lose the rest. */
    @ParameterizedTest
    @ValueSource(strings = {"", "fov:0.9\n", "fov:0.9\nkey_key.jump:key.keyboard.j\n"})
    void optionsOfUnknownVersionWaitForTheGame(String options) throws IOException {
        SavedState save = a.save("nuevo");
        write("c", options);
        new Instances(hub()).connect(temp.resolve("c"), 0);
        OptionsSync c = OptionsSync.open(hub(), temp.resolve("c")).orElseThrow();
        assertFalse(c.isReadyFor(save));
        assertTrue(c.loadOnStart().isEmpty());
        assertFalse(c.hasTaken(save));
        assertEquals(options, Files.readString(temp.resolve("c/options.txt")));

        write("c", "version:5023\nfov:0.9\n");
        c = OptionsSync.open(hub(), temp.resolve("c")).orElseThrow();
        assertTrue(c.isReadyFor(save));
        assertTrue(c.loadOnStart().isPresent());
    }

    /** The mod knows the version of its game, whatever the file says. */
    @Test
    void theGameLoadsEverythingOverOptionsWithoutVersion() throws IOException {
        a.save("nuevo");
        write("c", "fov:0.9\n");
        assertTrue(connect("c").loadOnStart().isPresent());
        assertEquals("key.keyboard.c", options("c").get("key_mod.zoom"));
        assertEquals("5023", options("c").get("version"));
    }

    /** What the app does: it only knows where the instance is. */
    private OptionsSync app(String instance) throws IOException {
        return OptionsSync.peek(hub(), temp.resolve(instance)).orElseThrow();
    }

    private SavedState saveWithFov(String fov) throws IOException {
        set("a", "fov", fov);
        return a.save("fov " + fov);
    }

    @Test
    void aRequestedStateIsLoadedOnce() throws IOException {
        SavedState old = saveWithFov("0.1");
        saveWithFov("0.2");
        b.loadOnStart();
        app("b").requestLoad(old);
        assertEquals(old, app("b").pending().orElseThrow());
        assertEquals(old, connect("b").loadOnStart().orElseThrow());
        assertEquals("0.1", options("b").get("fov"));
        assertTrue(app("b").pending().isEmpty());
        assertTrue(connect("b").loadOnStart().isEmpty());
    }

    @Test
    void theLastRequestWins() throws IOException {
        SavedState one = saveWithFov("0.1");
        SavedState two = saveWithFov("0.2");
        saveWithFov("0.3");
        app("b").requestLoad(two);
        app("b").requestLoad(one);
        assertEquals(one, b.loadOnStart().orElseThrow());
        assertTrue(b.loadOnStart().isEmpty());
    }

    @Test
    void aLaterSaveReplacesARequest() throws IOException {
        SavedState old = saveWithFov("0.1");
        app("b").requestLoad(old);
        SavedState later = saveWithFov("0.3");
        assertTrue(app("b").pending().isEmpty());
        assertEquals(later, b.loadOnStart().orElseThrow());
        assertTrue(b.loadOnStart().isEmpty());
        assertEquals("0.3", options("b").get("fov"));
    }

    @Test
    void aRequestAlsoWorksIfTheInstanceIsNotSynchronized() throws IOException {
        SavedState old = saveWithFov("0.1");
        b.setLoadsOnStart(false);
        app("b").requestLoad(old);
        saveWithFov("0.3");
        assertEquals(old, connect("b").loadOnStart().orElseThrow());
        assertEquals("0.1", options("b").get("fov"));
        assertTrue(connect("b").loadOnStart().isEmpty());
    }

    @Test
    void aRequestedStateThatIsGoneIsIgnored() throws IOException {
        SavedState old = saveWithFov("0.1");
        SavedState latest = saveWithFov("0.2");
        app("b").requestLoad(old);
        new StateStore(hub()).delete(old);
        assertTrue(app("b").pending().isEmpty());
        assertEquals(latest, b.loadOnStart().orElseThrow());
    }

    @Test
    void aRequestWaitsForTheOptionsOfTheGame() throws IOException {
        SavedState old = saveWithFov("0.1");
        saveWithFov("0.2");
        Files.createDirectories(temp.resolve("c"));
        new Instances(hub()).connect(temp.resolve("c"), 0);
        app("c").requestLoad(old);
        assertTrue(OptionsSync.open(hub(), temp.resolve("c")).orElseThrow().loadOnStart().isEmpty());
        write("c", "version:5023\nfov:0.9\n");
        assertEquals(old, OptionsSync.open(hub(), temp.resolve("c")).orElseThrow().loadOnStart().orElseThrow());
    }

    /** The game is about to load the first one when the player asks for another. */
    @Test
    void aRequestMadeDuringALoadIsNotLost() throws IOException {
        SavedState one = saveWithFov("0.1");
        SavedState two = saveWithFov("0.2");
        app("b").requestLoad(one);
        assertEquals(one, b.pending().orElseThrow());
        app("b").requestLoad(two);
        b.load(one);
        assertEquals(two, b.pending().orElseThrow());
    }

    @Test
    void loadingByHandReplacesARequest() throws IOException {
        SavedState one = saveWithFov("0.1");
        SavedState two = saveWithFov("0.2");
        app("b").requestLoad(one);
        b.pending();
        b.load(two);
        assertTrue(b.pending().isEmpty());
    }

    @Test
    void namesTheOptionsThatWouldBeOmitted() throws IOException {
        write("a", "version:5023\nfov:0.5\nkey_key.jump:key.keyboard.j\nlastServer:x\n");
        SavedState state = a.save("nuevo");
        assertEquals(List.of(), app("b").omitted(state));
        write("c", "version:1343\nfov:0.0\nkey_key.jump:57\n");
        new Instances(hub()).connect(temp.resolve("c"), 1343);
        assertEquals(List.of("key_key.jump"), app("c").omitted(state));
    }

    private SyncChoices choices() {
        return new SyncChoices(new HubFolder(temp.resolve("hub")));
    }

    private String id(String instance) throws IOException {
        return new Instances(new HubFolder(temp.resolve("hub"))).find(temp.resolve(instance)).orElseThrow().id;
    }

    private static final String FOUR_PARTS = "version:5023\nfov:0.0\nlang:en_us\nkey_key.jump:key.keyboard.space\n"
            + "soundCategory_master:1.0\n";

    /** Changes one option of each part. */
    private void change(String instance, String fov, String lang, String jump, String master) throws IOException {
        set(instance, "fov", fov);
        set(instance, "lang", lang);
        set(instance, "key_key.jump", jump);
        set(instance, "soundCategory_master", master);
    }

    private String parts(String instance) throws IOException {
        Map<String, String> options = options(instance);
        return String.join(" ", options.get("fov"), options.get("lang"), options.get("key_key.jump"),
                options.get("soundCategory_master"));
    }

    private void fourParts(String... instances) throws IOException {
        for (String instance : instances) {
            write(instance, FOUR_PARTS);
        }
    }

    @Test
    void onlyTakesTheChosenParts() throws IOException {
        fourParts("a", "b", "c");
        choices().turnOff(Set.of(Shared.SOUND));
        choices().turnOff(id("b"), Set.of(Shared.VIDEO));
        change("a", "0.5", "es_es", "key.keyboard.j", "0.2");
        a.save("Uno");
        assertTrue(b.loadOnStart().isPresent());
        assertEquals("0.0 es_es key.keyboard.j 1.0", parts("b"));
        assertTrue(connect("c").loadOnStart().isPresent());
        assertEquals("0.5 es_es key.keyboard.j 1.0", parts("c"));
        // Nothing else of B is lost, so there is nothing to keep.
        List<SavedState> kept = automatic();
        change("b", "0.9", "es_es", "key.keyboard.j", "0.7");
        a.save("Dos");
        b.loadOnStart();
        assertEquals("0.9 es_es key.keyboard.j 0.7", parts("b"));
        assertEquals(kept, automatic());
    }

    @Test
    void doesNotSendThePartsThatItDoesNotShare() throws IOException {
        fourParts("a", "b", "c");
        choices().turnOff(id("b"), Set.of(Shared.VIDEO));
        set("a", "fov", "0.5");
        a.save("De A");
        b.loadOnStart();
        change("b", "0.9", "es_es", "key.keyboard.j", "0.2");
        SavedState fromB = b.save("De B");
        assertEquals("0.9", new StateStore(new HubFolder(temp.resolve("hub"))).read(fromB).values().get("fov"));
        // C has not had that of A yet.
        OptionsSync c = connect("c");
        c.loadOnStart();
        assertEquals("0.5 es_es key.keyboard.j 0.2", parts("c"));
        // A already had it, and has changed it since.
        set("a", "fov", "0.7");
        connect("a").loadOnStart();
        assertEquals("0.7 es_es key.keyboard.j 0.2", parts("a"));
        List<SavedState> kept = automatic();
        // C has everything, so loading something else keeps no copy.
        set("a", "fov", "0.8");
        a.save("Otra de A");
        c.loadOnStart();
        assertEquals("0.8 es_es key.keyboard.j 0.2", parts("c"));
        assertEquals(kept, automatic());
    }

    @Test
    void itsOwnStatesAreLoadedWhole() throws IOException {
        fourParts("a", "b");
        choices().turnOff(id("a"), Set.of(Shared.VIDEO));
        change("a", "0.5", "es_es", "key.keyboard.j", "0.2");
        SavedState old = a.save("Como estaba");
        change("a", "0.9", "fr_fr", "key.keyboard.k", "0.9");
        a.load(old);
        assertEquals("0.5 es_es key.keyboard.j 0.2", parts("a"));
        assertEquals(1, automatic().size());
        // What was not saved can be brought back, also whole.
        a.load(automatic().get(0));
        assertEquals("0.9 fr_fr key.keyboard.k 0.9", parts("a"));
    }

    @Test
    void usingAStateEverywhereSendsAllOfIt() throws IOException {
        fourParts("a", "b");
        choices().turnOff(id("a"), Set.of(Shared.VIDEO));
        set("a", "fov", "0.5");
        SavedState state = a.save("Uno");
        new StateStore(new HubFolder(temp.resolve("hub"))).useEverywhere(state);
        b.loadOnStart();
        assertEquals("0.5", options("b").get("fov"));
    }

    @Test
    void waitsForNothingIfItTakesNoOptions() throws IOException {
        choices().turnOff(id("b"), Shared.OPTIONS);
        set("a", "fov", "0.5");
        SavedState save = a.save("Uno");
        assertTrue(b.next().isEmpty());
        assertTrue(b.loadOnStart().isEmpty());
        assertEquals("0.0", options("b").get("fov"));
        assertTrue(b.loadsOnStart());
        b.requestLoad(save);
        a.save("Dos");
        assertEquals(save, b.pending().orElseThrow());
    }

    @Test
    void keepsItsOwnValuesAsTheyAreWithAnOlderState() throws IOException {
        // The game would upgrade the whole file, also what was already in its format.
        write("a", "version:4000\nfov:0.5\nmenuBackgroundBlurriness:0.5\nlang:es_es\n");
        write("b", "version:5023\nfov:0.0\nmenuBackgroundBlurriness:5\nlang:en_us\n");
        choices().turnOff(id("b"), Set.of(Shared.VIDEO));
        OptionsSync.connect(new HubFolder(temp.resolve("hub")), temp.resolve("a"), 4000).save("Viejo");
        b.loadOnStart();
        assertEquals(Map.of("version", "5023", "fov", "0.0", "menuBackgroundBlurriness", "5", "lang", "es_es"),
                options("b"));
    }
}
