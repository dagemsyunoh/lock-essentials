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
    private static final Module[] PRIORITY_ORDER = {
            Module.TARGET_INFO,
            Module.EFFECTS,
            Module.PAPERDOLL,
            Module.WORLD_INFO,
            Module.DURABILITY,
            Module.PICKUP,
            Module.WARNINGS
    };

    /**
     * Resolves a smoothly animated Y position for any modular HUD element, automatically
     * stacking elements that share the same HudAnchor without overlapping.
     */
    public static int resolveStackedY(Module self, ScreenAnchor anchor, int screenHeight, int selfHeight, int userOffsetY) {
        HudClearanceRegistry.clear("lock-hud:" + self.name());

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        HudConfig cfg = HudConfig.INSTANCE;

        int baseY = anchor.resolveY(screenHeight, selfHeight, userOffsetY);
        if (player != null && anchor == ScreenAnchor.BOTTOM_CENTER) {
            boolean hasStatusBars = mc.gameMode != null && mc.gameMode.canHurtPlayer();
            int bottomBarsTop = screenHeight - (hasStatusBars ? 53 : 25);
            int tooltipTopY = HeldItemTooltipHud.getActiveTooltipTopY();
            if (tooltipTopY > bottomBarsTop - 40 && tooltipTopY < screenHeight) {
                bottomBarsTop = Math.min(bottomBarsTop, tooltipTopY - 3);
            }
            baseY = bottomBarsTop - selfHeight + userOffsetY;
        }
        int targetY = baseY;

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

    private static final int GAP = 1;
    private static final Map<Module, Float> SMOOTHED_Y = new HashMap<>();
    private static final Map<Module, Long> LAST_FRAME_MS = new HashMap<>();

    public static int clampBottomClearanceX(ScreenAnchor anchor, int screenWidth, int x, int width) {
        if (anchor == null || !anchor.name().startsWith("BOTTOM") || anchor == ScreenAnchor.BOTTOM_CENTER) {
            return x;
        }
        int hotbarLeft = (screenWidth / 2) - 120;
        int hotbarRight = (screenWidth / 2) + 95;
        if (anchor.name().endsWith("RIGHT") && x < hotbarRight) {
            return hotbarRight;
        }
        if (anchor.name().endsWith("LEFT") && (x + width) > hotbarLeft) {
            return Math.max(4, hotbarLeft - width);
        }
        return x;
    }

    public static void resetModule(Module self) {
        SMOOTHED_Y.remove(self);
        LAST_FRAME_MS.remove(self);
        HudClearanceRegistry.clear("lock-hud:" + self.name());
    }

    public static void drawScaledNotificationCard(
            net.minecraft.client.gui.GuiGraphicsExtractor graphics,
            net.minecraft.client.gui.Font font,
            int groupX,
            int boxY,
            int maxScaledW,
            float scale,
            boolean alignLeft,
            boolean alignRight,
            net.minecraft.world.item.ItemStack icon,
            java.util.List<net.minecraft.util.FormattedCharSequence> lines,
            int innerHeight,
            int maxLineW,
            float alphaRatio,
            int borderColor
    ) {
        int alpha = Math.max(25, Math.round(alphaRatio * 255.0f));
        int textColor = (alpha << 24) | 0x00FFFFFF;

        int iconSize = 16;
        int iconGap = 4;
        int lineHeight = 10;
        int padX = 4;
        int padY = 2;

        int baseW = padX * 2 + iconSize + iconGap + maxLineW;
        int baseH = innerHeight + padY * 2;
        int scaledW = Math.round(baseW * scale);

        int boxX;
        if (alignLeft) {
            boxX = groupX;
        } else if (alignRight) {
            boxX = groupX + maxScaledW - scaledW;
        } else {
            boxX = groupX + (maxScaledW - scaledW) / 2;
        }

        int textBlockHeight = lines.size() * lineHeight;
        int textStartY = padY + Math.max(0, (innerHeight - textBlockHeight) / 2) + 1;
        int iconY = padY + Math.max(0, (innerHeight - iconSize) / 2);

        graphics.pose().pushMatrix();
        graphics.pose().translate((float) boxX, (float) boxY);
        graphics.pose().scale(scale, scale);

        HeldItemTooltipHud.drawCard(graphics, 0, 0, baseW, baseH, alphaRatio, borderColor);
        if (alignRight) {
            int rightEdge = baseW - padX;
            graphics.item(icon, rightEdge - iconSize, iconY);
            for (int i = 0; i != lines.size(); i++) {
                var line = lines.get(i);
                int lineW = font.width(line);
                graphics.text(font, line, rightEdge - iconSize - iconGap - lineW, textStartY + i * lineHeight, textColor, true);
            }
        } else {
            graphics.item(icon, padX, iconY);
            for (int i = 0; i != lines.size(); i++) {
                graphics.text(font, lines.get(i), padX + iconSize + iconGap, textStartY + i * lineHeight, textColor, true);
            }
        }

        graphics.pose().popMatrix();
    }

    private static ScreenAnchor getModuleAnchor(Module module, HudConfig cfg) {
        return switch (module) {
            case TARGET_INFO -> cfg.targetInfoAnchor;
            case EFFECTS -> cfg.effectsAnchor;
            case PAPERDOLL -> cfg.paperdollAnchor;
            case WORLD_INFO -> cfg.infoPanelAnchor;
            case DURABILITY -> cfg.durabilityAnchor;
            case PICKUP -> cfg.pickupAnchor;
            case WARNINGS -> cfg.warningAnchor;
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
            case WARNINGS -> NotificationWarningHud.getCurrentHeight();
        };
    }

    public enum Module {
        TARGET_INFO,
        EFFECTS,
        PAPERDOLL,
        WORLD_INFO,
        DURABILITY,
        PICKUP,
        WARNINGS
    }

    private static boolean hasVisibleEffects(LocalPlayer player) {
        for (MobEffectInstance inst : player.getActiveEffects()) {
            if (inst.showIcon()) return true;
        }
        return false;
    }
}
