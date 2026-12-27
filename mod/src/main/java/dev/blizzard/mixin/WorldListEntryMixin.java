package dev.blizzard.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.blizzard.worlds.SharedWorlds;
import net.minecraft.client.Minecraft;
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
}
