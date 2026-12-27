package dev.blizzard.worlds;

import dev.blizzard.Blizzard;
import dev.blizzard.hub.NoSpace;
import dev.blizzard.hub.World;
import java.io.IOException;
import java.util.concurrent.CancellationException;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.layouts.FrameLayout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Util;

/** Says what will change in a shared world before it is opened, and makes a copy of it. */
final class WorldWarningScreen extends Screen {
    private static final int MARGIN = 25;
    private static final int MAX_WIDTH = 400;
    private static final int BUTTON_WIDTH = 150;
    private static final int MAX_MODS = 8;
    private static final long MB = 1024 * 1024;

    private final World world;
    private final WorldChanges changes;
    private final Runnable play;
    private final Runnable cancel;
    private LinearLayout layout;
    private Component failure;
    private boolean copying;
    /** Between 0 and 100, from the thread that copies. */
    private volatile int done;
    private volatile boolean cancelled;
    private StringWidget progress;

    /** The caller must be using the world until one of the two runs. */
    WorldWarningScreen(World world, WorldChanges changes, Runnable play, Runnable cancel) {
        super(Component.translatable(changes.fromVersion() == null && changes.missingMods().isEmpty()
                ? "blizzard.world.warning.title.unknown" : "blizzard.world.warning.title", world.name()));
        this.world = world;
        this.changes = changes;
        this.play = play;
        this.cancel = cancel;
    }

    @Override
    protected void init() {
        layout = LinearLayout.vertical().spacing(8);
        layout.defaultCellSetting().alignHorizontallyCenter();
        layout.addChild(new StringWidget(title, font));
        if (copying) {
            progress = layout.addChild(new StringWidget(progress(), font));
        } else {
            addText(message());
            if (failure != null) {
                addText(failure);
            }
        }
        LinearLayout buttons = layout.addChild(LinearLayout.horizontal().spacing(8));
        buttons.defaultCellSetting().paddingTop(8);
        if (!copying) {
            boolean failed = failure != null;
            addButton(buttons, failed ? "blizzard.world.warning.play" : "blizzard.world.warning.copy",
                    button -> {
                        if (failed) {
                            play.run();
                        } else {
                            copy();
                        }
                    });
        }
        buttons.addChild(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose()).width(BUTTON_WIDTH).build());
        layout.visitWidgets(this::addRenderableWidget);
        repositionElements();
    }

    private void addText(Component text) {
        layout.addChild(new MultiLineTextWidget(text, font).setMaxWidth(Math.min(width - 2 * MARGIN, MAX_WIDTH))
                .setCentered(true));
    }

    private static void addButton(LinearLayout buttons, String text, Button.OnPress action) {
        buttons.addChild(Button.builder(Component.translatable(text), action).width(BUTTON_WIDTH).build());
    }

    @Override
    protected void repositionElements() {
        layout.arrangeElements();
        FrameLayout.centerInRectangle(layout, getRectangle());
    }

    @Override
    public Component getNarrationMessage() {
        return copying ? title : CommonComponents.joinForNarration(title, failure == null ? message() : failure);
    }

    private Component message() {
        MutableComponent message = Component.empty();
        if (changes.fromVersion() != null) {
            String here = SharedConstants.getCurrentVersion().name();
            if (changes.newer()) {
                message.append(Component.translatable("blizzard.world.warning.newer", version(), here)
                        .withStyle(ChatFormatting.RED));
            } else {
                message.append(Component.translatable("blizzard.world.warning.version", version(), here));
            }
        }
        if (!changes.missingMods().isEmpty()) {
            if (changes.fromVersion() != null) {
                message.append("\n\n");
            }
            message.append(Component.translatable("blizzard.world.warning.mods", mods()));
        }
        if (changes.unknownMods()) {
            if (changes.fromVersion() != null) {
                message.append("\n\n");
            }
            message.append(Component.translatable("blizzard.world.warning.unknown_mods"));
        }
        return message;
    }

    private Component version() {
        return changes.fromVersion().isEmpty() ? Component.translatable("blizzard.world.warning.unknown_version")
                : Component.literal(changes.fromVersion());
    }

    private Component mods() {
        int more = changes.missingMods().size() - MAX_MODS;
        if (more <= 0) {
            return Component.literal(String.join(", ", changes.missingMods()));
        }
        return Component.translatable("blizzard.world.warning.more_mods",
                String.join(", ", changes.missingMods().subList(0, MAX_MODS)), more);
    }

    private Component progress() {
        return Component.translatable("blizzard.world.warning.copying", done);
    }

    private void copy() {
        copying = true;
        rebuildWidgets();
        Util.ioPool().execute(() -> {
            Component why = null;
            try {
                SharedWorlds.backUp(world, (copied, total) -> {
                    if (cancelled) {
                        throw new CancellationException();
                    }
                    done = total == 0 ? 100 : (int) (100 * copied / total);
                });
            } catch (CancellationException e) {
                // The player knows it.
            } catch (NoSpace e) {
                why = Component.translatable("blizzard.world.warning.no_space", e.needed() / MB + 1);
            } catch (IOException | RuntimeException e) {
                Blizzard.LOGGER.error("Could not copy {}", world.folder(), e);
                why = Component.translatable("blizzard.world.warning.failed");
            }
            Component result = why;
            minecraft.execute(() -> finished(result));
        });
    }

    private void finished(Component why) {
        if (cancelled) {
            cancel.run();
        } else if (why == null) {
            play.run();
        } else {
            copying = false;
            failure = why.copy().withStyle(ChatFormatting.RED);
            rebuildWidgets();
        }
    }

    @Override
    public void tick() {
        if (copying) {
            progress.setMessage(cancelled ? Component.translatable("blizzard.world.warning.cancelling") : progress());
            repositionElements();
        }
    }

    /** While it is being copied, the world is not released until that has stopped. */
    @Override
    public void onClose() {
        if (copying) {
            cancelled = true;
        } else {
            cancel.run();
        }
    }
}
