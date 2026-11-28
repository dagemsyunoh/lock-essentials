package com.lockjinns.client.hud;

import com.lockjinns.client.config.HudConfig;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.item.consume_effects.ConsumeEffect;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

public class HeldItemTooltipHud {

    private static final Identifier FOOD_EMPTY = Identifier.withDefaultNamespace("hud/food_empty");
    private static final Identifier FOOD_HALF = Identifier.withDefaultNamespace("hud/food_half");
    private static final Identifier FOOD_FULL = Identifier.withDefaultNamespace("hud/food_full");
    private static final Identifier FOOD_EMPTY_HUNGER = Identifier.withDefaultNamespace("hud/food_empty_hunger");
    private static final Identifier FOOD_HALF_HUNGER = Identifier.withDefaultNamespace("hud/food_half_hunger");
    private static final Identifier FOOD_FULL_HUNGER = Identifier.withDefaultNamespace("hud/food_full_hunger");
    private static final Identifier HEART_CONTAINER = Identifier.withDefaultNamespace("hud/heart/container");
    private static final Identifier HEART_FULL = Identifier.fromNamespaceAndPath("lock-hud", "hud/heart/full");
    private static final Identifier HEART_HALF = Identifier.withDefaultNamespace("hud/heart/half");
    private static final Identifier HEART_ABSORBING_FULL = Identifier.fromNamespaceAndPath("lock-hud", "hud/heart/absorbing_full");
    private static final Identifier HEART_ABSORBING_HALF = Identifier.fromNamespaceAndPath("lock-hud", "hud/heart/absorbing_half");
    private static final Identifier HEART_POISONED_FULL = Identifier.fromNamespaceAndPath("lock-hud", "hud/heart/poisoned_full");
    private static final Identifier HEART_WITHERED_FULL = Identifier.fromNamespaceAndPath("lock-hud", "hud/heart/withered_full");
    private static final Identifier SATURATION_ATLAS =
            Identifier.fromNamespaceAndPath("lock-hud", "textures/gui/sprites/hud/food_icons.png");

    private static int lastSelectedSlot = -1;
    private static ItemStack lastHeldStack = ItemStack.EMPTY;
    private static Component tooltipHeaderTitle = Component.empty();
    private static List<Component> tooltipExtraLines = new ArrayList<>();
    private static int tooltipFoodHunger = 0;
    private static float tooltipFoodSaturation = 0.0f;
    private static boolean tooltipHasHungerEffect = false;
    private static int tooltipHungerDurationTicks = 0;
    private static float tooltipFoodHeal = 0.0f;
    private static float tooltipFoodAbsorption = 0.0f;
    private static int tooltipAbsorptionDurationTicks = 0;
    private static float tooltipHeartDamage = 0.0f;
    private static float tooltipHealPerSec = 0.0f;
    private static int tooltipHealDurationTicks = 0;
    private static float tooltipDamagePerSec = 0.0f;
    private static int tooltipDamageDurationTicks = 0;
    private static boolean tooltipShowEffectDurations = false;
    private static int tooltipDamageDotColor = 0xFF8C8C8C;
    private static int tooltipTicks = 0;
    private static int lastTooltipTopY = -1;

    private static LocalPlayer trackedPlayer = null;
    private static Identifier cachedGrayFull = null;
    private static Identifier cachedGrayHalf = null;

    public static int getActiveTooltipTopY() {
        return (HudConfig.INSTANCE.heldItemTooltipEnabled && tooltipTicks > 0) ? lastTooltipTopY : -1;
    }

    public static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        HudConfig cfg = HudConfig.INSTANCE;
        if (player == null) {
            reset();
            return;
        }
        if (trackedPlayer != player) {
            reset();
            trackedPlayer = player;
        }

        if (tooltipTicks > 0) {
            tooltipTicks--;
        }

