package com.lockjinns.tweaks.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.lockjinns.tweaks.client.handler.ZoomHandler;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Camera.class)
public abstract class GameRendererZoomMixin {
    @ModifyReturnValue(method = "calculateFov", at = @At("RETURN"))
    private float locktweaks$applyZoomFov(float originalFov) {
        return ZoomHandler.applyZoomFov(originalFov);
    }
}
