package com.example.sculkvision.mixin;

import com.example.sculkvision.SculkVisionClient;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public class EntityMixin {
    @Inject(method = "isGlowing", at = @At("HEAD"), cancellable = true)
    private void sculkvision$glow(CallbackInfoReturnable<Boolean> cir) {
        Entity self = (Entity) (Object) this;
        if (self.getWorld().isClient && SculkVisionClient.shouldGlow(self)) {
            cir.setReturnValue(true);
        }
    }     @Inject(method = "isInvisible", at = @At("HEAD"), cancellable = true)
    private void sculkvision$invisible(CallbackInfoReturnable<Boolean> cir) {
        Entity self = (Entity) (Object) this;
        if (self.getWorld().isClient && SculkVisionClient.hideEntity(self)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "getTeamColorValue", at = @At("HEAD"), cancellable = true)
    private void sculkvision$color(CallbackInfoReturnable<Integer> cir) {
        Entity self = (Entity) (Object) this;
        if (self.getWorld().isClient) {
            // Контур рисуется сразу после запроса цвета — запоминаем, чей он.
            SculkVisionClient.noteOutlineEntity(self);
            if (SculkVisionClient.shouldGlow(self)) {
                cir.setReturnValue(SculkVisionClient.colorFor(self));
            }
        }
    }
}
