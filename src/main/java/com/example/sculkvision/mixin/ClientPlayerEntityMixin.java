package com.example.sculkvision.mixin;

import com.example.sculkvision.SculkVisionClient;
import net.minecraft.client.network.ClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayerEntity.class)
public class ClientPlayerEntityMixin {
    /** Пока камера вне тела, тело стоит на месте. */
    @Inject(method = "tickMovement", at = @At("HEAD"), cancellable = true)
    private void sculkvision$freezeBody(CallbackInfo ci) {
        if (SculkVisionClient.isOutOfBody()) {
            ci.cancel();
        }
    }
}
