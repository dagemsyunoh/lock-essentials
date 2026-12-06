package com.lockjinns.tweaks.client.mixin;

import com.lockjinns.tweaks.client.handler.FreecamHandler;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Method;

@Mixin(Hud.class)
public abstract class GuiFreecamHudMixin {
    @Unique
    private static final boolean LOCK_HUD_LOADED = FabricLoader.getInstance().isModLoaded("lock-hud");
    @Unique
    private static boolean lockHudBridgeChecked = false;
    @Unique
    private static Method renderFreecamOverlaysMethod = null;

    @Unique
    private static void lockTweaks$renderAllowedHudOverlays(GuiGraphicsExtractor graphics) {
        if (!LOCK_HUD_LOADED) {
            return;
        }
        if (!lockHudBridgeChecked) {
            lockHudBridgeChecked = true;
            try {
                Class<?> clientCls = Class.forName("com.lockjinns.hud.client.LockHudClient");
                renderFreecamOverlaysMethod = clientCls.getMethod("renderFreecamOverlays", GuiGraphicsExtractor.class);
            } catch (Throwable ignored) {
            }
        }
        if (renderFreecamOverlaysMethod != null) {
            try {
                renderFreecamOverlaysMethod.invoke(null, graphics);
            } catch (Throwable ignored) {
            }
        }
    }

    @Shadow
    protected abstract void extractCrosshair(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker);

    @Shadow
    protected abstract void extractOverlayMessage(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker);

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void lockTweaks$spectatorHudInFreecam(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (!FreecamHandler.isActive()) {
            return;
        }
        this.extractCrosshair(graphics, deltaTracker);
        this.extractOverlayMessage(graphics, deltaTracker);
        lockTweaks$renderAllowedHudOverlays(graphics);
        ci.cancel();
    }
}
