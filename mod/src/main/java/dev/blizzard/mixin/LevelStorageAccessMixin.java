package dev.blizzard.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.blizzard.hub.WorldUse;
import dev.blizzard.worlds.SharedWorlds;
import java.io.IOException;
import net.minecraft.util.DirectoryLock;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.apache.commons.io.function.IORunnable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/** Whoever has access to a shared world is using it, for all the instances. */
@Mixin(LevelStorageSource.LevelStorageAccess.class)
public abstract class LevelStorageAccessMixin {
    @Shadow
    private DirectoryLock lock;
    @Shadow
    @Final
    private LevelStorageSource.LevelDirectory levelDirectory;

    @Unique
    private WorldUse blizzard$use;
    /** Whether the game releases the world only to take it again. */
    @Unique
    private boolean blizzard$keep;

    @WrapMethod(method = "createLock")
    private void blizzard$take(Operation<Void> original) throws IOException {
        if (blizzard$use == null && SharedWorlds.isShared(levelDirectory.path())) {
            blizzard$use = SharedWorlds.use(levelDirectory.path());
        }
        boolean locked = false;
        try {
            original.call();
            locked = true;
        } finally {
            if (!locked) {
                blizzard$release();
            }
        }
    }

    @WrapMethod(method = "releaseTemporarilyAndRun")
    private void blizzard$keep(IORunnable work, Operation<Void> original) throws IOException {
        blizzard$keep = true;
        try {
            original.call(work);
        } finally {
            blizzard$keep = false;
        }
    }

    @WrapMethod(method = "close")
    private void blizzard$close(Operation<Void> original) throws IOException {
        try {
            original.call();
        } finally {
            if (!blizzard$keep) {
                blizzard$release();
            }
        }
    }

    /** No code of the game, nor of another mod, deletes a shared world forever. */
    @WrapMethod(method = "deleteLevel")
    private void blizzard$delete(Operation<Void> original) throws IOException {
        if (!SharedWorlds.isShared(levelDirectory.path())) {
            original.call();
            return;
        }
        // A folder with an open file cannot be moved on Windows.
        lock.close();
        blizzard$release();
        SharedWorlds.delete(levelDirectory.path());
    }

    @Unique
    private void blizzard$release() throws IOException {
        if (blizzard$use != null) {
            WorldUse use = blizzard$use;
            blizzard$use = null;
            use.close();
        }
    }
}
