package dev.blizzard.app.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.blizzard.app.TestImages;
import dev.blizzard.app.TestWorlds;
import dev.blizzard.app.WorldsModel;
import dev.blizzard.hub.Progress;
import dev.blizzard.hub.World;
import dev.blizzard.hub.WorldUse;
import dev.blizzard.hub.Worlds;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javafx.scene.Node;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import org.junit.jupiter.api.Test;

class WorldsViewTest extends ViewTest {
    private static final long TODAY = LocalDateTime.now().withHour(0).withMinute(5).atZone(ZoneId.systemDefault())
            .toInstant().toEpochMilli();
    private final List<Path> shown = new ArrayList<>();
    private WorldsModel model;
    private WorldsView section;
    private Worlds worlds;

    private void show(String language) throws Exception {
        show(language, model());
    }

    private WorldsModel model() {
        return new WorldsModel(hub, folders, open::contains, shown::add);
    }

    private void show(String language, WorldsModel used) throws Exception {
        worlds = new Worlds(hub);
        model = used;
        section = open(() -> new WorldsView(used, new Texts(Locale.of(language)), new FileWork()));
        update();
    }

    @Override
    void update() throws Exception {
        section.copying().get();
        section.refresh().get();
        section.refresh().get();
        settle();
    }

    /** Two folders with the mod and an old one, with worlds that nobody shares yet. */
    private void threeFolders() throws IOException {
        added("PvP", "26.3", FABRIC, "version:5023\n");
        added("Survival", "26.3", FABRIC, "version:5023\n");
        added("Vieja", "1.20.1", null, "version:3465\n");
        folders.synchronize();
        TestWorlds.create(gameDir("PvP"), "Arena", TODAY, 5 << 20);
        TestWorlds.create(gameDir("Survival"), "Mi casa", 1_700_000_000_000L, 2 << 20);
        TestWorlds.create(gameDir("Survival"), "Ciudad", 0, 100);
        TestWorlds.create(gameDir("Vieja"), "Recuerdos", 1_600_000_000_000L, 100);
    }

    private World shared(String folder, String name) throws IOException {
        return new Worlds(hub).share(gameDir(folder).resolve("saves").resolve(name), Progress.NONE);
    }

    private void threeWorlds() throws IOException {
        threeFolders();
        World arena = shared("PvP", "Arena");
        new Worlds(hub).opened(arena, new World.Opened("x", "PvP", 5023, "26.3", Map.of()));
        Files.write(arena.folder().resolve("icon.png"), TestImages.png(64, 64));
        World home = shared("Survival", "Mi casa");
        Files.write(home.folder().resolve("icon.png"), new byte[] {1, 2, 3});
        shared("Survival", "Ciudad");
    }

    private Node row(int index) {
        return ((WorldRow) view.lookup(".entry")).getParent().getChildrenUnmodifiable().get(index);
    }

    private String texts(String styleClass) throws Exception {
        return onScreen(() -> view.lookup(".entry") == null ? "" : String.join("|",
                ((WorldRow) view.lookup(".entry")).getParent().getChildrenUnmodifiable().stream()
                        .map(row -> ((Label) row.lookup("." + styleClass)).getText()).toList()));
    }

    private String detail(int index) throws Exception {
        return onScreen(() -> ((Label) row(index).lookup(".detail")).getText());
    }

    private void pressIn(int index, String styleClass) throws Exception {
        onScreen(() -> {
            ((ButtonBase) row(index).lookup("." + styleClass)).fire();
            return null;
        });
        update();
    }

    private boolean isDisabled(int index, String styleClass) throws Exception {
        return onScreen(() -> row(index).lookup("." + styleClass).isDisabled());
    }

    private String dialog() throws Exception {
        return onScreen(() -> view.lookup("#dialog") == null ? "" : String.join("|", texts(find("dialog"))));
    }

