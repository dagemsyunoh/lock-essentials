package com.lockjinns.inventory.client.handler;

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

    private static final long CYCLE_SLIDE_DURATION_MS = 135L;
    private static final long EXPAND_DURATION_MS = 140L;

    private static long lastCycleMs = 0L;
    private static int lastCycleDirection = 0; // +1 = down/forward, -1 = up/backward
    private static float wholeHotbarExpand = 0.0f;
    private static long lastExpandFrameMs = 0L;

    private SlotCyclerHandler() {
    }

    public static float getMainHotbarLiftY() {
        if (wholeHotbarExpand <= 0.001f) return 0.0f;
        float eased = 1.0f - (float) Math.pow(1.0f - wholeHotbarExpand, 3.0);
        return -22.0f * eased;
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

    private static boolean isWholeHotbarModifierDown() {
        return LockInventoryClient.wholeHotbarModifierKey != null && LockInventoryClient.wholeHotbarModifierKey.isDown();
    }

    private static void triggerCycle(Minecraft mc, boolean baseBottomToTop) {
        InventoryConfig cfg = InventoryConfig.INSTANCE;
        if (!cfg.slotCyclerEnabled) return;

        LocalPlayer player = mc.player;
        MultiPlayerGameMode gameMode = mc.gameMode;
        if (player == null || gameMode == null || mc.gui.screen() != null || player.isSpectator()) {
            return;
        }

        boolean reverse = cfg.slotCyclerReverseOnSneak && player.isShiftKeyDown();
        boolean bottomToTop = baseBottomToTop ^ reverse;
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
            lastCycleDirection = bottomToTop ? -1 : 1;
            player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.30f, bottomToTop ? 1.45f : 1.25f);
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
        return true;
    }

    public static void renderHud(GuiGraphicsExtractor graphics) {
        InventoryConfig cfg = InventoryConfig.INSTANCE;
        if (!cfg.slotCyclerEnabled) return;

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || player.isSpectator()) return;

        long now = Util.getMillis();

        // Smoothly interpolate whole-hotbar pop-up expansion when holding the modifier key (Alt)
        boolean modifierHeld = mc.gui.screen() == null && isWholeHotbarModifierDown();
        float targetExpand = modifierHeld ? 1.0f : 0.0f;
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

        // Compute smooth cubic ease-out slide offset (-1..+1 -> 0) right after cycling
        float slideFactor = 0.0f;
        if (lastCycleMs > 0L && lastCycleDirection != 0) {
            long sinceCycle = now - lastCycleMs;
            if (sinceCycle >= 0L && sinceCycle < CYCLE_SLIDE_DURATION_MS) {
                float t = 1.0f - ((float) sinceCycle / (float) CYCLE_SLIDE_DURATION_MS);
                slideFactor = (t * t * t) * lastCycleDirection;
            }
        }

        Inventory inv = player.getInventory();
        boolean reverse = cfg.slotCyclerReverseOnSneak && player.isShiftKeyDown();

        // 1. Render seamless 3-row whole-hotbar sandwich (Before top, Main Hotbar middle, After bottom) while holding Alt
        if (wholeHotbarExpand > 0.001f) {
            renderWholeHotbarOverlay(graphics, mc, inv, reverse, wholeHotbarExpand, slideFactor);
        }

        // 2. Render compact 3-slot side cycler HUD when enabled
        if (!cfg.slotCyclerShowHud) return;

        if (cfg.slotCyclerHudOnlyWhenCycling) {
            long elapsed = now - lastCycleMs;
            if (lastCycleMs == 0L || elapsed > 2000L) {
                return;
            }
        }

        int selectedCol = inv.getSelectedSlot();
        if (selectedCol < 0 || selectedCol >= 9) return;

        boolean effectiveSkipEmpty = cfg.slotCyclerSkipEmpty && !cfg.slotCyclerWholeHotbar && !modifierHeld;
        ItemStack onHandStack = inv.getItem(selectedCol);
        ItemStack afterStack = getAdjacentCycleItem(inv, selectedCol, reverse, effectiveSkipEmpty);
        ItemStack beforeStack = getAdjacentCycleItem(inv, selectedCol, !reverse, effectiveSkipEmpty);

        if (effectiveSkipEmpty && afterStack.isEmpty() && beforeStack.isEmpty()) {
            return;
        }

        int centerX = graphics.guiWidth() / 2;
        int baseY = graphics.guiHeight() - 23;

        boolean rightHanded = player.getMainArm() == HumanoidArm.RIGHT;
        Identifier frameSprite = rightHanded ? OFFHAND_RIGHT_SPRITE : OFFHAND_LEFT_SPRITE;

        if (cfg.slotCyclerHudHorizontal) {
            int stepX = 20;
            int startSlotX = rightHanded ? (centerX + 91) : (centerX - 91 - 29 - stepX * 2);
            int itemOffsetX = rightHanded ? 10 : 3;

            int x1 = startSlotX + stepX;
            int x2 = startSlotX + stepX * 2;

            // Outer boxes first, middle (On-hand) box on top
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, frameSprite, startSlotX, baseY, 29, 24);
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, frameSprite, x2, baseY, 29, 24);
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, frameSprite, x1, baseY, 29, 24);

            float slidePx = slideFactor * stepX;
            drawSlotItemClipped(graphics, mc, beforeStack, startSlotX + itemOffsetX, baseY + 3, slidePx, 0.0f);
            drawSlotItemClipped(graphics, mc, afterStack, x2 + itemOffsetX, baseY + 3, slidePx, 0.0f);
            drawSlotItemClipped(graphics, mc, onHandStack, x1 + itemOffsetX, baseY + 3, slidePx, 0.0f);
        } else {
            int stepY = 20;
            int middleSlotY = baseY - stepY;
            int topSlotY = baseY - stepY * 2;
            int slotX = rightHanded ? (centerX + 91) : (centerX - 91 - 29);
            int itemX = rightHanded ? (slotX + 10) : (slotX + 3);
            // Top and bottom boxes first, middle (On-hand) box on top
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, frameSprite, slotX, topSlotY, 29, 24);
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, frameSprite, slotX, baseY, 29, 24);
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, frameSprite, slotX, middleSlotY, 29, 24);
            float slidePx = slideFactor * stepY;
            drawSlotItemClipped(graphics, mc, beforeStack, itemX, topSlotY + 3, 0.0f, slidePx);
            drawSlotItemClipped(graphics, mc, afterStack, itemX, baseY + 3, 0.0f, slidePx);
            drawSlotItemClipped(graphics, mc, onHandStack, itemX, middleSlotY + 3, 0.0f, slidePx);
        }
    }

    private static void renderWholeHotbarOverlay(
            GuiGraphicsExtractor graphics,
            Minecraft mc,
            Inventory inv,
            boolean reverse,
            float expandProgress,
            float slideFactor
    ) {
        float eased = 1.0f - (float) Math.pow(1.0f - expandProgress, 3.0);
        int centerX = graphics.guiWidth() / 2;
        int hotbarLeftX = centerX - 91;
        int bottomY = graphics.guiHeight() - 22;
        // Main hotbar rises into the middle (bottomY - 22), while Before rises above it (bottomY - 44)
        // and After stays at the bottom (bottomY), keeping exact row formations (skipEmpty = false)
        int middleRowY = Math.round(Mth.lerp(eased, (float) bottomY, (float) (bottomY - 22)));
        int topRowY = Math.round(Mth.lerp(eased, (float) bottomY, (float) (bottomY - 44)));

        graphics.enableScissor(hotbarLeftX - 2, topRowY - 2, hotbarLeftX + 184, graphics.guiHeight());

        // Draw top (Before) and bottom (After) preview hotbars first
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_SPRITE, hotbarLeftX, topRowY, 182, 22);
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_SPRITE, hotbarLeftX, bottomY, 182, 22);

        // Redraw middle (Main) hotbar on top so its border and selection highlight sit cleanly in the middle
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_SPRITE, hotbarLeftX, middleRowY, 182, 22);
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
        float slidePy = slideFactor * 22.0f;
        for (int col = 0; col < 9; col++) {
            int itemX = hotbarLeftX + 3 + col * 20;
            // Always pass skipEmpty = false so the whole row formation is retained regardless of empty spaces
            ItemStack beforeStack = getAdjacentCycleItem(inv, col, !reverse, false);
            ItemStack mainStack = inv.getItem(col);
            ItemStack afterStack = getAdjacentCycleItem(inv, col, reverse, false);
            drawSlotItemClipped(graphics, mc, beforeStack, itemX, topRowY + 3, 0.0f, slidePy);
            drawSlotItemClipped(graphics, mc, afterStack, itemX, bottomY + 3, 0.0f, slidePy);
            drawSlotItemClipped(graphics, mc, mainStack, itemX, middleRowY + 3, 0.0f, slidePy);
        }
        graphics.disableScissor();
    }

    private static void drawSlotItemClipped(
            GuiGraphicsExtractor graphics,
            Minecraft mc,
            ItemStack stack,
            int slotItemX,
            int slotItemY,
            float offsetX,
            float offsetY
    ) {
        if (stack.isEmpty()) return;
        if (Math.abs(offsetX) < 0.1f && Math.abs(offsetY) < 0.1f) {
            graphics.item(stack, slotItemX, slotItemY);
            graphics.itemDecorations(mc.font, stack, slotItemX, slotItemY);
            return;
        }
        graphics.enableScissor(slotItemX - 1, slotItemY - 1, slotItemX + 17, slotItemY + 17);
        graphics.pose().pushMatrix();
        graphics.pose().translate(offsetX, offsetY);
        graphics.item(stack, slotItemX, slotItemY);
        graphics.itemDecorations(mc.font, stack, slotItemX, slotItemY);
        graphics.pose().popMatrix();
        graphics.disableScissor();
    }

    private static ItemStack getAdjacentCycleItem(Inventory inv, int hotbarCol, boolean bottomToTop, boolean skipEmpty) {
        int[] orderedRows = bottomToTop
                ? new int[]{27 + hotbarCol, 18 + hotbarCol, 9 + hotbarCol}
                : new int[]{9 + hotbarCol, 18 + hotbarCol, 27 + hotbarCol};
        if (skipEmpty) {
            for (int invSlot : orderedRows) {
                ItemStack stack = inv.getItem(invSlot);
                if (!stack.isEmpty()) {
                    return stack;
                }
            }
            return ItemStack.EMPTY;
        }
        return inv.getItem(orderedRows[0]);
    }
}