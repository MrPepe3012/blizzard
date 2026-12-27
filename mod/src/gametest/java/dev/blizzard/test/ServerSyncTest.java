package dev.blizzard.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.blizzard.hub.HubFolder;
import dev.blizzard.hub.Instances;
import dev.blizzard.hub.Server;
import dev.blizzard.hub.Servers;
import dev.blizzard.hub.Shared;
import dev.blizzard.hub.SyncChoices;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;

/** The list of servers, which other instances and the app also change. */
public class ServerSyncTest implements FabricClientGameTest {
    private Client client;
    private Servers servers;

    @Override
    public void runTest(ClientGameTestContext context) {
        client = new Client(context);
        try {
            client.language("en_us");
            HubFolder hub = OptionsStatesTest.folder();
            servers = new Servers(hub);
            servers.add(new Server("Uno", "uno.example", true, null));
            servers.add(new Server("Dos", "dos.example", null, null));

            openList();
            check("the servers of the others arrive", "uno.example dos.example", shown());
            client.check("with what they accept", client.get(game -> screen().getServers().get(0)
                    .getResourcePackStatus() == ServerData.ServerPackStatus.ENABLED));
            addsEditsAndDeletes();
            survivesChangesMeanwhile();
            hidesDirectConnections();
            savesFromAnotherThread();
            nothingIfTheyAreNotShared();
            opensWithoutTheFolder(hub.root());
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        client.finish();
    }

    private void check(String name, String expected, String actual) {
        client.check(name + ": " + actual, expected.equals(actual));
    }

    private void openList() {
        client.open(game -> new JoinMultiplayerScreen(null));
    }

    private JoinMultiplayerScreen screen() {
        return (JoinMultiplayerScreen) net.minecraft.client.Minecraft.getInstance().gui.screen();
    }

    /** What the player sees. */
    private String shown() {
        return client.get(game -> {
            List<String> addresses = new ArrayList<>();
            ServerList list = screen().getServers();
            for (int i = 0; i < list.size(); i++) {
                addresses.add(list.get(i).ip);
            }
            return String.join(" ", addresses);
        });
    }

    private String common() throws IOException {
        return String.join(" ", servers.list().stream().map(Server::address).toList());
    }

    private void type(String text) {
        client.context.getInput().typeChars(text);
        client.context.waitTicks(1);
    }

    /** Clicks on the name of a server, as the picture joins it or moves it. */
    private void select(int index) {
        client.click(client.get(game -> game.gui.screen().width) / 2 - 60, 33 + 4 + 36 * index + 18);
    }

    /** With the arrow over its picture. */
    private void moveUp(int index) {
        client.click(client.get(game -> game.gui.screen().width) / 2 - 305 / 2 + 2 + 8, 33 + 4 + 36 * index + 10);
        // Another click too soon would be a double click, which joins the server.
        client.context.waitTicks(10);
    }

    private void addsEditsAndDeletes() throws IOException {
        client.click("Add Server");
        type("Tres");
        client.press(InputConstants.KEY_TAB);
        type("tres.example");
        client.click("Done");
        check("adding one reaches the others", "uno.example dos.example tres.example", common());
        client.check("with its name", servers.list().get(2).name().equals("Tres"));

        select(2);
        client.click("Edit");
        type(" editado");
        client.click("Done");
        client.check("editing too: " + servers.list(), servers.list().stream()
                .anyMatch(server -> server.name().equals("Tres editado")));
        client.context.takeScreenshot("servers");

        moveUp(2);
        check("moving too", "uno.example tres.example dos.example", common());

        select(0);
        client.click("Delete");
        client.click("Delete");
        check("deleting too", "tres.example dos.example", common());
        client.check("and it can be restored", servers.deleted().size() == 1);
    }

    private void survivesChangesMeanwhile() throws IOException {
        servers.add(new Server("Cuatro", "cuatro.example", null, null));
        moveUp(1);
        check("a new one survives an old screen", "dos.example cuatro.example tres.example", common());
        check("which does not show it yet", "dos.example tres.example", shown());
        client.click("Refresh");
        check("until it is refreshed", "dos.example cuatro.example tres.example", shown());
        for (Server server : servers.list()) {
            servers.delete(server);
        }
        client.click("Refresh");
        check("several may be deleted elsewhere", "", shown());
        servers.add(new Server("Uno", "uno.example", null, null));
        client.click("Refresh");
        check("and one added", "uno.example", shown());
    }

    private void hidesDirectConnections() throws IOException {
        client.context.runOnClient(game -> {
            ServerList list = screen().getServers();
            list.add(new ServerData("Oculto", "oculto.example", ServerData.Type.OTHER), true);
            list.save();
        });
        check("direct connections are not shared", "uno.example", common());
        client.click("Refresh");
        client.check("but the instance keeps them",
                client.get(game -> screen().getServers().get("oculto.example") != null));
    }

    /** As when the player accepts the resource pack of a server while joining it. */
    private void savesFromAnotherThread() throws IOException {
        servers.add(new Server("Dos", "dos.example", null, null));
        client.context.runOnClient(game -> {
            ServerData data = new ServerData("Uno", "uno.example", ServerData.Type.OTHER);
            data.setResourcePackStatus(ServerData.ServerPackStatus.DISABLED);
            ServerList.saveSingleServer(data);
        });
        for (int i = 0; i < 100 && servers.list().get(0).acceptsPack() == null; i++) {
            client.context.waitTick();
        }
        client.check("an answer reaches the others", Boolean.FALSE.equals(servers.list().get(0).acceptsPack()));
        check("without losing any", "uno.example dos.example", common());
    }

    private void nothingIfTheyAreNotShared() throws IOException {
        SyncChoices choices = new SyncChoices(OptionsStatesTest.folder());
        String id = new Instances(OptionsStatesTest.folder())
                .find(FabricLoader.getInstance().getGameDir()).orElseThrow().id;
        choices.turnOff(id, Set.of(Shared.SERVERS));
        servers.add(new Server("Tres", "tres.example", null, null));
        client.click("Refresh");
        check("nothing arrives if servers are not shared", "uno.example dos.example", shown());
        select(0);
        client.click("Delete");
        client.click("Delete");
        check("and nothing leaves", "uno.example dos.example tres.example", common());
        choices.turnOff(id, Set.of());
        client.click("Refresh");
        client.check("turning it on again deletes nothing: " + shown(), shown().split(" ").length == 3);
    }

    private void opensWithoutTheFolder(Path root) throws IOException {
        Path aside = root.resolveSibling(root.getFileName() + "-aside");
        Files.move(root, aside);
        Files.createFile(root);
        client.click("Refresh");
        client.check("the list opens without the Blizzard folder", shown().split(" ").length == 3);
        select(0);
        client.click("Delete");
        client.click("Delete");
        client.check("and can be changed", shown().split(" ").length == 2);
        Files.delete(root);
        Files.move(aside, root);
        client.click("Refresh");
        client.check("what was done meanwhile counts", shown().split(" ").length == 2 && servers.list().size() == 2);
    }
}
