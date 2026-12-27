package dev.blizzard.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.serialization.Dynamic;
import dev.blizzard.worlds.SharedWorlds;
import net.minecraft.client.gui.screens.worldselection.WorldOpenFlows;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.LevelSummary;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldOpenFlows.class)
public abstract class WorldOpenFlowsMixin {
    @Shadow
    protected abstract void upgradeAndOpenWorld(LevelStorageSource.LevelStorageAccess access, Dynamic<?> level,
            Runnable onCancel);

    /** If another instance has just taken it, the player goes back to the list, which says who has it. */
    @WrapOperation(method = "openWorld", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/worldselection/WorldOpenFlows;createWorldAccess(Ljava/lang/String;)Lnet/minecraft/world/level/storage/LevelStorageSource$LevelStorageAccess;"))
    private LevelStorageSource.LevelStorageAccess blizzard$goBack(WorldOpenFlows flows, String levelId,
            Operation<LevelStorageSource.LevelStorageAccess> original, String id, Runnable onCancel) {
        LevelStorageSource.LevelStorageAccess access = original.call(flows, levelId);
        if (access == null && SharedWorlds.isLevelId(levelId)) {
            onCancel.run();
        }
        return access;
    }

    /** One question for everything that changes, instead of that of the game, which only knows about versions. */
    @Inject(method = "openWorldCheckVersionCompatibility", at = @At("HEAD"), cancellable = true)
    private void blizzard$warn(LevelStorageSource.LevelStorageAccess access, LevelSummary summary, Dynamic<?> level,
            Runnable onCancel, CallbackInfo info) {
        if (summary.isCompatible() && SharedWorlds.warn(access.getLevelDirectory().path(),
                () -> upgradeAndOpenWorld(access, level, onCancel), () -> {
                    access.safeClose();
                    onCancel.run();
                })) {
            info.cancel();
        }
    }
}
