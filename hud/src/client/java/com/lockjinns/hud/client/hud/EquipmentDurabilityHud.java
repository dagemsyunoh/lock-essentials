package com.lockjinns.hud.client.hud;

import com.lockjinns.core.config.ScreenAnchor;
import com.lockjinns.core.render.NumberRenderer;
import com.lockjinns.hud.client.config.DurabilityDisplayMode;
import com.lockjinns.hud.client.config.HudConfig;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

public class EquipmentDurabilityHud {
    private static final Identifier OFFHAND_LEFT_SPRITE =
            Identifier.withDefaultNamespace("hud/hotbar_offhand_left");
    private static final boolean LOCK_INVENTORY_LOADED =
            FabricLoader.getInstance().isModLoaded("lock-inventory");
    private static boolean slotCyclerBridgeChecked = false;
    private static Method getSideHudBoundsMethod = null;
    private static Method getWholeHotbarExtraLiftMethod = null;

    private static int lastPanelHeight = (22 + 2) * 4 - 2;

    public static int getCurrentHeight() {
        return HudConfig.INSTANCE.durabilityEnabled ? lastPanelHeight : 0;
    }

    public static boolean isBottomCenterAnchor() {
        HudConfig cfg = HudConfig.INSTANCE;
        return cfg.durabilityEnabled && cfg.durabilityAnchor == ScreenAnchor.BOTTOM_CENTER;
    }

    static int getBottomCenterWingHeight(boolean rightWing) {
        if (!isBottomCenterAnchor()) return 0;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return 0;
        int[] cyclerBounds = resolveSlotCyclerBounds(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
        boolean offhandOnLeft = (player.getMainArm() == HumanoidArm.RIGHT);
        boolean horizontalCycler = cyclerBounds != null && (cyclerBounds[1] - cyclerBounds[0]) > 40;
        boolean verticalCycler = cyclerBounds != null && !horizontalCycler;
        int count = 2;
        if (verticalCycler) {
            count = (rightWing == offhandOnLeft) ? 1 : 3;
        }
        return (22 + 2) * count - 2;
    }

    static int getBottomCenterWingTopY(boolean rightWing, int screenWidth, int screenHeight) {
        HudConfig cfg = HudConfig.INSTANCE;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return screenHeight;
        int[] cyclerBounds = resolveSlotCyclerBounds(screenWidth, screenHeight);
        boolean offhandOnLeft = (player.getMainArm() == HumanoidArm.RIGHT);
        int bottomY;
        if (rightWing != offhandOnLeft) {
            bottomY = screenHeight - 23 - 2 + cfg.durabilityOffsetY;
        } else if (cyclerBounds != null) {
            bottomY = cyclerBounds[2] - 2 + cfg.durabilityOffsetY;
        } else {
            bottomY = screenHeight - 2 + cfg.durabilityOffsetY;
        }
        return bottomY - getBottomCenterWingHeight(rightWing);
    }

    public static String getDurabilityDisplayModeName() {
        HudConfig cfg = HudConfig.INSTANCE;
        if (!cfg.durabilityEnabled) return "ICON_ONLY";
        return cfg.durabilityDisplayMode.name();
    }

    private static void ensureSlotCyclerBridge() {
        if (!LOCK_INVENTORY_LOADED || slotCyclerBridgeChecked) return;
        slotCyclerBridgeChecked = true;
        try {
            Class<?> cls = Class.forName("com.lockjinns.inventory.client.handler.SlotCyclerHandler");
            getSideHudBoundsMethod = cls.getMethod("getSideHudBounds", int.class, int.class);
            getWholeHotbarExtraLiftMethod = cls.getMethod("getMainHotbarLiftY");
        } catch (Throwable ignored) {
        }
    }

    public static float resolveWholeHotbarLiftFloat() {
        ensureSlotCyclerBridge();
        if (getWholeHotbarExtraLiftMethod != null) {
            try {
                float liftY = (float) getWholeHotbarExtraLiftMethod.invoke(null);
                return Math.abs(liftY);
            } catch (Throwable ignored) {
            }
        }
        return 0.0f;
    }

    public static int getDynamicXpTextWidth(boolean leftSide) {
        HudConfig cfg = HudConfig.INSTANCE;
        if (!cfg.expLocatorEnabled || !cfg.alwaysShowExpAndLevel) return 0;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null || !mc.gameMode.hasExperience()) return 0;
        int xpNeeded = player.getXpNeededForNextLevel();
        if (xpNeeded <= 0) return 0;
        int currentXp = Math.clamp(Math.round(player.experienceProgress * xpNeeded), 0, xpNeeded);
        if (leftSide) {
            int level = player.experienceLevel;
            int baseXp = level <= 16
                    ? (level * level + 6 * level)
                    : (level <= 31
                    ? (int) Math.round(2.5 * level * level - 40.5 * level + 360.0)
                    : (int) Math.round(4.5 * level * level - 162.5 * level + 2220.0));
            int totalOverallXp = Math.max(0, baseXp + currentXp);
            return String.valueOf(totalOverallXp).length() * 4 + 2;
        } else {
            String numStr = String.valueOf(currentXp);
            String denStr = String.valueOf(xpNeeded);
            return (numStr.length() + 1 + denStr.length()) * 4 + 2;
        }
    }

