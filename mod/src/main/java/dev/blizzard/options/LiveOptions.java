package dev.blizzard.options;

import com.mojang.blaze3d.platform.VideoMode;
import dev.blizzard.hub.SavedState;
import dev.blizzard.mixin.OptionsSubScreenAccessor;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.AccessibilityOptionsScreen;
import net.minecraft.client.gui.screens.options.ChatOptionsScreen;
import net.minecraft.client.gui.screens.options.FontOptionsScreen;
import net.minecraft.client.gui.screens.options.LanguageSelectScreen;
import net.minecraft.client.gui.screens.options.MouseSettingsScreen;
import net.minecraft.client.gui.screens.options.OnlineOptionsScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.client.gui.screens.options.SkinCustomizationScreen;
import net.minecraft.client.gui.screens.options.SoundOptionsScreen;
import net.minecraft.client.gui.screens.options.VideoSettingsScreen;
import net.minecraft.client.gui.screens.options.controls.ControlsScreen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.network.chat.Component;

/** Loads options while the game is open. */
public final class LiveOptions {
    private static final Map<Class<? extends Screen>, BiFunction<Screen, Options, Screen>> SCREENS = Map.ofEntries(
            Map.entry(AccessibilityOptionsScreen.class, AccessibilityOptionsScreen::new),
            Map.entry(ChatOptionsScreen.class, ChatOptionsScreen::new),
            Map.entry(ControlsScreen.class, ControlsScreen::new),
            Map.entry(FontOptionsScreen.class, FontOptionsScreen::new),
            Map.entry(KeyBindsScreen.class, KeyBindsScreen::new),
            Map.entry(LanguageSelectScreen.class, (parent, options) -> new LanguageSelectScreen(parent, options,
                    Minecraft.getInstance().getLanguageManager())),
            Map.entry(MouseSettingsScreen.class, MouseSettingsScreen::new),
            Map.entry(OnlineOptionsScreen.class, OnlineOptionsScreen::new),
            Map.entry(SkinCustomizationScreen.class, SkinCustomizationScreen::new),
            Map.entry(SoundOptionsScreen.class, SoundOptionsScreen::new),
            Map.entry(VideoSettingsScreen.class, (parent, options) -> new VideoSettingsScreen(parent,
                    Minecraft.getInstance(), options)));

    private static final SystemToast.SystemToastId LOADED = new SystemToast.SystemToastId();

    private LiveOptions() {
    }

    /** Changes options.txt, makes the game read it, and does what the options screens do when these options change. */
    public static void apply(Minecraft client, SavedState state) throws IOException {
        Options options = client.options;
        options.save();
        String language = options.languageCode;
        List<Object> textures = textureOptions(options);

        OptionsButtons.sync().load(state);
        // Loading leaves the resolution as it was if the file has none.
        options.fullscreenVideoModeString = null;
        options.load();
        applyFullscreenResolution(client);

        if (!options.languageCode.equals(language)) {
            client.getLanguageManager().setSelected(options.languageCode);
            client.reloadResourcePacks();
        }
        if (!textureOptions(options).equals(textures)) {
            client.updateMaxMipLevel(options.mipmapLevels().get());
            client.delayTextureReload();
        }
        options.broadcastOptions();
        options.save();
    }

    static void showLoaded(Minecraft client, SavedState state) {
        SystemToast.addOrUpdate(client.gui.toastManager(), LOADED,
                Component.translatable("blizzard.options.load.done"), name(state));
    }

    static Component name(SavedState state) {
        return state.automatic()
                ? Component.translatable("blizzard.options.load.automatic", state.name())
                : Component.literal(state.name());
    }

    /** The game only reads it when it creates the window, and saves that of the window. */
    private static void applyFullscreenResolution(Minecraft client) {
        client.getWindow().setPreferredFullscreenVideoMode(VideoMode.read(client.options.fullscreenVideoModeString));
        client.getWindow().changeFullscreenVideoMode();
    }

    private static List<Object> textureOptions(Options options) {
        return List.of(options.mipmapLevels().get(), options.maxAnisotropyBit().get(), options.textureFiltering().get());
    }

    /** Creates an options screen again, and those behind it, because their controls keep the old values. */
    public static Screen reopen(Screen screen) {
        Options options = Minecraft.getInstance().options;
        if (screen instanceof OptionsScreen root) {
            return new OptionsScreen(root.getLastScreen(), options);
        }
        if (!(screen instanceof OptionsSubScreen)) {
            return screen;
        }
        Screen parent = reopen(((OptionsSubScreenAccessor) screen).blizzard$lastScreen());
        BiFunction<Screen, Options, Screen> constructor = SCREENS.get(screen.getClass());
        if (constructor != null) {
            return constructor.apply(parent, options);
        }
        // Another mod's screen: there is no telling how to create it.
        return parent instanceof OptionsScreen || parent instanceof OptionsSubScreen
                ? parent
                : new OptionsScreen(parent, options);
    }
}
