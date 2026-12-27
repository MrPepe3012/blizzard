package dev.blizzard.mixin;

import dev.blizzard.hub.Server;
import dev.blizzard.options.ServerSync;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.multiplayer.ServerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerList.class)
public abstract class ServerListMixin {
    /** What this list had in the file. Another one may have been loaded since, and it would seem to lack servers. */
    @Unique
    private Optional<List<Server>> blizzard$loaded = Optional.empty();

    @Inject(method = "load", at = @At("HEAD"))
    private void blizzard$bring(CallbackInfo info) {
        blizzard$loaded = ServerSync.beforeLoading();
    }

    @Inject(method = "save", at = @At("RETURN"))
    private void blizzard$send(CallbackInfo info) {
        if (blizzard$loaded.isPresent()) {
            // If it cannot be sent now, it will be with the next change or the next time that it is loaded.
            blizzard$loaded = ServerSync.afterSaving(blizzard$loaded.get()).or(() -> blizzard$loaded);
        }
    }
}
