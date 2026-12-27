package dev.blizzard.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.blizzard.worlds.SharedWorlds;
import java.nio.file.Path;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LevelStorageSource.LevelDirectory.class)
public abstract class LevelDirectoryMixin {
    @Shadow
    @Final
    private Path path;

    @ModifyReturnValue(method = "directoryName", at = @At("RETURN"))
    private String blizzard$nameShared(String name) {
        return SharedWorlds.levelId(path).orElse(name);
    }
}