    /** Presses something in the dialog that has a text. */
    private void press(Class<? extends ButtonBase> type, String text) throws Exception {
        onScreen(() -> {
            type.cast(find("dialog").lookupAll("." + (type == CheckBox.class ? "target" : "restore")).stream()
                    .filter(node -> text.equals(((ButtonBase) node).getText())).findFirst().orElseThrow()).fire();
            return null;
        });
    }

    private boolean isOff(String text) throws Exception {
        return onScreen(() -> find("dialog").lookupAll(".target").stream()
                .filter(node -> text.equals(((ButtonBase) node).getText())).findFirst().orElseThrow().isDisabled());
    }

    @Test
    void listsThem() throws Exception {
        threeWorlds();
        World damaged = shared("Vieja", "Recuerdos");
        Files.write(damaged.folder().resolve("level.dat"), new byte[] {1});
        show("es");
        assertEquals("Arena|Mi casa|Ciudad|Recuerdos", texts("name"));
        assertEquals("5,0 MB · Jugado en «PvP» · Hoy, 0:05", detail(0));
        assertTrue(detail(1).startsWith("2,0 MB · Jugado en «Survival» · 14 nov 2023"), detail(1));
        assertEquals("0,2 KB", detail(2));
        assertEquals("0,1 KB · Está dañado. Puede recuperar una copia.", detail(3));
        for (int i = 0; i < 200 && onScreen(() -> ((ImageView) row(0).lookup(".icon")).getImage() == null); i++) {
            Thread.sleep(20);
        }
        assertFalse(onScreen(() -> ((ImageView) row(0).lookup(".icon")).getImage() == null));
        assertTrue(onScreen(() -> ((ImageView) row(1).lookup(".icon")).getImage() == null));
        assertFalse(onScreen(() -> find("advice").isVisible()));
        assertEquals("1,5 GB", new Texts(Locale.of("es")).size(3L << 29));
        pressIn(0, "reveal");
        assertEquals(List.of(worlds.list().getFirst().folder().resolve("level.dat")), shown);
        screenshot("worlds-es");
        pressIn(3, "backups");
        press(ButtonBase.class, "Recuperar");
        update();
        assertEquals("Arena|Mi casa|Recuerdos|Ciudad", texts("name"));
        assertTrue(detail(2).contains("2020"), detail(2));
        show("en");
        screenshot("worlds-en");
    }

