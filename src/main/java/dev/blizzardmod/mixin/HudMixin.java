package dev.blizzardmod.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import dev.blizzardmod.core.Modules;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Hud.class)
public abstract class HudMixin {
    /** Ordinal 0 is the crosshair itself; the later calls are the attack indicator. */
    @WrapOperation(
            method = "extractCrosshair",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V",
                    ordinal = 0))
    private void blizzardmod$drawCrosshair(GuiGraphicsExtractor graphics, RenderPipeline pipeline,
            Identifier sprite, int x, int y, int width, int height, Operation<Void> original) {
        if (!Modules.CROSSHAIR.enabled()) {
            original.call(graphics, pipeline, sprite, x, y, width, height);
            return;
        }
        Modules.CROSSHAIR.draw(graphics, Modules.CROSSHAIR.shape(), x, y, width, height);
    }
}
