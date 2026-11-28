package com.lockjinns.client.hud;

import com.lockjinns.client.config.HudConfig;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.equipment.Equippable;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

public class CustomArmorHud {
    private static final Identifier VANILLA_ARMOR_EMPTY = Identifier.withDefaultNamespace("hud/armor_empty");
    private static final Identifier VANILLA_ARMOR_HALF = Identifier.withDefaultNamespace("hud/armor_half");
    private static final Identifier VANILLA_ARMOR_FULL = Identifier.withDefaultNamespace("hud/armor_full");

    // Custom Toughness Sprites (assets/lock-hud/textures/gui/sprites/hud/toughness/*.png)
    private static final Identifier TOUGHNESS_EMPTY =
            Identifier.fromNamespaceAndPath("lock-hud", "textures/gui/sprites/hud/toughness/empty.png");
    private static final Identifier TOUGHNESS_FULL =
            Identifier.fromNamespaceAndPath("lock-hud", "textures/gui/sprites/hud/toughness/full.png");
    private static final Identifier TOUGHNESS_HALF_MIRRORED =
            Identifier.fromNamespaceAndPath("lock-hud", "textures/gui/sprites/hud/toughness/half_mirrored.png");
    private static final Identifier TOUGHNESS_LAYER_FULL =
            Identifier.fromNamespaceAndPath("lock-hud", "textures/gui/sprites/hud/toughness/layer_full.png");
    private static final Identifier TOUGHNESS_MIXED_MIRRORED =
            Identifier.fromNamespaceAndPath("lock-hud", "textures/gui/sprites/hud/toughness/mixed_mirrored.png");

    // Dynamic cache mapping any item/asset key -> resolved sprite prefix in hud/armor/
    private static final Map<String, String> RESOLVED_MATERIAL_CACHE = new HashMap<>();

    public static void render(GuiGraphicsExtractor graphics, DeltaTracker tickCounter) {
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
            int footArmor = getSlotArmor(footStack, EquipmentSlot.FEET);
            String footMaterial = resolveMaterialName(footStack);

            ItemStack legStack = player.getItemBySlot(EquipmentSlot.LEGS);
            int legArmor = getSlotArmor(legStack, EquipmentSlot.LEGS);
            String legMaterial = resolveMaterialName(legStack);

            ItemStack chestStack = player.getItemBySlot(EquipmentSlot.CHEST);
            int chestArmor = getSlotArmor(chestStack, EquipmentSlot.CHEST);
            String chestMaterial = resolveMaterialName(chestStack);

            ItemStack headStack = player.getItemBySlot(EquipmentSlot.HEAD);
            int headArmor = getSlotArmor(headStack, EquipmentSlot.HEAD);
            String headMaterial = resolveMaterialName(headStack);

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
                ? Math.min(10, Math.max(1, (int) Math.ceil(toughness / 2.0)))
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
        if (heartRows <= 1) return 0;
        int rowHeight = Math.max(10 - (heartRows - 2), 3);
        return (heartRows - 1) * rowHeight;
    }

    private static String getMaterialAtPoint(int point, int footArmor, String footMat, int legArmor, String legMat, int chestArmor, String chestMat, String headMat) {
        if (point <= footArmor) return footMat;
        if (point <= footArmor + legArmor) return legMat;
        if (point <= footArmor + legArmor + chestArmor) return chestMat;
        return headMat;
    }

    public static Identifier getDominantArmorTexture(LivingEntity entity) {
        if (entity == null) {
            return getTexture("iron", IconShape.FULL);
        }
        String bestMat = "iron";
        int bestArmor = -1;

        ItemStack chest = entity.getItemBySlot(EquipmentSlot.CHEST);
        if (!chest.isEmpty()) {
            int val = getSlotArmor(chest, EquipmentSlot.CHEST);
            if (Math.max(val, bestArmor) == val) {
                bestArmor = val;
                bestMat = resolveMaterialName(chest);
            }
        }

        ItemStack legs = entity.getItemBySlot(EquipmentSlot.LEGS);
        if (!legs.isEmpty()) {
            int val = getSlotArmor(legs, EquipmentSlot.LEGS);
            if (Math.max(val, bestArmor) == val) {
                bestArmor = val;
                bestMat = resolveMaterialName(legs);
            }
        }

        ItemStack head = entity.getItemBySlot(EquipmentSlot.HEAD);
        if (!head.isEmpty()) {
            int val = getSlotArmor(head, EquipmentSlot.HEAD);
            if (Math.max(val, bestArmor) == val) {
                bestArmor = val;
                bestMat = resolveMaterialName(head);
            }
        }

        ItemStack feet = entity.getItemBySlot(EquipmentSlot.FEET);
        if (!feet.isEmpty()) {
            int val = getSlotArmor(feet, EquipmentSlot.FEET);
            if (Math.max(val, bestArmor) == val) {
                bestArmor = val;
                bestMat = resolveMaterialName(feet);
            }
        }

        ItemStack body = entity.getItemBySlot(EquipmentSlot.BODY);
        if (!body.isEmpty()) {
            int val = getSlotArmor(body, EquipmentSlot.BODY);
            if (Math.max(val, bestArmor) == val) {
                bestArmor = val;
                bestMat = resolveMaterialName(body);
            }
        }

        return getTexture(bestMat, IconShape.FULL);
    }

