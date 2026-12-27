package dev.blizzard.test;

import dev.blizzard.hub.HubFolder;
import dev.blizzard.hub.InstanceRecord;
import dev.blizzard.hub.Instances;
import dev.blizzard.hub.Pack;
import dev.blizzard.hub.Packs;
import dev.blizzard.hub.Shared;
import dev.blizzard.hub.SyncChoices;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.client.gui.screens.packs.TransferableSelectionList;
import net.minecraft.network.chat.Component;

/** The resource packs, which arrive while the game is open. */
public class PackSyncTest implements FabricClientGameTest {
    private static final long WAIT_NS = 15_000_000_000L;

    private Client client;
    private Packs packs;

    @Override
    public void runTest(ClientGameTestContext context) {
        client = new Client(context);
        try {
            client.language("en_us");
            HubFolder hub = OptionsStatesTest.folder();
            packs = new Packs(hub);
            Path other = Files.createDirectories(hub.root().resolveSibling("other/.minecraft"));
            InstanceRecord instance = new Instances(hub).connect(other, 5023);

            client.open(game -> new PackSelectionScreen(game.getResourcePackRepository(), repository -> { },
                    game.getResourcePackDirectory(), Component.literal("Packs")));
            Path pack = pack(Files.createDirectories(other.resolve("resourcepacks")).resolve("Uno.zip"), "Uno");
            packs.sync(instance, () -> false);
            client.check("one from another instance is in the open screen", waitFor(() -> shows("Uno.zip")));
            Path here = client.get(game -> game.getResourcePackDirectory());
            client.check("without taking more space", Files.isSameFile(pack, here.resolve("Uno.zip")));
            client.context.takeScreenshot("packs");

            Path dragged = pack(hub.root().resolveSibling("Dos.zip"), "Dos");
            client.context.runOnClient(game -> game.gui.screen().onFilesDrop(List.of(dragged)));
            client.context.waitTicks(2);
            client.click("Yes");
            client.check("one that is dragged to the game is shared", waitFor(() -> common().contains("Dos.zip")));
            packs.sync(instance, () -> false);
            client.check("and reaches the other instance", Files.exists(other.resolve("resourcepacks/Dos.zip")));

            packs.delete(packs.list().get(0));
            client.context.waitTicks(100);
            client.check("the open game keeps one that is deleted elsewhere", Files.exists(here.resolve("Dos.zip")));
            client.check("which is not shared again: " + common(), common().equals(List.of("Uno.zip")));

            SyncChoices choices = new SyncChoices(hub);
            choices.turnOff(Set.of(Shared.PACKS));
            pack(here.resolve("Tres.zip"), "Tres");
            client.context.waitTicks(100);
            client.check("nothing leaves if packs are not shared: " + common(), common().equals(List.of("Uno.zip")));
            choices.turnOff(Set.of());
            client.check("until they are", waitFor(() -> common().contains("Tres.zip")));
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        client.finish();
    }

    private static Path pack(Path file, String description) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(file))) {
            zip.putNextEntry(new ZipEntry("pack.mcmeta"));
            zip.write(("{\"pack\":{\"description\":\"" + description + "\",\"min_format\":1,\"max_format\":999}}")
                    .getBytes(StandardCharsets.UTF_8));
        }
        return file;
    }

    private List<String> common() {
        try {
            return packs.list().stream().map(Pack::name).toList();
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private boolean shows(String name) {
        return client.get(game -> game.gui.screen().children().stream()
                .filter(TransferableSelectionList.class::isInstance).map(TransferableSelectionList.class::cast)
                .flatMap(list -> list.children().stream())
                .anyMatch(entry -> entry instanceof TransferableSelectionList.PackEntry pack
                        && pack.getPackId().equals("file/" + name)));
    }

    private boolean waitFor(BooleanSupplier condition) {
        long end = System.nanoTime() + WAIT_NS;
        while (System.nanoTime() < end) {
            if (condition.getAsBoolean()) {
                return true;
            }
            client.context.waitTicks(1);
        }
        return false;
    }
}
