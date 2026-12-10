package com.example.sculkvision.mixin;

import com.example.sculkvision.SculkVisionClient;
import net.minecraft.client.gl.PostEffectProcessor;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.WorldRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(GameRenderer.class)
public class GameRendererMixin {
    /**
     * Пока включён наш шейдер, контур сущностей рисуем позже — после него.
     * Иначе шейдер «выкручивает» яркость контура обратно, и плавное затухание не видно.
     */
    @Redirect(method = "render(FJZ)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/WorldRenderer;drawEntityOutlinesFramebuffer()V"))
    private void sculkvision$deferEntityOutlines(WorldRenderer worldRenderer) {
        if (SculkVisionClient.shouldDeferEntityOutlines()) {
            SculkVisionClient.deferEntityOutlines(worldRenderer);
        } else {
            worldRenderer.drawEntityOutlinesFramebuffer();
        }
    }

    /** Шейдер отработал — поверх готовой картинки рисуем отложенный контур. */
    @Redirect(method = "render(FJZ)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gl/PostEffectProcessor;render(F)V"))
    private void sculkvision$drawOutlinesAfterShader(PostEffectProcessor processor, float tickDelta) {
        processor.render(tickDelta);
        SculkVisionClient.drawDeferredEntityOutlines();
    }
}
