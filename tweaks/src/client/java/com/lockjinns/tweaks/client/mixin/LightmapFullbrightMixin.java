package com.lockjinns.tweaks.client.mixin;

import com.lockjinns.tweaks.client.config.TweaksConfig;
import net.minecraft.client.renderer.Lightmap;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.joml.Vector3f;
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
            if (cfg.fullbrightNightVisionMode) {
                renderState.nightVisionEffectIntensity = Math.max(renderState.nightVisionEffectIntensity, 1.0f);
            } else {
                float targetGamma = Math.max(0.0f, cfg.fullbrightGammaPercent / 100.0f);
                renderState.brightness = Math.clamp(targetGamma, renderState.brightness, 1.0f);
                if (targetGamma > 1.0f) {
                    float extraBoost = Math.min(1.0f, (targetGamma - 1.0f) / 4.0f);
                    float baseR = renderState.ambientColor.x();
                    float baseG = renderState.ambientColor.y();
                    float baseB = renderState.ambientColor.z();
                    renderState.ambientColor = new Vector3f(
                            baseR + (1.0f - baseR) * extraBoost,
                            baseG + (1.0f - baseG) * extraBoost,
                            baseB + (1.0f - baseB) * extraBoost
                    );
                }
            }
            renderState.needsUpdate = true;
        }
    }
}
