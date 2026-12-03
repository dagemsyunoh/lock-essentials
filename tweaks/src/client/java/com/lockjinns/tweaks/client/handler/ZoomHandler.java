package com.lockjinns.tweaks.client.handler;

import com.lockjinns.core.config.ScreenAnchor;
import com.lockjinns.core.render.NumberRenderer;
import com.lockjinns.tweaks.client.LockTweaksClient;
import com.lockjinns.tweaks.client.config.TweaksConfig;
import com.lockjinns.tweaks.client.config.ZoomLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

public final class ZoomHandler {
    private static boolean zooming = false;
    private static boolean savedSmoothCamera = false;
    private static ZoomLevel activeLevel = ZoomLevel.X4;
    private static float currentMultiplier = 1.0f;

    private ZoomHandler() {
    }

    public static void tick(Minecraft mc) {
        TweaksConfig cfg = TweaksConfig.INSTANCE;
        boolean shouldZoom = cfg.zoomEnabled
                && LockTweaksClient.zoomKey != null
                && LockTweaksClient.zoomKey.isDown();

        if (shouldZoom && !zooming) {
            zooming = true;
            activeLevel = cfg.zoomDefaultLevel != null ? cfg.zoomDefaultLevel : ZoomLevel.X4;
            savedSmoothCamera = mc.options.smoothCamera;
            if (cfg.zoomSmoothCamera) {
                mc.options.smoothCamera = true;
            }
        } else if (!shouldZoom && zooming) {
            zooming = false;
            mc.options.smoothCamera = savedSmoothCamera;
            com.lockjinns.core.render.HudClearanceRegistry.clear("lock-tweaks:zoom");
        }

        if (LockTweaksClient.zoomOutKey != null) {
            while (LockTweaksClient.zoomOutKey.consumeClick()) {
                if (zooming) {
                    activeLevel = activeLevel.lower();
                }
            }
        }
        if (LockTweaksClient.zoomInKey != null) {
            while (LockTweaksClient.zoomInKey.consumeClick()) {
                if (zooming) {
                    activeLevel = activeLevel.higher();
                }
            }
        }
    }

    public static boolean onMouseScroll(double verticalAmount) {
        TweaksConfig cfg = TweaksConfig.INSTANCE;
        if (!zooming || !cfg.zoomEnabled || !cfg.zoomScrollAdjust || verticalAmount == 0.0) {
            return false;
        }
        if (verticalAmount > 0.0) {
            activeLevel = activeLevel.higher();
        } else {
            activeLevel = activeLevel.lower();
        }
        return true;
    }

    public static float applyZoomFov(float originalFov) {
        TweaksConfig cfg = TweaksConfig.INSTANCE;
        float targetMultiplier = zooming && cfg.zoomEnabled
                ? (float) activeLevel.getMultiplier()
                : 1.0f;

        currentMultiplier = Mth.lerp(0.35f, currentMultiplier, targetMultiplier);
        if (Math.abs(currentMultiplier - 1.0f) < 0.002f && !zooming) {
            currentMultiplier = 1.0f;
            return originalFov;
        }
        return originalFov / currentMultiplier;
    }

    public static void renderHud(GuiGraphicsExtractor graphics) {
        TweaksConfig cfg = TweaksConfig.INSTANCE;
        if (!zooming || !cfg.zoomEnabled || !cfg.zoomShowIndicator) {
            com.lockjinns.core.render.HudClearanceRegistry.clear("lock-tweaks:zoom");
            return;
        }

        double activeMultiplier = activeLevel.getMultiplier();
        int baseW = NumberRenderer.getTinyDecimalMultiplierWidth(activeMultiplier) + 2;
        int baseH = 7;

        float scale = Mth.clamp(cfg.zoomIndicatorScale / 100.0f, 0.5f, 2.0f);
        int scaledW = Math.round(baseW * scale);
        int scaledH = Math.round(baseH * scale);

        int priorOffset = com.lockjinns.core.render.HudClearanceRegistry.getPriorOffset(cfg.zoomIndicatorAnchor, "lock-tweaks:zoom");
        if (cfg.zoomIndicatorAnchor != ScreenAnchor.BOTTOM_CENTER) {
            com.lockjinns.core.render.HudClearanceRegistry.claim(cfg.zoomIndicatorAnchor, "lock-tweaks:zoom", scaledH + 4);
        } else {
            com.lockjinns.core.render.HudClearanceRegistry.clear("lock-tweaks:zoom");
        }

        int x = cfg.zoomIndicatorAnchor.resolveX(graphics.guiWidth(), scaledW, cfg.zoomIndicatorOffsetX);
        int y = resolveIndicatorY(cfg, graphics.guiHeight(), scaledH, priorOffset);

        graphics.pose().pushMatrix();
        graphics.pose().translate((float) x, (float) y);
        graphics.pose().scale(scale, scale);

        NumberRenderer.drawTinyDecimalMultiplier(graphics, 1, 1, activeMultiplier, 0xFFFFFFFF);

        graphics.pose().popMatrix();
    }

    private static int resolveIndicatorY(TweaksConfig cfg, int screenHeight, int elementHeight, int priorOffset) {
        if (cfg.zoomIndicatorAnchor != ScreenAnchor.BOTTOM_CENTER) {
            return com.lockjinns.core.render.HudClearanceRegistry.resolveStackedY(
                    cfg.zoomIndicatorAnchor, screenHeight, elementHeight, cfg.zoomIndicatorOffsetY, priorOffset
            );
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.gameMode != null && mc.gameMode.canHurtPlayer() && mc.player != null) {
            // Center vertically in the 9px row between Armor (left) and Toughness (right) at screenHeight - 49
            int rowTopY = screenHeight - 49;
            int centeredY = rowTopY + ((9 - elementHeight) / 2);
            return centeredY - priorOffset + cfg.zoomIndicatorOffsetY;
        }

        // Creative / Spectator fallback: sit neatly above the hotbar
        return (screenHeight - 24) - elementHeight - 4 - priorOffset + cfg.zoomIndicatorOffsetY;
    }
}
