package com.lockjinns.inventory.client.handler;

import com.lockjinns.core.config.ScreenAnchor;
import com.lockjinns.core.render.HudClearanceRegistry;
import com.lockjinns.inventory.client.LockInventoryClient;
import com.lockjinns.inventory.client.config.InventoryConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

public final class SlotCyclerHandler {
    private static final Identifier OFFHAND_LEFT_SPRITE =
            Identifier.withDefaultNamespace("hud/hotbar_offhand_left");
    private static final Identifier OFFHAND_RIGHT_SPRITE =
            Identifier.withDefaultNamespace("hud/hotbar_offhand_right");
    private static final Identifier HOTBAR_SPRITE =
            Identifier.withDefaultNamespace("hud/hotbar");
    private static final Identifier HOTBAR_SELECTION_SPRITE =
            Identifier.withDefaultNamespace("hud/hotbar_selection");
    private static final String WHOLE_HOTBAR_CLEARANCE_ID = "lock-inventory:whole_hotbar";

    private static final long CYCLE_SLIDE_DURATION_MS = 160L;
    private static final long SELECT_SLIDE_DURATION_MS = 120L;
    private static final long EXPAND_DURATION_MS = 140L;

    private static long lastCycleMs = 0L;
    private static int lastCycleDirection = 0; // +1 = top->middle (down), -1 = bottom->middle (up)
    private static boolean twoItemAtAfterSide = true; // Toggles back and forth when only 2 items exist in the column
    private static boolean lastCycleWasWholeHotbar = false;
    private static int lastSelectedCol = -1;
    private static long lastSelectChangeMs = 0L;
    private static int lastSelectDirection = 0; // +1 = moved right (1->2), -1 = moved left (2->1)
    private static float wholeHotbarExpand = 0.0f;
    private static long lastExpandFrameMs = 0L;


    private SlotCyclerHandler() {
    }

    public static float getMainHotbarLiftY() {
        if (wholeHotbarExpand <= 0.001f) return 0.0f;
        float eased = 1.0f - (float) Math.pow(1.0f - wholeHotbarExpand, 3.0);
        return -22.0f * eased;
    }

    public static int getWholeHotbarExtraLift() {
        if (wholeHotbarExpand <= 0.001f) return 0;
        float eased = 1.0f - (float) Math.pow(1.0f - wholeHotbarExpand, 3.0);
        return Math.round(44.0f * eased);
    }

    public static void tick(Minecraft mc) {
        if (LockInventoryClient.cycleDownKey != null) {
            while (LockInventoryClient.cycleDownKey.consumeClick()) {
                triggerCycle(mc, false);
            }
        }
        if (LockInventoryClient.cycleUpKey != null) {
            while (LockInventoryClient.cycleUpKey.consumeClick()) {
                triggerCycle(mc, true);
            }
        }
    }

    public static boolean isWholeHotbarModifierDown() {
        return LockInventoryClient.wholeHotbarModifierKey != null && LockInventoryClient.wholeHotbarModifierKey.isDown();
    }

    /**
     * Called from MouseHandlerMixin when the player scrolls while in-game.
     * Returns true if the scroll was consumed to cycle the whole hotbar.
     */
    public static boolean handleWholeHotbarScroll(double verticalScroll) {
        if (verticalScroll == 0.0) return false;
        InventoryConfig cfg = InventoryConfig.INSTANCE;
        if (!cfg.slotCyclerEnabled || !cfg.slotCyclerScrollWhileHolding) return false;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.screen() != null || mc.player.isSpectator()) return false;
        if (!isWholeHotbarModifierDown()) return false;

