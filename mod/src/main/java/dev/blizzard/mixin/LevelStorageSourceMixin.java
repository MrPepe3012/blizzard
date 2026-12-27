package dev.blizzard.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.blizzard.worlds.SharedWorlds;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The shared worlds are worlds of this instance for the rest of the game, although they are in another place. */
@Mixin(LevelStorageSource.class)
public abstract class LevelStorageSourceMixin {
    @Shadow
    public abstract Path getLevelPath(String levelId);

    @ModifyReturnValue(method = "findLevelCandidates", at = @At("RETURN"))
    private LevelStorageSource.LevelCandidates blizzard$addShared(LevelStorageSource.LevelCandidates own) {
        List<LevelStorageSource.LevelDirectory> all = new ArrayList<>(own.levels());
        SharedWorlds.folders().forEach(folder -> all.add(new LevelStorageSource.LevelDirectory(folder)));
        return new LevelStorageSource.LevelCandidates(all);
    }

    /** An own one with that name goes first, as it cannot be reached in any other way. */
    @ModifyReturnValue(method = "getLevelPath", at = @At("RETURN"))
    private Path blizzard$findShared(Path own, String levelId) {
        return SharedWorlds.isLevelId(levelId) && !Files.exists(own) ? SharedWorlds.folder(levelId).orElse(own) : own;
    }

    /** It may have been deleted or hidden while it was in the list. Otherwise, the game would make an empty folder. */
    @Inject(method = {"validateAndCreateAccess", "createAccess"}, at = @At("HEAD"))
    private void blizzard$requireShared(String levelId, CallbackInfoReturnable<?> info) throws IOException {
        if (SharedWorlds.isLevelId(levelId) && !Files.exists(getLevelPath(levelId))) {
            throw new NoSuchFileException(levelId);
        }
    }
}
