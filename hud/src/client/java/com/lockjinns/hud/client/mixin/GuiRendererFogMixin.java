package com.lockjinns.hud.client.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Field;

@Mixin(GuiRenderer.class)
public abstract class GuiRendererFogMixin {

    @Unique
    private static @Nullable Field lockhud$fogRendererField = null;

    @Unique
    private static boolean lockhud$fogRendererChecked = false;

    @Unique
    private @Nullable GpuBufferSlice lockhud$savedFog = null;

    @Unique
    private static @Nullable GpuBufferSlice lockhud$getNoFogBuffer() {
        Minecraft mc = Minecraft.getInstance();
        try {
            if (!lockhud$fogRendererChecked) {
                lockhud$fogRendererChecked = true;
                for (Field f : mc.gameRenderer.getClass().getDeclaredFields()) {
                    if (FogRenderer.class.isAssignableFrom(f.getType())) {
                        f.setAccessible(true);
                        lockhud$fogRendererField = f;
                        break;
                    }
                }
            }
            if (lockhud$fogRendererField != null && lockhud$fogRendererField.get(mc.gameRenderer) instanceof FogRenderer fr) {
                return fr.getBuffer(FogRenderer.FogMode.NONE);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    @Inject(method = "render", at = @At("HEAD"))
    private void lockhud$clearFogBeforeGuiDraw(CallbackInfo ci) {
        GpuBufferSlice noFog = lockhud$getNoFogBuffer();
        if (noFog != null) {
            this.lockhud$savedFog = RenderSystem.getShaderFog();
            RenderSystem.setShaderFog(noFog);
        }
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void lockhud$restoreFogAfterGuiDraw(CallbackInfo ci) {
        if (this.lockhud$savedFog != null) {
            RenderSystem.setShaderFog(this.lockhud$savedFog);
            this.lockhud$savedFog = null;
        }
    }
}
