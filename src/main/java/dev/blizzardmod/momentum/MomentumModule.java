package dev.blizzardmod.momentum;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import dev.blizzardmod.BlizzardMod;
import dev.blizzardmod.core.Module;
import dev.blizzardmod.core.Modules;
import java.util.Locale;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Shows the player's real speed and an analysis of the last jump. Ported from Momentum HUD 1.2.0 (MIT). */
public final class MomentumModule extends Module {
    private static final int WHITE = 0xFFFFFFFF;
    private static final int LINE_HEIGHT = 11;
    private static final int CORNER_X = 2;
    private static final int CORNER_Y = 24;
    private static final int CROSSHAIR_OFFSET = 16;
    private static final double EDGE_GOOD = 0.1;
    private static final double EDGE_WASTED = 0.28;

    private final MomentumTracker tracker = new MomentumTracker();
    private JumpTracker jump = new JumpTracker();
    private Vec3 lastPosition = Vec3.ZERO;
    private boolean underCrosshair;
    private boolean showJump = true;

    public MomentumModule() {
        super("momentum", true);
    }

    public boolean underCrosshair() {
        return underCrosshair;
    }

    public void setUnderCrosshair(boolean underCrosshair) {
        this.underCrosshair = underCrosshair;
    }

    public boolean showJump() {
        return showJump;
    }

    public void setShowJump(boolean showJump) {
        this.showJump = showJump;
    }

    @Override
    public void initialize() {
        KeyMapping positionKey = key("key.blizzardmod.momentum.position", InputConstants.KEY_M);
        KeyMapping jumpKey = key("key.blizzardmod.momentum.jump", InputConstants.KEY_COMMA);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (positionKey.consumeClick()) {
                if (enabled()) {
                    underCrosshair = !underCrosshair;
                    Modules.save();
                }
            }
            while (jumpKey.consumeClick()) {
                if (enabled()) {
                    showJump = !showJump;
                    Modules.save();
                }
            }
            tick(client.player);
        });
        HudElementRegistry.attachElementAfter(VanillaHudElements.BOSS_BAR, BlizzardMod.id("momentum"),
                (graphics, deltaTracker) -> draw(graphics));
    }

    private static KeyMapping key(String name, int defaultKey) {
        return KeyMappingHelper.registerKeyMapping(new KeyMapping(name, defaultKey, BlizzardMod.KEY_CATEGORY));
    }

    private void tick(LocalPlayer player) {
        if (player == null || !enabled()) {
            tracker.reset();
            jump = new JumpTracker();
            return;
        }
        Vec3 position = player.position();
        tracker.update(position.x, position.y, position.z, player.onGround());
        double edge = tracker.tookOff() ? edgeDistance(player, lastPosition, position) : Double.NaN;
        jump.update(tracker.tookOff(), player.onGround(), player.isSprinting(), tracker.horizontal(), edge);
        lastPosition = position;
    }

    /** Distance from the takeoff point to the end of the block, in the direction of the jump. */
    private static double edgeDistance(LocalPlayer player, Vec3 from, Vec3 to) {
        double dx = to.x - from.x;
        double dz = to.z - from.z;
        double length = Math.sqrt(dx * dx + dz * dz);
        if (length < 1e-4) {
            return Double.NaN;
        }
        double half = player.getBbWidth() / 2;
        AABB feet = new AABB(from.x - half, from.y - 0.01, from.z - half, from.x + half, from.y, from.z + half);
        return EdgeDistance.measure(distance -> !player.level().noCollision(player,
                feet.move(dx / length * distance, 0, dz / length * distance)));
    }

    private void draw(GuiGraphicsExtractor graphics) {
        Minecraft client = Minecraft.getInstance();
        if (!enabled() || client.player == null || client.debugEntries.isOverlayVisible()) {
            return;
        }
        Component speed = speedText();
        int jumpY = CORNER_Y;
        if (underCrosshair) {
            graphics.text(client.font, speed, (graphics.guiWidth() - client.font.width(speed)) / 2,
                    graphics.guiHeight() / 2 + CROSSHAIR_OFFSET, WHITE, true);
        } else {
            graphics.text(client.font, speed, CORNER_X, CORNER_Y, WHITE, true);
            jumpY += LINE_HEIGHT;
        }
        if (showJump && jump.hasJump()) {
            graphics.text(client.font, jumpText(), CORNER_X, jumpY, WHITE, true);
        }
    }

    private Component speedText() {
        ChatFormatting color = tracker.forceMomentum() ? ChatFormatting.GREEN : ChatFormatting.WHITE;
        String speed = number(tracker.horizontal());
        if (underCrosshair) {
            return Component.literal(speed).withStyle(color);
        }
        // Avoids showing "-0.00".
        double vertical = Math.abs(tracker.vertical()) < 0.005 ? 0 : tracker.vertical();
        return Component.literal("Momentum: ")
                .append(Component.literal(speed + " b/s").withStyle(color))
                .append(Component.literal(", Y: " + number(vertical)));
    }

    private Component jumpText() {
        MutableComponent text = Component.empty();
        switch (jump.sprint()) {
            case LATE -> text.append(part("sprint_late", Integer.toString(jump.lateTicks()), switch (jump.lateTicks()) {
                case 1 -> ChatFormatting.GREEN;
                case 2 -> ChatFormatting.YELLOW;
                default -> ChatFormatting.RED;
            })).append(" | ");
            case BEFORE -> text.append(part("sprint_before", "", ChatFormatting.WHITE)).append(" | ");
            case MISSING -> text.append(part("sprint_missing", "", ChatFormatting.GRAY)).append(" | ");
            case NONE -> {
            }
        }
        text.append(part("takeoff", number(jump.takeoffSpeed()),
                jump.takeoffSpeed() >= MomentumTracker.FORCE_MOMENTUM ? ChatFormatting.GREEN : ChatFormatting.WHITE));
        if (!Double.isNaN(jump.edge())) {
            text.append(" | ").append(part("edge", number(jump.edge()),
                    jump.edge() <= EDGE_GOOD ? ChatFormatting.GREEN
                            : jump.edge() <= EDGE_WASTED ? ChatFormatting.YELLOW : ChatFormatting.RED));
        }
        return text;
    }

    private static Component part(String key, String value, ChatFormatting color) {
        return Component.translatable("blizzardmod.momentum.hud." + key, value).withStyle(color);
    }

    private static String number(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    @Override
    public boolean hasSettings() {
        return true;
    }

    @Override
    public Screen createSettingsScreen(Screen parent) {
        return new MomentumScreen(parent, this);
    }

    @Override
    protected void read(JsonObject saved) {
        if (saved.has("underCrosshair")) {
            underCrosshair = saved.get("underCrosshair").getAsBoolean();
        }
        if (saved.has("showJump")) {
            showJump = saved.get("showJump").getAsBoolean();
        }
    }

    @Override
    protected void write(JsonObject saved) {
        saved.addProperty("underCrosshair", underCrosshair);
        saved.addProperty("showJump", showJump);
    }
}
