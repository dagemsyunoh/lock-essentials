package com.lockjinns.tweaks.client.mixin;

import com.lockjinns.tweaks.client.handler.FreecamHandler;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraFreecamMixin {
    @Shadow
    private boolean detached;

    @Shadow
    protected abstract void setPosition(double x, double y, double z);

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void lockTweaks$applyFreecamTransform(float partialTicks, CallbackInfo ci) {
        if (!FreecamHandler.isActive()) {
            return;
        }
        this.detached = true;
        this.setRotation(
                FreecamHandler.getInterpolatedYaw(partialTicks),
                FreecamHandler.getInterpolatedPitch(partialTicks)
        );
        this.setPosition(
                FreecamHandler.getInterpolatedX(partialTicks),
                FreecamHandler.getInterpolatedY(partialTicks),
                FreecamHandler.getInterpolatedZ(partialTicks)
        );
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void lockTweaks$applyFreecamRenderState(CameraRenderState cameraState, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (!FreecamHandler.isActive()) {
            return;
        }
        cameraState.isFirstPerson = false;
        cameraState.smartCull = false;
    }
}
