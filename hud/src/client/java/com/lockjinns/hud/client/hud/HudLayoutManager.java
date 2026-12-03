package com.lockjinns.hud.client.hud;

import com.lockjinns.core.config.ScreenAnchor;
import com.lockjinns.core.render.HudClearanceRegistry;
import com.lockjinns.hud.client.config.HudConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.effect.MobEffectInstance;

import java.util.HashMap;
import java.util.Map;

public class HudLayoutManager {
    public enum Module {
        TARGET_INFO,
        EFFECTS,
        PAPERDOLL,
        WORLD_INFO,
        DURABILITY,
        PICKUP
    }

    private static final Module[] PRIORITY_ORDER = {
            Module.TARGET_INFO,
            Module.EFFECTS,
            Module.PAPERDOLL,
            Module.WORLD_INFO,
            Module.DURABILITY,
            Module.PICKUP
    };

    private static final int GAP = 1;
    private static final Map<Module, Float> SMOOTHED_Y = new HashMap<>();
    private static final Map<Module, Long> LAST_FRAME_MS = new HashMap<>();

    /**
     * Resolves a smoothly animated Y position for any modular HUD element, automatically
     * stacking elements that share the same HudAnchor without overlapping.
     */
    public static int resolveStackedY(Module self, ScreenAnchor anchor, int screenHeight, int selfHeight, int userOffsetY) {
        String sourceId = "lock-hud:" + self.name();
        if (selfHeight > 0) {
            HudClearanceRegistry.claim(anchor, sourceId, selfHeight + GAP);
        } else {
            HudClearanceRegistry.clear(sourceId);
        }

        int baseY = anchor.resolveY(screenHeight, selfHeight, userOffsetY);
        int targetY = baseY;

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        HudConfig cfg = HudConfig.INSTANCE;

        if (player != null) {
            boolean stackUpward = anchor == ScreenAnchor.BOTTOM_LEFT
                    || anchor == ScreenAnchor.BOTTOM_CENTER
                    || anchor == ScreenAnchor.BOTTOM_RIGHT;

            int accumulatedShift = HudClearanceRegistry.getExternalOffset(anchor, "lock-hud:");
            for (Module other : PRIORITY_ORDER) {
                if (other == self) break;
                if (getModuleAnchor(other, cfg) != anchor) continue;

                int otherHeight = getVisibleModuleHeight(other, player, cfg);
                if (otherHeight > 0) {
                    accumulatedShift += otherHeight + GAP;
                }
            }

            targetY = stackUpward ? (baseY - accumulatedShift) : (baseY + accumulatedShift);
        }

        // Smooth frame-rate-independent Y transition
        long now = Util.getMillis();
        Float prevY = SMOOTHED_Y.get(self);
        Long prevMs = LAST_FRAME_MS.get(self);

        float nextY;
        if (prevY == null || prevMs == null || prevMs == 0L) {
            nextY = targetY;
        } else {
            float dtSeconds = Math.min(0.1f, (now - prevMs) / 1000.0f);
            float blend = 1.0f - (float) Math.exp(-16.0f * dtSeconds);
            nextY = Mth.lerp(blend, prevY, (float) targetY);
            if (Math.abs(targetY - nextY) < 0.25f) {
                nextY = targetY;
            }
        }

        SMOOTHED_Y.put(self, nextY);
        LAST_FRAME_MS.put(self, now);
        return Math.round(nextY);
    }

    public static void resetModule(Module self) {
        SMOOTHED_Y.remove(self);
        LAST_FRAME_MS.remove(self);
        HudClearanceRegistry.clear("lock-hud:" + self.name());
    }

    private static ScreenAnchor getModuleAnchor(Module module, HudConfig cfg) {
        return switch (module) {
            case TARGET_INFO -> cfg.targetInfoAnchor;
            case EFFECTS -> cfg.effectsAnchor;
            case PAPERDOLL -> cfg.paperdollAnchor;
            case WORLD_INFO -> cfg.infoPanelAnchor;
            case DURABILITY -> cfg.durabilityAnchor;
            case PICKUP -> cfg.pickupAnchor;
        };
    }

    private static int getVisibleModuleHeight(Module module, LocalPlayer player, HudConfig cfg) {
        return switch (module) {
            case TARGET_INFO -> cfg.targetInfoEnabled ? TargetInfoHud.getCurrentHeight() : 0;
            case EFFECTS -> {
                if (!cfg.effectsEnabled || !hasVisibleEffects(player)) yield 0;
                float scale = Mth.clamp(cfg.effectsScale / 100.0f, 0.5f, 2.0f);
                int boxSize = Math.max(9, Math.round(18 * scale));
                boolean showText = cfg.effectsTimerMode != null && cfg.effectsTimerMode.showsText();
                yield boxSize + (showText ? 10 : 0);
            }
            case PAPERDOLL -> {
                if (!cfg.paperdollEnabled || PaperdollHud.isHidden(player)) yield 0;
                float scale = Mth.clamp(cfg.paperdollScale / 100.0f, 0.5f, 2.0f);
                yield Math.max(26, Math.round(52 * scale));
            }
            case WORLD_INFO -> WorldInfoHud.getCurrentHeight(player);
            case DURABILITY -> {
                if (!cfg.durabilityEnabled) yield 0;
                yield (22 + 2) * 4 - 2; // Exact 94px height of all 4 22x22 hotbar-sized armor slot frames
            }
            case PICKUP -> {
                if (!cfg.pickupEnabled || !PickupNotifierHud.hasActiveEntries()) yield 0;
                yield PickupNotifierHud.getCurrentHeight();
            }
        };
    }

    private static boolean hasVisibleEffects(LocalPlayer player) {
        for (MobEffectInstance inst : player.getActiveEffects()) {
            if (inst.showIcon()) return true;
        }
        return false;
    }
}
