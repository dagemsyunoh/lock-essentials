package com.lockjinns.client.hud;

import com.lockjinns.client.config.DurabilityDisplayMode;
import com.lockjinns.client.config.HudConfig;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

public class EquipmentDurabilityHud {

    public static void render(GuiGraphicsExtractor graphics, DeltaTracker tickCounter) {
        HudConfig cfg = HudConfig.INSTANCE;
        if (!cfg.durabilityEnabled) {
            HudLayoutManager.resetModule(HudLayoutManager.Module.DURABILITY);
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            HudLayoutManager.resetModule(HudLayoutManager.Module.DURABILITY);
            return;
        }

        Font font = mc.font;
        List entries = new ArrayList();

        // 1. Standard 4 Armor Slots
        entries.add(buildSlotEntry(player.getItemBySlot(EquipmentSlot.HEAD), cfg));
        entries.add(buildSlotEntry(player.getItemBySlot(EquipmentSlot.CHEST), cfg));
        entries.add(buildSlotEntry(player.getItemBySlot(EquipmentSlot.LEGS), cfg));
        entries.add(buildSlotEntry(player.getItemBySlot(EquipmentSlot.FEET), cfg));

        // 2. Main Hand (damageable item durability, totem count, OR held ammo <same>/<total>)
        ItemStack mainHand = player.getMainHandItem();
        ItemStack offHand = player.getOffhandItem();
        if (!mainHand.isEmpty()) {
            if (mainHand.isDamageableItem()) {
                entries.add(buildSlotEntry(mainHand, cfg));
            } else if (mainHand.is(Items.TOTEM_OF_UNDYING)) {
                int totems = countTotalTotems(player);
                entries.add(new HudEntry(new ItemStack(Items.TOTEM_OF_UNDYING), totems, 0, EntryType.TOTEM_COUNT, 0xFFFFFFFF, false, false));
            } else if (isAmmoItem(mainHand)) {
                AmmoSummary ammo = countHeldAmmo(player, mainHand);
                entries.add(new HudEntry(ammo.displayIcon, ammo.sameCount, ammo.totalCount, EntryType.AMMO_FRACTION, 0xFFFFFFFF, false, false));
            }
        }

        // 3. Bow / Crossbow Ammo Row (<same ammo>/<total ammo including different types>)
        // Skip if ammo is already held in the offhand (since offhand displays its own count beside the hotbar)
        ItemStack rangedStack = ItemStack.EMPTY;
        if (mainHand.getItem() instanceof BowItem || mainHand.getItem() instanceof CrossbowItem) {
            rangedStack = mainHand;
        } else if (offHand.getItem() instanceof BowItem || offHand.getItem() instanceof CrossbowItem) {
            rangedStack = offHand;
        }
        if (!rangedStack.isEmpty() && !isAmmoItem(mainHand) && !isAmmoItem(offHand)) {
            boolean isCrossbow = rangedStack.getItem() instanceof CrossbowItem;
            AmmoSummary ammo = countRangedAmmo(player, rangedStack, isCrossbow);
            entries.add(new HudEntry(ammo.displayIcon, ammo.sameCount, ammo.totalCount, EntryType.AMMO_FRACTION, 0xFFFFFFFF, false, false));
        }

        int slotSize = 22;
        int spacing = 2;
        int panelWidth = (cfg.durabilityDisplayMode == DurabilityDisplayMode.ICON_ONLY)
                ? slotSize
                : (cfg.durabilityDisplayMode != DurabilityDisplayMode.PERCENTAGE ? 68 : 52);
        int panelHeight = (slotSize + spacing) * entries.size() - spacing;

        int startX = cfg.durabilityAnchor.resolveX(graphics.guiWidth(), panelWidth, cfg.durabilityOffsetX);
        int startY = HudLayoutManager.resolveStackedY(
                HudLayoutManager.Module.DURABILITY,
                cfg.durabilityAnchor,
                graphics.guiHeight(),
                panelHeight,
                cfg.durabilityOffsetY
        );

        net.minecraft.resources.Identifier offhandLeftSprite =
                net.minecraft.resources.Identifier.withDefaultNamespace("hud/hotbar_offhand_left");

        for (int i = 0; i < entries.size(); i++) {
            HudEntry entry = (HudEntry) entries.get(i);
            int y = startY + i * (slotSize + spacing);

            // Render exact 22x22 vanilla offhand/hotbar slot box
            graphics.enableScissor(startX, y, startX + slotSize, y + slotSize);
            graphics.blitSprite(
                    net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,
                    offhandLeftSprite,
                    startX,
                    y - 1,
                    29,
                    24
            );
            graphics.disableScissor();

            if (entry.icon.isEmpty()) continue;

            if (entry.smallIconRow) {
                graphics.pose().pushMatrix();
                graphics.pose().translate((float) (startX + 6), (float) (y + 6));
                graphics.pose().scale(0.625f, 0.625f);
                graphics.item(entry.icon, 0, 0);
                graphics.pose().popMatrix();

                drawTinyEntryValue(graphics, startX + slotSize + 4, y + 9, entry.value, entry.secondaryValue, entry.type, 0xFFFFFFFF);
                continue;
            }

            graphics.item(entry.icon, startX + 3, y + 3);
            if (entry.drawItemDecorations) {
                graphics.itemDecorations(font, entry.icon, startX + 3, y + 3);
            }

            boolean showValue = (cfg.durabilityDisplayMode != DurabilityDisplayMode.ICON_ONLY
                    || entry.type == EntryType.AMMO_FRACTION
                    || entry.type == EntryType.TOTEM_COUNT)
                    && entry.type != EntryType.NONE;
            if (showValue) {
                drawTinyEntryValue(graphics, startX + slotSize + 4, y + 9, entry.value, entry.secondaryValue, entry.type, entry.color);
            }
        }

    }

