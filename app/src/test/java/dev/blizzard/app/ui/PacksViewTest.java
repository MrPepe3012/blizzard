package dev.blizzard.app.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.blizzard.app.PacksModel;
import dev.blizzard.app.TestImages;
import dev.blizzard.hub.Instances;
import dev.blizzard.hub.Pack;
import dev.blizzard.hub.Packs;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import org.junit.jupiter.api.Test;

class PacksViewTest extends ViewTest {
    private final List<Path> revealed = new ArrayList<>();
    private PacksView section;
    private Packs packs;

    private void show(String language) throws Exception {
        packs = new Packs(hub);
        section = open(() -> new PacksView(new PacksModel(hub, revealed::add), new Texts(Locale.of(language)),
                new FileWork()));
        update();
    }

    @Override
    void update() throws Exception {
        section.adding().get();
        section.refresh().get();
        // Something else may have been asked for meanwhile.
        section.refresh().get();
        settle();
    }

    static Path zip(Path file, String content, byte[] picture) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(file))) {
            zip.putNextEntry(new ZipEntry("pack.mcmeta"));
            zip.write(content.getBytes(StandardCharsets.UTF_8));
            if (picture != null) {
                zip.putNextEntry(new ZipEntry("pack.png"));
                zip.write(picture);
            }
        }
        return file;
    }

    private Path chosen(String name, byte[] picture) throws IOException {
        return zip(temp.resolve(name + ".zip"), name, picture);
    }

    private void add(String name, byte[] picture) throws IOException {
        new Packs(hub).add(chosen(name, picture));
    }

    /** Three packs, the first one active in two folders. */
    private void threePacks() throws IOException {
        add("Faithful 64x", TestImages.png(128, 128));
        add("Fresh Animations", null);
        add("Clásico", TestImages.png(64, 32));
        for (String name : List.of("PvP", "Survival", "Otra")) {
            Path gameDir = Files.createDirectories(temp.resolve(name).resolve(".minecraft"));
            Files.writeString(gameDir.resolve("options.txt"), "version:5023\nresourcePacks:[\"vanilla\""
                    + (name.equals("Otra") ? "" : ",\"file/Faithful 64x.zip\"") + "]\n");
            new Instances(hub).update(new Instances(hub).connect(gameDir, 5023), record -> record.loadOnStart = true);
        }
    }

    private List<Node> rows() {
        return ((PackRow) view.lookup(".entry")).getParent().getChildrenUnmodifiable();
    }

    private String texts(String styleClass) throws Exception {
        return onScreen(() -> view.lookup(".entry") == null ? "" : String.join("|", rows().stream()
                .map(row -> ((Label) row.lookup("." + styleClass)).getText()).toList()));
    }

    private void pressIn(int row, String styleClass) throws Exception {
        onScreen(() -> {
            ((Button) rows().get(row).lookup("." + styleClass)).fire();
            return null;
        });
        update();
    }

    private boolean hasPicture(int row) throws Exception {
        return onScreen(() -> ((ImageView) rows().get(row).lookup(".icon")).getImage() != null);
    }

    private void waitForPicture(int row) throws Exception {
        for (int i = 0; i < 200 && !hasPicture(row); i++) {
            Thread.sleep(20);
        }
        assertTrue(hasPicture(row));
    }

    private List<String> common() throws IOException {
        return packs.list().stream().map(Pack::name).toList();
    }

    @Test
    void listsThemWithTheirPicture() throws Exception {
        threePacks();
        add("Zeta dañado", new byte[] {1, 2, 3});
        add("Zeta enorme", TestImages.png(8000, 8000));
        show("es");
        assertEquals("Clásico|Faithful 64x|Fresh Animations|Zeta dañado|Zeta enorme", texts("name"));
        waitForPicture(0);
        waitForPicture(1);
        Thread.sleep(300);
        for (int i = 2; i < 5; i++) {
            assertFalse(hasPicture(i));
        }
        screenshot("packs-es");
    }

    @Test
    void aNewVersionHasItsOwnPicture() throws Exception {
        add("A", null);
        show("es");
        assertFalse(hasPicture(0));
        packs.delete(packs.list().get(0));
        add("A", TestImages.png(64, 64));
        update();
        waitForPicture(0);
    }

    @Test
    void saysWhereItIsActive() throws Exception {
        threePacks();
        show("es");
        String size = "[0-9]+(,[0-9])? KB";
        List<String> details = List.of(texts("detail").split("\\|"));
        assertTrue(details.get(0).matches(size + " · No está activo"), details.get(0));
        assertTrue(details.get(1).matches(size + " · Activo en PvP, Survival"), details.get(1));
        Files.writeString(temp.resolve("Otra/.minecraft/options.txt"), "resourcePacks:[\"Clásico.zip\"]\n");
        // One that cannot be read does not stop the rest.
        Files.delete(temp.resolve("PvP/.minecraft/options.txt"));
        Files.createDirectory(temp.resolve("PvP/.minecraft/options.txt"));
        update();
        details = List.of(texts("detail").split("\\|"));
        assertTrue(details.get(0).endsWith(" · Activo en Otra"), details.get(0));
        assertTrue(details.get(1).endsWith(" · Activo en Survival"), details.get(1));
    }

    @Test
    void addsByDroppingOrChoosing() throws Exception {
        show("es");
        assertTrue(text("empty").startsWith("Aún no hay resource packs"));
        screenshot("packs-empty-es");
        Path rar = Files.writeString(temp.resolve("Otro.rar"), "x");
        List<Path> files = List.of(chosen("A", null), rar, temp, chosen("B", null));
        onScreen(() -> {
            section.add(files);
            return null;
        });
        update();
        assertEquals("A|B", texts("name"));
        assertEquals("No son resource packs en .zip: Otro.rar, " + temp.getFileName(), text("notice"));
        assertTrue(Files.exists(files.get(0)));
        onScreen(() -> {
            section.add(List.of(chosen("C", null)));
            return null;
        });
        update();
        assertEquals("A|B|C", texts("name"));
        assertEquals("Se ha agregado «C».", text("notice"));
        onScreen(() -> {
            section.add(List.of(chosen("D", null), chosen("E", null)));
            return null;
        });
        update();
        assertEquals("Se han agregado 2 resource packs.", text("notice"));
    }

    @Test
    void warnsBeforeDeletingAnActiveOne() throws Exception {
        threePacks();
        show("es");
        pressIn(1, "delete");
        assertEquals(3, common().size());
        List<String> texts = onScreen(() -> texts(find("dialog")));
        assertTrue(texts.stream().anyMatch(text -> text.contains("PvP, Survival")), texts.toString());
        screenshot("delete-pack-es");
        press("cancel");
        assertEquals(3, common().size());
        pressIn(1, "delete");
        press("confirm");
        assertEquals(List.of("Clásico.zip", "Fresh Animations.zip"), common());
        assertEquals("Se ha eliminado «Faithful 64x».", text("notice"));
        press("undo");
        assertEquals("Clásico|Faithful 64x|Fresh Animations", texts("name"));
        // Nobody is using this one.
        pressIn(0, "delete");
        assertNull(onScreen(() -> view.lookup("#dialog")));
        assertEquals(2, common().size());
    }

    @Test
    void restoresADeletedOne() throws Exception {
        threePacks();
        show("es");
        pressIn(0, "delete");
        press("deleted");
        assertTrue(onScreen(() -> texts(find("dialog"))).contains("Clásico"));
        onScreen(() -> {
            ((Button) find("dialog").lookup(".restore")).fire();
            return null;
        });
        update();
        press("close");
        assertEquals(3, common().size());
    }

    @Test
    void showsItInTheFolder() throws Exception {
        threePacks();
        show("es");
        pressIn(0, "reveal");
        assertEquals(List.of(packs.list().get(0).file()), revealed);
        onScreen(() -> {
            rows().get(1).requestFocus();
            view.getScene().getFocusOwner().fireEvent(
                    new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.DELETE, false, false, false, false));
            return null;
        });
        update();
        assertNotNull(onScreen(() -> find("dialog")));
        press("cancel");
        Pack last = packs.list().get(2);
        packs.delete(last);
        pressIn(2, "reveal");
        assertEquals("Este resource pack ya no está.", text("notice"));
    }

    @Test
    void keepsWorkingWhileItCopies() throws Exception {
        threePacks();
        CountDownLatch end = new CountDownLatch(1);
        packs = new Packs(hub);
        PacksModel slow = new PacksModel(hub, revealed::add) {
            @Override
            public List<Path> add(List<Path> files) throws IOException {
                try {
                    assertTrue(end.await(20, TimeUnit.SECONDS));
                } catch (InterruptedException e) {
                    throw new IllegalStateException(e);
                }
                return super.add(files);
            }
        };
        section = open(() -> new PacksView(slow, new Texts(Locale.of("es")), new FileWork()));
        section.refresh().get();
        settle();
        onScreen(() -> {
            section.add(List.of(chosen("Grande", null)));
            return null;
        });
        assertEquals("Agregando…", text("notice"));
        onScreen(() -> {
            ((Button) rows().get(0).lookup(".delete")).fire();
            return null;
        });
        section.refresh().get();
        section.refresh().get();
        settle();
        assertEquals("Faithful 64x|Fresh Animations", texts("name"));
        end.countDown();
        update();
        assertEquals("Faithful 64x|Fresh Animations|Grande", texts("name"));
    }

    @Test
    void saysWhyItCannotAdd() throws Exception {
        show("es");
        section = open(() -> new PacksView(new PacksModel(hub, revealed::add) {
            @Override
            public List<Path> add(List<Path> files) throws IOException {
                throw new FileSystemException("No space left");
            }
        }, new Texts(Locale.of("es")), new FileWork()));
        onScreen(() -> {
            section.add(List.of(chosen("A", null)));
            return null;
        });
        update();
        assertTrue(text("notice").contains("No space left"), text("notice"));
    }

    @Test
    void speaksEnglish() throws Exception {
        threePacks();
        show("en");
        waitForPicture(0);
        assertTrue(texts("detail").contains("Active in PvP, Survival"));
        screenshot("packs-en");
    }
}
