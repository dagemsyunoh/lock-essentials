package com.lockjinns.tweaks.client.mixin;

import com.lockjinns.tweaks.client.config.TweaksConfig;
import net.minecraft.client.renderer.Lightmap;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Lightmap.class)
public abstract class LightmapFullbrightMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void locktweaks$applyFullbrightGamma(LightmapRenderState renderState, CallbackInfo ci) {
        TweaksConfig cfg = TweaksConfig.INSTANCE;
        if (cfg.fullbrightEnabled) {
            renderState.brightness = Math.max(renderState.brightness, cfg.fullbrightGammaPercent / 100.0f);
        }
    }
}
