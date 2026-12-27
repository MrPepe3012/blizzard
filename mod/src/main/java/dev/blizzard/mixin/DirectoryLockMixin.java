package dev.blizzard.mixin;

import dev.blizzard.worlds.SharedWorlds;
import java.nio.file.Path;
import net.minecraft.util.DirectoryLock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(DirectoryLock.class)
public abstract class DirectoryLockMixin {
    /** To know it, the game takes the lock for a moment, and whoever is opening the world just then would fail. */
    @Inject(method = "isLocked", at = @At("HEAD"), cancellable = true)
    private static void blizzard$leaveShared(Path folder, CallbackInfoReturnable<Boolean> info) {
        if (SharedWorlds.isShared(folder)) {
            // LevelSummaryMixin sees who is using it.
            info.setReturnValue(false);
        }
    }
}
