package com.example.sculkvision.mixin;

import com.example.sculkvision.SculkVisionClient;
import net.minecraft.client.render.Camera;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.BlockView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    protected abstract void setPos(double x, double y, double z);

    @Shadow
    protected abstract void setRotation(float yaw, float pitch);

    @Inject(method = "update", at = @At("HEAD"))
    private void sculkvision$syncFreecamRotation(BlockView area, Entity focusedEntity, boolean thirdPerson,
                                                 boolean inverseView, float tickDelta, CallbackInfo ci) {
        SculkVisionClient.syncCameraRotation();
    }

    @Inject(method = "update", at = @At("TAIL"))
    private void sculkvision$freecam(BlockView area, Entity focusedEntity, boolean thirdPerson,
                                     boolean inverseView, float tickDelta, CallbackInfo ci) {
        Vec3d pos = SculkVisionClient.getFreecamPos(tickDelta);
        if (pos != null) {
            this.setPos(pos.x, pos.y, pos.z);
            this.setRotation(SculkVisionClient.getFreecamYaw(), SculkVisionClient.getFreecamPitch());
        }
    }
}
