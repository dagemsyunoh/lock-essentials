package com.lockjinns.hud.client.hud;

import com.lockjinns.core.config.WarningSoundType;
import com.lockjinns.core.render.RenderUtils;
import com.lockjinns.hud.client.config.HudConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Map;

public class NotificationWarningHud {

    private static final EquipmentSlot[] TRACKED_SLOTS = {
            EquipmentSlot.HEAD,
            EquipmentSlot.CHEST,
            EquipmentSlot.LEGS,
            EquipmentSlot.FEET,
            EquipmentSlot.MAINHAND,
            EquipmentSlot.OFFHAND
    };

    private static final int MAIN_INVENTORY_SLOTS = 36;
    private static final Map<String, Integer> LAST_DURABILITY_ALERT_PCT = new java.util.HashMap<>();
    private static ItemStack chestIcon = ItemStack.EMPTY;
    private static final Map<String, ItemStack> LAST_SLOT_ITEMS = new java.util.HashMap<>();
    private static ItemStack durabilityIcon = ItemStack.EMPTY;
    private static Component durabilityText = Component.empty();
    private static int durabilityTicks = 0;

    private static Integer lastInventoryAlertPct = null;
    private static int lastOccupiedSlots = -1;
    private static Component inventoryText = Component.empty();
    private static int inventoryTicks = 0;

    private static LocalPlayer trackedPlayer = null;
    private static int pendingRings = 0;
    private static int ringDelayTicks = 0;
    private static WarningSoundType activeRingSound = WarningSoundType.BELL;
    private static int activeRingBaseNote = 18;
    private static int previewGeneration = 0;

