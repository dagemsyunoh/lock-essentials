package com.lockjinns.core.render;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.item.consume_effects.ConsumeEffect;
import org.jspecify.annotations.NullMarked;

import java.io.InputStream;
import java.util.*;

public final class ItemTooltipRenderer {
    public static final Identifier FOOD_EMPTY = Identifier.withDefaultNamespace("hud/food_empty");
    public static final Identifier FOOD_HALF = Identifier.withDefaultNamespace("hud/food_half");
    public static final Identifier FOOD_FULL = Identifier.withDefaultNamespace("hud/food_full");
    public static final Identifier FOOD_EMPTY_HUNGER = Identifier.withDefaultNamespace("hud/food_empty_hunger");
    public static final Identifier FOOD_HALF_HUNGER = Identifier.withDefaultNamespace("hud/food_half_hunger");
    public static final Identifier FOOD_FULL_HUNGER = Identifier.withDefaultNamespace("hud/food_full_hunger");
    public static final Identifier HEART_CONTAINER = Identifier.withDefaultNamespace("hud/heart/container");
    public static final Identifier HEART_FULL = Identifier.fromNamespaceAndPath("lock-core", "hud/heart/full");
    public static final Identifier HEART_HALF = Identifier.withDefaultNamespace("hud/heart/half");
    public static final Identifier HEART_ABSORBING_FULL = Identifier.fromNamespaceAndPath("lock-core", "hud/heart/absorbing_full");
    public static final Identifier HEART_ABSORBING_HALF = Identifier.fromNamespaceAndPath("lock-core", "hud/heart/absorbing_half");
    public static final Identifier HEART_POISONED_FULL = Identifier.fromNamespaceAndPath("lock-core", "hud/heart/poisoned_full");
    public static final Identifier HEART_WITHERED_FULL = Identifier.fromNamespaceAndPath("lock-core", "hud/heart/withered_full");
    private static final Identifier SATURATION_ATLAS =
            Identifier.fromNamespaceAndPath("lock-core", "textures/gui/sprites/hud/food_icons.png");

    private static final Map<String, Identifier> SATURATION_CACHE = new HashMap<>();

    private ItemTooltipRenderer() {
    }

