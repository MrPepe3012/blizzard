package dev.blizzard.app.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.blizzard.app.ServersModel;
import dev.blizzard.app.TestImages;
import dev.blizzard.hub.Server;
import dev.blizzard.hub.Servers;
import java.nio.file.Files;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ServersViewTest extends ViewTest {
    private ServersView section;
    private Servers servers;

    @BeforeEach
    void create() {
        servers = new Servers(hub);
    }

    private void show(String language) throws Exception {
        section = open(() -> new ServersView(new ServersModel(hub), new Texts(Locale.of(language)), new FileWork()));
        update();
    }

    @Override
    void update() throws Exception {
        section.refresh().get();
        // Something else may have been asked for meanwhile.
        section.refresh().get();
        settle();
    }

    private void add(String name, String address) throws Exception {
        servers.add(new Server(name, address, null, null));
    }

    private void three() throws Exception {
        servers.add(new Server("Hypixel", "mc.hypixel.net", null,
                Base64.getEncoder().encodeToString(TestImages.png(64, 64))));
        add("Mi servidor", "play.ejemplo.com");
        add("", "192.168.1.5:25570");
    }

    private List<Node> rows() {
        return ((ServerRow) view.lookup(".entry")).getParent().getChildrenUnmodifiable();
    }

    private List<String> addresses() throws Exception {
        return servers.list().stream().map(Server::address).toList();
    }

    private String shown() throws Exception {
        return onScreen(() -> view.lookup(".entry") == null ? "" : String.join(" ", rows().stream()
                .map(row -> ((Label) row.lookup(".address")).getText()).toList()));
    }

    private void pressIn(int row, String styleClass) throws Exception {
        onScreen(() -> {
            Button button = (Button) rows().get(row).lookup("." + styleClass);
            button.requestFocus();
            button.fire();
            return null;
        });
        update();
    }

    private void focus(int row) throws Exception {
        onScreen(() -> {
            rows().get(row).requestFocus();
            return null;
        });
    }

    private int focused() throws Exception {
        return onScreen(() -> {
            List<Node> rows = rows();
            for (int i = 0; i < rows.size(); i++) {
                if (rows.get(i).isFocusWithin()) {
                    return i;
                }
            }
            return -1;
        });
    }

    private void key(KeyCode key, boolean alt) throws Exception {
        onScreen(() -> {
            view.getScene().getFocusOwner().fireEvent(
                    new KeyEvent(KeyEvent.KEY_PRESSED, "", "", key, false, false, alt, false));
            return null;
        });
        update();
    }

    private void fill(String name, String address) throws Exception {
        onScreen(() -> {
            ((TextField) find("serverName")).setText(name);
            ((TextField) find("serverAddress")).setText(address);
            return null;
        });
    }

    @Test
    void addsEditsMovesAndDeletes() throws Exception {
        three();
        show("es");
        screenshot("servers-es");
        press("add");
        fill("Nuevo", " nuevo.ejemplo.com ");
        screenshot("server-dialog-es");
        press("confirm");
        assertEquals("nuevo.ejemplo.com", addresses().get(3));
        assertEquals("mc.hypixel.net play.ejemplo.com 192.168.1.5:25570 nuevo.ejemplo.com", shown());

        pressIn(1, "edit");
        assertEquals("Mi servidor", onScreen(() -> ((TextField) find("serverName")).getText()));
        fill("Otro nombre", "play.ejemplo.com");
        onScreen(() -> {
            ((ComboBox<?>) find("acceptsPack")).getSelectionModel().select(1);
            return null;
        });
        press("confirm");
        assertEquals(new Server("Otro nombre", "play.ejemplo.com", true, null), servers.list().get(1));
        assertEquals(1, focused());

        pressIn(1, "up");
        assertEquals("play.ejemplo.com mc.hypixel.net 192.168.1.5:25570 nuevo.ejemplo.com", shown());
        assertEquals(0, focused());
        assertTrue(onScreen(() -> rows().get(0).lookup(".up").isDisabled()));
        assertTrue(onScreen(() -> rows().get(3).lookup(".down").isDisabled()));
        pressIn(3, "delete");
        assertEquals("play.ejemplo.com mc.hypixel.net 192.168.1.5:25570", shown());
        assertEquals("Se ha eliminado «Nuevo».", text("notice"));
        assertTrue(servers.list().get(1).icon().length() > 100);
    }

    @Test
    void worksWithTheKeyboard() throws Exception {
        three();
        show("es");
        focus(0);
        key(KeyCode.DOWN, false);
        assertEquals(1, focused());
        key(KeyCode.DOWN, true);
        assertEquals("mc.hypixel.net 192.168.1.5:25570 play.ejemplo.com", shown());
        assertEquals(2, focused());
        key(KeyCode.DOWN, true);
        key(KeyCode.UP, true);
        assertEquals(1, focused());
        key(KeyCode.ENTER, false);
        assertEquals("play.ejemplo.com", onScreen(() -> ((TextField) find("serverAddress")).getText()));
        key(KeyCode.ESCAPE, false);
        assertNull(onScreen(() -> view.lookup("#dialog")));
        assertEquals(1, focused());
        key(KeyCode.DELETE, false);
        assertEquals("mc.hypixel.net 192.168.1.5:25570", shown());
        assertEquals(1, focused());
        key(KeyCode.UP, false);
        assertEquals(0, focused());
    }

    @Test
    void undoesAndRestores() throws Exception {
        three();
        show("es");
        pressIn(0, "delete");
        press("undo");
        assertEquals("mc.hypixel.net play.ejemplo.com 192.168.1.5:25570", shown());
        assertEquals("", text("notice"));

        pressIn(0, "delete");
        pressIn(0, "delete");
        press("deleted");
        List<String> texts = onScreen(() -> texts(find("dialog")));
        assertTrue(texts.contains("Mi servidor") && texts.contains("Hypixel"), texts.toString());
        screenshot("deleted-servers-es");
        onScreen(() -> {
            ((Button) find("dialog").lookup(".restore")).fire();
            return null;
        });
        update();
        assertEquals("192.168.1.5:25570 play.ejemplo.com", shown());
        assertFalse(onScreen(() -> texts(find("dialog"))).contains("Mi servidor"));
        press("close");
        assertEquals(1, servers.deleted().size());
    }

    @Test
    void pressingTwiceDeletesOnlyOne() throws Exception {
        three();
        show("es");
        onScreen(() -> {
            Button delete = (Button) rows().get(0).lookup(".delete");
            delete.fire();
            delete.fire();
            return null;
        });
        update();
        assertEquals("play.ejemplo.com 192.168.1.5:25570", shown());
        assertEquals("Se ha eliminado «Hypixel».", text("notice"));
    }

    @Test
    void restoresSeveralInARow() throws Exception {
        three();
        show("es");
        pressIn(0, "delete");
        pressIn(0, "delete");
        press("deleted");
        onScreen(() -> {
            for (int i = 0; i < 2; i++) {
                ((Button) find("dialog").lookup(".restore")).fire();
            }
            return null;
        });
        update();
        assertEquals(3, servers.list().size());
        assertEquals("No hay nada eliminado.", text("none"));
    }

    @Test
    void refusesAnEmptyAddress() throws Exception {
        three();
        show("es");
        press("add");
        for (String address : List.of("", "  ", "a b")) {
            fill("x", address);
            assertTrue(onScreen(() -> find("confirm").isDisabled()), address);
        }
        fill("x", "MC.hypixel.net:25565");
        assertFalse(onScreen(() -> find("confirm").isDisabled()));
        assertEquals("Ya está en la lista: Hypixel", text("known"));
        fill("", "nuevo.ejemplo.com");
        assertEquals("", text("known"));
        press("confirm");
        assertEquals("nuevo.ejemplo.com", servers.list().get(3).name());
        // Its own address is not another one.
        pressIn(0, "edit");
        assertEquals("", text("known"));
    }

    @Test
    void showsNamesAsTheyAre() throws Exception {
        add("§aVerde §lgrande", "a.example");
        add("Nombre muy largo ".repeat(20).strip(), "b.example");
        show("es");
        Label green = onScreen(() -> (Label) rows().get(0).lookup(".name"));
        assertEquals("Verde grande", green.getText());
        Label large = onScreen(() -> (Label) rows().get(1).lookup(".name"));
        assertEquals(large.getText(), large.getTooltip().getText());
        assertTrue(onScreen(() -> rows().get(1).lookup(".delete").localToScene(
                rows().get(1).lookup(".delete").getBoundsInLocal()).getMaxX()) <= WIDTH);
        pressIn(0, "edit");
        assertEquals("§aVerde §lgrande", onScreen(() -> ((TextField) find("serverName")).getText()));
    }

    @Test
    void keepsTheSelection() throws Exception {
        three();
        show("es");
        focus(1);
        servers.move(servers.list().get(1), -1);
        add("Nuevo", "nuevo.example");
        update();
        assertEquals(0, focused());

        // What is edited is the server, wherever it is now.
        pressIn(0, "edit");
        servers.move(servers.list().get(0), 2);
        update();
        fill("Editado", "play.ejemplo.com");
        press("confirm");
        assertEquals("Editado", servers.list().get(2).name());

        pressIn(0, "edit");
        servers.delete(servers.list().get(0));
        press("confirm");
        assertEquals("Este servidor ya no está en la lista.", text("notice"));
    }

    @Test
    void survivesDamagedIcons() throws Exception {
        servers.add(new Server("a", "a", null, "esto no es una imagen"));
        servers.add(new Server("b", "b", null, Base64.getEncoder().encodeToString(new byte[] {1, 2, 3})));
        // Old versions write them in lines.
        servers.add(new Server("c", "c", null, Base64.getMimeEncoder().encodeToString(TestImages.png(64, 64))));
        show("es");
        assertEquals(List.of(false, false, true), onScreen(() -> rows().stream()
                .map(row -> ((ImageView) row.lookup(".icon")).getImage() != null).toList()));
    }

    @Test
    void saysWhenThereAreNone() throws Exception {
        show("es");
        assertTrue(text("empty").startsWith("Aún no hay servidores"));
        screenshot("servers-empty-es");
        press("deleted");
        assertEquals("No hay nada eliminado.", text("none"));
        press("close");
        add("a", "a");
        update();
        assertFalse(onScreen(() -> find("empty").isVisible()));
    }

    @Test
    void speaksEnglish() throws Exception {
        three();
        show("en");
        assertEquals("Delete", onScreen(() -> ((Button) rows().get(0).lookup(".delete")).getText()));
        screenshot("servers-en");
    }

    @Test
    void saysWhatFails() throws Exception {
        Files.createDirectories(hub.root().resolve("servers/servers.dat"));
        show("es");
        assertTrue(text("notice").startsWith("Algo ha fallado"), text("notice"));
        Files.delete(hub.root().resolve("servers/servers.dat"));
        update();
        assertEquals("", text("notice"));
    }
}
