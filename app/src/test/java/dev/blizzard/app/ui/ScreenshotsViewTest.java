package dev.blizzard.app.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.blizzard.app.ScreenshotsModel;
import dev.blizzard.app.TestImages;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import javafx.scene.Node;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Labeled;
import javafx.scene.control.ListView;
import javafx.scene.image.ImageView;
import javafx.scene.input.Clipboard;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ScreenshotsViewTest extends ViewTest {
    private ScreenshotsView screenshots;
    private byte[] image;
    private LocalDate today = LocalDate.now();
    private final List<Path> explored = new ArrayList<>();

    @BeforeEach
    void drawImage() throws IOException {
        image = TestImages.png(640, 360);
    }

    private void show(String language) throws Exception {
        screenshots = open(() -> new ScreenshotsView(new ScreenshotsModel(hub, explored::add), new Texts(Locale.of(language), () -> today),
                new FileWork()));
        update();
    }

    @Override
    void update() throws Exception {
        screenshots.refresh().get();
        settle();
    }

    private Path shot(String folder, String name, LocalDateTime time) throws IOException {
        Path file = Files.createDirectories(hub.root().resolve("screenshots").resolve(folder)).resolve(name);
        Files.write(file, image);
        Files.setLastModifiedTime(file, FileTime.from(time.atZone(ZoneId.systemDefault()).toInstant()));
        return file;
    }

    /** Three of today, yesterday and another day, in two folders. */
    private void someShots() throws IOException {
        shot("PvP", "a.png", today.atTime(0, 1));
        shot("Survival", "b.png", today.minusDays(1).atTime(21, 10));
        shot("PvP", "c.png", LocalDate.of(2025, 12, 24).atTime(18, 5));
    }

    /** From left to right and from top to bottom. */
    private List<Node> tiles() {
        return view.lookupAll(".shot").stream().filter(Node::isVisible)
                .filter(tile -> tile.getParent().getParent().isVisible())
                .filter(tile -> tile.localToScene(tile.getBoundsInLocal())
                        .intersects(find("grid").localToScene(find("grid").getBoundsInLocal())))
                .filter(tile -> tile.localToScene(0, 1).getY() >= find("grid").localToScene(0, 0).getY())
                .sorted(Comparator.<Node>comparingDouble(tile -> tile.localToScene(0, 0).getY())
                        .thenComparing(tile -> tile.localToScene(0, 0).getX())).toList();
    }

    private List<String> shown() throws Exception {
        return onScreen(() -> tiles().stream().map(tile -> String.join("|", texts(((ScreenshotTile) tile).getGraphic())))
                .toList());
    }

    private static void await(Callable<Boolean> condition) throws Exception {
        long end = System.nanoTime() + 20_000_000_000L;
        while (!onScreen(condition)) {
            assertTrue(System.nanoTime() < end, "it has not happened");
            Thread.sleep(20);
        }
    }

    private static boolean hasImage(Node tile) {
        return ((ImageView) tile.lookup(".thumbnail")).getImage() != null;
    }

    @Test
    void showsTheLatestFirst() throws Exception {
        someShots();
        show("es");
        assertEquals(List.of("PvP|Hoy, 0:01", "Survival|Ayer, 21:10", "PvP|24 dic 2025, 18:05"), shown());
        await(() -> tiles().stream().allMatch(ScreenshotsViewTest::hasImage));
        screenshot("screenshots-es");
    }

    @Test
    void speaksEnglish() throws Exception {
        someShots();
        show("en");
        assertTrue(shown().get(1).startsWith("Survival|Yesterday, 9:10"), shown().get(1));
    }

    @Test
    void showsOneFolder() throws Exception {
        someShots();
        show("es");
        ComboBox<?> filter = (ComboBox<?>) find("filter");
        assertEquals(List.of("Todas las carpetas", "PvP", "Survival"),
                onScreen(() -> filter.getItems().stream().map(Object::toString).toList()));
        onScreen(() -> {
            filter.getSelectionModel().select(1);
            return null;
        });
        update();
        assertEquals(2, shown().size());
        // It stays when there are new ones, also from another folder.
        shot("Antes", "d.png", LocalDateTime.now());
        update();
        assertEquals(2, shown().size());
        assertEquals("PvP", onScreen(() -> filter.getValue().toString()));
    }

    @Test
    void onlyLoadsWhatIsOnTheScreen() throws Exception {
        LocalDateTime time = LocalDate.of(2026, 1, 1).atTime(12, 0);
        for (int i = 0; i < 2000; i++) {
            shot("PvP", i + ".png", time.minusMinutes(i));
        }
        show("es");
        int tiles = onScreen(() -> view.lookupAll(".shot").size());
        assertTrue(tiles > 5 && tiles < 60, tiles + " tiles");
        await(() -> tiles().stream().allMatch(ScreenshotsViewTest::hasImage));
        screenshot("screenshots-many-es");
    }

    @Test
    void aNewOneAppearsWithoutMovingTheList() throws Exception {
        LocalDateTime time = LocalDate.of(2026, 1, 1).atTime(12, 0);
        for (int i = 0; i < 300; i++) {
            shot("PvP", i + ".png", time.minusMinutes(i));
        }
        show("es");
        shot("PvP", "nueva.png", time.plusMinutes(1));
        update();
        assertEquals("PvP|1 ene 2026, 12:01", shown().getFirst());
        onScreen(() -> {
            ((ListView<?>) find("grid")).scrollTo(40);
            return null;
        });
        settle();
        List<String> before = shown();
        String first = before.getFirst();
        shot("PvP", "otra.png", time.plusMinutes(2));
        update();
        assertTrue(shown().subList(0, 3).contains(first), first + " is not in " + shown());
        // Nothing changes if there is nothing new.
        List<String> after = shown();
        update();
        assertEquals(after, shown());
    }

    @Test
    void aDamagedOneDoesNotStopTheOthers() throws Exception {
        someShots();
        Path damaged = shot("PvP", "rota.png", LocalDateTime.now());
        Files.write(damaged, ("\u0089PNG\r\n\u001a\n esto no es una imagen IEND").getBytes(StandardCharsets.ISO_8859_1));
        Files.setLastModifiedTime(damaged, FileTime.from(Instant.now()));
        show("es");
        await(() -> tiles().stream().skip(1).allMatch(ScreenshotsViewTest::hasImage));
        await(() -> texts(((ScreenshotTile) tiles().getFirst()).getGraphic()).contains("rota.png"));
        assertFalse(onScreen(() -> hasImage(tiles().getFirst())));
        screenshot("screenshots-damaged-es");
    }

    private void press(KeyCode key) throws Exception {
        onScreen(() -> {
            Node focused = view.getScene().getFocusOwner();
            focused.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", key, false, false, false, false));
            return null;
        });
        settle();
    }

    private void openFirst() throws Exception {
        onScreen(() -> {
            ((ScreenshotTile) tiles().getFirst()).requestFocus();
            return null;
        });
        press(KeyCode.ENTER);
    }

    private boolean isViewing() throws Exception {
        return onScreen(() -> view.lookup("#viewer") != null);
    }

    @Test
    void opensOneAndMovesWithTheArrows() throws Exception {
        someShots();
        show("es");
        openFirst();
        assertTrue(isViewing());
        assertEquals("PvP · Hoy, 0:01", text("viewed"));
        assertTrue(onScreen(() -> find("previous").isDisabled()));
        press(KeyCode.LEFT);
        assertEquals("PvP · Hoy, 0:01", text("viewed"));
        press(KeyCode.RIGHT);
        assertEquals("Survival · Ayer, 21:10", text("viewed"));
        // As large as fits, once it has been read again.
        await(() -> ((ImageView) find("image")).getImage() != null
                && ((ImageView) find("image")).getImage().getWidth() > Thumbnails.WIDTH);
        screenshot("screenshots-viewer-es");
        press("next");
        assertEquals("PvP · 24 dic 2025, 18:05", text("viewed"));
        assertTrue(onScreen(() -> find("next").isDisabled()));
        press(KeyCode.ESCAPE);
        assertFalse(isViewing());
        assertEquals("c.png", onScreen(() -> ((ScreenshotTile) view.getScene().getFocusOwner()).shown().file()
                .getFileName().toString()));
        press(KeyCode.LEFT);
        assertEquals("b.png", onScreen(() -> ((ScreenshotTile) view.getScene().getFocusOwner()).shown().file()
                .getFileName().toString()));
    }

    @Test
    void movesOnlyThroughTheChosenFolder() throws Exception {
        someShots();
        show("es");
        onScreen(() -> {
            ((ComboBox<?>) find("filter")).getSelectionModel().select(1);
            return null;
        });
        update();
        openFirst();
        press(KeyCode.RIGHT);
        assertEquals("PvP · 24 dic 2025, 18:05", text("viewed"));
    }

    @Test
    void copiesTheImageAndTheFile() throws Exception {
        someShots();
        show("es");
        openFirst();
        press("copy");
        await(() -> !((Labeled) find("notice")).getText().isEmpty());
        assertEquals("Copiada. Ya puede pegarla en un chat o en una carpeta.", text("notice"));
        assertEquals(640, onScreen(() -> Clipboard.getSystemClipboard().getImage().getWidth()));
        assertEquals(List.of(hub.root().resolve("screenshots/PvP/a.png").toFile()),
                onScreen(() -> Clipboard.getSystemClipboard().getFiles()));
        press("reveal");
        assertEquals(List.of(hub.root().resolve("screenshots/PvP/a.png")), explored);
    }

    @Test
    void deletesAndUndoes() throws Exception {
        someShots();
        show("es");
        openFirst();
        press(KeyCode.RIGHT);
        press("delete");
        update();
        assertEquals("PvP · 24 dic 2025, 18:05", text("viewed"));
        assertEquals("Se ha eliminado la captura.", text("notice"));
        assertFalse(Files.exists(hub.root().resolve("screenshots/Survival/b.png")));
        press("undo");
        update();
        assertEquals("Survival · Ayer, 21:10", text("viewed"));
        assertEquals("", text("notice"));
        press(KeyCode.ESCAPE);
        assertEquals(3, shown().size());
        // Without any left, there is nothing to view.
        openFirst();
        for (int i = 0; i < 3; i++) {
            press("delete");
            update();
        }
        assertFalse(isViewing());
        assertTrue(onScreen(() -> find("empty").isVisible()));
        press("undo");
        update();
        assertEquals(1, shown().size());
    }

    /** The app stays open for days. */
    @Test
    void knowsThatTheDayHasChanged() throws Exception {
        someShots();
        show("es");
        String date = shown().get(2);
        today = today.plusDays(1);
        update();
        assertEquals("PvP|Ayer, 0:01", shown().getFirst());
        assertFalse(shown().get(1).contains("Ayer"), shown().get(1));
        assertEquals(date, shown().get(2));
    }

    @Test
    void showsTheOthersAfterDeletingTheLastOneOfAFolder() throws Exception {
        someShots();
        show("es");
        onScreen(() -> {
            ((ComboBox<?>) find("filter")).getSelectionModel().select(2);
            return null;
        });
        update();
        openFirst();
        press("delete");
        update();
        assertFalse(isViewing());
        assertEquals("Todas las carpetas", onScreen(() -> ((ComboBox<?>) find("filter")).getValue().toString()));
        assertEquals(2, shown().size());
    }

    @Test
    void copiesOnlyTheFileOfADamagedOne() throws Exception {
        Path damaged = shot("PvP", "rota.png", LocalDateTime.now());
        Files.write(damaged, new byte[20]);
        show("es");
        openFirst();
        press("copy");
        await(() -> !((Labeled) find("notice")).getText().isEmpty());
        assertEquals("Copiada solo como archivo. Puede pegarla en una carpeta.", text("notice"));
        assertEquals(List.of(damaged.toFile()), onScreen(() -> Clipboard.getSystemClipboard().getFiles()));
        assertFalse(onScreen(() -> Clipboard.getSystemClipboard().hasImage()));
    }

    @Test
    void forgetsAnErrorOnceItIsSolved() throws Exception {
        someShots();
        // A folder where a file is expected cannot be read.
        Path album = Files.createDirectories(hub.root().resolve("screenshots/PvP/.blizzard.json"));
        show("es");
        assertTrue(text("notice").startsWith("Algo ha fallado"), text("notice"));
        Files.delete(album);
        update();
        assertEquals("", text("notice"));
        assertEquals(3, shown().size());
    }

    /** Deleted with the file explorer. */
    @Test
    void survivesOneThatIsGone() throws Exception {
        someShots();
        show("es");
        openFirst();
        Files.delete(hub.root().resolve("screenshots/PvP/a.png"));
        press("delete");
        update();
        assertEquals("Esta captura ya no está en la carpeta.", text("notice"));
        assertFalse(onScreen(() -> find("undo").isVisible()));
        assertEquals("Survival · Ayer, 21:10", text("viewed"));
        assertEquals(2, new ScreenshotsModel(hub).read().size());
    }

    /** A new one arrives while another one is being looked at. */
    @Test
    void keepsShowingTheSameOne() throws Exception {
        someShots();
        show("es");
        openFirst();
        shot("PvP", "nueva.png", today.atTime(0, 2));
        update();
        assertEquals("PvP · Hoy, 0:01", text("viewed"));
        press(KeyCode.LEFT);
        assertEquals("PvP · Hoy, 0:02", text("viewed"));
    }

    @Test
    void saysThatThereAreNone() throws Exception {
        show("es");
        assertEquals("Aún no hay capturas. Las que haga en Minecraft con F2 aparecerán aquí, si su carpeta está activada.",
                text("empty"));
        assertTrue(onScreen(() -> find("empty").isVisible()));
        someShots();
        update();
        assertFalse(onScreen(() -> find("empty").isVisible()));
        assertEquals(3, shown().size());
    }
}