    public static ItemTooltipData buildTooltipData(
            Minecraft mc,
            ItemStack stack,
            List<Component> vanillaLines,
            boolean suppressContainerText,
            boolean hideItemEffects,
            boolean useWhenAppliedForAbsorption,
            boolean hideHeartRate,
            List<Component> appendedExtraLines
    ) {
        Component rawTitle = !vanillaLines.isEmpty()
                ? vanillaLines.getFirst()
                : stack.getHoverName().copy().withStyle(stack.getRarity().color());
        Component title = RenderUtils.isUntranslatedKey(rawTitle.getString(), stack.getItem().getDescriptionId())
                ? Component.literal(RenderUtils.resolveCleanItemName(stack)).withStyle(rawTitle.getStyle())
                : rawTitle;

        String whenAppliedHeader = Component.translatable("potion.whenDrank").getString();
        String maxAbsorptionName = Component.translatable("attribute.name.max_absorption").getString();

        boolean keepEffectLinesForOminousBottle = stack.has(DataComponents.OMINOUS_BOTTLE_AMPLIFIER);
        List<Component> extra = new ArrayList<>();
        if (vanillaLines.size() > 1) {
            appendFilteredLines(
                    vanillaLines.subList(1, vanillaLines.size()),
                    extra,
                    suppressContainerText,
                    hideItemEffects && !keepEffectLinesForOminousBottle,
                    useWhenAppliedForAbsorption,
                    whenAppliedHeader,
                    maxAbsorptionName
            );
        }
        if (appendedExtraLines != null && !appendedExtraLines.isEmpty()) {
            extra.addAll(appendedExtraLines);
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
            List<Component> generatedPotionLines = new ArrayList<>();
            PotionContents.addPotionTooltip(
                    nonPotionEffects,
                    generatedPotionLines::add,
                    1.0f,
                    mc.level != null ? mc.level.tickRateManager().tickrate() : 20.0f
            );
            appendFilteredLines(
                    generatedPotionLines,
                    extra,
                    false,
                    hideItemEffects,
                    useWhenAppliedForAbsorption,
                    whenAppliedHeader,
                    maxAbsorptionName
            );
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
        float displayAbsorption = useWhenAppliedForAbsorption ? 0.0f : foodAbsorption;
        float displayHealPerSec = hideHeartRate ? 0.0f : healPerSec;
        float displayDamagePerSec = hideHeartRate ? 0.0f : damagePerSec;
        FoodStats stats = new FoodStats(
                foodHunger,
                foodSaturation,
                hasHungerEffect,
                hungerDurationTicks,
                foodHeal,
                displayAbsorption,
                absorptionDurationTicks,
                heartDamage,
                displayHealPerSec,
                healDurationTicks,
                displayDamagePerSec,
                damageDurationTicks,
                false,
                damageDotColor
        );
        return new ItemTooltipData(title, extra, stats);
    }

    private static void appendFilteredLines(
            List<Component> lines,
            List<Component> outExtra,
            boolean suppressContainerText,
            boolean hideItemEffects,
            boolean useWhenAppliedForAbsorption,
            String whenAppliedHeader,
            String maxAbsorptionName
    ) {
        boolean hasNonAbsorptionModifier = false;
        boolean hasAbsorptionModifier = false;
        for (Component l : lines) {
            String t = l.getString();
            if (t.contains(maxAbsorptionName)) {
                hasAbsorptionModifier = true;
            } else if (l.getContents() instanceof TranslatableContents tc && tc.getKey().startsWith("attribute.modifier.")) {
                hasNonAbsorptionModifier = true;
            }
        }

        boolean seenProjectileLine = false;
        for (Component line : lines) {
            String text = line.getString();
            if (text.isBlank()) continue;

            if (isProjectileTooltipLine(line)) {
                if (seenProjectileLine) continue;
                seenProjectileLine = true;
            }
            if (suppressContainerText && isContainerSummaryLine(line)) {
                continue;
            }
            if (text.equals(whenAppliedHeader)) {
                boolean showHeader = hasNonAbsorptionModifier || (useWhenAppliedForAbsorption && hasAbsorptionModifier);
                if (!showHeader) continue;
            } else if (text.contains(maxAbsorptionName)) {
                if (!useWhenAppliedForAbsorption) continue;
            } else if (hideItemEffects && isEffectTooltipLine(line)) {
                continue;
            }
            outExtra.add(RenderUtils.sanitizeTooltipLine(line));
        }
    }

    public static boolean isEffectTooltipLine(Component line) {
        if (line.getContents() instanceof TranslatableContents tc) {
            String key = tc.getKey();
            return key.startsWith("potion.") || key.startsWith("effect.");
        }
        return false;
    }

    public static boolean isProjectileTooltipLine(Component line) {
        if (line.getContents() instanceof TranslatableContents tc
                && tc.getKey().startsWith("item.minecraft.crossbow.projectile")) {
            return true;
        }
        String plain = ChatFormatting.stripFormatting(line.getString()).trim();
        return plain.startsWith("Projectile:");
    }

    public static boolean isContainerSummaryLine(Component line) {
        if (line.getContents() instanceof TranslatableContents tc) {
            String key = tc.getKey();
            if (key.startsWith("item.container.")
                    || key.startsWith("container.shulkerBox.")
                    || key.startsWith("item.minecraft.bundle.")) {
                return true;
            }
        }
        String trimmed = ChatFormatting.stripFormatting(line.getString()).trim();
        return trimmed.matches("^\\d+/\\d+\\s*\\(\\d+(?:\\.\\d+)?%\\)$") || trimmed.contains("/64 (");
    }

    public static int computeFoodStatsHeight(FoodStats stats) {
        if (stats == null || stats.isEmpty()) return 0;
        int subRows = (stats.hunger() > 0 ? 1 : 0)
                + (stats.saturation() > 0.0f ? 1 : 0)
                + ((stats.heal() > 0.0f || stats.absorption() > 0.0f || stats.healPerSec() > 0.0f) ? 1 : 0)
                + ((stats.damage() > 0.0f || stats.damagePerSec() > 0.0f) ? 1 : 0);
        return subRows > 0 ? (2 + subRows * 11) : 0;
    }

    public static int computeFoodStatsWidth(Font font, FoodStats stats) {
        if (stats == null || stats.isEmpty()) return 0;
        int hungerSlots = (stats.hunger() + 1) / 2;
        int satSlots = (int) Math.ceil(stats.saturation() / 2.0f);
        int healPoints = (int) Math.floor(stats.heal() + 0.001f);
        int healSlots = (healPoints + 1) / 2;
        int absorbPoints = (int) Math.floor(stats.absorption() + 0.001f);
        int absorbSlots = (absorbPoints + 1) / 2;
        int damagePoints = (int) Math.floor(stats.damage() + 0.001f);
        int damageSlots = (damagePoints + 1) / 2;
        int hungerRowW = hungerSlots * 9;
        if (hungerSlots > 0 && stats.hasHungerEffect() && stats.hungerDurationTicks() > 0) {
            hungerRowW += 3 + font.width(formatDurationSuffix(stats.showEffectDurations(), stats.hungerDurationTicks()).trim());
        }
        int w = Math.max(hungerRowW, satSlots * 9);
        boolean hasHealPart = healSlots > 0 || stats.healPerSec() > 0.0f;
        if (absorbSlots > 0 || hasHealPart) {
            int rowW = 0;
            if (absorbSlots > 0) {
                rowW += absorbSlots * 9;
                if (!hasHealPart && stats.absorptionDurationTicks() > 0) {
                    rowW += 3 + font.width(formatDurationSuffix(stats.showEffectDurations(), stats.absorptionDurationTicks()).trim());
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
                if (stats.healPerSec() > 0.0f) {
                    if (instantHealSlots > 0) {
                        rowW += 2 + font.width("+") + 2;
                    }
                    String rateText = ((absorbSlots > 0 || instantHealSlots > 0) ? "" : "+")
                            + formatRate(stats.healPerSec()) + "/sec"
                            + formatDurationSuffix(stats.showEffectDurations(), stats.healDurationTicks());
                    rowW += 9 + 3 + font.width(rateText);
                }
            }
            w = Math.max(w, rowW);
        }
        if (damageSlots > 0 || stats.damagePerSec() > 0.0f) {
            int instantDmgSlots = Math.min(10, damageSlots);
            int rowW = 0;
            if (instantDmgSlots > 0) {
                rowW += instantDmgSlots * 9;
            }
            if (stats.damagePerSec() > 0.0f) {
                if (instantDmgSlots > 0) {
                    rowW += 2 + font.width("+") + 2;
                }
                String dmgText = "-" + formatRate(stats.damagePerSec()) + "/sec"
                        + formatDurationSuffix(stats.showEffectDurations(), stats.damageDurationTicks());
                rowW += 9 + 3 + font.width(dmgText);
            }
            w = Math.max(w, rowW);
        }
        return w;
    }

    public static void drawFoodStats(GuiGraphicsExtractor graphics, Font font, int startX, int y, FoodStats stats, int tint) {
        if (stats == null || stats.isEmpty()) return;
        int rowY = y + 2;
        int alpha = (tint >>> 24) & 0xFF;
        Identifier emptySprite = stats.hasHungerEffect() ? FOOD_EMPTY_HUNGER : FOOD_EMPTY;
        Identifier halfSprite = stats.hasHungerEffect() ? FOOD_HALF_HUNGER : FOOD_HALF;
        Identifier fullSprite = stats.hasHungerEffect() ? FOOD_FULL_HUNGER : FOOD_FULL;
        int hungerSlots = (stats.hunger() + 1) / 2;
        if (hungerSlots > 0) {
            for (int i = 0; i < hungerSlots; i++) {
                int iconX = startX + (hungerSlots - 1 - i) * 9;
                drawIconSlot(graphics, emptySprite, fullSprite, halfSprite, iconX, rowY, i * 2, stats.hunger(), tint);
            }
            if (stats.hasHungerEffect() && stats.hungerDurationTicks() > 0) {
                String hungerDur = formatDurationSuffix(stats.showEffectDurations(), stats.hungerDurationTicks()).trim();
                graphics.text(font, hungerDur, startX + hungerSlots * 9 + 3, rowY + 1, (alpha << 24) | 0x9BB83B, true);
            }
            rowY += 11;
        }
        int satSlots = (int) Math.ceil(stats.saturation() / 2.0f);
        if (satSlots > 0) {
            for (int i = 0; i < satSlots; i++) {
                int iconX = startX + (satSlots - 1 - i) * 9;
                int pointStart = i * 2;
                float satInSlot = Math.min(2.0f, stats.saturation() - pointStart);
                int stage = Mth.clamp(Math.round(satInSlot * 2.0f), 1, 4);
                drawIconSlot(graphics, emptySprite, fullSprite, halfSprite, iconX, rowY, pointStart, stats.hunger(), tint);
                Identifier satStageTex = getOrCreateSaturationStage(stage);
                if (satStageTex != null) {
                    graphics.blit(RenderPipelines.GUI_TEXTURED, satStageTex, iconX - 1, rowY - 1, 0.0f, 0.0f, 11, 11, 11, 11, tint);
                }
            }
            rowY += 11;
        }
        int healPoints = (int) Math.floor(stats.heal() + 0.001f);
        int healSlots = (healPoints + 1) / 2;
        int absorbPoints = (int) Math.floor(stats.absorption() + 0.001f);
        int absorbSlots = (absorbPoints + 1) / 2;
        boolean hasHealPart = healSlots > 0 || stats.healPerSec() > 0.0f;
        if (absorbSlots > 0 || hasHealPart) {
            int curX = startX;
            if (absorbSlots > 0) {
                curX = drawHeartSlots(graphics, HEART_ABSORBING_FULL, HEART_ABSORBING_HALF, curX, rowY, absorbSlots, absorbPoints, tint);
                if (!hasHealPart && stats.absorptionDurationTicks() > 0) {
                    String absDur = formatDurationSuffix(stats.showEffectDurations(), stats.absorptionDurationTicks()).trim();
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
                if (stats.healPerSec() > 0.0f) {
                    String rateText = ((absorbSlots > 0 || instantHealSlots > 0) ? "" : "+")
                            + formatRate(stats.healPerSec()) + "/sec"
                            + formatDurationSuffix(stats.showEffectDurations(), stats.healDurationTicks());
                    drawRateHeart(graphics, font, curX, rowY, instantHealSlots > 0, HEART_FULL, 0x55FF55, 0x55FF55, rateText, alpha, tint);
                }
            }
            rowY += 11;
        }
        int damagePoints = (int) Math.floor(stats.damage() + 0.001f);
        int damageSlots = (damagePoints + 1) / 2;
        if (damageSlots > 0 || stats.damagePerSec() > 0.0f) {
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
            if (stats.damagePerSec() > 0.0f) {
                boolean isWither = (stats.damageDotColor() & 0xFFFFFF) == 0x3E3535;
                int rgb = isWither ? 0xA89999 : 0xA3C938;
                String dmgText = "-" + formatRate(stats.damagePerSec()) + "/sec"
                        + formatDurationSuffix(stats.showEffectDurations(), stats.damageDurationTicks());
                drawRateHeart(graphics, font, curX, rowY, instantDmgSlots > 0, isWither ? HEART_WITHERED_FULL : HEART_POISONED_FULL, rgb, rgb, dmgText, alpha, tint);
            }
        }
    }

    private static void drawIconSlot(
            GuiGraphicsExtractor graphics,
            Identifier containerSprite,
            Identifier fullSprite,
            Identifier halfSprite,
            int x,
            int y,
            int pointStart,
            int totalPoints,
            int tint
    ) {
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, containerSprite, x, y, 9, 9, tint);
        Identifier overlay = (pointStart + 1 < totalPoints) ? fullSprite : (pointStart < totalPoints ? halfSprite : null);
        if (overlay != null) {
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, overlay, x, y, 9, 9, tint);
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
            drawIconSlot(graphics, HEART_CONTAINER, fullSprite, halfSprite, curX + i * 9, rowY, i * 2, points, tint);
        }
        return curX + slots * 9;
    }

    private static Identifier getOrCreateDamageHeart(boolean half) {
        Identifier spriteId = Identifier.fromNamespaceAndPath("lock-core", half ? "hud/heart/layer_half" : "hud/heart/layer_full");
        return RenderUtils.getOrCreateRecoloredHeart(spriteId, 0xFFA9656A, 0x00FFFFFF);
    }

    private static Identifier getOrCreateSaturationStage(int stage) {
        String key = "tooltip_sat_stage_masked_" + stage;
        Identifier existing = SATURATION_CACHE.get(key);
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
            SATURATION_CACHE.put(key, dynId);
            return dynId;
        } catch (Exception e) {
            return null;
        }
    }