        // Scroll down (verticalScroll < 0) = cycle down (false); scroll up (verticalScroll > 0) = cycle up (true)
        triggerCycle(mc, verticalScroll > 0.0);
        return true;
    }

    private static void triggerCycle(Minecraft mc, boolean bottomToTop) {
        InventoryConfig cfg = InventoryConfig.INSTANCE;
        if (!cfg.slotCyclerEnabled) return;

        LocalPlayer player = mc.player;
        MultiPlayerGameMode gameMode = mc.gameMode;
        if (player == null || gameMode == null || mc.gui.screen() != null || player.isSpectator()) {
            return;
        }

        boolean cycleAll = cfg.slotCyclerWholeHotbar || isWholeHotbarModifierDown();

        boolean cycledAny = false;
        if (cycleAll) {
            // Retain the entire row formation regardless of empty spaces when cycling whole hotbar
            for (int col = 0; col < 9; col++) {
                if (cycleColumn(player, gameMode, col, bottomToTop, false)) {
                    cycledAny = true;
                }
            }
        } else {
            int selectedCol = player.getInventory().getSelectedSlot();
            if (selectedCol >= 0 && selectedCol < 9) {
                cycledAny = cycleColumn(player, gameMode, selectedCol, bottomToTop, cfg.slotCyclerSkipEmpty);
            }
        }

        if (cycledAny) {
            lastCycleMs = Util.getMillis();
            lastCycleWasWholeHotbar = cycleAll;

            int selectedCol = player.getInventory().getSelectedSlot();
            boolean effectiveSkipEmpty = cfg.slotCyclerSkipEmpty && !cycleAll;
            int ringSize = (selectedCol >= 0 && selectedCol < 9)
                    ? buildColumnRing(player.getInventory(), selectedCol, bottomToTop, effectiveSkipEmpty).size()
                    : 0;

            if (ringSize == 2) {
                // Bounce back and forth between middle and after/before regardless of which cycle key was pressed
                lastCycleDirection = twoItemAtAfterSide ? -1 : 1;
                twoItemAtAfterSide = !twoItemAtAfterSide;
            } else {
                twoItemAtAfterSide = true;
                lastCycleDirection = bottomToTop ? -1 : 1;
            }

            player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.30f, lastCycleDirection < 0 ? 1.45f : 1.25f);
        }
    }

    private static boolean cycleColumn(
            LocalPlayer player,
            MultiPlayerGameMode gameMode,
            int hotbarCol,
            boolean bottomToTop,
            boolean skipEmpty
    ) {
        Inventory inv = player.getInventory();
        InventoryMenu menu = player.inventoryMenu;

        int[] orderedRows = bottomToTop
                ? new int[]{27 + hotbarCol, 18 + hotbarCol, 9 + hotbarCol}
                : new int[]{9 + hotbarCol, 18 + hotbarCol, 27 + hotbarCol};

        List<Integer> targetMenuSlots = new ArrayList<>(3);
        if (skipEmpty) {
            for (int invSlot : orderedRows) {
                if (!inv.getItem(invSlot).isEmpty()) {
                    targetMenuSlots.add(invSlot);
                }
            }
            if (targetMenuSlots.isEmpty()) {
                return false;
            }
        } else {
            // Check if the entire column is empty so we don't send no-op swap packets
            boolean hasAnyItem = !inv.getItem(hotbarCol).isEmpty();
            for (int invSlot : orderedRows) {
                if (!inv.getItem(invSlot).isEmpty()) {
                    hasAnyItem = true;
                }
                targetMenuSlots.add(invSlot);
            }
            if (!hasAnyItem) {
                return false;
            }
        }

        int containerId = menu.containerId;
        for (int menuSlot : targetMenuSlots) {
            gameMode.handleContainerInput(containerId, menuSlot, hotbarCol, ContainerInput.SWAP, player);
        }
        List<Integer> cycledRing = new ArrayList<>(targetMenuSlots.size() + 1);
        cycledRing.add(hotbarCol);
        cycledRing.addAll(targetMenuSlots);
        SlotLockingHandler.cycleLockedRing(cycledRing);
        return true;
    }

    private static boolean isSideHudHidden(Minecraft mc, LocalPlayer player, long now) {
        InventoryConfig cfg = InventoryConfig.INSTANCE;
        if (!cfg.slotCyclerEnabled || !cfg.slotCyclerShowHud) return true;
        if (player == null || player.isSpectator()) return true;
        if (cfg.slotCyclerHudOnlyWhenCycling) {
            long elapsed = now - lastCycleMs;
            if (lastCycleMs == 0L || elapsed > 2000L) {
                return true;
            }
        }
        int selectedCol = player.getInventory().getSelectedSlot();
        if (selectedCol < 0 || selectedCol >= 9) return true;
        boolean modifierHeld = mc.gui.screen() == null && isWholeHotbarModifierDown();
        boolean effectiveSkipEmpty = cfg.slotCyclerSkipEmpty && !cfg.slotCyclerWholeHotbar && !modifierHeld;
        if (effectiveSkipEmpty) {
            List<ItemStack> ring = buildColumnRing(player.getInventory(), selectedCol, false, true);
            return ring.size() <= 1;
        }
        return false;
    }

    /**
     * Returns {@code int[]{leftX, rightX, topY}} of the active side Slot Cycler HUD, or {@code null} when hidden/disabled.
     */
    public static int[] getSideHudBounds(int screenWidth, int screenHeight) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || isSideHudHidden(mc, player, Util.getMillis())) {
            return null;
        }
        int centerX = screenWidth / 2;
        int baseY = screenHeight - 23;
        boolean rightHanded = player.getMainArm() == HumanoidArm.RIGHT;
        int xpWidth = resolveDynamicXpTextWidth(!rightHanded);
        if (InventoryConfig.INSTANCE.slotCyclerHudHorizontal) {
            int stepX = 20;
            int width = 29 + stepX * 2;
            if (isDurabilityNotBottomCenter()) {
                int gap = 4;
                int textW = getCyclerOnHandTextWidth(player);
                int innerGap = textW > 0 ? (2 * gap + textW - 7) : (gap - 7);
                int startSlotX = rightHanded
                        ? (centerX + 91 + innerGap)
                        : (centerX - 91 - width - innerGap);
                return new int[]{startSlotX, startSlotX + width, baseY};
            }
            int textW = getCyclerOnHandTextWidth(player);
            int gap = 4;
            int wingGap = resolveDynamicWingGap(!rightHanded);
            int minHotbarClearance = textW > 0 ? (2 * gap + textW - 7) : (gap - 7);
            int centeredInnerGap = wingGap > 0 ? (wingGap - 7 - stepX) : minHotbarClearance;
            int innerGap = Math.max(minHotbarClearance, centeredInnerGap);
            int startSlotX = rightHanded ? (centerX + 91 + innerGap) : (centerX - 91 - width - innerGap);
            return new int[]{startSlotX, startSlotX + width, baseY};
        } else {
            int stepY = 20;
            int wingGap = resolveDynamicWingGap(!rightHanded);
            int textW = getCyclerOnHandTextWidth(player);
            int minTextPadX = textW > 0 ? (xpWidth + 2 * 4 + textW - 7) : (xpWidth + 4 - 7);
            int basePadX = wingGap > 0 ? (wingGap - 7) : Math.max(35, xpWidth + 25);
            int verticalPadX = Math.max(basePadX, minTextPadX);
            int topSlotY = baseY - stepY * 2;
            int slotX = rightHanded ? (centerX + 91 + verticalPadX) : (centerX - 91 - 29 - verticalPadX);
            return new int[]{slotX, slotX + 29, topSlotY};
        }
    }

    public static void renderHud(GuiGraphicsExtractor graphics) {
        InventoryConfig cfg = InventoryConfig.INSTANCE;
        if (!cfg.slotCyclerEnabled) return;

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || player.isSpectator()) return;

        long now = Util.getMillis();

        // Smoothly interpolate whole-hotbar pop-up expansion when holding the modifier key (Alt) and preview is enabled
        boolean modifierHeld = mc.gui.screen() == null && isWholeHotbarModifierDown();
        float targetExpand = (modifierHeld && cfg.slotCyclerWholeHotbarPreview) ? 1.0f : 0.0f;
        if (lastExpandFrameMs == 0L) {
            wholeHotbarExpand = targetExpand;
        } else {
            float dt = Math.min(0.1f, (now - lastExpandFrameMs) / 1000.0f);
            float step = dt / (EXPAND_DURATION_MS / 1000.0f);
            if (wholeHotbarExpand < targetExpand) {
                wholeHotbarExpand = Math.min(1.0f, wholeHotbarExpand + step);
            } else if (wholeHotbarExpand > targetExpand) {
                wholeHotbarExpand = Math.max(0.0f, wholeHotbarExpand - step);
            }
        }
        lastExpandFrameMs = now;

        int extraLiftPx = getWholeHotbarExtraLift();
        if (extraLiftPx > 0) {
            HudClearanceRegistry.claim(ScreenAnchor.BOTTOM_CENTER, WHOLE_HOTBAR_CLEARANCE_ID, extraLiftPx);
        } else {
            HudClearanceRegistry.clear(WHOLE_HOTBAR_CLEARANCE_ID);
        }

        // Smooth cubic ease-out slide offset for cycling:
        // When cycling downward (+1: top -> middle), items start at -1 slot and glide down to 0.
        // When cycling upward (-1: bottom -> middle), items start at +1 slot and glide up to 0.
        float cycleSlideFactor = 0.0f;
        if (lastCycleMs > 0L && lastCycleDirection != 0) {
            long sinceCycle = now - lastCycleMs;
            if (sinceCycle >= 0L && sinceCycle < CYCLE_SLIDE_DURATION_MS) {
                float t = 1.0f - ((float) sinceCycle / (float) CYCLE_SLIDE_DURATION_MS);
                cycleSlideFactor = -(t * t * t) * lastCycleDirection;
            }
        }

        Inventory inv = player.getInventory();
        int selectedCol = inv.getSelectedSlot();

        // Detect hotbar selector movement (scrolling or pressing 1-9) to animate the side cycler items smoothly
        if (selectedCol >= 0 && selectedCol < 9) {
            if (lastSelectedCol >= 0 && lastSelectedCol < 9 && selectedCol != lastSelectedCol) {
                int diff = selectedCol - lastSelectedCol;
                if (diff == 8) diff = -1; // Wrapped left from 0 -> 8
                else if (diff == -8) diff = 1; // Wrapped right from 8 -> 0
                lastSelectDirection = diff > 0 ? 1 : -1;
                lastSelectChangeMs = now;
            }
            lastSelectedCol = selectedCol;
        }

        float selectSlideFactor = 0.0f;
        if (lastSelectChangeMs > 0L && lastSelectDirection != 0) {
            long sinceSelect = now - lastSelectChangeMs;
            if (sinceSelect >= 0L && sinceSelect < SELECT_SLIDE_DURATION_MS) {
                float t = 1.0f - ((float) sinceSelect / (float) SELECT_SLIDE_DURATION_MS);
                selectSlideFactor = (t * t * t) * lastSelectDirection;
            }
        }

        // 1. Render seamless 3-row whole-hotbar sandwich while holding Alt (if preview enabled),
        //    or slide items directly inside the main hotbar when preview is disabled
        if (wholeHotbarExpand > 0.001f) {
            renderWholeHotbarOverlay(graphics, mc, inv, wholeHotbarExpand, cycleSlideFactor);
        } else {
            if (!cfg.slotCyclerWholeHotbarPreview && lastCycleWasWholeHotbar && Math.abs(cycleSlideFactor) > 0.001f) {
                renderInlineHotbarSlide(graphics, mc, inv, cycleSlideFactor);
            }
            if (selectedCol >= 0 && selectedCol < 9) {
                int hotbarLeftX = graphics.guiWidth() / 2 - 91;
                int mainHotbarY = graphics.guiHeight() - 22;
                graphics.blitSprite(
                        RenderPipelines.GUI_TEXTURED,
                        HOTBAR_SELECTION_SPRITE,
                        hotbarLeftX - 1 + selectedCol * 20,
                        mainHotbarY - 1,
                        24,
                        23
                );
            }
        }

        // 2. Render compact 3-slot side cycler HUD when enabled
        int[] bounds = getSideHudBounds(graphics.guiWidth(), graphics.guiHeight());
        if (bounds == null) return;

        if (selectedCol < 0 || selectedCol >= 9) return;

        boolean effectiveSkipEmpty = cfg.slotCyclerSkipEmpty && !cfg.slotCyclerWholeHotbar && !modifierHeld;
        List<ItemStack> ring = buildColumnRing(inv, selectedCol, false, effectiveSkipEmpty);

        if (effectiveSkipEmpty && ring.size() <= 1) {
            return;
        }

        ItemStack onHandStack = ring.getFirst();
        ItemStack afterStack;
        ItemStack beforeStack;
        ItemStack incomingTopStack;
        ItemStack incomingBottomStack;

        if (ring.size() == 2) {
            afterStack = twoItemAtAfterSide ? ring.get(1) : ItemStack.EMPTY;
            beforeStack = twoItemAtAfterSide ? ItemStack.EMPTY : ring.get(1);
            incomingTopStack = ItemStack.EMPTY;
            incomingBottomStack = ItemStack.EMPTY;
        } else {
            afterStack = ring.size() >= 2 ? ring.get(1) : ItemStack.EMPTY;
            beforeStack = ring.size() >= 3 ? ring.getLast() : ItemStack.EMPTY;
            incomingTopStack = ring.size() >= 3 ? ring.get((ring.size() - 2 + ring.size()) % ring.size()) : ItemStack.EMPTY;
            incomingBottomStack = ring.size() >= 3 ? ring.get(2) : ItemStack.EMPTY;
        }

        int baseY = graphics.guiHeight() - 23;

        boolean rightHanded = player.getMainArm() == HumanoidArm.RIGHT;
        Identifier frameSprite = rightHanded ? OFFHAND_RIGHT_SPRITE : OFFHAND_LEFT_SPRITE;

        if (cfg.slotCyclerHudHorizontal) {
            int stepX = 20;
            int startSlotX = bounds[0];
            int itemOffsetX = rightHanded ? 10 : 3;

            int x1 = startSlotX + stepX;
            int x2 = startSlotX + stepX * 2;

            // 1. Draw full slot frames first so their background tint sits BEHIND the items
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, frameSprite, startSlotX, baseY, 29, 24);
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, frameSprite, x2, baseY, 29, 24);
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, frameSprite, x1, baseY, 29, 24);

            // 2. Draw sliding items ON TOP of the background tint
            int itemY = baseY + 4; // Matches vanilla hotbar item Y (guiHeight - 19)
            int stripLeft = startSlotX + itemOffsetX - 2;
            int stripRight = x2 + itemOffsetX + 18;
            float cycleSlidePx = cycleSlideFactor * stepX;
            float perpSelectPy = selectSlideFactor * 20.0f; // Perpendicular (up/down) when horizontal

            graphics.enableScissor(stripLeft, baseY + 2, stripRight, baseY + 22);
            graphics.pose().pushMatrix();
            graphics.pose().translate(cycleSlidePx, perpSelectPy);

            if (cycleSlideFactor < -0.01f) {
                drawSlotItem(graphics, mc, incomingTopStack, startSlotX + itemOffsetX - stepX, itemY);
            } else if (cycleSlideFactor > 0.01f) {
                drawSlotItem(graphics, mc, incomingBottomStack, x2 + itemOffsetX + stepX, itemY);
            }
            drawSlotItem(graphics, mc, beforeStack, startSlotX + itemOffsetX, itemY);
            drawSlotItem(graphics, mc, afterStack, x2 + itemOffsetX, itemY);
            drawSlotItem(graphics, mc, onHandStack, x1 + itemOffsetX, itemY);

            graphics.pose().popMatrix();
            graphics.disableScissor();

            // 3. Draw ONLY the opaque outer borders on top of the sliding items, plus the On-Hand selection border on the middle slot
            drawOffhandBoxBorderOnly(graphics, frameSprite, startSlotX, baseY, rightHanded);
            drawOffhandBoxBorderOnly(graphics, frameSprite, x2, baseY, rightHanded);
            drawOffhandBoxBorderOnly(graphics, frameSprite, x1, baseY, rightHanded);
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_SELECTION_SPRITE, x1 + itemOffsetX - 4, baseY, 24, 23);
            int textAnchorX = rightHanded ? (bounds[0] + 3) : (bounds[1] - 3);
            renderCyclerOnHandText(graphics, player, onHandStack, textAnchorX, baseY + 9, rightHanded ? -1 : 1);
        } else {
            int stepY = 20;
            int middleSlotY = baseY - stepY;
            int topSlotY = bounds[2];
            int slotX = bounds[0];
            int itemX = rightHanded ? (slotX + 10) : (slotX + 3);

            // 1. Draw full slot frames first so their background tint sits BEHIND the items
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, frameSprite, slotX, topSlotY, 29, 24);
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, frameSprite, slotX, baseY, 29, 24);
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, frameSprite, slotX, middleSlotY, 29, 24);

            // 2. Draw sliding items ON TOP of the background tint
            int stripTop = topSlotY + 2;
            int stripBottom = baseY + 22;
            float perpSelectPx = selectSlideFactor * 20.0f; // Perpendicular (left/right) when vertical
            float cycleSlidePy = cycleSlideFactor * stepY;

            graphics.enableScissor(itemX - 2, stripTop, itemX + 18, stripBottom);
            graphics.pose().pushMatrix();
            graphics.pose().translate(perpSelectPx, cycleSlidePy);

            drawVerticalColumnItems(
                    graphics, mc, itemX, topSlotY + 4, middleSlotY + 4, baseY + 4,
                    stepY, cycleSlideFactor, beforeStack, onHandStack, afterStack, incomingTopStack, incomingBottomStack
            );

            graphics.pose().popMatrix();
            graphics.disableScissor();

            // 3. Draw ONLY the opaque outer borders on top of the sliding items, plus the On-Hand selection border on the middle slot
            drawOffhandBoxBorderOnly(graphics, frameSprite, slotX, topSlotY, rightHanded);
            drawOffhandBoxBorderOnly(graphics, frameSprite, slotX, baseY, rightHanded);
            drawOffhandBoxBorderOnly(graphics, frameSprite, slotX, middleSlotY, rightHanded);
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_SELECTION_SPRITE, itemX - 4, middleSlotY, 24, 23);
            int textAnchorX = rightHanded ? (slotX + 3) : (slotX + 26);
            renderCyclerOnHandText(graphics, player, onHandStack, textAnchorX, middleSlotY + 9, rightHanded ? -1 : 1);
        }
    }

    private static void renderWholeHotbarOverlay(
            GuiGraphicsExtractor graphics,
            Minecraft mc,
            Inventory inv,
            float expandProgress,
            float slideFactor
    ) {
        float eased = 1.0f - (float) Math.pow(1.0f - expandProgress, 3.0);
        int centerX = graphics.guiWidth() / 2;
        int hotbarLeftX = centerX - 91;
        int bottomY = graphics.guiHeight() - 22;

        int middleRowY = Math.round(Mth.lerp(eased, (float) bottomY, (float) (bottomY - 22)));
        int topRowY = Math.round(Mth.lerp(eased, (float) bottomY, (float) (bottomY - 44)));

        graphics.enableScissor(hotbarLeftX - 2, topRowY - 2, hotbarLeftX + 184, graphics.guiHeight());

        // 1. Draw full hotbar backgrounds first so their background tint sits BEHIND the items
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_SPRITE, hotbarLeftX, topRowY, 182, 22);
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_SPRITE, hotbarLeftX, bottomY, 182, 22);
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_SPRITE, hotbarLeftX, middleRowY, 182, 22);

        // 2. Slide items continuously across all 3 rows ON TOP of the background tint
        int rowStepY = 22;
        float slidePy = slideFactor * rowStepY;

        graphics.enableScissor(hotbarLeftX + 1, topRowY + 1, hotbarLeftX + 181, bottomY + 21);
        graphics.pose().pushMatrix();
        graphics.pose().translate(0.0f, slidePy);

        for (int col = 0; col < 9; col++) {
            int itemX = hotbarLeftX + 3 + col * 20;
            List<ItemStack> ring = buildColumnRing(inv, col, false, false);
            drawVerticalColumnItems(
                    graphics, mc, itemX, topRowY + 3, middleRowY + 3, bottomY + 3,
                    rowStepY, slideFactor, ring.get(3), ring.getFirst(), ring.get(1), ring.get(2), ring.get(2)
            );
        }

        graphics.pose().popMatrix();
        graphics.disableScissor();

        // 3. Draw ONLY the opaque outer borders and dividers on top of the sliding items
        drawHotbarBordersOnly(graphics, hotbarLeftX, topRowY);
        drawHotbarBordersOnly(graphics, hotbarLeftX, bottomY);
        drawHotbarBordersOnly(graphics, hotbarLeftX, middleRowY);

        // 1. Draw the unified 9-slot selection rectangle with merged corners and divisions
        for (int col = 0; col < 9; col++) {
            int clipMinX = (col == 0) ? (hotbarLeftX - 1) : (hotbarLeftX + col * 20);
            int clipMaxX = (col == 8) ? (hotbarLeftX + 183) : (hotbarLeftX + (col + 1) * 20);
            graphics.enableScissor(clipMinX, middleRowY - 1, clipMaxX, middleRowY + 22);
            graphics.blitSprite(
                    RenderPipelines.GUI_TEXTURED,
                    HOTBAR_SELECTION_SPRITE,
                    hotbarLeftX - 1 + col * 20,
                    middleRowY - 1,
                    24,
                    23
            );
            graphics.disableScissor();
        }

        // 2. Draw the active On-Hand selection square on top of the currently selected slot
        int selectedCol = inv.getSelectedSlot();
        if (selectedCol >= 0 && selectedCol < 9) {
            graphics.blitSprite(
                    RenderPipelines.GUI_TEXTURED,
                    HOTBAR_SELECTION_SPRITE,
                    hotbarLeftX - 1 + selectedCol * 20,
                    middleRowY - 1,
                    24,
                    23
            );
        }
        graphics.disableScissor();
    }

    private static void renderInlineHotbarSlide(
            GuiGraphicsExtractor graphics,
            Minecraft mc,
            Inventory inv,
            float slideFactor
    ) {
        int centerX = graphics.guiWidth() / 2;
        int hotbarLeftX = centerX - 91;
        int mainHotbarY = graphics.guiHeight() - 22;
        int rowStepY = 22;
        float slidePy = slideFactor * rowStepY;

        // Redraw hotbar background over vanilla's static items, slide items vertically inside the row, then redraw borders on top
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_SPRITE, hotbarLeftX, mainHotbarY, 182, 22);

        graphics.enableScissor(hotbarLeftX + 1, mainHotbarY + 1, hotbarLeftX + 181, mainHotbarY + 21);
        graphics.pose().pushMatrix();
        graphics.pose().translate(0.0f, slidePy);

        for (int col = 0; col < 9; col++) {
            int itemX = hotbarLeftX + 3 + col * 20;
            List<ItemStack> ring = buildColumnRing(inv, col, false, false);
            if (slideFactor < -0.01f) {
                // Sliding down: previous row exits downward, new on-hand item enters from top
                drawSlotItem(graphics, mc, ring.get(1), itemX, mainHotbarY + 3 + rowStepY);
            } else if (slideFactor > 0.01f) {
                // Sliding up: previous row exits upward, new on-hand item enters from bottom
                drawSlotItem(graphics, mc, ring.get(3), itemX, mainHotbarY + 3 - rowStepY);
            }
            drawSlotItem(graphics, mc, ring.getFirst(), itemX, mainHotbarY + 3);
        }

        graphics.pose().popMatrix();
        graphics.disableScissor();

        drawHotbarBordersOnly(graphics, hotbarLeftX, mainHotbarY);
    }

    /**
     * Draws only the outer 3px frame border of the 22x22 offhand slot box without re-drawing the translucent interior tint.
     */
    private static void drawOffhandBoxBorderOnly(GuiGraphicsExtractor graphics, Identifier frameSprite, int slotX, int baseY, boolean rightHanded) {
        int boxX = rightHanded ? (slotX + 7) : slotX;
        int boxY = baseY + 1;
        // Top border (3px)
        blitOffhandClipped(graphics, frameSprite, slotX, baseY, boxX, boxY, boxX + 22, boxY + 3);
        // Bottom border (3px)
        blitOffhandClipped(graphics, frameSprite, slotX, baseY, boxX, boxY + 19, boxX + 22, boxY + 22);
        // Left border (3px)
        blitOffhandClipped(graphics, frameSprite, slotX, baseY, boxX, boxY + 3, boxX + 3, boxY + 19);
        // Right border (3px)
        blitOffhandClipped(graphics, frameSprite, slotX, baseY, boxX + 19, boxY + 3, boxX + 22, boxY + 19);
    }

    private static void blitOffhandClipped(GuiGraphicsExtractor graphics, Identifier sprite, int slotX, int baseY, int minX, int minY, int maxX, int maxY) {
        graphics.enableScissor(minX, minY, maxX, maxY);
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, slotX, baseY, 29, 24);
        graphics.disableScissor();
    }

    /**
     * Draws only the outer 3px frame borders and 4px slot dividers of the 182x22 hotbar without re-drawing the interior slot tints.
     */
    private static void drawHotbarBordersOnly(GuiGraphicsExtractor graphics, int hotbarLeftX, int rowY) {
        // Top border (3px)
        blitHotbarClipped(graphics, hotbarLeftX, rowY, hotbarLeftX, rowY, hotbarLeftX + 182, rowY + 3);
        // Bottom border (3px)
        blitHotbarClipped(graphics, hotbarLeftX, rowY, hotbarLeftX, rowY + 19, hotbarLeftX + 182, rowY + 22);
        // Left outer border (3px)
        blitHotbarClipped(graphics, hotbarLeftX, rowY, hotbarLeftX, rowY + 3, hotbarLeftX + 3, rowY + 19);
        // Right outer border (3px)
        blitHotbarClipped(graphics, hotbarLeftX, rowY, hotbarLeftX + 179, rowY + 3, hotbarLeftX + 182, rowY + 19);
        // 8 vertical dividers between the 9 slots (each 4px wide: 2px right border + 2px left border)
        for (int col = 1; col < 9; col++) {
            int divX = hotbarLeftX + col * 20 - 1;
            blitHotbarClipped(graphics, hotbarLeftX, rowY, divX, rowY + 3, divX + 4, rowY + 19);
        }
    }

    private static void blitHotbarClipped(GuiGraphicsExtractor graphics, int hotbarLeftX, int rowY, int minX, int minY, int maxX, int maxY) {
        graphics.enableScissor(minX, minY, maxX, maxY);
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_SPRITE, hotbarLeftX, rowY, 182, 22);
        graphics.disableScissor();
    }

    private static void drawVerticalColumnItems(
            GuiGraphicsExtractor graphics,
            Minecraft mc,
            int itemX,
            int topItemY,
            int middleItemY,
            int bottomItemY,
            int stepY,
            float slideFactor,
            ItemStack beforeStack,
            ItemStack onHandStack,
            ItemStack afterStack,
            ItemStack incomingTopStack,
            ItemStack incomingBottomStack
    ) {
        if (slideFactor < -0.01f) {
            drawSlotItem(graphics, mc, incomingTopStack, itemX, topItemY - stepY);
        } else if (slideFactor > 0.01f) {
            drawSlotItem(graphics, mc, incomingBottomStack, itemX, bottomItemY + stepY);
        }
        drawSlotItem(graphics, mc, beforeStack, itemX, topItemY);
        drawSlotItem(graphics, mc, afterStack, itemX, bottomItemY);
        drawSlotItem(graphics, mc, onHandStack, itemX, middleItemY);
    }

    private static void drawSlotItem(GuiGraphicsExtractor graphics, Minecraft mc, ItemStack stack, int x, int y) {
        if (stack.isEmpty()) return;
        graphics.item(stack, x, y);
        graphics.itemDecorations(mc.font, stack, x, y);
    }

    private static int getCyclerOnHandTextWidth(LocalPlayer player) {
        ItemStack onHand = player.getMainHandItem();
        if (onHand.isEmpty()) return 0;
        if (onHand.isDamageableItem()) {
            String mode = resolveDurabilityDisplayMode();
            if ("ICON_ONLY".equals(mode)) return 0;
            int max = onHand.getMaxDamage();
            int remaining = Math.max(0, max - onHand.getDamageValue());
            if ("PERCENTAGE".equals(mode)) {
                int pct = Math.round(((float) remaining / (float) max) * 100.0f);
                return String.valueOf(pct).length() * 4 + 3;
            }
            return (String.valueOf(remaining).length() + 1 + String.valueOf(max).length()) * 4 - 1;
        }
        if (onHand.is(net.minecraft.world.item.Items.TOTEM_OF_UNDYING)) {
            int count = countTotalTotems(player);
            return (String.valueOf(count).length() + 1) * 4 - 1;
        }
        return 0;
    }

    private static int countTotalTotems(LocalPlayer player) {
        int total = 0;
        Inventory inv = player.getInventory();
        ItemStack off = player.getOffhandItem();
        boolean offIncluded = false;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s == off) offIncluded = true;
            if (s.is(net.minecraft.world.item.Items.TOTEM_OF_UNDYING)) total += s.getCount();
        }
        if (!offIncluded && off.is(net.minecraft.world.item.Items.TOTEM_OF_UNDYING)) {
            total += off.getCount();
        }
        return Math.max(1, total);
    }

    private static int resolveDynamicXpTextWidth(boolean leftSide) {
        if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("lock-hud")) return 0;
        try {
            Class<?> cls = Class.forName("com.lockjinns.hud.client.hud.EquipmentDurabilityHud");
            return (int) cls.getMethod("getDynamicXpTextWidth", boolean.class).invoke(null, leftSide);
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static int resolveDynamicWingGap(boolean leftSide) {
        if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("lock-hud")) return 0;
        try {
            Class<?> cls = Class.forName("com.lockjinns.hud.client.hud.EquipmentDurabilityHud");
            return (int) cls.getMethod("getDynamicWingGap", boolean.class).invoke(null, leftSide);
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static boolean isDurabilityNotBottomCenter() {
        if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("lock-hud")) return true;
        try {
            Class<?> hudCls = Class.forName("com.lockjinns.hud.client.hud.EquipmentDurabilityHud");
            Object result = hudCls.getMethod("isBottomCenterAnchor").invoke(null);
            return !(result instanceof Boolean b && b);
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static String resolveDurabilityDisplayMode() {
        if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("lock-hud")) return "PERCENTAGE";
        try {
            Class<?> hudCls = Class.forName("com.lockjinns.hud.client.hud.EquipmentDurabilityHud");
            Object result = hudCls.getMethod("getDurabilityDisplayModeName").invoke(null);
            return result instanceof String s ? s : "PERCENTAGE";
        } catch (Throwable ignored) {
            return "PERCENTAGE";
        }
    }

    private static void renderCyclerOnHandText(
            GuiGraphicsExtractor graphics,
            LocalPlayer player,
            ItemStack onHand,
            int anchorX,
            int tinyY,
            int alignMode
    ) {
        if (onHand.isEmpty()) return;
        if (onHand.isDamageableItem()) {
            String mode = resolveDurabilityDisplayMode();
            if ("ICON_ONLY".equals(mode)) return;
            int max = onHand.getMaxDamage();
            int remaining = Math.max(0, max - onHand.getDamageValue());
            float ratio = (float) remaining / (float) max;
            int color = ratio > 0.60f ? 0xFF55FF55 : (ratio > 0.25f ? 0xFFFFFF55 : 0xFFFF5555);
            if ("PERCENTAGE".equals(mode)) {
                int pct = Math.round(ratio * 100.0f);
                int estW = String.valueOf(pct).length() * 4 + 3;
                int drawX = alignMode > 0 ? anchorX : (alignMode == 0 ? anchorX - estW / 2 : anchorX - estW);
                com.lockjinns.core.render.NumberRenderer.drawTinyPercentLeftAligned(graphics, drawX, tinyY, pct, color);
            } else {
                int estW = (String.valueOf(remaining).length() + 1 + String.valueOf(max).length()) * 4 - 1;
                int drawX = alignMode > 0 ? anchorX : (alignMode == 0 ? anchorX - estW / 2 : anchorX - estW);
                com.lockjinns.core.render.NumberRenderer.drawTinyFraction(graphics, drawX + estW, tinyY - 2, remaining, max, color);
            }
        } else if (onHand.is(net.minecraft.world.item.Items.TOTEM_OF_UNDYING)) {
            int count = countTotalTotems(player);
            int estW = (String.valueOf(count).length() + 1) * 4 - 1;
            int drawX = alignMode > 0 ? anchorX : (alignMode == 0 ? anchorX - estW / 2 : anchorX - estW);
            com.lockjinns.core.render.NumberRenderer.drawTinyMultiplierLeftAligned(graphics, drawX, tinyY, count, 0xFFFFFFFF);
        }
    }

    private static List<ItemStack> buildColumnRing(Inventory inv, int hotbarCol, boolean bottomToTop, boolean skipEmpty) {
        int[] orderedRows = bottomToTop
                ? new int[]{27 + hotbarCol, 18 + hotbarCol, 9 + hotbarCol}
                : new int[]{9 + hotbarCol, 18 + hotbarCol, 27 + hotbarCol};

        List<ItemStack> ring = new ArrayList<>(4);
        ring.add(inv.getItem(hotbarCol));
        for (int invSlot : orderedRows) {
            ItemStack stack = inv.getItem(invSlot);
            if (!skipEmpty || !stack.isEmpty()) {
                ring.add(stack);
            }
        }
        return ring;
    }
}