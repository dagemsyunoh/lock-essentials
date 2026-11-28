package com.lockjinns.client.hud;

import com.lockjinns.client.config.HudConfig;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class StatusEffectBarsHud {
    private static final Identifier EFFECT_BG_AMBIENT = Identifier.withDefaultNamespace("hud/effect_background_ambient");
    private static final Identifier EFFECT_BG_REGULAR = Identifier.withDefaultNamespace("hud/effect_background");
    private static final Map<Holder<MobEffect>, Integer> MAX_DURATIONS = new HashMap<>();

    // Shared layout state so PaperdollHud can center horizontally beneath active effects
    private static boolean hasRenderedThisFrame = false;
    private static int lastCenterX = 0;
    private static int lastBottomY = 0;

    public static boolean isRenderingEffects() {
        return hasRenderedThisFrame;
    }

    public static int getLastCenterX() {
        return lastCenterX;
    }

    public static int getLastBottomY() {
        return lastBottomY;
    }

    public static void render(GuiGraphicsExtractor graphics, DeltaTracker tickCounter) {
        hasRenderedThisFrame = false;

        HudConfig cfg = HudConfig.INSTANCE;
        if (!cfg.effectsEnabled) {
            HudLayoutManager.resetModule(HudLayoutManager.Module.EFFECTS);
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.gui.screen() != null) {
            HudLayoutManager.resetModule(HudLayoutManager.Module.EFFECTS);
            return;
        }

        Collection<MobEffectInstance> effects = player.getActiveEffects();
        if (effects.isEmpty()) {
            MAX_DURATIONS.clear();
            HudLayoutManager.resetModule(HudLayoutManager.Module.EFFECTS);
            return;
        }

        List<MobEffectInstance> visible = new ArrayList<>();
        for (MobEffectInstance inst : effects) {
            if (inst.showIcon()) {
                visible.add(inst);
                if (!inst.isInfiniteDuration()) {
                    MAX_DURATIONS.merge(inst.getEffect(), inst.getDuration(), Math::max);
                }
            }
        }
        MAX_DURATIONS.keySet().removeIf(holder -> !player.hasEffect(holder));

        if (visible.isEmpty()) {
            HudLayoutManager.resetModule(HudLayoutManager.Module.EFFECTS);
            return;
        }

        float scale = Mth.clamp(cfg.effectsScale / 100.0f, 0.5f, 2.0f);
        int boxSize = Math.max(9, Math.round(18 * scale));
        int iconSize = Math.max(6, Math.round(14 * scale));
        int iconPad = (boxSize - iconSize) / 2;
        int spacing = Math.max(1, Math.round(2 * scale));

        boolean showBar = cfg.effectsTimerMode == null || cfg.effectsTimerMode.showsBar();
        boolean showText = cfg.effectsTimerMode != null && cfg.effectsTimerMode.showsText();

        int totalWidth = visible.size() * (boxSize + spacing) - spacing;
        int totalHeight = boxSize + (showText ? 10 : 0);

        int startX = cfg.effectsAnchor.resolveX(graphics.guiWidth(), totalWidth, cfg.effectsOffsetX);
        int startY = HudLayoutManager.resolveStackedY(
                HudLayoutManager.Module.EFFECTS,
                cfg.effectsAnchor,
                graphics.guiHeight(),
                totalHeight,
                cfg.effectsOffsetY
        );
        Font font = mc.font;

        for (int i = 0; i < visible.size(); i++) {
            MobEffectInstance inst = visible.get(i);
            int x = startX + i * (boxSize + spacing);
            int y = startY;

            Identifier bg = inst.isAmbient() ? EFFECT_BG_AMBIENT : EFFECT_BG_REGULAR;
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, bg, x, y, boxSize, boxSize);

            Identifier iconSprite = Hud.getMobEffectSprite(inst.getEffect());
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, iconSprite, x + iconPad, y + iconPad, iconSize, iconSize);

            if (showBar) {
                int barPad = Math.max(1, Math.round(2 * scale));
                int barHeight = Math.max(1, Math.round(2 * scale));
                int barX = x + barPad;
                int barY = y + boxSize - barPad - barHeight;
                int fullBarWidth = Math.max(2, boxSize - barPad * 2);

                graphics.fill(barX, barY, barX + fullBarWidth, barY + barHeight, 0xCC000000);

                float progress = 1.0f;
                if (!inst.isInfiniteDuration()) {
                    int maxDur = Math.max(1, MAX_DURATIONS.getOrDefault(inst.getEffect(), inst.getDuration()));
                    progress = Mth.clamp((float) inst.getDuration() / (float) maxDur, 0.0f, 1.0f);
                }

                int fillWidth = Math.max(1, Math.round(fullBarWidth * progress));
                int barColor = inst.getEffect().value().isBeneficial() ? 0xFF55FF55 : 0xFFFF5555;
                graphics.fill(barX, barY, barX + fillWidth, barY + barHeight, barColor);
            }

            if (showText) {
                String label = inst.isInfiniteDuration() ? "∞" : formatTicks(inst.getDuration());
                int textWidth = font.width(label);
                graphics.text(font, label, x + (boxSize - textWidth) / 2, y + boxSize + 1, 0xFFEEEEEE, true);
            }
        }

        hasRenderedThisFrame = true;
        lastCenterX = startX + (totalWidth / 2);
        lastBottomY = startY + totalHeight;
    }

    private static String formatTicks(int ticks) {
        int totalSeconds = Math.max(0, ticks / 20);
        int minutes = totalSeconds / 60;
        int seconds = totalSeconds % 60;
        return String.format("%d:%02d", minutes, seconds);
    }
}
