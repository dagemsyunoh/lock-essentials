package com.lockjinns.tweaks.client.mixin;

import com.lockjinns.tweaks.client.handler.FreecamHandler;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.OptionsRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GameRendererFreecamMixin {
    @Inject(method = "render3dHud", at = @At("HEAD"), cancellable = true)
    private void lockTweaks$hide3dHudInFreecam(
            CameraRenderState cameraState,
            PlayerRenderState playerState,
            OptionsRenderState optionsState,
            boolean consistentDepthRequired,
            CallbackInfo ci
    ) {
        if (FreecamHandler.isActive()) {
            ci.cancel();
        }
    }
}
