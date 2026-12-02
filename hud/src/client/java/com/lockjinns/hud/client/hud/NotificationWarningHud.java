package com.lockjinns.hud.client.hud;

import com.lockjinns.core.render.RenderUtils;
import com.lockjinns.hud.client.config.HudConfig;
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
import net.minecraft.world.item.Items;

import java.util.EnumMap;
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
    private static final Map<EquipmentSlot, Integer> LAST_DURABILITY_ALERT_PCT = new EnumMap<>(EquipmentSlot.class);
    private static ItemStack chestIcon = ItemStack.EMPTY;
    private static final Map<EquipmentSlot, ItemStack> LAST_SLOT_ITEMS = new EnumMap<>(EquipmentSlot.class);
    private static ItemStack durabilityIcon = ItemStack.EMPTY;
    private static Component durabilityText = Component.empty();
    private static int durabilityTicks = 0;

    private static Integer lastInventoryAlertPct = null;
    private static int lastOccupiedSlots = -1;
    private static Component inventoryText = Component.empty();
    private static int inventoryTicks = 0;

    private static LocalPlayer trackedPlayer = null;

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
        tickDurability(player, cfg);
        tickInventory(player, cfg);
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

        for (EquipmentSlot slot : TRACKED_SLOTS) {
            ItemStack current = player.getItemBySlot(slot);
            ItemStack prev = LAST_SLOT_ITEMS.getOrDefault(slot, ItemStack.EMPTY);

            if (current.isEmpty() || !current.isDamageableItem()) {
                LAST_SLOT_ITEMS.put(slot, ItemStack.EMPTY);
                LAST_DURABILITY_ALERT_PCT.remove(slot);
                continue;
            }

            if (prev.isEmpty() || !ItemStack.isSameItem(current, prev)) {
                LAST_DURABILITY_ALERT_PCT.remove(slot);
            }
            LAST_SLOT_ITEMS.put(slot, current.copy());

            int max = current.getMaxDamage();
            if (max <= 0) continue;
            int remaining = Math.max(0, max - current.getDamageValue());
            int pct = (int) Math.ceil((remaining * 100.0) / max);

            if (pct > threshold) {
                LAST_DURABILITY_ALERT_PCT.remove(slot);
                continue;
            }

            Integer lastAlerted = LAST_DURABILITY_ALERT_PCT.get(slot);
            boolean shouldTrigger = false;
            if (lastAlerted == null) {
                shouldTrigger = true;
            } else if (pct <= lastAlerted - step) {
                shouldTrigger = true;
            } else if (remaining <= 3 && lastAlerted > remaining) {
                shouldTrigger = true;
            }

            if (shouldTrigger) {
                LAST_DURABILITY_ALERT_PCT.put(slot, pct);
                durabilityIcon = current.copyWithCount(1);
                durabilityText = Component.literal("Low Durability: ")
                        .withStyle(ChatFormatting.RED, ChatFormatting.BOLD)
                        .append(Component.literal(RenderUtils.resolveCleanItemName(current)).withStyle(ChatFormatting.WHITE))
                        .append(Component.literal(" (" + pct + "% • " + remaining + "/" + max + ")").withStyle(ChatFormatting.GOLD));
                durabilityTicks = 70;
                player.playSound(SoundEvents.NOTE_BLOCK_BASS.value(), 0.75f, 0.7f);
            }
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
            player.playSound(SoundEvents.NOTE_BLOCK_PLING.value(), 0.65f, isFull ? 0.65f : 0.85f);
        }
    }

    public static void render(GuiGraphicsExtractor graphics) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.screen() != null) return;

        HudConfig cfg = HudConfig.INSTANCE;
        Font font = mc.font;
        int screenWidth = graphics.guiWidth();
        int screenHeight = graphics.guiHeight();

        int bottomAnchorY = HeldItemTooltipHud.computeHotbarClearanceY(mc, cfg, screenHeight);
        int tooltipTopY = HeldItemTooltipHud.getActiveTooltipTopY();
        if (tooltipTopY > 0) {
            bottomAnchorY = Math.min(bottomAnchorY, tooltipTopY - 4);
        }

        if (cfg.inventoryWarningEnabled && inventoryTicks > 0 && !inventoryText.getString().isEmpty()) {
            if (chestIcon.isEmpty()) {
                chestIcon = new ItemStack(Items.CHEST);
            }
            boolean isFull = lastOccupiedSlots >= MAIN_INVENTORY_SLOTS;
            boolean pulse = (inventoryTicks / 5) % 2 == 0;
            int borderColor = isFull
                    ? (pulse ? 0xD94848 : 0x8A2B2B)
                    : (pulse ? 0xE5A93B : 0x996E22);
            bottomAnchorY = renderWarningCard(graphics, font, screenWidth, bottomAnchorY, chestIcon, inventoryText, inventoryTicks, borderColor) - 4;
        }

        if (cfg.durabilityWarningEnabled && durabilityTicks > 0 && !durabilityText.getString().isEmpty()) {
            boolean pulse = (durabilityTicks / 5) % 2 == 0;
            int borderColor = pulse ? 0xD94848 : 0x8A2B2B;
            renderWarningCard(graphics, font, screenWidth, bottomAnchorY, durabilityIcon, durabilityText, durabilityTicks, borderColor);
        }
    }

    private static int renderWarningCard(
            GuiGraphicsExtractor graphics,
            Font font,
            int screenWidth,
            int bottomY,
            ItemStack icon,
            Component text,
            int ticksRemaining,
            int borderColor
    ) {
        float alphaRatio = ticksRemaining < 15 ? (ticksRemaining / 15.0f) : 1.0f;
        int alpha = Math.max(25, Math.round(alphaRatio * 255.0f));

        int textW = font.width(text);
        int iconW = 16;
        int gap = 4;
        int padX = 6;
        int padY = 3;
        int boxW = padX * 2 + iconW + gap + textW;
        int boxH = padY * 2 + iconW;

        int boxX = (screenWidth - boxW) / 2;
        int boxY = bottomY - boxH;

        HeldItemTooltipHud.drawCard(graphics, boxX, boxY, boxW, boxH, alphaRatio, borderColor);
        graphics.item(icon, boxX + padX, boxY + padY);
        graphics.text(font, text, boxX + padX + iconW + gap, boxY + padY + 4, (alpha << 24) | 0x00FFFFFF, true);

        return boxY;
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
    }
}
