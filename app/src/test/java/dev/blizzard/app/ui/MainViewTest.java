package dev.blizzard.app.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.blizzard.app.AppSettings;
import dev.blizzard.app.OptionsModel;
import dev.blizzard.app.ScreenshotsModel;
import dev.blizzard.app.background.TestAutostart;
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
