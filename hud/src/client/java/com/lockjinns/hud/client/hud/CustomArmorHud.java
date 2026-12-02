package com.lockjinns.hud.client.hud;

import com.lockjinns.core.render.NumberRenderer;
import com.lockjinns.core.render.RenderUtils;
import com.lockjinns.hud.client.config.HudConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;

import java.util.Locale;

public class CustomArmorHud {
    private static final Identifier VANILLA_ARMOR_EMPTY = Identifier.withDefaultNamespace("hud/armor_empty");
    private static final Identifier VANILLA_ARMOR_HALF = Identifier.withDefaultNamespace("hud/armor_half");
    private static final Identifier VANILLA_ARMOR_FULL = Identifier.withDefaultNamespace("hud/armor_full");

    // Custom Toughness Sprites (assets/lock-hud/textures/gui/sprites/hud/toughness/*.png)
    private static final Identifier TOUGHNESS_EMPTY =
            Identifier.fromNamespaceAndPath("lock-core", "textures/gui/sprites/hud/toughness/empty.png");
    private static final Identifier TOUGHNESS_FULL =
            Identifier.fromNamespaceAndPath("lock-core", "textures/gui/sprites/hud/toughness/full.png");
    private static final Identifier TOUGHNESS_HALF_MIRRORED =
            Identifier.fromNamespaceAndPath("lock-core", "textures/gui/sprites/hud/toughness/half_mirrored.png");
    private static final Identifier TOUGHNESS_LAYER_FULL =
            Identifier.fromNamespaceAndPath("lock-core", "textures/gui/sprites/hud/toughness/layer_full.png");
    private static final Identifier TOUGHNESS_MIXED_MIRRORED =
            Identifier.fromNamespaceAndPath("lock-core", "textures/gui/sprites/hud/toughness/mixed_mirrored.png");

    public static void render(GuiGraphicsExtractor graphics) {
        HudConfig cfg = HudConfig.INSTANCE;
        if (!cfg.armorEnabled) return;

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || player.isCreative() || player.isSpectator()) return;

        int totalArmor = player.getArmorValue();
        int screenWidth = graphics.guiWidth();
        int screenHeight = graphics.guiHeight();

        boolean airBubblesVisible = player.isEyeInFluid(FluidTags.WATER)
                || player.getAirSupply() < player.getMaxAirSupply();

        int mountStackHeight = 0;
        if (player.getVehicle() instanceof LivingEntity mount && mount.showVehicleHealth()) {
            mountStackHeight = CustomMountHealthHud.getMountHealthTotalHeight(mount, cfg);
        }

        int lift = HudBarState.getExtraBarLift();
        int leftX = screenWidth / 2 - 91;
        int vanillaExtraHeartLift = cfg.healthEnabled ? 0 : getVanillaExtraHealthHeight(player);
        int armorBaseY = screenHeight - 49 - lift - ((cfg.healthEnabled && cfg.healthNumericText) ? 7 : 0) - vanillaExtraHeartLift;

        int hungerShift = (cfg.hungerEnabled && cfg.hungerNumericText) ? 7 : 0;
        int toughnessBaseY = (mountStackHeight > 0)
                ? (screenHeight - 39 - lift - hungerShift - mountStackHeight - 10 - (airBubblesVisible ? 10 : 0))
                : (screenHeight - 49 - lift - hungerShift - (airBubblesVisible ? 10 : 0));

        if (totalArmor > 0) {
            ItemStack footStack = player.getItemBySlot(EquipmentSlot.FEET);
            int footArmor = RenderUtils.getSlotArmor(footStack, EquipmentSlot.FEET);
            String footMaterial = RenderUtils.resolveArmorMaterialName(footStack);

            ItemStack legStack = player.getItemBySlot(EquipmentSlot.LEGS);
            int legArmor = RenderUtils.getSlotArmor(legStack, EquipmentSlot.LEGS);
            String legMaterial = RenderUtils.resolveArmorMaterialName(legStack);

            ItemStack chestStack = player.getItemBySlot(EquipmentSlot.CHEST);
            int chestArmor = RenderUtils.getSlotArmor(chestStack, EquipmentSlot.CHEST);
            String chestMaterial = RenderUtils.resolveArmorMaterialName(chestStack);

            ItemStack headStack = player.getItemBySlot(EquipmentSlot.HEAD);
            String headMaterial = RenderUtils.resolveArmorMaterialName(headStack);

            for (int n = 0; n < 10; ++n) {
                int x = leftX + n * 8;
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, VANILLA_ARMOR_EMPTY, x, armorBaseY, 9, 9);
            }

            int maxRows = (int) Math.ceil(totalArmor / 20.0);