    public static void renderOffhandOverlay(GuiGraphicsExtractor graphics) {
        HudConfig cfg = HudConfig.INSTANCE;
        if (!cfg.durabilityEnabled) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        renderOffhandHotbarText(graphics, player, cfg);
    }

    private static int drawTinyEntryValue(GuiGraphicsExtractor graphics, int startX, int y, int value, int secondaryValue, EntryType type, int color) {
        if (type == EntryType.AMMO_FRACTION || type == EntryType.RAW) {
            String numStr = String.valueOf(Math.max(0, value));
            String denStr = String.valueOf(Math.max(0, secondaryValue));
            int fracW = (numStr.length() + 1 + denStr.length()) * 4 - 1;
            return NumberRenderer.drawTinyFraction(graphics, startX + fracW, y - 2, value, secondaryValue, color);
        }
        if (type == EntryType.PERCENT) {
            return NumberRenderer.drawTinyPercentLeftAligned(graphics, startX, y, value, color);
        }
        if (type == EntryType.TOTEM_COUNT) {
            return NumberRenderer.drawTinyMultiplierLeftAligned(graphics, startX, y, value, color);
        }
        String str = String.valueOf(Math.max(0, value));
        int w = str.length() * 4 - 1;
        return NumberRenderer.drawTinyNumberRightAligned(graphics, startX + w, y, value, color);
    }

    private static void renderOffhandHotbarText(GuiGraphicsExtractor graphics, LocalPlayer player, HudConfig cfg) {
        ItemStack offHand = player.getOffhandItem();
        if (offHand.isEmpty()) return;

        EntryType type = EntryType.NONE;
        int value = 0;
        int secondaryValue = 0;
        int color = 0xFFFFFFFF;

        if (offHand.isDamageableItem() && cfg.durabilityDisplayMode != DurabilityDisplayMode.ICON_ONLY) {
            int max = offHand.getMaxDamage();
            int remaining = Math.max(0, max - offHand.getDamageValue());
            float ratio = (float) remaining / (float) max;
            if (cfg.durabilityDisplayMode == DurabilityDisplayMode.PERCENTAGE) {
                type = EntryType.PERCENT;
                value = Math.round(ratio * 100.0f);
            } else {
                type = EntryType.RAW;
                value = remaining;
                secondaryValue = max;
            }
            color = cfg.durabilityColorCoded ? getDurabilityColor(ratio) : 0xFFFFFFFF;
        } else if (offHand.is(Items.TOTEM_OF_UNDYING)) {
            type = EntryType.TOTEM_COUNT;
            value = countTotalTotems(player);
            color = 0xFFFFFFFF;
        } else if (isAmmoItem(offHand)) {
            AmmoSummary ammo = countHeldAmmo(player, offHand);
            type = EntryType.AMMO_FRACTION;
            value = ammo.sameCount;
            secondaryValue = ammo.totalCount;
            color = 0xFFFFFFFF;
        }

        if (type == EntryType.NONE) return;

        int screenWidth = graphics.guiWidth();
        int screenHeight = graphics.guiHeight();
        boolean offhandOnLeft = (player.getMainArm() == HumanoidArm.RIGHT);
        int tinyY = screenHeight - 13;

        int estW = estimateTinyWidth(value, secondaryValue, type);
        if (offhandOnLeft) {
            int offhandLeftEdge = screenWidth / 2 - 91 - 29;
            drawTinyEntryValue(graphics, offhandLeftEdge - estW - 4, tinyY, value, secondaryValue, type, color);
        } else {
            int offhandRightEdge = screenWidth / 2 + 91 + 29;
            drawTinyEntryValue(graphics, offhandRightEdge + 4, tinyY, value, secondaryValue, type, color);
        }
    }

