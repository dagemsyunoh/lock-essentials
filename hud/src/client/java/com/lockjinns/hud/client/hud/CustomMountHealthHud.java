package com.lockjinns.hud.client.hud;

import com.lockjinns.core.render.NumberRenderer;
import com.lockjinns.hud.client.config.HudConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

public class CustomMountHealthHud {
    private static final Identifier VEHICLE_CONTAINER =
            Identifier.withDefaultNamespace("hud/heart/vehicle_container");
    private static final Identifier VEHICLE_FULL =
            Identifier.fromNamespaceAndPath("lock-core", "hud/heart/vehicle_full");
    private static final Identifier VEHICLE_HALF_MIRRORED =
            Identifier.fromNamespaceAndPath("lock-core", "hud/heart/vehicle_half_mirrored");

    public static void render(GuiGraphicsExtractor graphics) {
        HudConfig cfg = HudConfig.INSTANCE;
        if (!cfg.mountHealthEnabled) return;

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;
        if (!(player.getVehicle() instanceof LivingEntity mount) || !mount.showVehicleHealth()) return;

        int currentHp = Mth.ceil(mount.getHealth());
        int maxHp = Math.max(2, Mth.ceil(mount.getMaxHealth()));

        int rightEdgeX = graphics.guiWidth() / 2 + 91;
        int baseY = getMountHealthBaseY(graphics.guiHeight(), cfg);

        if (cfg.mountHealthSingleRowStack) {
            renderSingleRowStacked(graphics, rightEdgeX, baseY, currentHp, maxHp);
        } else {
            renderMultiRow(graphics, rightEdgeX, baseY, currentHp, maxHp);
        }

        if (cfg.mountHealthNumericText) {
            int rowCount = cfg.mountHealthSingleRowStack ? 1 : Math.clamp(Mth.ceil(maxHp / 20.0f), 1, 3);
            int topRowY = baseY - (rowCount - 1) * 10;

            NumberRenderer.drawTinyFraction(
                    graphics,
                    rightEdgeX - 1,
                    topRowY - 8,
                    currentHp,
                    maxHp,
                    0xFFFFFFFF
            );
        }
    }

    public static int getMountHealthBaseY(int screenHeight, HudConfig cfg) {
        int lift = HudBarState.getExtraBarLift();
        int hungerShift = cfg.hungerEnabled ? (cfg.hungerNumericText ? 17 : 10) : 0;
        return screenHeight - 39 - lift - hungerShift;
    }

    public static int getMountHealthTotalHeight(LivingEntity mount, HudConfig cfg) {
        if (mount == null || !mount.showVehicleHealth()) return 0;
        int maxHp = Math.max(2, Mth.ceil(mount.getMaxHealth()));
        if (!cfg.mountHealthEnabled) {
            int rows = Math.clamp(Mth.ceil(maxHp / 20.0f), 1, 3);
            return rows * 10;
        }
        int rows = cfg.mountHealthSingleRowStack ? 1 : Math.clamp(Mth.ceil(maxHp / 20.0f), 1, 3);
        return rows * 10 + (cfg.mountHealthNumericText ? 7 : 0);
    }

    private static void renderSingleRowStacked(GuiGraphicsExtractor graphics, int rightEdgeX, int baseY, int currentHp, int maxHp) {
        int totalContainers = Math.min(10, Mth.ceil(maxHp / 2.0f));
        int tierHp = currentHp <= 20 ? currentHp : ((currentHp % 20 == 0) ? 20 : (currentHp % 20));
        boolean hasOverflow = currentHp > 20;

        for (int i = 0; i < totalContainers; i++) {
            int x = rightEdgeX - (i + 1) * 8 - 1;
            int slotStart = i * 2;

            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, VEHICLE_CONTAINER, x, baseY, 9, 9);

            if (hasOverflow) {
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, VEHICLE_FULL, x, baseY, 9, 9, 0xFF705040);
            }

            if (currentHp > 0) {
                if (slotStart + 1 < tierHp) {
                    graphics.blitSprite(RenderPipelines.GUI_TEXTURED, VEHICLE_FULL, x, baseY, 9, 9);
                } else if (slotStart < tierHp) {
                    graphics.blitSprite(RenderPipelines.GUI_TEXTURED, VEHICLE_HALF_MIRRORED, x, baseY, 9, 9);
                }
            }
        }

        if (maxHp > 20) {
            NumberRenderer.drawMultiplier(graphics, rightEdgeX - 2, baseY, Math.max(currentHp, 21), false, 0xFFFFFFFF);
        }
    }

    private static void renderMultiRow(GuiGraphicsExtractor graphics, int rightEdgeX, int baseY, int currentHp, int maxHp) {
        int maxHearts = Math.min(30, Mth.ceil(maxHp / 2.0f));
        int totalRows = Math.max(1, Mth.ceil(maxHearts / 10.0f));

        for (int row = 0; row < totalRows; row++) {
            int y = baseY - row * 10;
            int rowStartHeart = row * 10;
            int heartsInRow = Math.min(10, maxHearts - rowStartHeart);

            for (int i = 0; i < heartsInRow; i++) {
                int x = rightEdgeX - (i + 1) * 8 - 1;
                int hpStart = (rowStartHeart + i) * 2;

                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, VEHICLE_CONTAINER, x, y, 9, 9);

                if (hpStart + 1 < currentHp) {
                    graphics.blitSprite(RenderPipelines.GUI_TEXTURED, VEHICLE_FULL, x, y, 9, 9);
                } else if (hpStart < currentHp) {
                    graphics.blitSprite(RenderPipelines.GUI_TEXTURED, VEHICLE_HALF_MIRRORED, x, y, 9, 9);
                }
            }
        }
    }
}
