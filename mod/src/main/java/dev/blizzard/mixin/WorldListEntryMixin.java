package dev.blizzard.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.blizzard.Blizzard;
import dev.blizzard.worlds.DeleteWorldScreen;
import dev.blizzard.worlds.SharedWorlds;
import java.io.IOException;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.worldselection.WorldSelectionList;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelSummary;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldSelectionList.WorldListEntry.class)
public abstract class WorldListEntryMixin {
    @Shadow
    @Final
    private WorldSelectionList list;
    @Shadow
    @Final
    private Minecraft minecraft;
    @Shadow
    @Final
    private LevelSummary summary;

    @Shadow
    public abstract void doDeleteWorld();

    /** Instead of the name of the folder, which says nothing here. */
    @ModifyExpressionValue(method = "<init>", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/world/level/storage/LevelSummary;getLevelId()Ljava/lang/String;"))
    private String blizzard$sayShared(String levelId, WorldSelectionList outer, WorldSelectionList list,
            LevelSummary summary) {
        return SharedWorlds.isShared(summary.getIcon().getParent())
                ? Component.translatable("blizzard.world.shared").getString() : levelId;
    }

    /** The game stays in its loading screen if the world cannot be opened: another instance has just taken it. */
    @Inject(method = "editWorld", at = @At("RETURN"))
    private void blizzard$goBack(CallbackInfo info) {
        if (minecraft.gui.screen() instanceof GenericMessageScreen) {
            list.returnToScreen();
        }
    }

    /** The question of the game says that the world will be lost, and does not say from where. */
    @Inject(method = "deleteWorld", at = @At("HEAD"), cancellable = true)
    private void blizzard$askFromWhere(CallbackInfo info) {
        Path folder = summary.getIcon().getParent();
        if (!SharedWorlds.isShared(folder)) {
            return;
        }
        info.cancel();
        minecraft.gui.setScreen(new DeleteWorldScreen(summary.getLevelName(), () -> {
            try {
                SharedWorlds.hide(folder);
            } catch (IOException e) {
                Blizzard.LOGGER.error("Could not remove {} from this instance", folder, e);
                SystemToast.onWorldAccessFailure(minecraft, summary.getLevelName());
            }
            list.returnToScreen();
        }, () -> {
            doDeleteWorld();
            list.returnToScreen();
        }, list::returnToScreen));
    }
}