    private static int estimateTinyWidth(int value, int secondaryValue, EntryType type) {
        int digits = String.valueOf(Math.max(0, value)).length();
        if (type == EntryType.AMMO_FRACTION || type == EntryType.RAW) {
            int denDigits = String.valueOf(Math.max(0, secondaryValue)).length();
            return (digits + 1 + denDigits) * 4 - 1;
        }
        if (type == EntryType.PERCENT) {
            return digits * 4 + 3;
        }
        if (type == EntryType.TOTEM_COUNT) {
            return (digits + 1) * 4 - 1;
        }
        return digits * 4 - 1;
    }

    private static HudEntry buildSlotEntry(ItemStack stack, HudConfig cfg) {
        if (stack.isEmpty()) {
            return new HudEntry(ItemStack.EMPTY, 0, 0, EntryType.NONE, 0xFFFFFFFF, false, false);
        }
        if (!stack.isDamageableItem()) {
            return new HudEntry(stack, 0, 0, EntryType.NONE, 0xFFFFFFFF, true, false);
        }
        int max = stack.getMaxDamage();
        int remaining = Math.max(0, max - stack.getDamageValue());
        float ratio = (float) remaining / (float) max;

        EntryType type = (cfg.durabilityDisplayMode == DurabilityDisplayMode.PERCENTAGE)
                ? EntryType.PERCENT
                : EntryType.RAW;
        int val = (type == EntryType.PERCENT) ? Math.round(ratio * 100.0f) : remaining;
        int secVal = (type == EntryType.RAW) ? max : 0;
        int color = cfg.durabilityColorCoded ? getDurabilityColor(ratio) : 0xFFFFFFFF;
        return new HudEntry(stack, val, secVal, type, color, true, false);
    }

