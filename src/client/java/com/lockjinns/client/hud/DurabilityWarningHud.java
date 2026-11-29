package com.lockjinns.client.hud;

import com.lockjinns.client.config.HudConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

import java.util.EnumMap;
import java.util.Map;

public class DurabilityWarningHud {

    private static final EquipmentSlot[] TRACKED_SLOTS = {
            EquipmentSlot.HEAD,
            EquipmentSlot.CHEST,
            EquipmentSlot.LEGS,
            EquipmentSlot.FEET,
            EquipmentSlot.MAINHAND,
            EquipmentSlot.OFFHAND
    };

    private static final Map<EquipmentSlot, Integer> LAST_ALERTED_PCT = new EnumMap<>(EquipmentSlot.class);
    private static final Map<EquipmentSlot, ItemStack> LAST_SLOT_ITEMS = new EnumMap<>(EquipmentSlot.class);

    private static ItemStack warningIcon = ItemStack.EMPTY;
    private static Component warningText = Component.empty();
    private static int warningTicks = 0;
    private static LocalPlayer trackedPlayer = null;

    public static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null) {
            reset();
            return;
        }
        syncTrackedPlayer(player);
        HudConfig cfg = HudConfig.INSTANCE;
        if (warningTicks > 0) {
            warningTicks--;
        }

        if (!cfg.durabilityWarningEnabled) {
            warningTicks = 0;
            LAST_ALERTED_PCT.clear();
            return;
        }

        int threshold = Mth.clamp(cfg.durabilityWarningThreshold, 1, 95);
        int step = Mth.clamp(cfg.durabilityWarningRepeatStep, 1, threshold);

        for (EquipmentSlot slot : TRACKED_SLOTS) {
            ItemStack current = player.getItemBySlot(slot);
            ItemStack prev = LAST_SLOT_ITEMS.getOrDefault(slot, ItemStack.EMPTY);

            if (current.isEmpty() || !current.isDamageableItem()) {
                LAST_SLOT_ITEMS.put(slot, ItemStack.EMPTY);
                LAST_ALERTED_PCT.remove(slot);
                continue;
            }

            if (prev.isEmpty() || !ItemStack.isSameItem(current, prev)) {
                LAST_ALERTED_PCT.remove(slot);
            }
            LAST_SLOT_ITEMS.put(slot, current.copy());

            int max = current.getMaxDamage();
            if (max <= 0) continue;
            int remaining = Math.max(0, max - current.getDamageValue());
            int pct = (int) Math.ceil((remaining * 100.0) / max);

            if (pct > threshold) {
                LAST_ALERTED_PCT.remove(slot);
                continue;
            }

            Integer lastAlerted = LAST_ALERTED_PCT.get(slot);
            boolean shouldTrigger = false;
            if (lastAlerted == null) {
                shouldTrigger = true;
            } else if (pct <= lastAlerted - step) {
                shouldTrigger = true;
            } else if (remaining <= 3 && lastAlerted > remaining) {
                shouldTrigger = true;
            }

            if (shouldTrigger) {
                LAST_ALERTED_PCT.put(slot, pct);
                warningIcon = current.copyWithCount(1);
                warningText = Component.literal("Low Durability: ")
                        .withStyle(ChatFormatting.RED, ChatFormatting.BOLD)
                        .append(current.getHoverName().copy().withStyle(ChatFormatting.WHITE))
                        .append(Component.literal(" (" + pct + "% • " + remaining + "/" + max + ")").withStyle(ChatFormatting.GOLD));
                warningTicks = 70;
                player.playSound(SoundEvents.NOTE_BLOCK_BASS.value(), 0.75f, 0.7f);
            }
        }
    }

    private static void syncTrackedPlayer(LocalPlayer player) {
        if (trackedPlayer != player) {
            reset();
            trackedPlayer = player;
        }
    }

    public static void render(GuiGraphicsExtractor graphics) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.screen() != null) return;

        HudConfig cfg = HudConfig.INSTANCE;
        if (!cfg.durabilityWarningEnabled || warningTicks <= 0 || warningText.getString().isEmpty()) return;

        Font font = mc.font;
        int screenWidth = graphics.guiWidth();
        int screenHeight = graphics.guiHeight();

        int bottomAnchorY = HeldItemTooltipHud.computeHotbarClearanceY(mc, cfg, screenHeight);
        int tooltipTopY = HeldItemTooltipHud.getActiveTooltipTopY();
        if (tooltipTopY > 0) {
            bottomAnchorY = Math.min(bottomAnchorY, tooltipTopY - 4);
        }

        float alphaRatio = warningTicks < 15 ? (warningTicks / 15.0f) : 1.0f;
        int alpha = Math.max(25, Math.round(alphaRatio * 255.0f));

        int textW = font.width(warningText);
        int iconW = 16;
        int gap = 4;
        int padX = 6;
        int padY = 3;
        int boxW = padX * 2 + iconW + gap + textW;
        int boxH = padY * 2 + iconW;

        int boxX = (screenWidth - boxW) / 2;
        int boxY = bottomAnchorY - boxH;

        boolean pulse = (warningTicks / 5) % 2 == 0;
        int borderColor = pulse ? 0xD94848 : 0x8A2B2B;
        HeldItemTooltipHud.drawCard(graphics, boxX, boxY, boxW, boxH, alphaRatio, borderColor);

        graphics.item(warningIcon, boxX + padX, boxY + padY);
        graphics.text(font, warningText, boxX + padX + iconW + gap, boxY + padY + 4, (alpha << 24) | 0x00FFFFFF, true);
    }

    private static void reset() {
        LAST_ALERTED_PCT.clear();
        LAST_SLOT_ITEMS.clear();
        warningIcon = ItemStack.EMPTY;
        warningText = Component.empty();
        warningTicks = 0;
        trackedPlayer = null;
    }
}
