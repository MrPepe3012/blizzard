package dev.blizzard.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.blizzard.worlds.SharedWorlds;
import dev.blizzard.worlds.SummaryUser;
import java.nio.file.Path;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelSummary;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A shared world that someone is using cannot be touched, and says who has it. */
@Mixin(LevelSummary.class)
public abstract class LevelSummaryMixin implements SummaryUser {
    @Shadow
    @Final
    private Path icon;

    @Unique
    private String blizzard$user;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void blizzard$findUser(CallbackInfo info) {
        Path folder = icon.getParent();
        if (folder != null && SharedWorlds.isShared(folder)) {
            blizzard$user = SharedWorlds.user(folder).orElse(null);
        }
    }

    @Override
    public String blizzard$user() {
        return blizzard$user;
    }

    @ModifyReturnValue(method = "isLocked", at = @At("RETURN"))
    private boolean blizzard$isUsed(boolean locked) {
        return locked || blizzard$user != null;
    }

    @ModifyReturnValue(method = "canDelete", at = @At("RETURN"))
    private boolean blizzard$keepUsed(boolean can) {
        return can && blizzard$user == null;
    }

    @Inject(method = "createInfo", at = @At("HEAD"), cancellable = true)
    private void blizzard$sayWho(CallbackInfoReturnable<Component> info) {
        if (blizzard$user != null) {
            info.setReturnValue((blizzard$user.isEmpty() ? Component.translatable("blizzard.world.in_use.unknown")
                    : Component.translatable("blizzard.world.in_use", blizzard$user)).withStyle(ChatFormatting.RED));
        }
    }
}