    private static int countTotalTotems(LocalPlayer player) {
        int total = 0;
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(Items.TOTEM_OF_UNDYING)) {
                total += s.getCount();
            }
        }
        ItemStack off = player.getOffhandItem();
        if (off.is(Items.TOTEM_OF_UNDYING) && !isOffhandIncludedInContainer(inv, off)) {
            total += off.getCount();
        }
        return Math.max(1, total);
    }

    private static boolean isAmmoItem(ItemStack stack) {
        return !stack.isEmpty() && (stack.is(ItemTags.ARROWS) || stack.is(Items.FIREWORK_ROCKET));
    }

    private static AmmoSummary countHeldAmmo(LocalPlayer player, ItemStack heldAmmo) {
        boolean includeFireworks = heldAmmo.is(Items.FIREWORK_ROCKET);
        int sameCount = 0;
        int totalCount = 0;
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.isEmpty()) continue;
            boolean isValidAmmo = s.is(ItemTags.ARROWS) || (includeFireworks && s.is(Items.FIREWORK_ROCKET));
            if (!isValidAmmo) continue;
            totalCount += s.getCount();
            if (ItemStack.isSameItemSameComponents(s, heldAmmo)) {
                sameCount += s.getCount();
            }
        }
        ItemStack off = player.getOffhandItem();
        if (!off.isEmpty() && !isOffhandIncludedInContainer(inv, off)) {
            boolean isValidAmmo = off.is(ItemTags.ARROWS) || (includeFireworks && off.is(Items.FIREWORK_ROCKET));
            if (isValidAmmo) {
                totalCount += off.getCount();
                if (ItemStack.isSameItemSameComponents(off, heldAmmo)) {
                    sameCount += off.getCount();
                }
            }
        }
        return new AmmoSummary(heldAmmo.copyWithCount(1), sameCount, totalCount);
    }

    private static AmmoSummary countRangedAmmo(LocalPlayer player, ItemStack rangedWeapon, boolean includeFireworks) {
        ItemStack activeAmmo = player.getProjectile(rangedWeapon);
        if (player.isCreative() && activeAmmo.is(Items.ARROW)) {
            activeAmmo = ItemStack.EMPTY;
        }
        int sameCount = 0;
        int totalCount = 0;
        ItemStack fallbackIcon = ItemStack.EMPTY;
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.isEmpty()) continue;
            boolean isValidAmmo = s.is(ItemTags.ARROWS) || (includeFireworks && s.is(Items.FIREWORK_ROCKET));
            if (!isValidAmmo) continue;
            totalCount += s.getCount();
            if (fallbackIcon.isEmpty()) {
                fallbackIcon = s.copyWithCount(1);
            }
            if (!activeAmmo.isEmpty() && ItemStack.isSameItemSameComponents(s, activeAmmo)) {
                sameCount += s.getCount();
            }
        }
        ItemStack off = player.getOffhandItem();
        if (!off.isEmpty() && !isOffhandIncludedInContainer(inv, off)) {
            boolean isValidAmmo = off.is(ItemTags.ARROWS) || (includeFireworks && off.is(Items.FIREWORK_ROCKET));
            if (isValidAmmo) {
                totalCount += off.getCount();
                if (fallbackIcon.isEmpty()) {
                    fallbackIcon = off.copyWithCount(1);
                }
                if (!activeAmmo.isEmpty() && ItemStack.isSameItemSameComponents(off, activeAmmo)) {
                    sameCount += off.getCount();
                }
            }
        }
        if (activeAmmo.isEmpty() && !fallbackIcon.isEmpty()) {
            activeAmmo = fallbackIcon;
            sameCount = countMatchingStack(player, activeAmmo);
        }
        ItemStack displayIcon = !activeAmmo.isEmpty() ? activeAmmo.copyWithCount(1) : new ItemStack(Items.ARROW);
        return new AmmoSummary(displayIcon, sameCount, totalCount);
    }
    private static int countMatchingStack(LocalPlayer player, ItemStack target) {
        int count = 0;
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && ItemStack.isSameItemSameComponents(s, target)) {
                count += s.getCount();
            }
        }
        ItemStack off = player.getOffhandItem();
        if (!off.isEmpty() && !isOffhandIncludedInContainer(inv, off) && ItemStack.isSameItemSameComponents(off, target)) {
            count += off.getCount();
        }
        return count;
    }
    private static boolean isOffhandIncludedInContainer(Inventory inv, ItemStack off) {
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (inv.getItem(i) == off) {
                return true;
            }
        }
        return false;
    }
    private static int getDurabilityColor(float ratio) {
        if (ratio > 0.60f) return 0xFF55FF55;
        if (ratio > 0.25f) return 0xFFFFFF55;
        return 0xFFFF5555;
    }
    private enum EntryType {
        NONE,
        PERCENT,
        RAW,
        TOTEM_COUNT,
        AMMO_FRACTION
    }
    private static class HudEntry {
        final ItemStack icon;
        final int value;
        final int secondaryValue;
        final EntryType type;
        final int color;
        final boolean drawItemDecorations;
        final boolean smallIconRow;
        HudEntry(ItemStack icon, int value, int secondaryValue, EntryType type, int color, boolean drawItemDecorations, boolean smallIconRow) {
            this.icon = icon;
            this.value = value;
            this.secondaryValue = secondaryValue;
            this.type = type;
            this.color = color;
            this.drawItemDecorations = drawItemDecorations;
            this.smallIconRow = smallIconRow;
        }
    }
    private static class AmmoSummary {
        final ItemStack displayIcon;
        final int sameCount;
        final int totalCount;
        AmmoSummary(ItemStack displayIcon, int sameCount, int totalCount) {
            this.displayIcon = displayIcon;
            this.sameCount = sameCount;
            this.totalCount = totalCount;
        }
    }
}