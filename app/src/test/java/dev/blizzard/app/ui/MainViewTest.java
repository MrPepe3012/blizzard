package dev.blizzard.app.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.blizzard.app.AppSettings;
import dev.blizzard.app.ScreenshotsModel;
import dev.blizzard.app.TestImages;
import dev.blizzard.app.TestWorlds;
import dev.blizzard.app.background.TestAutostart;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Labeled;
import javafx.scene.control.ToggleButton;
import org.junit.jupiter.api.Test;

class MainViewTest extends ViewTest {
    private MainView main;

    private void show(String language) throws Exception {
        Texts texts = new Texts(Locale.of(language));
        FileWork files = new FileWork();
        main = open(() -> everything(new FoldersView(folders, texts, files), texts, files));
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

    /** From any section, and also if the window was hidden. */
    @Test
    void doesNotCloseWhileAWorldIsCopied() throws Exception {
        added("PvP", "26.3", FABRIC, "version:5023\n");
        folders.synchronize();
        TestWorlds.create(gameDir("PvP"), "Arena", 1_700_000_000_000L, 1000);
        show("es");
        press("nav-worlds");
        press("add");
        onScreen(() -> {
            ((ButtonBase) find("dialog").lookup(".target")).fire();
            return null;
        });
        AtomicInteger closed = new AtomicInteger();
        hub.locked(() -> {
            try {
                // It cannot end until this does.
                onScreen(() -> {
                    ((ButtonBase) find("confirm")).fire();
                    ((ButtonBase) find("nav-folders")).fire();
                    main.quit(closed::incrementAndGet);
                    return null;
                });
                settle();
                assertEquals(0, closed.get());
                assertTrue(onScreen(() -> find("dialog").lookupAll(".title").stream()
                        .anyMatch(title -> ((Labeled) title).getText().equals("Aún se están copiando mundos"))));
                assertTrue(onScreen(() -> ((ToggleButton) find("nav-worlds")).isSelected()));
                onScreen(() -> {
                    ((ButtonBase) find("confirm")).fire();
                    return null;
                });
                assertEquals(0, closed.get());
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            return null;
        });
        for (int i = 0; i < 200 && closed.get() == 0; i++) {
            Thread.sleep(50);
        }
        assertEquals(1, closed.get());
        onScreen(() -> {
            main.quit(closed::incrementAndGet);
            return null;
        });
        assertEquals(2, closed.get());
    }

    @Test
    void changesBetweenSections() throws Exception {
        samples();
        show("es");
        assertEquals("Carpetas", text("nav-folders"));
        assertEquals("Opciones", text("nav-options"));
        assertEquals("Packs", text("nav-packs"));
        assertEquals("Mundos", text("nav-worlds"));
        assertEquals("Servidores", text("nav-servers"));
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
