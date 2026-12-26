package dev.blizzard.app.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import dev.blizzard.app.OptionsModel;
import java.util.Locale;
import org.junit.jupiter.api.Test;

class MainViewTest extends ViewTest {
    private MainView main;

    private void show(String language) throws Exception {
        Texts texts = new Texts(Locale.of(language));
        FileWork files = new FileWork();
        main = open(() -> new MainView(new FoldersView(folders, texts, files),
                new OptionsView(new OptionsModel(hub, folders), texts, files), folders, texts, files));
        update();
    }

    @Override
    void update() throws Exception {
        main.refresh().get();
        settle();
    }

    @Test
    void changesBetweenSections() throws Exception {
        samples();
        show("es");
        assertEquals("Carpetas", text("nav-folders"));
        assertEquals("Opciones", text("nav-options"));
        assertNotNull(onScreen(() -> view.lookup("#add")));
        screenshot("main-es");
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