    private static int getSlotArmor(ItemStack stack, EquipmentSlot slot) {
        if (stack.isEmpty()) return 0;
        com.google.common.util.concurrent.AtomicDouble armor = new com.google.common.util.concurrent.AtomicDouble(0.0);
        stack.forEachModifier(slot, (attribute, modifier) -> {
            if (attribute.equals(Attributes.ARMOR)) {
                armor.addAndGet(modifier.amount());
            }
        });
        if (armor.get() <= 0.0) {
            ItemAttributeModifiers mods = stack.getItem().components().get(DataComponents.ATTRIBUTE_MODIFIERS);
            if (mods != null) {
                for (ItemAttributeModifiers.Entry entry : mods.modifiers()) {
                    if (entry.attribute().equals(Attributes.ARMOR) && entry.slot().test(slot)) {
                        armor.addAndGet(entry.modifier().amount());
                    }
                }
            }
        }
        return (int) Math.round(armor.get());
    }
    private static String resolveMaterialName(ItemStack stack) {
        if (stack.isEmpty()) return "iron";
        Identifier itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        String assetStr = (equippable != null && equippable.assetId().isPresent())
                ? equippable.assetId().get().toString()
                : "";
        String cacheKey = itemId.toString() + "|" + assetStr;
        String cached = RESOLVED_MATERIAL_CACHE.get(cacheKey);
        if (cached != null) return cached;
        Set candidates = new LinkedHashSet<>();
        // 1. Extract candidates from Equippable assetId safely using split (never throws StringIndexOutOfBoundsException)
        if (!assetStr.isEmpty()) {
            String cleanAsset = assetStr.replace("[", " ").replace("]", " ").trim();
            String[] parts = cleanAsset.split("[:/\\s]+");
            for (int i = 0; i < parts.length; i++) {
                String token = parts[i].trim();
                if (!token.isEmpty() && !token.equals("minecraft") && !token.equals("resourcekey")) {
                    addNormalizedCandidates(candidates, token);
                }
            }
        }
        // 2. Extract candidates from item registry path (e.g. "aeternium_chestplate" -> "aeternium")
        addNormalizedCandidates(candidates, itemId.getPath());
        // 3. Match the first candidate that has a "_armor_full.png" sprite in textures/gui/sprites/hud/armor/
        var resourceManager = Minecraft.getInstance().getResourceManager();
        for (Object candidateObj : candidates) {
            String candidate = (String) candidateObj;
            Identifier testId = Identifier.fromNamespaceAndPath(
                    "lock-hud",
                    "textures/gui/sprites/hud/armor/" + candidate + "_armor_full.png"
            );
            if (resourceManager.getResource(testId).isPresent()) {
                RESOLVED_MATERIAL_CACHE.put(cacheKey, candidate);
                return candidate;
            }
        }
        RESOLVED_MATERIAL_CACHE.put(cacheKey, "iron");
        return "iron";
    }
    private static void addNormalizedCandidates(Set<String> out, String rawPath) {
        if (rawPath == null || rawPath.isEmpty()) return;
        String s = rawPath.toLowerCase(Locale.ROOT).trim();
        if (s.isEmpty()) return;
        out.add(s);

        // Strip standard armor piece, horse/wolf armor & modifier suffixes -> resolves to material shield sprite
        String stripped = s.replaceAll("_(horse_armor|wolf_armor|helmet|chestplate|leggings|boots|cap|tunic|pants|shoes|crown|hood|robe|greaves|cuirass|plate|mail|armor|armour)$", "");
        if (!stripped.isEmpty()) {
            out.add(stripped);
            int lastUnderscore = stripped.lastIndexOf("_");
            if (lastUnderscore > 0 && lastUnderscore + 1 < stripped.length()) {
                out.add(stripped.substring(lastUnderscore + 1));
                out.add(stripped.substring(0, lastUnderscore));
            }
        }

        if (s.contains("golden")) out.add("gold");
        if (s.contains("wooden")) out.add("wood");
        if (s.contains("turtle")) out.add("turtle_scute");
    }

    private static Identifier getTexture(String material, IconShape shape) {
        String safeMat = (material == null || material.isEmpty()) ? "iron" : material;
        String shapeName = shape.name().toLowerCase(Locale.ROOT);
        return Identifier.fromNamespaceAndPath(
                "lock-hud",
                "textures/gui/sprites/hud/armor/" + safeMat + "_armor_" + shapeName + ".png"
        );
    }

    private enum IconShape {
        FULL,
        HALF1,
        HALF2
    }
}