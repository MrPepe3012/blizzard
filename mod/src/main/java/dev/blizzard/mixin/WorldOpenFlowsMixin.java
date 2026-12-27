package dev.blizzard.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.blizzard.worlds.SharedWorlds;
import net.minecraft.client.gui.screens.worldselection.WorldOpenFlows;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(WorldOpenFlows.class)
public abstract class WorldOpenFlowsMixin {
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
}