    @Test
    void sharesSeveral() throws Exception {
        threeFolders();
        CountDownLatch copying = new CountDownLatch(1);
        CountDownLatch go = new CountDownLatch(1);
        show("es", new WorldsModel(hub, folders, open::contains, shown::add) {
            @Override
            public World share(Candidate candidate, Progress progress) throws IOException {
                if (candidate.name().equals("Mi casa")) {
                    throw new IOException("sin permiso");
                }
                return super.share(candidate, (done, total) -> {
                    progress.at(done, total);
                    copying.countDown();
                    try {
                        go.await(10, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        throw new IOException(e);
                    }
                });
            }
        });
        assertTrue(text("empty").startsWith("Aún no hay mundos compartidos."), text("empty"));
        screenshot("worlds-empty-es");
        press("add");
        assertTrue(onScreen(() -> find("confirm").isDisabled()));
        press(CheckBox.class, "Arena");
        press(CheckBox.class, "Mi casa");
        press(CheckBox.class, "Ciudad");
        assertTrue(isOff("Recuerdos"));
        assertTrue(dialog().contains("Vieja · 1.20.1|Sin el mod no se pueden compartir sus mundos."), dialog());
        screenshot("worlds-share-es");
        onScreen(() -> {
            ((ButtonBase) find("confirm")).fire();
            return null;
        });
        assertTrue(copying.await(10, TimeUnit.SECONDS));
        // The rest can be used meanwhile.
        section.refresh().get();
        settle();
        assertTrue(text("progress").startsWith("Compartiendo «Arena»… "), text("progress"));
        screenshot("worlds-progress-es");
        go.countDown();
        update();
        assertEquals("Arena|Ciudad", texts("name"));
        assertFalse(onScreen(() -> find("progress").isVisible()));
        assertEquals("Se han compartido 2 mundos.\nNo se ha podido con «Mi casa». Algo ha fallado: sin permiso "
                + "(IOException)", text("notice"));
        assertTrue(Files.exists(gameDir("Survival").resolve("saves/Mi casa/level.dat")));
    }

    @Test
    void sharingCanBeCancelled() throws Exception {
        threeFolders();
        CountDownLatch copying = new CountDownLatch(1);
        CountDownLatch go = new CountDownLatch(1);
        show("es", new WorldsModel(hub, folders, open::contains, shown::add) {
            @Override
            public World share(Candidate candidate, Progress progress) throws IOException {
                return super.share(candidate, (done, total) -> {
                    copying.countDown();
                    try {
                        go.await(10, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        throw new IOException(e);
                    }
                    progress.at(done, total);
                });
            }
        });
        press("add");
        press(CheckBox.class, "Arena");
        press(CheckBox.class, "Ciudad");
        onScreen(() -> {
            ((ButtonBase) find("confirm")).fire();
            return null;
        });
        assertTrue(copying.await(10, TimeUnit.SECONDS));
        onScreen(() -> {
            ((ButtonBase) find("stop")).fire();
            return null;
        });
        go.countDown();
        update();
        assertEquals("Se ha cancelado.", text("notice"));
        assertEquals("", texts("name"));
        assertTrue(Files.exists(gameDir("PvP").resolve("saves/Arena/level.dat")));
        assertTrue(Files.exists(gameDir("Survival").resolve("saves/Ciudad/level.dat")));
    }

    /** Before the program is closed. */
    @Test
    void asksBeforeLeavingACopyHalfway() throws Exception {
        threeFolders();
        CountDownLatch copying = new CountDownLatch(1);
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger left = new AtomicInteger();
        show("es", new WorldsModel(hub, folders, open::contains, shown::add) {
            @Override
            public World share(Candidate candidate, Progress progress) throws IOException {
                return super.share(candidate, (done, total) -> {
                    copying.countDown();
                    try {
                        go.await(10, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        throw new IOException(e);
                    }
                    progress.at(done, total);
                });
            }
        });
        leave(left);
        assertEquals(1, left.get(), "nothing is being copied");
        press("add");
        press(CheckBox.class, "Arena");
        press(CheckBox.class, "Ciudad");
        fire("confirm");
        assertTrue(copying.await(10, TimeUnit.SECONDS));
        leave(left);
        assertTrue(dialog().contains("Aún se están copiando mundos"), dialog());
        screenshot("worlds-leave-es");
        fire("cancel");
        assertEquals("", dialog());
        leave(left);
        fire("confirm");
        settle();
        assertEquals(1, left.get(), "it waits until the copy has stopped");
        assertEquals("Parando…", text("progress"));
        go.countDown();
        update();
        assertEquals(2, left.get());
        assertEquals(List.of(), worlds.list());
        assertTrue(Files.exists(gameDir("PvP").resolve("saves/Arena/level.dat")));
        assertTrue(Files.exists(gameDir("Survival").resolve("saves/Ciudad/level.dat")));
        try (var copies = Files.walk(hub.root().resolve("backups/worlds"))) {
            assertEquals(List.of(), copies.filter(Files::isRegularFile).toList());
        }
    }

    private void leave(AtomicInteger left) throws Exception {
        onScreen(() -> {
            section.leave(left::incrementAndGet);
            return null;
        });
    }

    private void fire(String id) throws Exception {
        onScreen(() -> {
            ((ButtonBase) find(id)).fire();
            return null;
        });
    }

    @Test
    void saysWhyNot() throws Exception {
        threeFolders();
        open.add(gameDir("PvP"));
        Files.createSymbolicLink(gameDir("Survival").resolve("saves/Ciudad/datapacks"), temp);
        show("es");
        press("add");
        String said = dialog();
        assertTrue(said.contains("PvP · 26.3 · Fabric|Cierre antes su Minecraft."), said);
        assertTrue(said.contains("Ciudad|Una parte está en otra carpeta, mediante un enlace."), said);
        assertTrue(isOff("Arena"));
        assertTrue(isOff("Ciudad"));
        assertFalse(isOff("Mi casa"));
        screenshot("worlds-share-why-es");
        // By a game that nobody has noticed.
        press(CheckBox.class, "Mi casa");
        try (FileChannel game = FileChannel.open(gameDir("Survival").resolve("saves/Mi casa/session.lock"),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
            game.lock();
            press("confirm");
        }
        assertEquals("No se ha podido con «Mi casa». Cierre antes su Minecraft.", text("notice"));
        // Opened after the list was shown.
        press("add");
        press(CheckBox.class, "Mi casa");
        open.add(gameDir("Survival"));
        press("confirm");
        assertEquals("No se ha podido con «Mi casa». Cierre antes su Minecraft.", text("notice"));
    }

    @Test
    void nothingToShare() throws Exception {
        show("es");
        press("add");
        assertTrue(dialog().contains("No hay mundos en sus carpetas."), dialog());
    }

    @Test
    void choosesTheFolders() throws Exception {
        threeWorlds();
        show("es");
        pressIn(0, "folders");
        String said = dialog();
        assertTrue(said.contains("PvP|26.3 · Fabric|Survival|26.3 · Fabric|Vieja|1.20.1 · Necesita el mod"), said);
        assertTrue(isOff("Vieja"));
        screenshot("worlds-folders-es");
        press(CheckBox.class, "Survival");
        press("confirm");
        assertEquals(1, worlds.list().getFirst().hiddenFrom().size());
        pressIn(0, "folders");
        press(CheckBox.class, "PvP");
        press("confirm");
        assertTrue(detail(0).endsWith(" · Ninguna carpeta lo ve"), detail(0));
        pressIn(0, "folders");
        press(CheckBox.class, "PvP");
        press(CheckBox.class, "Survival");
        press("confirm");
        assertEquals(0, worlds.list().getFirst().hiddenFrom().size());
    }

    @Test
    void givesBack() throws Exception {
        threeWorlds();
        show("es");
        pressIn(0, "back");
        String said = dialog();
        assertTrue(said.contains("PvP|26.3 · Fabric|Survival|26.3 · Fabric|Vieja|1.20.1"), said);
        assertTrue(said.contains("La última vez se guardó con Minecraft 26.3."), said);
        // Where it was played the last time.
        assertTrue(onScreen(() -> ((javafx.scene.control.RadioButton) find("dialog").lookup(".target")).isSelected()));
        screenshot("worlds-back-es");
        onScreen(() -> {
            find("dialog").lookupAll(".target").stream().map(ButtonBase.class::cast)
                    .filter(button -> button.getText().equals("Vieja")).findFirst().orElseThrow().fire();
            return null;
        });
        press("confirm");
        assertTrue(Files.exists(gameDir("Vieja").resolve("saves/Arena/level.dat")));
        assertEquals("«Arena» está ahora en «Vieja».", text("notice"));
        assertEquals("Mi casa|Ciudad", texts("name"));
    }

    @Test
    void givesBackWithoutItsCopies() throws Exception {
        threeWorlds();
        World arena = new Worlds(hub).list().getFirst();
        // The folder for the copies of the game cannot be made.
        Files.writeString(gameDir("PvP").resolve("backups"), "");
        show("es");
        pressIn(0, "back");
        press("confirm");
        assertTrue(Files.exists(gameDir("PvP").resolve("saves/Arena/level.dat")));
        assertEquals("«Arena» está ahora en «PvP». No se han podido mover todas sus copias: siguen en "
                + hub.root().resolve("backups/worlds").resolve(arena.id()) + ".", text("notice"));
    }

    @Test
    void saysNoSizeUntilItIsKnown() throws Exception {
        threeWorlds();
        try (WorldUse use = new Worlds(hub).use(new Worlds(hub).list().getFirst(), "PvP")) {
            show("es");
            assertEquals("En uso en «PvP»", detail(0));
        }
    }

    @Test
    void backups() throws Exception {
        threeWorlds();
        World arena = new Worlds(hub).list().getFirst();
        Files.writeString(arena.folder().resolve("nuevo.txt"), "x");
        show("es");
        pressIn(0, "backups");
        assertTrue(dialog().contains("El mundo de ahora irá a Eliminados."), dialog());
        assertTrue(dialog().contains("|Hoy, "), dialog());
        screenshot("worlds-backups-es");
        press(ButtonBase.class, "Recuperar");
        update();
        assertEquals("", dialog());
        World now = worlds.list().getFirst();
        assertEquals("Arena", now.name());
        assertFalse(Files.exists(now.folder().resolve("nuevo.txt")));
        assertEquals(1, worlds.deleted().size());
        assertTrue(text("notice").startsWith("«Arena» vuelve a estar como "), text("notice"));
    }

    @Test
    void deletes() throws Exception {
        threeWorlds();
        show("es");
        pressIn(0, "delete");
        assertEquals("¿Eliminar «Arena»?|Dejará de estar en PvP, Survival. Podrá recuperarlo durante 30 días."
                + "|Cancelar|Eliminar", dialog());
        screenshot("worlds-delete-es");
        press("confirm");
        assertEquals("Mi casa|Ciudad", texts("name"));
        assertEquals("Se ha eliminado «Arena».", text("notice"));
        press("undo");
        assertEquals("Arena|Mi casa|Ciudad", texts("name"));

        pressIn(1, "delete");
        press("confirm");
        press("deleted");
        assertTrue(dialog().contains("Mi casa|2,0 MB · Hoy, "), dialog());
        press(ButtonBase.class, "Recuperar");
        press("close");
        assertEquals("Arena|Mi casa|Ciudad", texts("name"));
    }

    @Test
    void notWhileInUse() throws Exception {
        threeWorlds();
        show("es");
        World arena = worlds.list().getFirst();
        try (WorldUse use = worlds.use(arena, "Survival")) {
            update();
            assertEquals("5,0 MB · En uso en «Survival»", detail(0));
            assertTrue(isDisabled(0, "back"));
            assertTrue(isDisabled(0, "delete"));
            assertFalse(isDisabled(0, "folders"));
            pressIn(0, "backups");
            assertTrue(dialog().contains("Está en uso en «Survival»: ciérrelo antes."), dialog());
            assertTrue(onScreen(() -> find("dialog").lookup(".restore").isDisabled()));
            screenshot("worlds-in-use-es");
            press("close");
        }
        update();
        assertFalse(isDisabled(0, "back"));
        assertFalse(isDisabled(0, "delete"));

        // Taken after the question.
        pressIn(0, "delete");
        try (WorldUse use = worlds.use(arena, "Survival")) {
            press("confirm");
            assertEquals("Está en uso en «Survival»: ciérrelo antes.", text("notice"));
        }
        try (WorldUse use = worlds.use(arena, Worlds.PROGRAM)) {
            update();
            assertEquals("5,0 MB · Copiándose…", detail(0));
        }
    }

    @Test
    void nobodySeesThem() throws Exception {
        threeWorlds();
        for (String name : List.of("PvP", "Survival")) {
            folders.remove(folders.find(gameDir(name)).orElseThrow());
        }
        show("es");
        assertTrue(onScreen(() -> find("advice").isVisible()));
        assertTrue(text("advice").contains("Devolver"), text("advice"));
        screenshot("worlds-nobody-es");
        assertNull(onScreen(() -> view.lookup("#dialog")));
    }
}
