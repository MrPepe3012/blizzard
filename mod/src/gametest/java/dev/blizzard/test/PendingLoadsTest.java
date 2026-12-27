package dev.blizzard.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.blizzard.hub.OptionsSync;
import dev.blizzard.hub.SavedState;
import dev.blizzard.hub.Screenshots;
import dev.blizzard.hub.Shared;
import dev.blizzard.hub.StateStore;
import dev.blizzard.hub.SyncChoices;
import dev.blizzard.options.OptionsHub;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;

/** Loading what the app asks for while the game is open. */
public class PendingLoadsTest implements FabricClientGameTest {
    private static final long WAIT_NS = TimeUnit.SECONDS.toNanos(5);
    private static final long RELOAD_NS = TimeUnit.SECONDS.toNanos(60);

    private Client client;
    private SavedState jumpJ;
    private SavedState jumpSpace;

    @Override
    public void runTest(ClientGameTestContext context) {
        client = new Client(context);
        try {
            client.language("en_us");
            jumpJ = save(InputConstants.KEY_J, 90);
            jumpSpace = save(InputConstants.KEY_SPACE, 70);

            request(jumpJ);
            client.check("the title screen takes it", waitFor("key.keyboard.j", 90));
            context.waitTicks(10);
            context.takeScreenshot("pending-title");
            client.check("only once", app().pending().isEmpty());

            refreshesTheOpenScreen();
            waitsForAKey();
            waitsForResourcePacks();
            ignoresDamagedStates();
            collectsScreenshots();
            leavesWhatIsNotShared();
            try (TestSingleplayerContext world = context.worldBuilder().create()) {
                request(jumpSpace);
                client.check("a world takes it", waitFor("key.keyboard.space", 70));
                client.check("and stays open: " + client.screen(), client.get(game -> game.level != null));
                context.takeScreenshot("pending-world");
            }
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        client.finish();
    }

    private SavedState save(int jump, int fov) throws IOException {
        client.context.runOnClient(game -> {
            game.options.keyJump.setKey(InputConstants.Type.KEYBOARD.getOrCreate(jump));
            game.options.fov().set(fov);
            game.options.save();
        });
        return OptionsHub.sync().orElseThrow().save("Salto " + jump);
    }

    /** The app only knows where the instance is. */
    private static OptionsSync app() throws IOException {
        return OptionsSync.peek(OptionsStatesTest.folder(), FabricLoader.getInstance().getGameDir()).orElseThrow();
    }

    private static void request(SavedState state) throws IOException {
        app().requestLoad(state);
    }

    private boolean has(String jump, int fov) {
        return client.get(game -> game.options.keyJump.saveString().equals(jump) && game.options.fov().get() == fov);
    }

    private boolean waitFor(String jump, int fov) {
        long end = System.nanoTime() + WAIT_NS;
        while (System.nanoTime() < end && !has(jump, fov)) {
            client.context.waitTicks(1);
        }
        return has(jump, fov);
    }

    private void waitInVain() {
        long end = System.nanoTime() + WAIT_NS;
        while (System.nanoTime() < end) {
            client.context.waitTicks(1);
        }
    }

    private void refreshesTheOpenScreen() throws IOException {
        client.open(game -> new KeyBindsScreen(null, game.options));
        request(jumpSpace);
        client.check("the key screen takes it", waitFor("key.keyboard.space", 70));
        client.context.waitTicks(2);
        client.check("and stays open: " + client.screen(), client.screen().equals("KeyBindsScreen"));
        client.check("with the new key", client.widgets().stream()
                .anyMatch(widget -> widget.getMessage().getString().equals("Space")));
        client.check("and not the old one", client.widgets().stream()
                .noneMatch(widget -> widget.getMessage().getString().equals("J")));
    }

    /** The key that the player is about to press must go to the action that they chose. */
    private void waitsForAKey() throws IOException {
        client.context.runOnClient(game ->
                ((KeyBindsScreen) game.gui.screen()).selectedKey = game.options.keyShift);
        request(jumpJ);
        waitInVain();
        client.check("it waits while a key is being chosen", has("key.keyboard.space", 70));
        client.press(InputConstants.KEY_K);
        client.check("and then goes on", waitFor("key.keyboard.j", 90));
        StateStore states = new StateStore(OptionsStatesTest.folder());
        SavedState before = states.list().stream().filter(SavedState::automatic).findFirst().orElseThrow();
        client.check("after keeping the chosen key in the automatic state", "key.keyboard.k"
                .equals(states.read(before).values().get("key_key.sneak")));
        client.open(game -> null);
    }

    private void waitsForResourcePacks() throws IOException {
        client.context.runOnClient(game -> game.reloadResourcePacks());
        request(jumpSpace);
        // How long it takes depends on the computer.
        long end = System.nanoTime() + RELOAD_NS;
        boolean early = false;
        while (System.nanoTime() < end && client.get(game -> game.gui.overlay() != null)) {
            early |= client.get(game -> game.gui.overlay() != null && game.options.fov().get() == 70);
            client.context.waitTicks(1);
        }
        client.check("it waits while the packs are reloaded", !early);
        client.check("and takes it later", waitFor("key.keyboard.space", 70));
    }

    /** Those that the player takes, and not those of this test, which have other names. */
    private static long taken() throws IOException {
        return new Screenshots(OptionsStatesTest.folder()).list().stream()
                .filter(shot -> shot.file().getFileName().toString().startsWith("20")).count();
    }

    private void collectsScreenshots() throws IOException {
        client.press(InputConstants.KEY_F2);
        long end = System.nanoTime() + 2 * WAIT_NS;
        while (System.nanoTime() < end && taken() == 0) {
            client.context.waitTicks(1);
        }
        client.check("a screenshot is collected", taken() == 1);
        OptionsHub.sync().orElseThrow().setLoadsOnStart(false);
        client.press(InputConstants.KEY_F2);
        waitInVain();
        client.check("but not if the instance is off", taken() == 1);
        OptionsHub.sync().orElseThrow().setLoadsOnStart(true);
        waitInVain();
        client.check("until it is on again", taken() == 2);
    }

    private void leavesWhatIsNotShared() throws IOException {
        SyncChoices choices = new SyncChoices(OptionsStatesTest.folder());
        choices.turnOff(Set.of(Shared.VIDEO));
        Path other = Files.createDirectories(OptionsStatesTest.folder().root().resolveSibling("fov/.minecraft"));
        Files.writeString(other.resolve("options.txt"), "version:5023\nfov:1.0\nkey_key.jump:key.keyboard.k\n");
        request(OptionsSync.connect(OptionsStatesTest.folder(), other, 5023).save("Otra"));
        client.check("only what is shared changes", waitFor("key.keyboard.k", 70));
        choices.turnOff(Set.of());
    }

    private void ignoresDamagedStates() throws IOException {
        request(jumpJ);
        Files.write(OptionsStatesTest.folder().root().resolve("options/" + jumpJ.id() + ".txt"), new byte[] {-1});
        waitInVain();
        client.check("a damaged state changes nothing", has("key.keyboard.space", 70));
        client.check("and is not in the list", new StateStore(OptionsStatesTest.folder()).find(jumpJ.id()).isEmpty());
    }
}