        if (cfg.heldItemTooltipEnabled) {
            int currentSlot = player.getInventory().getSelectedSlot();
            ItemStack currentHeld = player.getMainHandItem();

            boolean slotChanged = (currentSlot != lastSelectedSlot);
            boolean itemChanged = !ItemStack.isSameItemSameComponents(currentHeld, lastHeldStack);

            if (slotChanged || itemChanged) {
                lastSelectedSlot = currentSlot;
                lastHeldStack = currentHeld.copy();

                if (currentHeld.isEmpty()) {
                    tooltipTicks = 0;
                    tooltipExtraLines.clear();
                } else {
                    populateHeldTooltip(mc, player, currentHeld);
                }
            }
        } else {
            tooltipTicks = 0;
        }
    }

    private static void populateHeldTooltip(Minecraft mc, LocalPlayer player, ItemStack stack) {
        List<Component> vanillaLines = stack.getTooltipLines(
                Item.TooltipContext.of(mc.level),
                player,
                TooltipFlag.NORMAL
        );

        Component title = !vanillaLines.isEmpty()
                ? vanillaLines.get(0)
                : stack.getHoverName().copy().withStyle(stack.getRarity().color());

        List<Component> extra = new ArrayList<>();
        for (int i = 1; i < vanillaLines.size(); i++) {
            Component line = vanillaLines.get(i);
            if (!line.getString().isBlank()) {
                extra.add(line);
            }
        }

        int foodHunger = 0;
        float foodSaturation = 0.0f;
        boolean hasHungerEffect = false;
        int hungerDurationTicks = 0;
        float foodHeal = 0.0f;
        float foodAbsorption = 0.0f;
        int absorptionDurationTicks = 0;
        float heartDamage = 0.0f;
        float healPerSec = 0.0f;
        int healDurationTicks = 0;
        float damagePerSec = 0.0f;
        int damageDurationTicks = 0;
        int damageDotColor = 0xFF8C8C8C;

        List<MobEffectInstance> allEffects = new ArrayList<>();
        PotionContents potionContents = stack.get(DataComponents.POTION_CONTENTS);
        if (potionContents != null) {
            potionContents.getAllEffects().forEach(allEffects::add);
        }
        List<MobEffectInstance> nonPotionEffects = new ArrayList<>();
        var stewEffects = stack.get(DataComponents.SUSPICIOUS_STEW_EFFECTS);
        if (stewEffects != null) {
            for (var entry : stewEffects.effects()) {
                MobEffectInstance inst = entry.createEffectInstance();
                allEffects.add(inst);
                nonPotionEffects.add(inst);
            }
        }
        Consumable consumable = stack.get(DataComponents.CONSUMABLE);
        if (consumable != null) {
            for (ConsumeEffect effect : consumable.onConsumeEffects()) {
                if (effect instanceof ApplyStatusEffectsConsumeEffect applyEffect) {
                    allEffects.addAll(applyEffect.effects());
                    nonPotionEffects.addAll(applyEffect.effects());
                }
            }
        }

        if (potionContents == null && !nonPotionEffects.isEmpty()) {
            boolean isGoldenApple = stack.is(net.minecraft.world.item.Items.GOLDEN_APPLE)
                    || stack.is(net.minecraft.world.item.Items.ENCHANTED_GOLDEN_APPLE);
            String whenAppliedHeader = Component.translatable("potion.whenDrank").getString();
            String maxAbsorptionName = Component.translatable("attribute.name.max_absorption").getString();

            PotionContents.addPotionTooltip(nonPotionEffects, line -> {
                String text = line.getString();
                if (text.isBlank()) return;
                if (isGoldenApple && (text.equals(whenAppliedHeader) || text.contains(maxAbsorptionName))) {
                    return;
                }
                extra.add(line);
            }, 1.0f, mc.level != null ? mc.level.tickRateManager().tickrate() : 20.0f);
        }

        FoodProperties food = stack.get(DataComponents.FOOD);
        if (food != null) {
            foodHunger = Math.max(0, food.nutrition());
            foodSaturation = Math.max(0.0f, food.saturation());
        }

        for (MobEffectInstance inst : allEffects) {
            int dur = inst.isInfiniteDuration() ? -1 : Math.max(0, inst.getDuration());
            if (inst.getEffect().is(MobEffects.INSTANT_HEALTH)) {
                foodHeal += (float) (4 << inst.getAmplifier());
            } else if (inst.getEffect().is(MobEffects.ABSORPTION)) {
                foodAbsorption += 4.0f * (inst.getAmplifier() + 1);
                absorptionDurationTicks = Math.max(absorptionDurationTicks, dur);
            } else if (inst.getEffect().is(MobEffects.INSTANT_DAMAGE)) {
                heartDamage += (float) (6 << inst.getAmplifier());
            } else if (inst.getEffect().is(MobEffects.REGENERATION)) {
                int tickRate = Math.max(1, 50 >> Math.min(inst.getAmplifier(), 5));
                healPerSec += 10.0f / (float) tickRate;
                healDurationTicks = Math.max(healDurationTicks, dur);
            } else if (inst.getEffect().is(MobEffects.POISON)) {
                int tickRate = Math.max(1, 25 >> Math.min(inst.getAmplifier(), 5));
                damagePerSec += 10.0f / (float) tickRate;
                damageDurationTicks = Math.max(damageDurationTicks, dur);
                damageDotColor = 0xFF87A32A;
            } else if (inst.getEffect().is(MobEffects.WITHER)) {
                int tickRate = Math.max(1, 40 >> Math.min(inst.getAmplifier(), 5));
                damagePerSec += 10.0f / (float) tickRate;
                damageDurationTicks = Math.max(damageDurationTicks, dur);
                damageDotColor = 0xFF3E3535;
            } else if (inst.getEffect().is(MobEffects.HUNGER)) {
                hasHungerEffect = true;
                hungerDurationTicks = Math.max(hungerDurationTicks, dur);
            }
        }

        tooltipHeaderTitle = title;
        tooltipExtraLines = extra;
        tooltipFoodHunger = foodHunger;
        tooltipFoodSaturation = foodSaturation;
        tooltipHasHungerEffect = hasHungerEffect;
        tooltipHungerDurationTicks = hungerDurationTicks;
        tooltipFoodHeal = foodHeal;
        tooltipFoodAbsorption = foodAbsorption;
        tooltipAbsorptionDurationTicks = absorptionDurationTicks;
        tooltipHeartDamage = heartDamage;
        tooltipHealPerSec = healPerSec;
        tooltipHealDurationTicks = healDurationTicks;
        tooltipDamagePerSec = damagePerSec;
        tooltipDamageDurationTicks = damageDurationTicks;
        tooltipShowEffectDurations = false;
        tooltipDamageDotColor = damageDotColor;
        tooltipTicks = 55;
    }

    public static void render(GuiGraphicsExtractor graphics) {
        lastTooltipTopY = -1;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.screen() != null) return;

        HudConfig cfg = HudConfig.INSTANCE;
        if (!cfg.heldItemTooltipEnabled || tooltipTicks <= 0) return;

        Font font = mc.font;
        int screenWidth = graphics.guiWidth();
        int screenHeight = graphics.guiHeight();

        int bottomAnchorY = computeHotbarClearanceY(mc, cfg, screenHeight);

        float alphaRatio = tooltipTicks < 12 ? (tooltipTicks / 12.0f) : 1.0f;
        int alpha = Math.max(25, Math.round(alphaRatio * 255.0f));
        int tint = (alpha << 24) | 0x00FFFFFF;

        int maxTextW = font.width(tooltipHeaderTitle);
        for (Component line : tooltipExtraLines) {
            maxTextW = Math.max(maxTextW, font.width(line));
        }

        boolean hasFoodRow = tooltipFoodHunger > 0 || tooltipFoodSaturation > 0.0f || tooltipFoodHeal > 0.0f
                || tooltipFoodAbsorption > 0.0f || tooltipHeartDamage > 0.0f || tooltipHealPerSec > 0.0f || tooltipDamagePerSec > 0.0f;
        int foodRowW = computeFoodIconRowWidth(font, tooltipFoodHunger, tooltipFoodSaturation, tooltipFoodHeal, tooltipFoodAbsorption, tooltipHeartDamage, tooltipHealPerSec, tooltipDamagePerSec);
        if (hasFoodRow) {
            maxTextW = Math.max(maxTextW, foodRowW);
        }

        int totalTextLines = 1 + tooltipExtraLines.size();
        int padX = 7;
        int padY = 4;
        int lineH = 10;
        int foodSubRows = (tooltipFoodHunger > 0 ? 1 : 0)
                + (tooltipFoodSaturation > 0.0f ? 1 : 0)
                + ((tooltipFoodHeal > 0.0f || tooltipFoodAbsorption > 0.0f || tooltipHealPerSec > 0.0f) ? 1 : 0)
                + ((tooltipHeartDamage > 0.0f || tooltipDamagePerSec > 0.0f) ? 1 : 0);
        int foodRowH = foodSubRows > 0 ? (2 + foodSubRows * 11) : 0;
        int boxW = padX * 2 + maxTextW;
        int boxH = padY * 2 + totalTextLines * lineH + foodRowH - 1;

        float scale = Mth.clamp((cfg.heldItemTooltipScale / 100.0f) * 0.75f, 0.35f, 2.0f);
        float pivotX = (screenWidth / 2.0f) + cfg.heldItemTooltipOffsetX;
        float pivotY = (float) (bottomAnchorY + cfg.heldItemTooltipOffsetY);

        int boxX = Math.round(pivotX - (boxW / 2.0f));
        int boxY = Math.round(pivotY - boxH);

        graphics.pose().pushMatrix();
        graphics.pose().translate(pivotX, pivotY);
        graphics.pose().scale(scale, scale);
        graphics.pose().translate(-pivotX, -pivotY);

        drawCard(graphics, boxX, boxY, boxW, boxH, alphaRatio, 0x3A4152);

        int textX = boxX + padX;
        int textStartY = boxY + padY;

        graphics.text(font, tooltipHeaderTitle, textX, textStartY, tint, true);
        for (int i = 0; i < tooltipExtraLines.size(); i++) {
            graphics.text(font, tooltipExtraLines.get(i), textX, textStartY + (i + 1) * lineH, tint, true);
        }

        if (hasFoodRow) {
            int foodY = textStartY + totalTextLines * lineH;
            drawFoodIconRow(graphics, font, textX, foodY, tooltipFoodHunger, tooltipFoodSaturation, tooltipFoodHeal, tooltipFoodAbsorption, tooltipHeartDamage, tooltipHealPerSec, tooltipDamagePerSec, tooltipDamageDotColor, tint);
        }

        graphics.pose().popMatrix();
        int scaledBoxH = Math.round(boxH * scale);
        lastTooltipTopY = Math.round(pivotY - scaledBoxH);
    }
    static int computeHotbarClearanceY(Minecraft mc, HudConfig cfg, int screenHeight) {
        boolean hasSurvivalStatusBars = (mc.gameMode != null && mc.gameMode.canHurtPlayer())
                && (cfg.healthEnabled || cfg.armorEnabled || cfg.hungerEnabled);
        boolean hasContextualBar = (mc.gameMode != null && mc.gameMode.hasExperience()
                && (cfg.alwaysShowExpAndLevel || mc.player.experienceDisplayStartTick > 0))
                || (cfg.alwaysShowLocator && mc.player.connection.getWaypointManager().hasWaypoints())
                || (mc.player.jumpableVehicle() != null && mc.player.getJumpRidingScale() > 0.0f);
        if (hasSurvivalStatusBars) {
            return screenHeight - 58 - HudBarState.getExtraBarLift();
        } else if (hasContextualBar) {
            return screenHeight - 38;
        } else {
            return screenHeight - 28;
        }
    }
    private static final java.util.Map<String, Identifier> COLORED_HEART_CACHE = new java.util.HashMap<>();

    private static String formatRate(float val) {
        String s = String.format(java.util.Locale.ROOT, "%.2f", val);
        while (s.contains(".") && (s.endsWith("0") || s.endsWith("."))) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    private static String formatDurationSuffix(int ticks) {
        if (!tooltipShowEffectDurations || ticks <= 0) return "";
        float secs = ticks / 20.0f;
        return " (" + formatRate(secs) + "s)";
    }

    private static int computeFoodIconRowWidth(Font font, int hunger, float saturation, float heal, float absorption, float damage, float healPerSec, float damagePerSec) {
        int hungerSlots = (hunger + 1) / 2;
        int satSlots = (int) Math.ceil(saturation / 2.0f);
        int healPoints = (int) Math.floor(heal + 0.001f);
        int healSlots = (healPoints + 1) / 2;
        int absorbPoints = (int) Math.floor(absorption + 0.001f);
        int absorbSlots = (absorbPoints + 1) / 2;
        int damagePoints = (int) Math.floor(damage + 0.001f);
        int damageSlots = (damagePoints + 1) / 2;

        int hungerRowW = hungerSlots * 9;
        if (hungerSlots > 0 && tooltipHasHungerEffect && tooltipHungerDurationTicks > 0) {
            hungerRowW += 3 + font.width(formatDurationSuffix(tooltipHungerDurationTicks).trim());
        }
        int w = Math.max(hungerRowW, satSlots * 9);

        boolean hasHealPart = healSlots > 0 || healPerSec > 0.0f;
        if (absorbSlots > 0 || hasHealPart) {
            int rowW = 0;
            if (absorbSlots > 0) {
                rowW += absorbSlots * 9;
                if (!hasHealPart && tooltipAbsorptionDurationTicks > 0) {
                    rowW += 3 + font.width(formatDurationSuffix(tooltipAbsorptionDurationTicks).trim());
                }
            }
            if (absorbSlots > 0 && hasHealPart) {
                rowW += 2 + font.width("+") + 2;
            }
            if (hasHealPart) {
                int instantHealSlots = Math.min(10, healSlots);
                if (instantHealSlots > 0) {
                    rowW += instantHealSlots * 9;
                }
                if (healPerSec > 0.0f) {
                    if (instantHealSlots > 0) {
                        rowW += 2 + font.width("+") + 2;
                    }
                    String rateText = ((absorbSlots > 0 || instantHealSlots > 0) ? "" : "+")
                            + formatRate(healPerSec) + "/sec"
                            + formatDurationSuffix(tooltipHealDurationTicks);
                    rowW += 9 + 3 + font.width(rateText);
                }
            }
            w = Math.max(w, rowW);
        }

        if (damageSlots > 0 || damagePerSec > 0.0f) {
            int instantDmgSlots = Math.min(10, damageSlots);
            int rowW = 0;
            if (instantDmgSlots > 0) {
                rowW += instantDmgSlots * 9;
            }
            if (damagePerSec > 0.0f) {
                if (instantDmgSlots > 0) {
                    rowW += 2 + font.width("+") + 2;
                }
                String dmgText = "-" + formatRate(damagePerSec) + "/sec" + formatDurationSuffix(tooltipDamageDurationTicks);
                rowW += 9 + 3 + font.width(dmgText);
            }
            w = Math.max(w, rowW);
        }

        return w;
    }

    private static void drawFoodIconRow(GuiGraphicsExtractor graphics, Font font, int startX, int y, int hunger, float saturation, float heal, float absorption, float damage, float healPerSec, float damagePerSec, int damageDotRgb, int tint) {
        int rowY = y + 2;
        int alpha = (tint >>> 24) & 0xFF;

        Identifier emptySprite = tooltipHasHungerEffect ? FOOD_EMPTY_HUNGER : FOOD_EMPTY;
        Identifier halfSprite = tooltipHasHungerEffect ? FOOD_HALF_HUNGER : FOOD_HALF;
        Identifier fullSprite = tooltipHasHungerEffect ? FOOD_FULL_HUNGER : FOOD_FULL;

        int hungerSlots = (hunger + 1) / 2;
        if (hungerSlots > 0) {
            for (int i = 0; i < hungerSlots; i++) {
                int iconX = startX + (hungerSlots - 1 - i) * 9;
                int pointStart = i * 2;
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, emptySprite, iconX, rowY, 9, 9, tint);
                if (pointStart + 1 < hunger) {
                    graphics.blitSprite(RenderPipelines.GUI_TEXTURED, fullSprite, iconX, rowY, 9, 9, tint);
                } else if (pointStart < hunger) {
                    graphics.blitSprite(RenderPipelines.GUI_TEXTURED, halfSprite, iconX, rowY, 9, 9, tint);
                }
            }
            if (tooltipHasHungerEffect && tooltipHungerDurationTicks > 0) {
                String hungerDur = formatDurationSuffix(tooltipHungerDurationTicks).trim();
                graphics.text(font, hungerDur, startX + hungerSlots * 9 + 3, rowY + 1, (alpha << 24) | 0x9BB83B, true);
            }
            rowY += 11;
        }

        int satSlots = (int) Math.ceil(saturation / 2.0f);
        if (satSlots > 0) {
            for (int i = 0; i < satSlots; i++) {
                int iconX = startX + (satSlots - 1 - i) * 9;
                int pointStart = i * 2;
                float satInSlot = Math.min(2.0f, saturation - pointStart);
                int stage = Mth.clamp(Math.round(satInSlot * 2.0f), 1, 4);
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, emptySprite, iconX, rowY, 9, 9, tint);
                if (stage >= 4) {
                    graphics.blitSprite(RenderPipelines.GUI_TEXTURED, fullSprite, iconX, rowY, 9, 9, tint);
                } else if (stage >= 2) {
                    graphics.blitSprite(RenderPipelines.GUI_TEXTURED, halfSprite, iconX, rowY, 9, 9, tint);
                }
                Identifier satStageTex = getOrCreateSaturationStage(stage);
                if (satStageTex != null) {
                    graphics.blit(RenderPipelines.GUI_TEXTURED, satStageTex, iconX - 1, rowY - 1, 0.0f, 0.0f, 11, 11, 11, 11, tint);
                }
            }
            rowY += 11;
        }

        // Combined Golden Absorption Hearts + Red Heal Hearts + "0.4/sec" on a single row
        int healPoints = (int) Math.floor(heal + 0.001f);
        int healSlots = (healPoints + 1) / 2;
        int absorbPoints = (int) Math.floor(absorption + 0.001f);
        int absorbSlots = (absorbPoints + 1) / 2;
        boolean hasHealPart = healSlots > 0 || healPerSec > 0.0f;

        if (absorbSlots > 0 || hasHealPart) {
            int curX = startX;
            if (absorbSlots > 0) {
                for (int i = 0; i < absorbSlots; i++) {
                    int iconX = curX + i * 9;
                    int pointStart = i * 2;
                    graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_CONTAINER, iconX, rowY, 9, 9, tint);
                    if (pointStart + 1 < absorbPoints) {
                        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_ABSORBING_FULL, iconX, rowY, 9, 9, tint);
                    } else if (pointStart < absorbPoints) {
                        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_ABSORBING_HALF, iconX, rowY, 9, 9, tint);
                    }
                }
                curX += absorbSlots * 9;
                if (!hasHealPart && tooltipAbsorptionDurationTicks > 0) {
                    String absDur = formatDurationSuffix(tooltipAbsorptionDurationTicks).trim();
                    graphics.text(font, absDur, curX + 3, rowY + 1, (alpha << 24) | 0xFFD54F, true);
                }
            }

            if (absorbSlots > 0 && hasHealPart) {
                curX += 2;
                graphics.text(font, "+", curX, rowY + 1, (alpha << 24) | 0x55FF55, true);
                curX += font.width("+") + 2;
            }

            if (hasHealPart) {
                int instantHealSlots = Math.min(10, healSlots);
                for (int i = 0; i < instantHealSlots; i++) {
                    int iconX = curX + i * 9;
                    int pointStart = i * 2;
                    graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_CONTAINER, iconX, rowY, 9, 9, tint);
                    if (pointStart + 1 < healPoints) {
                        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_FULL, iconX, rowY, 9, 9, tint);
                    } else if (pointStart < healPoints) {
                        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_HALF, iconX, rowY, 9, 9, tint);
                    }
                }
                curX += instantHealSlots * 9;

                if (healPerSec > 0.0f) {
                    if (instantHealSlots > 0) {
                        curX += 2;
                        graphics.text(font, "+", curX, rowY + 1, (alpha << 24) | 0x55FF55, true);
                        curX += font.width("+") + 2;
                    }
                    graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_CONTAINER, curX, rowY, 9, 9, tint);
                    graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_FULL, curX, rowY, 9, 9, tint);
                    curX += 9;
                    String rateText = ((absorbSlots > 0 || instantHealSlots > 0) ? "" : "+")
                            + formatRate(healPerSec) + "/sec"
                            + formatDurationSuffix(tooltipHealDurationTicks);
                    graphics.text(font, rateText, curX + 3, rowY + 1, (alpha << 24) | 0x55FF55, true);
                }
            }
            rowY += 11;
        }

        // Instant Damage Hearts + single "-X/sec" over-time heart on a single row
        int damagePoints = (int) Math.floor(damage + 0.001f);
        int damageSlots = (damagePoints + 1) / 2;
        if (damageSlots > 0 || damagePerSec > 0.0f) {
            int curX = startX;
            int instantDmgSlots = Math.min(10, damageSlots);
            if (instantDmgSlots > 0) {
                Identifier dmgFull = getOrCreateColoredHeart(false, 0xFFA9656A);
                Identifier dmgHalf = getOrCreateColoredHeart(true, 0xFFA9656A);
                for (int i = 0; i < instantDmgSlots; i++) {
                    int iconX = curX + i * 9;
                    int pointStart = i * 2;
                    graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_CONTAINER, iconX, rowY, 9, 9, tint);
                    if (pointStart + 1 < damagePoints) {
                        if (dmgFull != null) {
                            graphics.blit(RenderPipelines.GUI_TEXTURED, dmgFull, iconX, rowY, 0, 0, 9, 9, 9, 9, tint);
                        }
                    } else if (pointStart < damagePoints) {
                        if (dmgHalf != null) {
                            graphics.blit(RenderPipelines.GUI_TEXTURED, dmgHalf, iconX, rowY, 0, 0, 9, 9, 9, 9, tint);
                        }
                    }
                }
                curX += instantDmgSlots * 9;
            }

            if (damagePerSec > 0.0f) {
                boolean isWither = (damageDotRgb & 0xFFFFFF) == 0x3E3535;
                if (instantDmgSlots > 0) {
                    curX += 2;
                    int plusRgb = isWither ? 0xA89999 : 0xA3C938;
                    graphics.text(font, "+", curX, rowY + 1, (alpha << 24) | plusRgb, true);
                    curX += font.width("+") + 2;
                }
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_CONTAINER, curX, rowY, 9, 9, tint);
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, isWither ? HEART_WITHERED_FULL : HEART_POISONED_FULL, curX, rowY, 9, 9, tint);
                curX += 9;
                int textRgb = isWither ? 0xA89999 : 0xA3C938;
                String dmgText = "-" + formatRate(damagePerSec) + "/sec" + formatDurationSuffix(tooltipDamageDurationTicks);
                graphics.text(font, dmgText, curX + 3, rowY + 1, (alpha << 24) | textRgb, true);
            }
        }
    }

    private static Identifier getOrCreateColoredHeart(boolean half, int targetRgb) {
        String key = "tooltip_heart_" + Integer.toHexString(targetRgb & 0xFFFFFF) + "_" + (half ? "half" : "full");
        Identifier existing = COLORED_HEART_CACHE.get(key);
        if (existing != null) return existing;
        try {
            Minecraft mc = Minecraft.getInstance();
            Identifier sourcePng = Identifier.fromNamespaceAndPath(
                    "lock-hud",
                    half ? "textures/gui/sprites/hud/heart/layer_half.png" : "textures/gui/sprites/hud/heart/layer_full.png"
            );
            var resOpt = mc.getResourceManager().getResource(sourcePng);
            if (resOpt.isEmpty()) return null;
            NativeImage img;
            try (InputStream in = resOpt.get().open()) {
                img = NativeImage.read(in);
            }
            float tr = ((targetRgb >>> 16) & 0xFF) / 255.0f;
            float tg = ((targetRgb >>> 8) & 0xFF) / 255.0f;
            float tb = (targetRgb & 0xFF) / 255.0f;
            for (int py = 0; py < img.getHeight(); py++) {
                for (int px = 0; px < img.getWidth(); px++) {
                    int argb = img.getPixel(px, py);
                    int a = (argb >>> 24) & 0xFF;
                    if (a == 0) continue;
                    int r = (argb >>> 16) & 0xFF;
                    int g = (argb >>> 8) & 0xFF;
                    int b = argb & 0xFF;
                    boolean isOutline = (r < 40 && g < 40 && b < 40);
                    boolean isShinePixel = (g > 140 && b > 140);
                    if (isShinePixel) {
                        int shineRgb = (targetRgb & 0xFFFFFF) == 0x5C5656 ? 0x00BEB8B8 : 0x00FFFFFF;
                        img.setPixel(px, py, (a << 24) | shineRgb);
                    } else if (!isOutline) {
                        float lum = Mth.clamp(r / 255.0f, 0.25f, 1.0f);
                        int nr = Mth.clamp(Math.round(tr * lum * 255.0f), 0, 255);
                        int ng = Mth.clamp(Math.round(tg * lum * 255.0f), 0, 255);
                        int nb = Mth.clamp(Math.round(tb * lum * 255.0f), 0, 255);
                        img.setPixel(px, py, (a << 24) | (nr << 16) | (ng << 8) | nb);
                    }
                }
            }
            Identifier dynId = Identifier.fromNamespaceAndPath("lock-hud", "dynamic/" + key);
            mc.getTextureManager().register(
                    dynId,
                    new DynamicTexture(() -> key, img)
            );
            COLORED_HEART_CACHE.put(key, dynId);
            return dynId;
        } catch (Exception e) {
            return null;
        }
    }

    private static Identifier getOrCreateSaturationStage(int stage) {
        String key = "tooltip_sat_stage_masked_" + stage;
        Identifier existing = COLORED_HEART_CACHE.get(key);
        if (existing != null) return existing;
        try {
            Minecraft mc = Minecraft.getInstance();
            var resOpt = mc.getResourceManager().getResource(SATURATION_ATLAS);
            var emptyOpt = mc.getResourceManager().getResource(
                    Identifier.withDefaultNamespace("textures/gui/sprites/hud/food_empty.png")
            );
            if (resOpt.isEmpty()) return null;
            NativeImage atlas;
            try (InputStream in = resOpt.get().open()) {
                atlas = NativeImage.read(in);
            }
            NativeImage mask = null;
            if (emptyOpt.isPresent()) {
                try (InputStream in = emptyOpt.get().open()) {
                    mask = NativeImage.read(in);
                }
            }
            int u = (Mth.clamp(stage, 1, 4) - 1) * 9;
            NativeImage cropped = new NativeImage(11, 11, true);
            for (int py = 0; py < 9; py++) {
                for (int px = 0; px < 9; px++) {
                    boolean outsideSilhouette = mask != null
                            && px < mask.getWidth() && py < mask.getHeight()
                            && ((mask.getPixel(px, py) >>> 24) & 0xFF) == 0;
                    cropped.setPixel(px + 1, py + 1, outsideSilhouette ? 0x00000000 : atlas.getPixel(u + px, py));
                }
            }
            if (mask != null) mask.close();
            atlas.close();
            Identifier dynId = Identifier.fromNamespaceAndPath("lock-hud", "dynamic/" + key);
            mc.getTextureManager().register(
                    dynId,
                    new DynamicTexture(() -> key, cropped)
            );
            COLORED_HEART_CACHE.put(key, dynId);
            return dynId;
        } catch (Exception e) {
            return null;
        }
    }

    static void drawCard(GuiGraphicsExtractor graphics, int x, int y, int w, int h, float alphaRatio, int borderRgb) {
        int bgAlpha = Math.max(15, Math.round(0xB8 * alphaRatio));
        int borderAlpha = Math.max(20, Math.round(0xCC * alphaRatio));
        int bg = (bgAlpha << 24) | 0x101218;
        int border = (borderAlpha << 24) | (borderRgb & 0xFFFFFF);
        graphics.fill(x + 1, y, x + w - 1, y + h, bg);
        graphics.fill(x, y + 1, x + 1, y + h - 1, bg);
        graphics.fill(x + w - 1, y + 1, x + w, y + h - 1, bg);
        graphics.fill(x + 1, y, x + w - 1, y + 1, border);
        graphics.fill(x + 1, y + h - 1, x + w - 1, y + h, border);
        graphics.fill(x, y + 1, x + 1, y + h - 1, border);
        graphics.fill(x + w - 1, y + 1, x + w, y + h - 1, border);
    }
    private static void reset() {
        lastSelectedSlot = -1;
        lastHeldStack = ItemStack.EMPTY;
        tooltipHeaderTitle = Component.empty();
        tooltipExtraLines.clear();
        tooltipFoodHunger = 0;
        tooltipFoodSaturation = 0.0f;
        tooltipHasHungerEffect = false;
        tooltipHungerDurationTicks = 0;
        tooltipFoodHeal = 0.0f;
        tooltipFoodAbsorption = 0.0f;
        tooltipAbsorptionDurationTicks = 0;
        tooltipHeartDamage = 0.0f;
        tooltipHealPerSec = 0.0f;
        tooltipHealDurationTicks = 0;
        tooltipDamagePerSec = 0.0f;
        tooltipDamageDurationTicks = 0;
        tooltipShowEffectDurations = false;
        tooltipTicks = 0;
        lastTooltipTopY = -1;
        trackedPlayer = null;
    }
}