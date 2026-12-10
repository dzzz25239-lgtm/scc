package com.example.sculkvision.mixin;

import com.example.sculkvision.SculkVisionClient;
import net.minecraft.client.render.OutlineVertexConsumerProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(OutlineVertexConsumerProvider.class)
public class OutlineVertexConsumerProviderMixin {
    /**
     * Альфа контура задаётся перед отрисовкой каждой светящейся сущности.
     * Гасим её вместе с подсветкой, иначе контур пропадает рывком.
     */
    @ModifyVariable(method = "setColor(IIII)V", at = @At("HEAD"), argsOnly = true, index = 4)
    private int sculkvision$fadeOutline(int alpha) {
        return SculkVisionClient.outlineAlpha(alpha);
    }
}
