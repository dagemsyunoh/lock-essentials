package com.lockjinns.client.hud;

import com.lockjinns.client.config.HudConfig;
import net.minecraft.client.DeltaTracker;
import net.minecraft.util.Mth;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;

public class PaperdollHud {
    private static int lingerTicks = 0;
    private static int remainingRidingTicks = 0;

    public static void tick(Minecraft mc) {
        if (mc.player == null || mc.isPaused()) return;
        HudConfig cfg = HudConfig.INSTANCE;
        if (!cfg.paperdollEnabled || !cfg.paperdollOnAction) {
            lingerTicks = 0;
            remainingRidingTicks = 0;
            return;
        }

        if (isPerformingAnyAction(mc.player)) {
            lingerTicks = 20; // 1.0s linger after action stops
        } else if (lingerTicks > 0) {
            lingerTicks--;
        }

        if (mc.player.isPassenger()) {
            remainingRidingTicks = 18;
        } else if (remainingRidingTicks > 0) {
            remainingRidingTicks--;
        }
    }

    private static boolean isPerformingAnyAction(LocalPlayer player) {
        if (player.isCrouching()) return true;

        if (remainingRidingTicks == 0) {
            if (player.isSprinting() || player.canSpawnSprintParticle()) return true;
            if (!player.isVisuallyCrawling() && player.isVisuallySwimming() && player.getSwimAmount(1.0F) > 0.0F) return true;
        }

        return player.isVisuallyCrawling()
                || player.getAbilities().flying
                || player.isFallFlying()
                || player.isPassenger()
                || player.isAutoSpinAttack()
                || player.isUsingItem();
    }

    public static boolean isCurrentlyVisible(LocalPlayer player) {
        HudConfig cfg = HudConfig.INSTANCE;
        if (!cfg.paperdollEnabled || player == null || player.isSpectator()) return false;
        return !cfg.paperdollOnAction || isPerformingAnyAction(player) || lingerTicks > 0;
    }

    public static void render(GuiGraphicsExtractor graphics, DeltaTracker tickCounter) {
        HudConfig cfg = HudConfig.INSTANCE;
        if (!cfg.paperdollEnabled) {
            HudLayoutManager.resetModule(HudLayoutManager.Module.PAPERDOLL);
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            HudLayoutManager.resetModule(HudLayoutManager.Module.PAPERDOLL);
            return;
        }

        if (!isCurrentlyVisible(player)) {
            return;
        }

        float scale = Mth.clamp(cfg.paperdollScale / 100.0f, 0.5f, 2.0f);
        int boxWidth = Math.max(18, Math.round(36 * scale));
        int boxHeight = Math.max(26, Math.round(52 * scale));
        int modelScale = Math.max(11, Math.round(22 * scale));

        // X position stays fixed to paperdollAnchor + paperdollOffsetX
        int x1 = cfg.paperdollAnchor.resolveX(graphics.guiWidth(), boxWidth, cfg.paperdollOffsetX);

        // Y position smoothly stacks below/above any other enabled HUD sharing the same anchor
        int y1 = HudLayoutManager.resolveStackedY(
                HudLayoutManager.Module.PAPERDOLL,
                cfg.paperdollAnchor,
                graphics.guiHeight(),
                boxHeight,
                cfg.paperdollOffsetY
        );

        int x2 = x1 + boxWidth;
        int y2 = y1 + boxHeight;

        float lookX = x1 + (boxWidth / 2.0f) - (12.0f * scale);
        float lookY = y1 + (boxHeight / 2.0f) - (10.0f * scale);

        InventoryScreen.extractEntityInInventoryFollowsMouse(
                graphics,
                x1,
                y1,
                x2,
                y2,
                modelScale,
                0.0625f,
                lookX,
                lookY,
                player
        );
    }
}
