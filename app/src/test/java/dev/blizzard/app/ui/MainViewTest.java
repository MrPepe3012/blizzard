package dev.blizzard.app.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.blizzard.app.AppSettings;
import dev.blizzard.app.OptionsModel;
import dev.blizzard.app.ScreenshotsModel;
import dev.blizzard.app.TestImages;
import dev.blizzard.app.background.TestAutostart;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javafx.scene.control.CheckBox;
import org.junit.jupiter.api.Test;

class MainViewTest extends ViewTest {
    private MainView main;

    private void show(String language) throws Exception {
        Texts texts = new Texts(Locale.of(language));
        FileWork files = new FileWork();
        main = open(() -> new MainView(new FoldersView(folders, texts, files),
                new OptionsView(new OptionsModel(hub, folders), texts, files),
                new ScreenshotsView(new ScreenshotsModel(hub), texts, files), folders, texts, files));
        update();
    }

    @Override
    void update() throws Exception {
        // The second time also waits for the options of the selected state.
        for (int i = 0; i < 2; i++) {
            main.refresh().get();
            settle();
        }
    }

    @Test
    void canStartWithWindows() throws Exception {
        samples();
        show("es");
        AppSettings settings = new AppSettings(temp.resolve("app.json"));
        List<String> changes = new ArrayList<>();
        onScreen(() -> {
            main.addStartOption(TestAutostart.create(settings, changes::add));
            return null;
        });
        settle();
        assertTrue(onScreen(() -> ((CheckBox) find("start")).isSelected()));
        screenshot("main-start-es");
        press("start");
        assertFalse(settings.get("startWithWindows", true));
        assertEquals(1, changes.size());
    }

    /** Copies from another disk take long. */
    @Test
    void collectingDoesNotStopTheRest() throws Exception {
        samples();
        Path taken = Files.createDirectories(gameDir("PvP 26.3").resolve("screenshots"));
        show("es");
        long time = hub.locked(() -> {
            // It has to wait until this ends.
            for (int i = 0; i < 120; i++) {
                Files.write(taken.resolve(i + ".png"), TestImages.png(2, 1 + i));
            }
            long start = System.nanoTime();
            try {
                onScreen(main::refresh);
                Thread.sleep(500);
                update();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            return System.nanoTime() - start;
        });
        assertTrue(time < 3_000_000_000L, time / 1_000_000 + " ms");
        // Then it goes on until there are no more.
        long end = System.nanoTime() + 20_000_000_000L;
        while (new ScreenshotsModel(hub).read().size() < 120) {
            assertTrue(System.nanoTime() < end, "they are not collected");
            Thread.sleep(50);
        }
        // And begins again for the next one.
        Files.write(taken.resolve("nueva.png"), TestImages.png(3, 3));
        while (new ScreenshotsModel(hub).read().size() < 121) {
            assertTrue(System.nanoTime() < end, "the last one is not collected");
            update();
        }
    }

    @Test
    void changesBetweenSections() throws Exception {
        samples();
        show("es");
        assertEquals("Carpetas", text("nav-folders"));
        assertEquals("Opciones", text("nav-options"));
        assertNotNull(onScreen(() -> view.lookup("#add")));
        screenshot("main-es");
        assertNull(onScreen(() -> view.lookup("#start")));
        press("nav-options");
        assertNull(onScreen(() -> view.lookup("#add")));
        assertEquals("Mis controles", text("name"));
        press("nav-options");
        assertFalse(onScreen(() -> view.lookup("#name") == null));
        screenshot("main-options-es");
        press("nav-folders");
        assertNotNull(onScreen(() -> view.lookup("#add")));
    }
}
