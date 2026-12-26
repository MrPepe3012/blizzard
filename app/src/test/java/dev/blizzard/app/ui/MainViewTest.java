package dev.blizzard.app.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import dev.blizzard.app.InstancesModel;
import dev.blizzard.app.OptionsModel;
import dev.blizzard.hub.OptionsSync;
import java.util.Locale;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class MainViewTest extends ViewTest {
    private MainView main;

    private void show(String language) throws Exception {
        Texts texts = new Texts(Locale.of(language));
        InstancesModel instances = instances(Optional.of(prism));
        FileWork files = new FileWork();
        main = open(() -> new MainView(new InstancesView(instances, texts, files),
                new OptionsView(new OptionsModel(hub, instances), texts, files), texts));
        update();
    }

    @Override
    void update() throws Exception {
        main.refresh().get();
        onScreen(() -> null);
    }

    @Test
    void changesBetweenSections() throws Exception {
        samples();
        show("es");
        assertEquals("Instancias", text("nav-instances"));
        assertEquals("Opciones", text("nav-options"));
        assertNotNull(onScreen(() -> view.lookup("#connection")));
        screenshot("main-es");
        press("nav-options");
        assertNull(onScreen(() -> view.lookup("#connection")));
        assertEquals("Mis controles", text("name"));
        press("nav-options");
        assertFalse(onScreen(() -> view.lookup("#name") == null));
        screenshot("main-options-es");
        press("nav-instances");
        assertNotNull(onScreen(() -> view.lookup("#connection")));
    }

    @Test
    void instancesShowWhatWasAskedOfThem() throws Exception {
        samples();
        show("es");
        var skyblock = prism.root().resolve("instances/Skyblock/minecraft");
        OptionsSync sync = OptionsSync.connect(hub, skyblock, 0);
        sync.setLoadsOnStart(false);
        sync.requestLoad(new dev.blizzard.hub.StateStore(hub).latestSave().orElseThrow());
        update();
        assertEquals("Al abrirla: «Mis controles»", onScreen(() -> texts(view.lookupAll(".instance").stream().toList()
                .get(2)).get(2)));
    }
}