    public static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null) {
            reset();
            return;
        }
        if (trackedPlayer != player) {
            reset();
            trackedPlayer = player;
        }

        HudConfig cfg = HudConfig.INSTANCE;
        tickRingSequence(player);
        tickDurability(player, cfg);
        tickInventory(player, cfg);
    }

    public static void previewAlertSound(WarningSoundType sound, int note, int rings, int spacingMs, int volumePct) {
        int count = Mth.clamp(rings, 0, 3);
        long delayStepMs = Mth.clamp(spacingMs, 50, 1000);
        float volume = Mth.clamp(volumePct, 0, 100) / 100.0f;
        int gen = ++previewGeneration;
        if (count == 0 || volume <= 0.0f) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        var resolved = sound != null ? sound : WarningSoundType.BELL;
        float pitch = noteToPitch(note);

        for (int i = 0; i != count; i++) {
            long delayMs = i * delayStepMs;
            Runnable playTask = () -> {
                if (previewGeneration == gen) {
                    mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                            resolved.getSoundEvent(),
                            pitch,
                            volume
                    ));
                }
            };
            if (delayMs == 0L) {
                playTask.run();
            } else {
                java.util.concurrent.CompletableFuture.runAsync(
                        playTask,
                        java.util.concurrent.CompletableFuture.delayedExecutor(delayMs, java.util.concurrent.TimeUnit.MILLISECONDS, mc)
                );
            }
        }
    }

    private static void queueAlertRings(WarningSoundType sound, int note, int rings) {
        int count = Mth.clamp(rings, 0, 3);
        if (count <= 0) {
            return;
        }
        activeRingSound = sound != null ? sound : WarningSoundType.BELL;
        activeRingBaseNote = Mth.clamp(note, 0, 24);
        pendingRings = count;
        ringDelayTicks = 0;
    }

    private static float noteToPitch(int note) {
        int clamped = Mth.clamp(note, 0, 24);
        return (float) Math.pow(2.0, (clamped - 12) / 12.0);
    }

    private static void tickRingSequence(LocalPlayer player) {
        if (pendingRings <= 0) {
            return;
        }
        if (ringDelayTicks > 0) {
            ringDelayTicks--;
            return;
        }
        player.playSound(activeRingSound.getSoundEvent(), 0.85f, noteToPitch(activeRingBaseNote));
        pendingRings--;
        ringDelayTicks = 3;
    }

    private static void tickDurability(LocalPlayer player, HudConfig cfg) {
        if (durabilityTicks > 0) {
            durabilityTicks--;
        }

        if (!cfg.durabilityWarningEnabled) {
            durabilityTicks = 0;
            LAST_DURABILITY_ALERT_PCT.clear();
            return;
        }

        int threshold = Mth.clamp(cfg.durabilityWarningThreshold, 1, 95);
        int step = Mth.clamp(cfg.durabilityWarningRepeatStep, 1, threshold);

        java.util.Set<String> activeKeys = new java.util.HashSet<>();
        for (EquipmentSlot slot : TRACKED_SLOTS) {
            String key = "vanilla:" + slot.name();
            activeKeys.add(key);
            checkSlotDurability(key, player.getItemBySlot(slot), threshold, step, cfg);
        }
        for (ExtraEquipmentCompat.ExtraSlotItem extra : ExtraEquipmentCompat.collectDamageableItems(player)) {
            activeKeys.add(extra.key());
            checkSlotDurability(extra.key(), extra.stack(), threshold, step, cfg);
        }
        LAST_SLOT_ITEMS.keySet().retainAll(activeKeys);
        LAST_DURABILITY_ALERT_PCT.keySet().retainAll(activeKeys);
    }

    private static void checkSlotDurability(String key, ItemStack current, int threshold, int step, HudConfig cfg) {
        ItemStack prev = LAST_SLOT_ITEMS.getOrDefault(key, ItemStack.EMPTY);

        if (current.isEmpty() || !current.isDamageableItem()) {
            LAST_SLOT_ITEMS.put(key, ItemStack.EMPTY);
            LAST_DURABILITY_ALERT_PCT.remove(key);
            return;
        }

        if (prev.isEmpty() || !ItemStack.isSameItem(current, prev)) {
            LAST_DURABILITY_ALERT_PCT.remove(key);
        }
        LAST_SLOT_ITEMS.put(key, current.copy());

        int max = current.getMaxDamage();
        if (max <= 0) return;
        int remaining = Math.max(0, max - current.getDamageValue());
        int pct = (int) Math.ceil((remaining * 100.0) / max);

        if (pct > threshold) {
            LAST_DURABILITY_ALERT_PCT.remove(key);
            return;
        }

        Integer lastAlerted = LAST_DURABILITY_ALERT_PCT.get(key);
        boolean shouldTrigger = false;
        if (lastAlerted == null) {
            shouldTrigger = true;
        } else if (pct <= lastAlerted - step) {
            shouldTrigger = true;
        } else if (remaining <= 3 && lastAlerted > remaining) {
            shouldTrigger = true;
        }

        if (shouldTrigger) {
            LAST_DURABILITY_ALERT_PCT.put(key, pct);
            durabilityIcon = current.copyWithCount(1);
            durabilityText = Component.literal("Low Durability: ")
                    .withStyle(ChatFormatting.RED, ChatFormatting.BOLD)
                    .append(Component.literal(RenderUtils.resolveCleanItemName(current)).withStyle(ChatFormatting.WHITE))
                    .append(Component.literal(" (" + pct + "% • " + remaining + "/" + max + ")").withStyle(ChatFormatting.GOLD));
            durabilityTicks = 70;
            queueAlertRings(cfg.durabilityWarningSound, cfg.durabilityWarningNote, cfg.durabilityWarningRings);
        }
    }

    private static void tickInventory(LocalPlayer player, HudConfig cfg) {
        if (inventoryTicks > 0) {
            inventoryTicks--;
        }

        if (!cfg.inventoryWarningEnabled) {
            inventoryTicks = 0;
            lastInventoryAlertPct = null;
            lastOccupiedSlots = -1;
            return;
        }

        int occupied = 0;
        var inv = player.getInventory();
        for (int i = 0; i < MAIN_INVENTORY_SLOTS; i++) {
            if (!inv.getItem(i).isEmpty()) {
                occupied++;
            }
        }

        int threshold = Mth.clamp(cfg.inventoryWarningThreshold, 50, 100);
        int step = Mth.clamp(cfg.inventoryWarningRepeatStep, 1, 25);
        int pct = (int) Math.floor((occupied * 100.0) / MAIN_INVENTORY_SLOTS);

        if (pct < threshold) {
            lastInventoryAlertPct = null;
            lastOccupiedSlots = occupied;
            return;
        }

        boolean slotsIncreased = lastOccupiedSlots >= 0 && occupied > lastOccupiedSlots;
        boolean shouldTrigger = false;
        if (lastInventoryAlertPct == null) {
            shouldTrigger = true;
        } else if (slotsIncreased && pct >= lastInventoryAlertPct + step) {
            shouldTrigger = true;
        } else if (slotsIncreased && occupied == MAIN_INVENTORY_SLOTS) {
            shouldTrigger = true;
        }

        lastOccupiedSlots = occupied;

        if (shouldTrigger) {
            lastInventoryAlertPct = pct;
            boolean isFull = occupied >= MAIN_INVENTORY_SLOTS;
            String header = isFull ? "Inventory Full: " : "Inventory Almost Full: ";
            ChatFormatting headerColor = isFull ? ChatFormatting.RED : ChatFormatting.GOLD;

            inventoryText = Component.literal(header)
                    .withStyle(headerColor, ChatFormatting.BOLD)
                    .append(Component.literal(occupied + "/" + MAIN_INVENTORY_SLOTS + " slots (" + pct + "%)")
                            .withStyle(ChatFormatting.WHITE));
            inventoryTicks = 70;
            queueAlertRings(cfg.inventoryWarningSound, cfg.inventoryWarningNote, cfg.inventoryWarningRings);
        }
    }

    private static int computeMaxTextWidth(int screenWidth, boolean isSideCorner) {
        if (!isSideCorner) {
            return Math.max(120, screenWidth - 40);
        }
        int hotbarHalfWidth = 98;
        int sideClearance = Math.max(64, (screenWidth / 2) - hotbarHalfWidth - 8);
        return Math.max(36, Math.min(135, sideClearance) - 20);
    }

    public static int getCurrentHeight() {
        Minecraft mc = Minecraft.getInstance();
        HudConfig cfg = HudConfig.INSTANCE;
        boolean showInv = cfg.inventoryWarningEnabled && inventoryTicks != 0 && !inventoryText.getString().isEmpty();
        boolean showDur = cfg.durabilityWarningEnabled && durabilityTicks != 0 && !durabilityText.getString().isEmpty();
        if (!showInv && !showDur) return 0;

        Font font = mc.font;
        int screenWidth = mc.getWindow().getGuiScaledWidth();
        var anchor = cfg.warningAnchor != null ? cfg.warningAnchor : com.lockjinns.core.config.ScreenAnchor.BOTTOM_CENTER;
        boolean isSideCorner = anchor.name().endsWith("LEFT") || anchor.name().endsWith("RIGHT");
        int maxTextWidth = computeMaxTextWidth(screenWidth, isSideCorner);

        int invH = showInv ? (Math.max(16, font.split(inventoryText, maxTextWidth).size() * 10) + 4) : 0;
        int durH = showDur ? (Math.max(16, font.split(durabilityText, maxTextWidth).size() * 10) + 4) : 0;
        int totalBaseH = invH + durH + ((showInv && showDur) ? 5 : 0);
        float scale = (cfg.warningScale <= 0 ? 100 : cfg.warningScale) / 100.0f;
        return Math.round(totalBaseH * scale);
    }

    public static void render(GuiGraphicsExtractor graphics) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.screen() != null) {
            HudLayoutManager.resetModule(HudLayoutManager.Module.WARNINGS);
            return;
        }

        HudConfig cfg = HudConfig.INSTANCE;
        boolean showInv = cfg.inventoryWarningEnabled && inventoryTicks != 0 && !inventoryText.getString().isEmpty();
        boolean showDur = cfg.durabilityWarningEnabled && durabilityTicks != 0 && !durabilityText.getString().isEmpty();
        if (!showInv && !showDur) {
            HudLayoutManager.resetModule(HudLayoutManager.Module.WARNINGS);
            return;
        }

        Font font = mc.font;
        int screenWidth = graphics.guiWidth();
        int screenHeight = graphics.guiHeight();
        float scale = (cfg.warningScale <= 0 ? 100 : cfg.warningScale) / 100.0f;
        var anchor = cfg.warningAnchor != null ? cfg.warningAnchor : com.lockjinns.core.config.ScreenAnchor.BOTTOM_CENTER;
        boolean isBottom = anchor.name().startsWith("BOTTOM");
        boolean alignRight = anchor.name().endsWith("RIGHT");
        boolean alignLeft = anchor.name().endsWith("LEFT");
        boolean isSideCorner = alignLeft || alignRight;

        // Exact 1:1 PickupNotifierHud dimensions at 100% scale
        int iconSize = 16;
        int iconGap = 4;
        int lineHeight = 10;
        int padX = 4;
        int padY = 2;
        int cardGap = 5;

        int maxTextWidth = computeMaxTextWidth(screenWidth, isSideCorner);
        var invLines = showInv ? font.split(inventoryText, maxTextWidth) : java.util.List.<net.minecraft.util.FormattedCharSequence>of();
        var durLines = showDur ? font.split(durabilityText, maxTextWidth) : java.util.List.<net.minecraft.util.FormattedCharSequence>of();

        int invInnerH = showInv ? Math.max(iconSize, invLines.size() * lineHeight) : 0;
        int durInnerH = showDur ? Math.max(iconSize, durLines.size() * lineHeight) : 0;
        int invBaseH = showInv ? (invInnerH + padY * 2) : 0;
        int durBaseH = showDur ? (durInnerH + padY * 2) : 0;

        int invMaxLineW = 0;
        for (var line : invLines) invMaxLineW = Math.max(invMaxLineW, font.width(line));
        int durMaxLineW = 0;
        for (var line : durLines) durMaxLineW = Math.max(durMaxLineW, font.width(line));

        int invBaseW = showInv ? (padX * 2 + iconSize + iconGap + invMaxLineW) : 0;
        int durBaseW = showDur ? (padX * 2 + iconSize + iconGap + durMaxLineW) : 0;

        int maxScaledW = Math.round(Math.max(invBaseW, durBaseW) * scale);
        int totalBaseH = invBaseH + durBaseH + ((showInv && showDur) ? cardGap : 0);
        int totalScaledH = Math.round(totalBaseH * scale);

        int groupX = anchor.resolveX(screenWidth, maxScaledW, cfg.warningOffsetX);
        int groupY = HudLayoutManager.resolveStackedY(
                HudLayoutManager.Module.WARNINGS,
                anchor,
                screenHeight,
                totalScaledH,
                cfg.warningOffsetY
        );
        groupX = HudLayoutManager.clampBottomClearanceX(anchor, screenWidth, groupX, maxScaledW);

        int scaledGap = Math.round(cardGap * scale);
        int invScaledH = Math.round(invBaseH * scale);
        int durScaledH = Math.round(durBaseH * scale);

        int invY;
        int durY;
        if (isBottom) {
            durY = showDur ? (groupY + totalScaledH - durScaledH) : groupY;
            invY = showInv ? (durY - (showDur ? (scaledGap + invScaledH) : invScaledH)) : groupY;
        } else {
            invY = groupY;
            durY = showDur ? (invY + (showInv ? (invScaledH + scaledGap) : 0)) : groupY;
        }

        if (showInv) {
            if (chestIcon.isEmpty()) {
                chestIcon = new ItemStack(Items.CHEST);
            }
            boolean isFull = lastOccupiedSlots >= MAIN_INVENTORY_SLOTS;
            boolean pulse = (inventoryTicks / 5) % 2 == 0;
            int borderColor = isFull
                    ? (pulse ? 0xD94848 : 0x8A2B2B)
                    : (pulse ? 0xE5A93B : 0x996E22);
            renderWarningCard(graphics, font, groupX, invY, maxScaledW, scale, alignLeft, alignRight, chestIcon, invLines, invInnerH, invMaxLineW, inventoryTicks, borderColor);
        }

        if (showDur) {
            boolean pulse = (durabilityTicks / 5) % 2 == 0;
            int borderColor = pulse ? 0xD94848 : 0x8A2B2B;
            renderWarningCard(graphics, font, groupX, durY, maxScaledW, scale, alignLeft, alignRight, durabilityIcon, durLines, durInnerH, durMaxLineW, durabilityTicks, borderColor);
        }
    }

    private static void renderWarningCard(
            GuiGraphicsExtractor graphics,
            Font font,
            int groupX,
            int boxY,
            int maxScaledW,
            float scale,
            boolean alignLeft,
            boolean alignRight,
            ItemStack icon,
            java.util.List<net.minecraft.util.FormattedCharSequence> lines,
            int innerHeight,
            int maxLineW,
            int ticksRemaining,
            int borderColor
    ) {
        float alphaRatio = ticksRemaining < 15 ? (ticksRemaining / 15.0f) : 1.0f;
        HudLayoutManager.drawScaledNotificationCard(
                graphics, font, groupX, boxY, maxScaledW, scale,
                alignLeft, alignRight, icon, lines,
                innerHeight, maxLineW, alphaRatio, borderColor
        );
    }

    private static void reset() {
        LAST_DURABILITY_ALERT_PCT.clear();
        LAST_SLOT_ITEMS.clear();
        durabilityIcon = ItemStack.EMPTY;
        durabilityText = Component.empty();
        durabilityTicks = 0;

        lastInventoryAlertPct = null;
        lastOccupiedSlots = -1;
        inventoryText = Component.empty();
        inventoryTicks = 0;

        trackedPlayer = null;
        pendingRings = 0;
        ringDelayTicks = 0;
    }
}
