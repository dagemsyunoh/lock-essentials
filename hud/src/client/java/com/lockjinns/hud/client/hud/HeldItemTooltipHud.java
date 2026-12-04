package com.lockjinns.hud.client.hud;

import com.lockjinns.core.render.HudClearanceRegistry;
import com.lockjinns.core.render.RenderUtils;
import com.lockjinns.hud.client.config.HudConfig;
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
    private static final Identifier HEART_FULL = Identifier.fromNamespaceAndPath("lock-core", "hud/heart/full");
    private static final Identifier HEART_HALF = Identifier.withDefaultNamespace("hud/heart/half");
    private static final Identifier HEART_ABSORBING_FULL = Identifier.fromNamespaceAndPath("lock-core", "hud/heart/absorbing_full");
    private static final Identifier HEART_ABSORBING_HALF = Identifier.fromNamespaceAndPath("lock-core", "hud/heart/absorbing_half");
    private static final Identifier HEART_POISONED_FULL = Identifier.fromNamespaceAndPath("lock-core", "hud/heart/poisoned_full");
    private static final Identifier HEART_WITHERED_FULL = Identifier.fromNamespaceAndPath("lock-core", "hud/heart/withered_full");
    private static final Identifier SATURATION_ATLAS =
            Identifier.fromNamespaceAndPath("lock-core", "textures/gui/sprites/hud/food_icons.png");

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
    private static List<ItemStack> tooltipContainerStacks = new ArrayList<>();
    private static int tooltipContainerExtraCount = 0;
    private static float tooltipShulkerFillRatio = -1.0f;
    private static int tooltipContainerFrameColor = 0xFF8B658B;
    private static int tooltipTicks = 0;
    private static int lastTooltipTopY = -1;

    private static LocalPlayer trackedPlayer = null;

    public static int getActiveTooltipTopY() {
        return (HudConfig.INSTANCE.heldItemTooltipEnabled && tooltipTicks > 0) ? lastTooltipTopY : -1;
    }

    public static void invalidate() {
        lastSelectedSlot = -1;
        lastHeldStack = ItemStack.EMPTY;
    }

    private static boolean isEffectTooltipLine(Component line, String text, String whenAppliedHeader, String maxAbsorptionName, HudConfig cfg) {
        if (text.equals(whenAppliedHeader) || text.contains(maxAbsorptionName)) {
            return !cfg.heldItemTooltipUseWhenAppliedForAbsorption;
        }
        if (line.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc) {
            String key = tc.getKey();
            return key.startsWith("potion.") || key.startsWith("effect.") || key.startsWith("attribute.modifier.");
        }
        return false;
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
            boolean itemChanged = !isSameTooltipItem(currentHeld, lastHeldStack);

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

    private static boolean isSameTooltipItem(ItemStack a, ItemStack b) {
        if (a.isEmpty() && b.isEmpty()) return true;
        if (a.isEmpty() || b.isEmpty()) return false;
        if (!a.is(b.getItem())) return false;
        ItemStack copyA = a.copy();
        ItemStack copyB = b.copy();
        copyA.remove(DataComponents.DAMAGE);
        copyB.remove(DataComponents.DAMAGE);
        return ItemStack.isSameItemSameComponents(copyA, copyB);
    }

    private static void populateHeldTooltip(Minecraft mc, LocalPlayer player, ItemStack stack) {
        List<Component> vanillaLines = stack.getTooltipLines(
                Item.TooltipContext.of(mc.level),
                player,
                TooltipFlag.NORMAL
        );

        Component rawTitle = !vanillaLines.isEmpty()
                ? vanillaLines.getFirst()
                : stack.getHoverName().copy().withStyle(stack.getRarity().color());
        Component title = RenderUtils.isUntranslatedKey(rawTitle.getString(), stack.getItem().getDescriptionId())
                ? Component.literal(RenderUtils.resolveCleanItemName(stack)).withStyle(rawTitle.getStyle())
                : rawTitle;

        HudConfig cfg = HudConfig.INSTANCE;
        String whenAppliedHeader = Component.translatable("potion.whenDrank").getString();
        String maxAbsorptionName = Component.translatable("attribute.name.max_absorption").getString();

        List<ItemStack> containerStacks = new ArrayList<>();
        boolean isBundle = false;
        int extraCount = 0;
        float shulkerFillRatio = -1.0f;
        List<Component> expandedShulkerTextLines = new ArrayList<>();
        boolean hasShulkerContainer = false;

        if (cfg.heldItemTooltipShowContainerContents) {
            var container = stack.get(DataComponents.CONTAINER);
            var bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
            if (container != null) {
                hasShulkerContainer = true;
                net.minecraft.core.NonNullList<ItemStack> allSlots = net.minecraft.core.NonNullList.withSize(27, ItemStack.EMPTY);
                container.copyInto(allSlots);

                List<ItemStack> nonEmpty = new ArrayList<>();
                for (ItemStack s : allSlots) {
                    if (!s.isEmpty()) {
                        nonEmpty.add(s);
                    }
                }

                if (!nonEmpty.isEmpty()) {
                    if (cfg.heldItemTooltipShulkerIcons) {
                        if (cfg.heldItemTooltipShowShulkerBar) {
                            shulkerFillRatio = Mth.clamp(nonEmpty.size() / 27.0f, 0.0f, 1.0f);
                        }
                        if (cfg.heldItemTooltipShowAllContainerContents) {
                            if (cfg.heldItemTooltipHideEmptyShulkerSlots) {
                                containerStacks.addAll(nonEmpty);
                            } else {
                                containerStacks.addAll(allSlots);
                            }
                        } else {
                            int limit = Math.min(5, nonEmpty.size());
                            for (int i = 0; i < limit; i++) {
                                containerStacks.add(nonEmpty.get(i));
                            }
                            extraCount = Math.max(0, nonEmpty.size() - limit);
                        }
                    } else if (cfg.heldItemTooltipShowAllContainerContents) {
                        for (ItemStack s : nonEmpty) {
                            Component cleanItemName = RenderUtils.isUntranslatedKey(s.getHoverName().getString(), s.getItem().getDescriptionId())
                                    ? Component.literal(RenderUtils.resolveCleanItemName(s)).withStyle(s.getHoverName().getStyle())
                                    : s.getHoverName();
                            expandedShulkerTextLines.add(Component.translatable("item.container.item_count", cleanItemName, s.getCount()));
                        }
                    }
                }
            } else if (bundle != null && !bundle.isEmpty()) {
                isBundle = true;
                if (cfg.heldItemTooltipShowShulkerBar) {
                    float rawWeight = bundle.weight()
                            .map(org.apache.commons.lang3.math.Fraction::floatValue)
                            .result()
                            .orElse(0.0f);
                    shulkerFillRatio = Mth.clamp(rawWeight, 0.0f, 1.0f);
                }
                List<ItemStack> bundleItems = new ArrayList<>();
                bundle.items().forEach(template -> bundleItems.add(template.create()));

                if (cfg.heldItemTooltipShowAllContainerContents) {
                    containerStacks.addAll(bundleItems);
                } else {
                    int limit = Math.min(9, bundleItems.size());
                    for (int i = 0; i < limit; i++) {
                        containerStacks.add(bundleItems.get(i));
                    }
                    extraCount = Math.max(0, bundleItems.size() - limit);
                }
            }
        }
        int frameColor = resolveHeldContainerFrameColor(stack, isBundle);

        boolean suppressContainerText = !containerStacks.isEmpty() || !expandedShulkerTextLines.isEmpty() || (!cfg.heldItemTooltipShowContainerContents && (stack.has(DataComponents.CONTAINER) || stack.has(DataComponents.BUNDLE_CONTENTS)));
        List<Component> extra = new ArrayList<>();
        for (int i = 1; i < vanillaLines.size(); i++) {
            Component line = vanillaLines.get(i);
            String text = line.getString();
            if (text.isBlank()) continue;

            if (suppressContainerText && isContainerSummaryLine(line)) {
                continue;
            }
            if (cfg.heldItemTooltipHideItemEffects && isEffectTooltipLine(line, text, whenAppliedHeader, maxAbsorptionName, cfg)) {
                continue;
            }
            extra.add(RenderUtils.sanitizeTooltipLine(line));
        }
        if (hasShulkerContainer && !cfg.heldItemTooltipShulkerIcons && !expandedShulkerTextLines.isEmpty()) {
            extra.addAll(expandedShulkerTextLines);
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

            PotionContents.addPotionTooltip(nonPotionEffects, line -> {
                String text = line.getString();
                if (text.isBlank()) return;

                boolean isAbsorptionWhenApplied = text.equals(whenAppliedHeader) || text.contains(maxAbsorptionName);

                if (isAbsorptionWhenApplied) {
                    if (!cfg.heldItemTooltipUseWhenAppliedForAbsorption && isGoldenApple) {
                        return;
                    }
                } else if (cfg.heldItemTooltipHideItemEffects) {
                    return;
                }

                extra.add(RenderUtils.sanitizeTooltipLine(line));
            }, 1.0f, mc.level != null ? mc.level.tickRateManager().tickrate() : 20.0f);
        }

        FoodProperties food = stack.get(DataComponents.FOOD);
        if (food != null) {
            foodHunger = Math.max(0, food.nutrition());
            foodSaturation = Math.max(0.0f, food.saturation());
        }

        for (MobEffectInstance inst : allEffects) {
            int dur = inst.isInfiniteDuration() ? -1 : Math.max(0, inst.getDuration());
            var effectHolder = inst.getEffect();
            if (effectHolder.equals(MobEffects.INSTANT_HEALTH)) {
                foodHeal += (float) (4 << inst.getAmplifier());
            } else if (effectHolder.equals(MobEffects.ABSORPTION)) {
                foodAbsorption += 4.0f * (inst.getAmplifier() + 1);
                absorptionDurationTicks = Math.max(absorptionDurationTicks, dur);
            } else if (effectHolder.equals(MobEffects.INSTANT_DAMAGE)) {
                heartDamage += (float) (6 << inst.getAmplifier());
            } else if (effectHolder.equals(MobEffects.REGENERATION)) {
                int tickRate = Math.max(1, 50 >> Math.min(inst.getAmplifier(), 5));
                healPerSec += 10.0f / (float) tickRate;
                healDurationTicks = Math.max(healDurationTicks, dur);
            } else if (effectHolder.equals(MobEffects.POISON)) {
                int tickRate = Math.max(1, 25 >> Math.min(inst.getAmplifier(), 5));
                damagePerSec += 10.0f / (float) tickRate;
                damageDurationTicks = Math.max(damageDurationTicks, dur);
                damageDotColor = 0xFF87A32A;
            } else if (effectHolder.equals(MobEffects.WITHER)) {
                int tickRate = Math.max(1, 40 >> Math.min(inst.getAmplifier(), 5));
                damagePerSec += 10.0f / (float) tickRate;
                damageDurationTicks = Math.max(damageDurationTicks, dur);
                damageDotColor = 0xFF3E3535;
            } else if (effectHolder.equals(MobEffects.HUNGER)) {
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
        tooltipContainerStacks = containerStacks;
        tooltipContainerExtraCount = extraCount;
        tooltipShulkerFillRatio = shulkerFillRatio;
        tooltipContainerFrameColor = frameColor;
        tooltipTicks = 55;
    }

    private static boolean isContainerSummaryLine(Component line) {
        if (line.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc) {
            String key = tc.getKey();
            return key.startsWith("item.container.")
                    || key.startsWith("container.shulkerBox.")
                    || key.startsWith("item.minecraft.bundle.");
        }
        return false;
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

        float displayAbsorption = cfg.heldItemTooltipUseWhenAppliedForAbsorption ? 0.0f : tooltipFoodAbsorption;
        float displayHealPerSec = cfg.heldItemTooltipHideHeartRate ? 0.0f : tooltipHealPerSec;
        float displayDamagePerSec = cfg.heldItemTooltipHideHeartRate ? 0.0f : tooltipDamagePerSec;

        boolean hasFoodRow = tooltipFoodHunger > 0 || tooltipFoodSaturation > 0.0f || tooltipFoodHeal > 0.0f
                || displayAbsorption > 0.0f || tooltipHeartDamage > 0.0f || displayHealPerSec > 0.0f || displayDamagePerSec > 0.0f;
        int foodRowW = computeFoodIconRowWidth(font, tooltipFoodHunger, tooltipFoodSaturation, tooltipFoodHeal, displayAbsorption, tooltipHeartDamage, displayHealPerSec, displayDamagePerSec);
        if (hasFoodRow) {
            maxTextW = Math.max(maxTextW, foodRowW);
        }

        boolean hasContainerGrid = cfg.heldItemTooltipShowContainerContents && !tooltipContainerStacks.isEmpty();
        int gridCols = 0;
        int gridRows = 0;
        int containerGridW;
        int containerGridH = 0;
        if (hasContainerGrid) {
            int count = tooltipContainerStacks.size();
            gridCols = cfg.heldItemTooltipShowAllContainerContents ? Math.min(9, count) : Math.min(5, count);
            gridRows = (int) Math.ceil((double) count / gridCols);
            containerGridW = 8 + gridCols * 18;
            if (tooltipContainerExtraCount > 0) {
                String moreLabel = "+" + tooltipContainerExtraCount + " more";
                containerGridW += 4 + font.width(moreLabel);
            }
            boolean hasShulkerBar = cfg.heldItemTooltipShowShulkerBar && tooltipShulkerFillRatio >= 0.0f;
            containerGridH = 10 + gridRows * 18 + (hasShulkerBar ? 5 : 0);
            maxTextW = Math.max(maxTextW, containerGridW);
        }

        int totalTextLines = 1 + tooltipExtraLines.size();
        int padX = 7;
        int padY = 4;
        int lineH = 10;
        int foodSubRows = (tooltipFoodHunger > 0 ? 1 : 0)
                + (tooltipFoodSaturation > 0.0f ? 1 : 0)
                + ((tooltipFoodHeal > 0.0f || displayAbsorption > 0.0f || displayHealPerSec > 0.0f) ? 1 : 0)
                + ((tooltipHeartDamage > 0.0f || displayDamagePerSec > 0.0f) ? 1 : 0);
        int foodRowH = foodSubRows > 0 ? (2 + foodSubRows * 11) : 0;
        int boxW = padX * 2 + maxTextW;
        int boxH = padY * 2 + totalTextLines * lineH + foodRowH + containerGridH - 1;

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

        int curSectionY = textStartY + totalTextLines * lineH;
        if (hasFoodRow) {
            drawFoodIconRow(graphics, font, textX, curSectionY, tooltipFoodHunger, tooltipFoodSaturation, tooltipFoodHeal, displayAbsorption, tooltipHeartDamage, displayHealPerSec, displayDamagePerSec, tooltipDamageDotColor, tint);
            curSectionY += foodRowH;
        }

        if (hasContainerGrid) {
            drawContainerGrid(graphics, font, textX, curSectionY + 2, gridCols, gridRows, alpha);
        }

        graphics.pose().popMatrix();
        int scaledBoxH = Math.round(boxH * scale);
        lastTooltipTopY = Math.round(pivotY - scaledBoxH);
    }
    static int computeHotbarClearanceY(Minecraft mc, HudConfig cfg, int screenHeight) {
        int extraClearance = HudClearanceRegistry.getTotalOffset(com.lockjinns.core.config.ScreenAnchor.BOTTOM_CENTER);
        LocalPlayer player = mc.player;
        if (player == null) {
            return screenHeight - 28 - extraClearance;
        }
        boolean hasSurvivalStatusBars = (mc.gameMode != null && mc.gameMode.canHurtPlayer())
                && (cfg.healthEnabled || cfg.armorEnabled || cfg.hungerEnabled);
        boolean hasContextualBar = (mc.gameMode != null && mc.gameMode.hasExperience()
                && (cfg.alwaysShowExpAndLevel || player.experienceDisplayStartTick > 0))
                || (cfg.alwaysShowLocator && player.connection.getWaypointManager().hasWaypoints())
                || (player.jumpableVehicle() != null && player.getJumpRidingScale() > 0.0f);
        if (hasSurvivalStatusBars) {
            return screenHeight - 58 - HudBarState.getExtraBarLift() - extraClearance;
        } else if (hasContextualBar) {
            return screenHeight - 38 - extraClearance;
        } else {
            return screenHeight - 28 - extraClearance;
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
                CustomHungerHud.drawIconSlot(graphics, emptySprite, fullSprite, halfSprite, iconX, rowY, pointStart, hunger, tint);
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
                CustomHungerHud.drawIconSlot(graphics, emptySprite, fullSprite, halfSprite, iconX, rowY, pointStart, hunger, tint);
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
                curX = drawHeartSlots(graphics, HEART_ABSORBING_FULL, HEART_ABSORBING_HALF, curX, rowY, absorbSlots, absorbPoints, tint);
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
                curX = drawHeartSlots(graphics, HEART_FULL, HEART_HALF, curX, rowY, instantHealSlots, healPoints, tint);

                if (healPerSec > 0.0f) {
                    String rateText = ((absorbSlots > 0 || instantHealSlots > 0) ? "" : "+")
                            + formatRate(healPerSec) + "/sec"
                            + formatDurationSuffix(tooltipHealDurationTicks);
                    drawRateHeart(graphics, font, curX, rowY, instantHealSlots > 0, HEART_FULL, 0x55FF55, 0x55FF55, rateText, alpha, tint);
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
                Identifier dmgFull = getOrCreateDamageHeart(false);
                Identifier dmgHalf = getOrCreateDamageHeart(true);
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
                int rgb = isWither ? 0xA89999 : 0xA3C938;
                String dmgText = "-" + formatRate(damagePerSec) + "/sec" + formatDurationSuffix(tooltipDamageDurationTicks);
                drawRateHeart(graphics, font, curX, rowY, instantDmgSlots > 0, isWither ? HEART_WITHERED_FULL : HEART_POISONED_FULL, rgb, rgb, dmgText, alpha, tint);
            }
        }
    }

    private static void drawRateHeart(
            GuiGraphicsExtractor graphics,
            Font font,
            int curX,
            int rowY,
            boolean showPlus,
            Identifier heartSprite,
            int plusRgb,
            int textRgb,
            String rateText,
            int alpha,
            int tint
    ) {
        if (showPlus) {
            curX += 2;
            graphics.text(font, "+", curX, rowY + 1, (alpha << 24) | plusRgb, true);
            curX += font.width("+") + 2;
        }
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_CONTAINER, curX, rowY, 9, 9, tint);
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, heartSprite, curX, rowY, 9, 9, tint);
        graphics.text(font, rateText, curX + 12, rowY + 1, (alpha << 24) | textRgb, true);
    }

    private static int drawHeartSlots(
            GuiGraphicsExtractor graphics,
            Identifier fullSprite,
            Identifier halfSprite,
            int curX,
            int rowY,
            int slots,
            int points,
            int tint
    ) {
        for (int i = 0; i < slots; i++) {
            CustomHungerHud.drawIconSlot(graphics, HEART_CONTAINER, fullSprite, halfSprite, curX + i * 9, rowY, i * 2, points, tint);
        }
        return curX + slots * 9;
    }

    private static Identifier getOrCreateDamageHeart(boolean half) {
        Identifier spriteId = Identifier.fromNamespaceAndPath("lock-core", half ? "hud/heart/layer_half" : "hud/heart/layer_full");
        return RenderUtils.getOrCreateRecoloredHeart(spriteId, 0xFFA9656A, 0x00FFFFFF);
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
            Identifier dynId = Identifier.fromNamespaceAndPath("lock-core", "dynamic/" + key);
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

    private static int resolveHeldContainerFrameColor(ItemStack stack, boolean isBundle) {
        if (isBundle) {
            if (stack.is(net.minecraft.tags.ItemTags.BUNDLES)) {
                String path = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
                for (net.minecraft.world.item.DyeColor color : net.minecraft.world.item.DyeColor.values()) {
                    if (path.startsWith(color.getName() + "_")) {
                        return 0xFF000000 | color.getTextureDiffuseColor();
                    }
                }
            }
            return 0xFF9E663B;
        }
        net.minecraft.world.level.block.Block block = net.minecraft.world.level.block.Block.byItem(stack.getItem());
        if (block instanceof net.minecraft.world.level.block.ShulkerBoxBlock shulker) {
            net.minecraft.world.item.DyeColor color = shulker.getColor();
            if (color != null) {
                return 0xFF000000 | color.getTextureDiffuseColor();
            }
            return 0xFF8B658B;
        }
        return 0xFF7B6346;
    }

    private static void drawContainerGrid(GuiGraphicsExtractor graphics, Font font, int frameX, int frameY, int cols, int rows, int alpha) {
        int gridW = cols * 18;
        int gridH = rows * 18;
        int frameW = gridW + 8;
        int frameH = gridH + 8;

        int baseRgb = tooltipContainerFrameColor & 0x00FFFFFF;
        int highlightRgb = net.minecraft.util.ARGB.scaleRGB(0xFF000000 | baseRgb, 1.25f) & 0x00FFFFFF;
        int shadowRgb = net.minecraft.util.ARGB.scaleRGB(0xFF000000 | baseRgb, 0.55f) & 0x00FFFFFF;

        int mainCol = (alpha << 24) | baseRgb;
        int highlight = (alpha << 24) | highlightRgb;
        int shadow = (alpha << 24) | shadowRgb;
        int darkOutline = (alpha << 24) | 0x14161D;

        graphics.fill(frameX, frameY, frameX + frameW, frameY + frameH, darkOutline);
        graphics.fill(frameX + 1, frameY + 1, frameX + frameW - 1, frameY + frameH - 1, mainCol);
        graphics.fill(frameX + 1, frameY + 1, frameX + frameW - 2, frameY + 2, highlight);
        graphics.fill(frameX + 1, frameY + 1, frameX + 2, frameY + frameH - 2, highlight);
        graphics.fill(frameX + 2, frameY + frameH - 2, frameX + frameW - 1, frameY + frameH - 1, shadow);
        graphics.fill(frameX + frameW - 2, frameY + 2, frameX + frameW - 1, frameY + frameH - 1, shadow);

        int startX = frameX + 4;
        int startY = frameY + 4;
        int slotBg = (alpha << 24) | (net.minecraft.util.ARGB.scaleRGB(0xFF000000 | baseRgb, 0.72f) & 0x00FFFFFF);
        int slotBorderDark = (alpha << 24) | (net.minecraft.util.ARGB.scaleRGB(0xFF000000 | baseRgb, 0.45f) & 0x00FFFFFF);
        int slotBorderLight = (alpha << 24) | (net.minecraft.util.ARGB.scaleRGB(0xFF000000 | baseRgb, 1.12f) & 0x00FFFFFF);

        for (int i = 0; i < tooltipContainerStacks.size(); i++) {
            int col = i % cols;
            int row = i / cols;
            int sx = startX + col * 18;
            int sy = startY + row * 18;

            graphics.fill(sx, sy, sx + 18, sy + 18, slotBg);
            graphics.fill(sx, sy, sx + 17, sy + 1, slotBorderDark);
            graphics.fill(sx, sy, sx + 1, sy + 17, slotBorderDark);
            graphics.fill(sx + 1, sy + 17, sx + 18, sy + 18, slotBorderLight);
            graphics.fill(sx + 17, sy + 1, sx + 18, sy + 18, slotBorderLight);

            ItemStack slotStack = tooltipContainerStacks.get(i);
            if (!slotStack.isEmpty()) {
                graphics.item(slotStack, sx + 1, sy + 1);
                graphics.itemDecorations(font, slotStack, sx + 1, sy + 1);
            }
        }

        if (tooltipContainerExtraCount > 0) {
            String moreLabel = "+" + tooltipContainerExtraCount + " more";
            int textX = frameX + frameW + 4;
            int textY = frameY + (frameH - 8) / 2;
            graphics.text(font, moreLabel, textX, textY, (alpha << 24) | 0xA0A8B8, true);
        }

        if (HudConfig.INSTANCE.heldItemTooltipShowShulkerBar && tooltipShulkerFillRatio >= 0.0f) {
            int barY = frameY + frameH + 2;
            int bg = (alpha << 24) | 0x090B10;
            int fillRgb = tooltipShulkerFillRatio >= 0.999f ? 0xE03834 : (tooltipShulkerFillRatio >= 0.75f ? 0xF2B029 : 0x3EC954);
            int fill = (alpha << 24) | fillRgb;
            graphics.fill(frameX, barY, frameX + frameW, barY + 3, bg);
            int fillW = Math.round((frameW - 2) * tooltipShulkerFillRatio);
            if (fillW > 0) {
                graphics.fill(frameX + 1, barY + 1, frameX + 1 + fillW, barY + 2, fill);
            }
        }
    }

    public static void drawCard(GuiGraphicsExtractor graphics, int x, int y, int w, int h, float alphaRatio, int borderRgb) {
        int bgAlpha = Math.max(15, Math.round(0xB8 * alphaRatio));
        int borderAlpha = Math.max(20, Math.round(0xCC * alphaRatio));
        int bg = (bgAlpha << 24) | 0x101218;
        int border = (borderAlpha << 24) | (borderRgb & 0xFFFFFF);
        graphics.fill(x + 1, y, x + w - 1, y + h, bg);
        graphics.fill(x, y + 1, x + 1, y + h - 1, bg);
        graphics.fill(x + w - 1, y + 1, x + w, y + h - 1, bg);
        TargetInfoHud.drawChamferedBorder(graphics, x, y, w, h, border, border);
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
        tooltipContainerStacks.clear();
        tooltipContainerExtraCount = 0;
        tooltipShulkerFillRatio = -1.0f;
        tooltipTicks = 0;
        lastTooltipTopY = -1;
        trackedPlayer = null;
    }
}