    private static String formatRate(float val) {
        String s = String.format(Locale.ROOT, "%.2f", val);
        while (s.contains(".") && (s.endsWith("0") || s.endsWith("."))) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    private static String formatDurationSuffix(boolean show, int ticks) {
        if (!show || ticks <= 0) return "";
        float secs = ticks / 20.0f;
        return " (" + formatRate(secs) + "s)";
    }

    public record ItemTooltipData(
            Component title,
            List<Component> extraLines,
            FoodStats foodStats
    ) {
    }

    public record FoodStats(
            int hunger,
            float saturation,
            boolean hasHungerEffect,
            int hungerDurationTicks,
            float heal,
            float absorption,
            int absorptionDurationTicks,
            float damage,
            float healPerSec,
            int healDurationTicks,
            float damagePerSec,
            int damageDurationTicks,
            boolean showEffectDurations,
            int damageDotColor
    ) {
        public boolean isEmpty() {
            return hunger <= 0
                    && saturation <= 0.0f
                    && heal <= 0.0f
                    && absorption <= 0.0f
                    && damage <= 0.0f
                    && healPerSec <= 0.0f
                    && damagePerSec <= 0.0f;
        }
    }

    @NullMarked
    public record FoodStatsTooltipComponent(FoodStats stats) implements ClientTooltipComponent {
        @Override
        public int getHeight(Font font) {
            return computeFoodStatsHeight(stats);
        }

        @Override
        public int getWidth(Font font) {
            return computeFoodStatsWidth(font, stats);
        }

        @Override
        public void extractImage(Font font, int x, int y, int width, int height, GuiGraphicsExtractor graphics) {
            drawFoodStats(graphics, font, x, y, stats, 0xFFFFFFFF);
        }
    }
}