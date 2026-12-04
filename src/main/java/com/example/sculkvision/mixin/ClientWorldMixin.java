package com.example.sculkvision.mixin;

import com.example.sculkvision.SculkVisionClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientWorld.class)
public class ClientWorldMixin {
    @Inject(method = "playSound(DDDLnet/minecraft/sound/SoundEvent;Lnet/minecraft/sound/SoundCategory;FFZJ)V", at = @At("HEAD"))
    private void sculkvision$onSound(double x, double y, double z, SoundEvent event, SoundCategory category,
                                     float volume, float pitch, boolean useDistance, long seed, CallbackInfo ci) {
        SculkVisionClient.onSound((ClientWorld) (Object) this, x, y, z, category);
    }
} 