            for (int row = 0; row < maxRows; row++) {
                int rowOffset = row * 20;
                int rowTint = (row < maxRows - 1) ? 0xFF484848 : 0xFFFFFFFF;

                for (int n = 0; n < 10; ++n) {
                    int pointIndex = rowOffset + (n * 2 + 1);
                    if (pointIndex > totalArmor) break;

                    int x = leftX + n * 8;
                    boolean hasRightHalf = (pointIndex + 1) <= totalArmor;

                    if (!cfg.armorMaterialColors) {
                        Identifier sprite = hasRightHalf ? VANILLA_ARMOR_FULL : VANILLA_ARMOR_HALF;
                        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, armorBaseY, 9, 9, rowTint);
                        continue;
                    }

                    String leftMat = getMaterialAtPoint(pointIndex, footArmor, footMaterial, legArmor, legMaterial, chestArmor, chestMaterial, headMaterial);

                    if (!hasRightHalf) {
                        graphics.blit(RenderPipelines.GUI_TEXTURED, getTexture(leftMat, IconShape.HALF1), x, armorBaseY, 0, 0, 9, 9, 9, 9, rowTint);
                    } else {
                        String rightMat = getMaterialAtPoint(pointIndex + 1, footArmor, footMaterial, legArmor, legMaterial, chestArmor, chestMaterial, headMaterial);
                        if (leftMat.equals(rightMat)) {
                            graphics.blit(RenderPipelines.GUI_TEXTURED, getTexture(leftMat, IconShape.FULL), x, armorBaseY, 0, 0, 9, 9, 9, 9, rowTint);
                        } else {
                            graphics.blit(RenderPipelines.GUI_TEXTURED, getTexture(leftMat, IconShape.HALF1), x, armorBaseY, 0, 0, 9, 9, 9, 9, rowTint);
                            graphics.blit(RenderPipelines.GUI_TEXTURED, getTexture(rightMat, IconShape.HALF2), x, armorBaseY, 0, 0, 9, 9, 9, 9, rowTint);
                        }
                    }
                }
            }

            if (cfg.armorMultiplierBadge && maxRows > 1) {
                NumberRenderer.drawMultiplier(graphics, leftX - 2, armorBaseY, totalArmor, true, 0xFFFFFFFF);
            }

            if (cfg.armorNumericText) {
                String numStr = String.valueOf(totalArmor);
                String denStr = "20";
                int totalWidth = (numStr.length() + 1 + denStr.length()) * 4 - 1;
                NumberRenderer.drawTinyFraction(
                        graphics,
                        leftX + 1 + totalWidth,
                        armorBaseY - 8,
                        totalArmor,
                        20,
                        0xFFFFFFFF
                );
            }
        }

        if (cfg.toughnessEnabled) {
            double toughnessVal = player.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
            int toughness = Mth.floor(toughnessVal);
            if (toughness > 0) {
                int rightEdgeX = screenWidth / 2 + 91;
                renderToughnessBar(graphics, rightEdgeX, toughnessBaseY, toughness, cfg.toughnessHideEmpty);

                if (cfg.toughnessNumericText) {
                    NumberRenderer.drawTinyFraction(
                            graphics,
                            rightEdgeX - 1,
                            toughnessBaseY - 8,
                            toughness,
                            20,
                            0xFFFFFFFF
                    );
                }
            }
        }
    }

    private static void renderToughnessBar(GuiGraphicsExtractor graphics, int rightEdgeX, int y, int toughness, boolean hideEmpty) {
        int multiplier = Math.max(1, (int) Math.ceil(toughness / 20.0));
        int tierPoints = toughness % 20;
        if (tierPoints == 0) tierPoints = 20;

        int iconCount = (hideEmpty && multiplier == 1)
                ? Math.clamp((int) Math.ceil(toughness / 2.0), 1, 10)
                : 10;

        for (int i = 0; i < iconCount; i++) {
            int x = rightEdgeX - (i + 1) * 8 - 1;
            int pointStart = i * 2;

            graphics.blit(RenderPipelines.GUI_TEXTURED, TOUGHNESS_EMPTY, x, y, 0, 0, 9, 9, 9, 9);

            if (multiplier == 1) {
                if (pointStart + 1 < tierPoints) {
                    graphics.blit(RenderPipelines.GUI_TEXTURED, TOUGHNESS_FULL, x, y, 0, 0, 9, 9, 9, 9);
                } else if (pointStart < tierPoints) {
                    graphics.blit(RenderPipelines.GUI_TEXTURED, TOUGHNESS_HALF_MIRRORED, x, y, 0, 0, 9, 9, 9, 9);
                }
            } else {
                if (pointStart + 1 < tierPoints) {
                    graphics.blit(RenderPipelines.GUI_TEXTURED, TOUGHNESS_LAYER_FULL, x, y, 0, 0, 9, 9, 9, 9);
                } else if (pointStart < tierPoints) {
                    graphics.blit(RenderPipelines.GUI_TEXTURED, TOUGHNESS_MIXED_MIRRORED, x, y, 0, 0, 9, 9, 9, 9);
                } else {
                    graphics.blit(RenderPipelines.GUI_TEXTURED, TOUGHNESS_FULL, x, y, 0, 0, 9, 9, 9, 9);
                }
            }
        }

        if (toughness > 20) {
            NumberRenderer.drawMultiplier(graphics, rightEdgeX - 2, y, toughness, false, 0xFFFFFFFF);
        }
    }

    private static int getVanillaExtraHealthHeight(LocalPlayer player) {
        float maxHealth = Math.max(20.0f, (float) player.getAttributeValue(Attributes.MAX_HEALTH));
        int absorption = Mth.ceil(player.getAbsorptionAmount());
        int totalHearts = Mth.ceil((maxHealth + absorption) / 2.0f);
        int heartRows = Math.max(1, Mth.ceil(totalHearts / 10.0f));
        if (heartRows == 1) return 0;
        int rowHeight = Math.max(10 - (heartRows - 2), 3);
        return (heartRows - 1) * rowHeight;
    }

    private static String getMaterialAtPoint(int point, int footArmor, String footMat, int legArmor, String legMat, int chestArmor, String chestMat, String headMat) {
        if (point <= footArmor) return footMat;
        if (point <= footArmor + legArmor) return legMat;
        if (point <= footArmor + legArmor + chestArmor) return chestMat;
        return headMat;
    }

    private static Identifier getTexture(String material, IconShape shape) {
        String safeMat = (material == null || material.isEmpty()) ? "iron" : material;
        String shapeName = shape.name().toLowerCase(Locale.ROOT);
        return Identifier.fromNamespaceAndPath(
                "lock-core",
                "textures/gui/sprites/hud/armor/" + safeMat + "_armor_" + shapeName + ".png"
        );
    }

    private enum IconShape {
        FULL,
        HALF1,
        HALF2
    }
}