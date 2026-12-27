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
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import javafx.scene.Node;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ListView;
import javafx.scene.image.ImageView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ScreenshotsViewTest extends ViewTest {
    private ScreenshotsView screenshots;
    private byte[] image;

    @BeforeEach
    void drawImage() throws IOException {
        image = TestImages.png(640, 360);
    }

    private void show(String language) throws Exception {
        screenshots = open(() -> new ScreenshotsView(new ScreenshotsModel(hub), new Texts(Locale.of(language)),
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
        LocalDate today = LocalDate.now();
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