    public static int getDynamicWingGap(boolean leftSide) {
        HudConfig cfg = HudConfig.INSTANCE;
        boolean iconOnly = cfg.durabilityDisplayMode == DurabilityDisplayMode.ICON_ONLY;
        int baseGap = iconOnly
                ? 4
                : (cfg.durabilityDisplayMode != DurabilityDisplayMode.PERCENTAGE ? 35 : 28);
        int upperTextW = estimateWingTextWidth(leftSide, cfg);
        int xpTextW = getDynamicXpTextWidth(leftSide);
        int upperGap = xpTextW + (upperTextW > 0 ? upperTextW + 4 : 0) + 4;

        int offhandGap = 0;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player != null) {
            boolean offhandOnLeft = (player.getMainArm() == HumanoidArm.RIGHT);
            if (leftSide == offhandOnLeft) {
                int offhandTextW = estimateOffhandTextWidth(player.getOffhandItem(), player, cfg);
                if (offhandTextW > 0) {
                    offhandGap = 4 + offhandTextW + 4;
                }
            }
        }

        return Math.max(baseGap, Math.max(upperGap, offhandGap));
    }

    private static int estimateWingTextWidth(boolean leftSide, HudConfig cfg) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        boolean iconOnly = cfg.durabilityDisplayMode == DurabilityDisplayMode.ICON_ONLY;
        int defaultW = iconOnly ? 0 : ((cfg.durabilityDisplayMode == DurabilityDisplayMode.PERCENTAGE) ? 15 : 27);
        if (player == null) return defaultW;

        int maxW = 0;
        if (!iconOnly) {
            EquipmentSlot[] wingSlots = leftSide
                    ? new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST}
                    : new EquipmentSlot[]{EquipmentSlot.LEGS, EquipmentSlot.FEET};
            for (EquipmentSlot slot : wingSlots) {
                ItemStack stack = player.getItemBySlot(slot);
                if (!stack.isEmpty() && stack.isDamageableItem()) {
                    HudEntry entry = buildSlotEntry(stack, cfg);
                    maxW = Math.max(maxW, estimateTinyWidth(entry.value, entry.secondaryValue, entry.type));
                }
            }
        }

        // Include ammo counter width (e.g., 500/500) on the weapon side when holding a bow/crossbow
        boolean mainHandOnLeft = (player.getMainArm() == HumanoidArm.LEFT);
        ItemStack mainHand = player.getMainHandItem();
        ItemStack offHand = player.getOffhandItem();
        boolean hasRangedWeapon = mainHand.getItem() instanceof net.minecraft.world.item.ProjectileWeaponItem
                || offHand.getItem() instanceof net.minecraft.world.item.ProjectileWeaponItem;
        if (hasRangedWeapon && leftSide == mainHandOnLeft) {
            int totalAmmo = 0;
            for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                ItemStack s = player.getInventory().getItem(i);
                if (isAmmoItem(s)) totalAmmo += s.getCount();
            }
            if (isAmmoItem(offHand)) totalAmmo += offHand.getCount();
            int maxAmmo = Math.max(totalAmmo, 64);
            maxW = Math.max(maxW, estimateTinyWidth(totalAmmo, maxAmmo, EntryType.RAW));
        }

        return maxW > 0 ? maxW : defaultW;
    }

    public static int getOffhandShiftPx() {
        HudConfig cfg = HudConfig.INSTANCE;
        if (!cfg.durabilityEnabled) return 0;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return 0;
        ItemStack offHand = player.getOffhandItem();
        if (offHand.isEmpty()) return 0;

        boolean offhandOnLeft = (player.getMainArm() == HumanoidArm.RIGHT);
        int baseShift = resolveOffhandBaseShift(offHand, cfg);
        if (isBottomCenterAnchor()) {
            int wingGap = getDynamicWingGap(offhandOnLeft);
            int minClearShift = Math.max(0, wingGap - 7);
            return Math.max(baseShift, minClearShift);
        }
        if (baseShift == 0) return 0;

        int gap = 4;
        int estW = estimateOffhandTextWidth(offHand, player, cfg);
        return Math.max(0, 2 * gap + estW - 7);
    }

    private static int resolveOffhandBaseShift(ItemStack offHand, HudConfig cfg) {
        if (offHand.isDamageableItem() && cfg.durabilityDisplayMode != DurabilityDisplayMode.ICON_ONLY) {
            return cfg.durabilityDisplayMode == DurabilityDisplayMode.PERCENTAGE ? 28 : 44;
        }
        if (offHand.is(Items.TOTEM_OF_UNDYING)) {
            return 24;
        }
        if (isAmmoItem(offHand)) {
            return 36;
        }
        return 0;
    }

    static int[] resolveSlotCyclerBounds(int screenWidth, int screenHeight) {
        ensureSlotCyclerBridge();
        if (getSideHudBoundsMethod != null) {
            try {
                return (int[]) getSideHudBoundsMethod.invoke(null, screenWidth, screenHeight);
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    public static void render(GuiGraphicsExtractor graphics) {
        HudConfig cfg = HudConfig.INSTANCE;
        if (!cfg.durabilityEnabled) {
            HudLayoutManager.resetModule(HudLayoutManager.Module.DURABILITY);
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.gui.screen() != null) {
            lastPanelHeight = 0;
            HudLayoutManager.resetModule(HudLayoutManager.Module.DURABILITY);
            return;
        }

        int[] cyclerBounds = resolveSlotCyclerBounds(graphics.guiWidth(), graphics.guiHeight());

        Font font = mc.font;
        List<HudEntry> entries = new ArrayList<>();

        // 1. Standard 4 Armor Slots
        entries.add(buildSlotEntry(player.getItemBySlot(EquipmentSlot.HEAD), cfg));
        entries.add(buildSlotEntry(player.getItemBySlot(EquipmentSlot.CHEST), cfg));
        entries.add(buildSlotEntry(player.getItemBySlot(EquipmentSlot.LEGS), cfg));
        entries.add(buildSlotEntry(player.getItemBySlot(EquipmentSlot.FEET), cfg));

        // 2. Extra Equipment Slots (Trinkets / Accessories — only items with durability)
        for (ExtraEquipmentCompat.ExtraSlotItem extra : ExtraEquipmentCompat.collectDamageableItems(player)) {
            entries.add(buildSlotEntry(extra.stack(), cfg));
        }

        // 3. Main Hand (omitted when Slot Cycler side HUD is already displaying the on-hand item)
        ItemStack mainHand = player.getMainHandItem();
        ItemStack offHand = player.getOffhandItem();
        if (cyclerBounds == null && !mainHand.isEmpty()) {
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

        // 4. Bow / Crossbow Ammo Row (<same ammo>/<total ammo including different types>)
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

        if (cfg.durabilityAnchor == ScreenAnchor.TOP_CENTER) {
            renderHorizontalTopCenter(graphics, font, entries, cfg, slotSize, spacing);
            return;
        }

        if (cfg.durabilityAnchor == ScreenAnchor.BOTTOM_CENTER) {
            renderSplitBottomCenter(graphics, font, player, entries, cyclerBounds, cfg, slotSize, spacing);
            return;
        }

        int panelWidth = (cfg.durabilityDisplayMode == DurabilityDisplayMode.ICON_ONLY)
                ? slotSize
                : (cfg.durabilityDisplayMode != DurabilityDisplayMode.PERCENTAGE ? 68 : 52);
        int panelHeight = (slotSize + spacing) * entries.size() - spacing;
        lastPanelHeight = panelHeight;

        int startX = cfg.durabilityAnchor.resolveX(graphics.guiWidth(), panelWidth, cfg.durabilityOffsetX);
        int startY = HudLayoutManager.resolveStackedY(
                HudLayoutManager.Module.DURABILITY,
                cfg.durabilityAnchor,
                graphics.guiHeight(),
                panelHeight,
                cfg.durabilityOffsetY
        );

        boolean alignRight = cfg.durabilityAnchor.name().endsWith("RIGHT");
        int slotX = alignRight ? (startX + panelWidth - slotSize) : startX;

        if (cyclerBounds != null) {
            int maxTextW = 0;
            for (HudEntry entry : entries) {
                if (!entry.icon.isEmpty() && shouldShowEntryValue(entry, cfg)) {
                    maxTextW = Math.max(maxTextW, estimateTinyWidth(entry.value, entry.secondaryValue, entry.type));
                }
            }
            int contentLeft = alignRight ? (maxTextW > 0 ? slotX - 4 - maxTextW : slotX) : slotX;
            int contentRight = alignRight ? (slotX + slotSize) : (maxTextW > 0 ? slotX + slotSize + 4 + maxTextW : slotX + slotSize);

            boolean cyclerOnRight = cyclerBounds[0] >= graphics.guiWidth() / 2;
            int cyclerVisualLeft = cyclerOnRight ? (cyclerBounds[0] + 7) : cyclerBounds[0];
            int cyclerVisualRight = cyclerOnRight ? cyclerBounds[1] : (cyclerBounds[1] - 7);

            boolean overlapsX = contentLeft < cyclerVisualRight + 4 && contentRight > cyclerVisualLeft - 4;
            if (overlapsX && (startY + panelHeight) > (cyclerBounds[2] - 2)) {
                startY = cyclerBounds[2] - 2 - panelHeight;
            }
        }

        renderVerticalColumn(graphics, font, entries, cfg, slotX, startY, slotSize, spacing, alignRight);
    }

    private static void renderHorizontalTopCenter(
            GuiGraphicsExtractor graphics,
            Font font,
            List<HudEntry> entries,
            HudConfig cfg,
            int slotSize,
            int spacing
    ) {
        if (entries.isEmpty()) {
            lastPanelHeight = 0;
            return;
        }
        boolean anyTextRow = false;
        for (HudEntry entry : entries) {
            if (!entry.icon.isEmpty() && shouldShowEntryValue(entry, cfg)) {
                anyTextRow = true;
                break;
            }
        }
        int panelWidth = (slotSize + spacing) * entries.size() - spacing;
        int panelHeight = slotSize + (anyTextRow ? 9 : 0);
        lastPanelHeight = panelHeight;

        int startX = ScreenAnchor.TOP_CENTER.resolveX(graphics.guiWidth(), panelWidth, cfg.durabilityOffsetX);
        int startY = HudLayoutManager.resolveStackedY(
                HudLayoutManager.Module.DURABILITY,
                ScreenAnchor.TOP_CENTER,
                graphics.guiHeight(),
                panelHeight,
                cfg.durabilityOffsetY
        );

        for (int i = 0; i < entries.size(); i++) {
            HudEntry entry = entries.get(i);
            int slotX = startX + i * (slotSize + spacing);
            drawSlotFrameAndIcon(graphics, font, entry, slotX, startY, slotSize);

            if (!entry.icon.isEmpty() && shouldShowEntryValue(entry, cfg)) {
                int estW = estimateTinyWidth(entry.value, entry.secondaryValue, entry.type);
                int textX = slotX + (slotSize - estW) / 2;
                int textY = startY + slotSize + 2;
                int color = entry.smallIconRow ? 0xFFFFFFFF : entry.color;
                drawTinyEntryValue(graphics, textX, textY, entry.value, entry.secondaryValue, entry.type, color);
            }
        }
    }

    private static void renderSplitBottomCenter(
            GuiGraphicsExtractor graphics,
            Font font,
            LocalPlayer player,
            List<HudEntry> entries,
            int[] cyclerBounds,
            HudConfig cfg,
            int slotSize,
            int spacing
    ) {
        // Split halves sit on the left & right wings of the hotbar without obstructing center HUD elements
        lastPanelHeight = 0;
        HudLayoutManager.resetModule(HudLayoutManager.Module.DURABILITY);
        if (entries.isEmpty()) {
            return;
        }

        int screenWidth = graphics.guiWidth();
        int screenHeight = graphics.guiHeight();
        int centerX = screenWidth / 2;

        boolean offhandOnLeft = (player.getMainArm() == HumanoidArm.RIGHT);
        boolean horizontalCycler = cyclerBounds != null && (cyclerBounds[1] - cyclerBounds[0]) > 40;
        boolean verticalCycler = cyclerBounds != null && !horizontalCycler;

        // Helmet & Chestplate on left; Leggings & Boots on right (or 1 on Vertical Slot Cycler side + 3 on Offhand side so total height stays low)
        List<HudEntry> leftEntries = new ArrayList<>();
        List<HudEntry> rightEntries = new ArrayList<>();
        if (verticalCycler && offhandOnLeft) {
            leftEntries.add(entries.get(0));
            leftEntries.add(entries.get(1));
            leftEntries.add(entries.get(2));
            rightEntries.add(entries.get(3));
        } else if (verticalCycler) {
            leftEntries.add(entries.get(0));
            rightEntries.add(entries.get(1));
            rightEntries.add(entries.get(2));
            rightEntries.add(entries.get(3));
        } else {
            leftEntries.add(entries.get(0));
            leftEntries.add(entries.get(1));
            rightEntries.add(entries.get(2));
            rightEntries.add(entries.get(3));
        }

        // Account for the 2 extra vertical slots occupied by the Vertical Slot Cycler when balancing extra gear
        int leftVisualBias = (verticalCycler && !offhandOnLeft) ? 2 : 0;
        int rightVisualBias = (verticalCycler && offhandOnLeft) ? 2 : 0;

        for (int i = 4; i < entries.size(); i++) {
            if (leftEntries.size() + leftVisualBias <= rightEntries.size() + rightVisualBias) {
                leftEntries.add(entries.get(i));
            } else {
                rightEntries.add(entries.get(i));
            }
        }

        int offhandShift = getOffhandShiftPx();

        int leftWingGap = getDynamicWingGap(true);
        int rightWingGap = getDynamicWingGap(false);

        // 1. Left Wing (Helmet, Chestplate, + extra gear below; text on RIGHT of gear, clearing dynamic green XP text)
        int leftSlotX;
        int leftBottomY;
        if (offhandOnLeft) {
            leftSlotX = (offhandShift > 0 ? (centerX - 91 - 22 - offhandShift) : (centerX - 91 - Math.max(22, leftWingGap + slotSize))) + cfg.durabilityOffsetX;
            leftBottomY = screenHeight - 23 - 2 + cfg.durabilityOffsetY;
        } else if (cyclerBounds != null) {
            int alignedX = horizontalCycler ? (cyclerBounds[1] - 7 - slotSize - 20) : cyclerBounds[0];
            leftSlotX = alignedX + cfg.durabilityOffsetX;
            leftBottomY = cyclerBounds[2] - 2 + cfg.durabilityOffsetY;
        } else {
            leftSlotX = centerX - 91 - leftWingGap - slotSize + cfg.durabilityOffsetX;
            leftBottomY = screenHeight - 2 + cfg.durabilityOffsetY;
        }

        // 2. Right Wing (Leggings, Boots, + extra gear below; text on LEFT of gear, clearing dynamic green XP text)
        int rightSlotX;
        int rightBottomY;
        if (!offhandOnLeft) {
            rightSlotX = (offhandShift > 0 ? (centerX + 91 + 7 + offhandShift) : (centerX + 91 + Math.max(7, rightWingGap))) + cfg.durabilityOffsetX;
            rightBottomY = screenHeight - 23 - 2 + cfg.durabilityOffsetY;
        } else if (cyclerBounds != null) {
            int alignedX = horizontalCycler ? (cyclerBounds[0] + 7 + 20) : (cyclerBounds[0] + 7);
            rightSlotX = alignedX + cfg.durabilityOffsetX;
            rightBottomY = cyclerBounds[2] - 2 + cfg.durabilityOffsetY;
        } else {
            rightSlotX = centerX + 91 + rightWingGap + cfg.durabilityOffsetX;
            rightBottomY = screenHeight - 2 + cfg.durabilityOffsetY;
        }

        // Anchor each wing with an even 2px gap above its own base (Offhand or Slot Cycler)
        int leftHeight = (slotSize + spacing) * leftEntries.size() - spacing;
        int leftStartY = leftBottomY - leftHeight;

        int rightHeight = (slotSize + spacing) * rightEntries.size() - spacing;
        int rightStartY = rightBottomY - rightHeight;

        renderVerticalColumn(graphics, font, leftEntries, cfg, leftSlotX, leftStartY, slotSize, spacing, false);
        renderVerticalColumn(graphics, font, rightEntries, cfg, rightSlotX, rightStartY, slotSize, spacing, true);
    }

    private static boolean shouldShowEntryValue(HudEntry entry, HudConfig cfg) {
        if (entry.smallIconRow) return true;
        return (cfg.durabilityDisplayMode != DurabilityDisplayMode.ICON_ONLY
                || entry.type == EntryType.AMMO_FRACTION
                || entry.type == EntryType.TOTEM_COUNT)
                && entry.type != EntryType.NONE;
    }

    private static void renderVerticalColumn(
            GuiGraphicsExtractor graphics,
            Font font,
            List<HudEntry> entries,
            HudConfig cfg,
            int slotX,
            int startY,
            int slotSize,
            int spacing,
            boolean alignRight
    ) {
        for (int i = 0; i < entries.size(); i++) {
            HudEntry entry = entries.get(i);
            int y = startY + i * (slotSize + spacing);
            drawSlotFrameAndIcon(graphics, font, entry, slotX, y, slotSize);

            if (!entry.icon.isEmpty() && shouldShowEntryValue(entry, cfg)) {
                int textX = alignRight
                        ? (slotX - estimateTinyWidth(entry.value, entry.secondaryValue, entry.type) - 4)
                        : (slotX + slotSize + 4);
                int color = entry.smallIconRow ? 0xFFFFFFFF : entry.color;
                drawTinyEntryValue(graphics, textX, y + 9, entry.value, entry.secondaryValue, entry.type, color);
            }
        }
    }

    private static void drawSlotFrameAndIcon(
            GuiGraphicsExtractor graphics,
            Font font,
            HudEntry entry,
            int slotX,
            int y,
            int slotSize
    ) {
        graphics.enableScissor(slotX, y, slotX + slotSize, y + slotSize);
        graphics.blitSprite(
                RenderPipelines.GUI_TEXTURED,
                OFFHAND_LEFT_SPRITE,
                slotX,
                y - 1,
                29,
                24
        );
        graphics.disableScissor();

        if (entry.icon.isEmpty()) return;

        if (entry.smallIconRow) {
            graphics.pose().pushMatrix();
            graphics.pose().translate((float) (slotX + 6), (float) (y + 6));
            graphics.pose().scale(0.625f, 0.625f);
            graphics.item(entry.icon, 0, 0);
            graphics.pose().popMatrix();
            return;
        }

        graphics.item(entry.icon, slotX + 3, y + 3);
        if (entry.drawItemDecorations) {
            graphics.itemDecorations(font, entry.icon, slotX + 3, y + 3);
        }
    }

    public static void renderOffhandOverlay(GuiGraphicsExtractor graphics) {
        HudConfig cfg = HudConfig.INSTANCE;
        if (!cfg.durabilityEnabled) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.gui.screen() != null) return;
        renderOffhandHotbarText(graphics, player, cfg);
    }

    private static void drawTinyEntryValue(GuiGraphicsExtractor graphics, int startX, int y, int value, int secondaryValue, EntryType type, int color) {
        if (type == EntryType.AMMO_FRACTION || type == EntryType.RAW) {
            String numStr = String.valueOf(Math.max(0, value));
            String denStr = String.valueOf(Math.max(0, secondaryValue));
            int fracW = (numStr.length() + 1 + denStr.length()) * 4 - 1;
            NumberRenderer.drawTinyFraction(graphics, startX + fracW, y - 2, value, secondaryValue, color);
            return;
        }
        if (type == EntryType.PERCENT) {
            NumberRenderer.drawTinyPercentLeftAligned(graphics, startX, y, value, color);
            return;
        }
        if (type == EntryType.TOTEM_COUNT) {
            NumberRenderer.drawTinyMultiplierLeftAligned(graphics, startX, y, value, color);
            return;
        }
        String str = String.valueOf(Math.max(0, value));
        int w = str.length() * 4 - 1;
        NumberRenderer.drawTinyNumberRightAligned(graphics, startX + w, y, value, color);
    }

    private static void renderOffhandHotbarText(GuiGraphicsExtractor graphics, LocalPlayer player, HudConfig cfg) {
        ItemStack offHand = player.getOffhandItem();
        if (offHand.isEmpty()) return;

        EntryType type = EntryType.NONE;
        int value = 0;
        int secondaryValue = 0;
        int color = 0xFFFFFFFF;

        String displayModeName = getDurabilityDisplayModeName();
        if (offHand.isDamageableItem() && !"ICON_ONLY".equals(displayModeName)) {
            int max = offHand.getMaxDamage();
            int remaining = Math.max(0, max - offHand.getDamageValue());
            float ratio = (float) remaining / (float) max;
            if ("PERCENTAGE".equals(displayModeName)) {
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
        } else if (isAmmoItem(offHand)) {
            AmmoSummary ammo = countHeldAmmo(player, offHand);
            type = EntryType.AMMO_FRACTION;
            value = ammo.sameCount;
            secondaryValue = ammo.totalCount;
        }

        if (type == EntryType.NONE) return;

        int screenWidth = graphics.guiWidth();
        int screenHeight = graphics.guiHeight();
        boolean offhandOnLeft = (player.getMainArm() == HumanoidArm.RIGHT);
        int tinyY = screenHeight - 13;

        int estW = estimateTinyWidth(value, secondaryValue, type);
        int centerX = screenWidth / 2;
        if (isBottomCenterAnchor()) {
            int slotSize = 22;
            int offhandShift = getOffhandShiftPx();
            int leftWingGap = getDynamicWingGap(true);
            int rightWingGap = getDynamicWingGap(false);
            if (offhandOnLeft) {
                int leftSlotX = (offhandShift > 0 ? (centerX - 91 - 22 - offhandShift) : (centerX - 91 - Math.max(22, leftWingGap + slotSize))) + cfg.durabilityOffsetX;
                drawTinyEntryValue(graphics, leftSlotX + slotSize + 4, tinyY, value, secondaryValue, type, color);
            } else {
                int rightSlotX = (offhandShift > 0 ? (centerX + 91 + 7 + offhandShift) : (centerX + 91 + Math.max(7, rightWingGap))) + cfg.durabilityOffsetX;
                drawTinyEntryValue(graphics, rightSlotX - 4 - estW, tinyY, value, secondaryValue, type, color);
            }
        } else if (offhandOnLeft) {
            int hotbarLeft = centerX - 91;
            int gap = 4;
            drawTinyEntryValue(graphics, hotbarLeft - gap - estW, tinyY, value, secondaryValue, type, color);
        } else {
            int hotbarRight = centerX + 91;
            int gap = 4;
            drawTinyEntryValue(graphics, hotbarRight + gap, tinyY, value, secondaryValue, type, color);
        }
    }

    private static int estimateOffhandTextWidth(ItemStack offHand, LocalPlayer player, HudConfig cfg) {
        if (offHand.isDamageableItem() && cfg.durabilityDisplayMode != DurabilityDisplayMode.ICON_ONLY) {
            int max = offHand.getMaxDamage();
            int remaining = Math.max(0, max - offHand.getDamageValue());
            float ratio = (float) remaining / (float) max;
            if (cfg.durabilityDisplayMode == DurabilityDisplayMode.PERCENTAGE) {
                return estimateTinyWidth(Math.round(ratio * 100.0f), 0, EntryType.PERCENT);
            }
            return estimateTinyWidth(remaining, max, EntryType.RAW);
        }
        if (offHand.is(Items.TOTEM_OF_UNDYING)) {
            return estimateTinyWidth(countTotalTotems(player), 0, EntryType.TOTEM_COUNT);
        }
        if (isAmmoItem(offHand)) {
            AmmoSummary ammo = countHeldAmmo(player, offHand);
            return estimateTinyWidth(ammo.sameCount, ammo.totalCount, EntryType.AMMO_FRACTION);
        }
        return 0;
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
        for (ItemStack s : collectInventoryStacks(player)) {
            if (s.is(Items.TOTEM_OF_UNDYING)) {
                total += s.getCount();
            }
        }
        return Math.max(1, total);
    }

    private static boolean isAmmoItem(ItemStack stack) {
        return !stack.isEmpty() && (stack.is(ItemTags.ARROWS) || stack.is(Items.FIREWORK_ROCKET));
    }

    private static boolean isInvalidAmmoStack(ItemStack s, boolean includeFireworks) {
        return !s.is(ItemTags.ARROWS) && (!includeFireworks || !s.is(Items.FIREWORK_ROCKET));
    }

    private static AmmoSummary countHeldAmmo(LocalPlayer player, ItemStack heldAmmo) {
        boolean includeFireworks = heldAmmo.is(Items.FIREWORK_ROCKET);
        int sameCount = 0;
        int totalCount = 0;
        for (ItemStack s : collectInventoryStacks(player)) {
            if (isInvalidAmmoStack(s, includeFireworks)) continue;
            totalCount += s.getCount();
            if (ItemStack.isSameItemSameComponents(s, heldAmmo)) {
                sameCount += s.getCount();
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
        for (ItemStack s : collectInventoryStacks(player)) {
            if (isInvalidAmmoStack(s, includeFireworks)) continue;
            totalCount += s.getCount();
            if (fallbackIcon.isEmpty()) {
                fallbackIcon = s.copyWithCount(1);
            }
            if (!activeAmmo.isEmpty() && ItemStack.isSameItemSameComponents(s, activeAmmo)) {
                sameCount += s.getCount();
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
        for (ItemStack s : collectInventoryStacks(player)) {
            if (ItemStack.isSameItemSameComponents(s, target)) {
                count += s.getCount();
            }
        }
        return count;
    }

    private static List<ItemStack> collectInventoryStacks(LocalPlayer player) {
        Inventory inv = player.getInventory();
        List<ItemStack> stacks = new ArrayList<>(inv.getContainerSize() + 1);
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty()) {
                stacks.add(s);
            }
        }
        ItemStack off = player.getOffhandItem();
        if (!off.isEmpty() && isOffhandSeparate(inv, off)) {
            stacks.add(off);
        }
        return stacks;
    }

    private static boolean isOffhandSeparate(Inventory inv, ItemStack off) {
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (inv.getItem(i) == off) {
                return false;
            }
        }
        return true;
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
    private record HudEntry(
            ItemStack icon,
            int value,
            int secondaryValue,
            EntryType type,
            int color,
            boolean drawItemDecorations,
            boolean smallIconRow
    ) {}

    private record AmmoSummary(ItemStack displayIcon, int sameCount, int totalCount) {}
}