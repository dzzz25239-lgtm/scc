package com.example.sculkvision.mixin;

import com.example.sculkvision.SculkVisionClient;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntityRenderer.class)
public class EntityLabelMixin {
    @Inject(method = "hasLabel(Lnet/minecraft/entity/LivingEntity;)Z", at = @At("HEAD"), cancellable = true)
    private void sculkvision$label(LivingEntity entity, CallbackInfoReturnable<Boolean> cir) {
        if (SculkVisionClient.showLabel(entity)) {
            cir.setReturnValue(true);
        }
    }
} 
