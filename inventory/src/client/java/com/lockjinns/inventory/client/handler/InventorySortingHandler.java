package com.lockjinns.inventory.client.handler;

import com.lockjinns.inventory.client.LockInventoryClient;
import com.lockjinns.inventory.client.config.InventoryConfig;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.BundleItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public final class InventorySortingHandler {
    private static final Identifier SPRITE_SORT = Identifier.fromNamespaceAndPath("lock-inventory", "sort_button");
    private static final Identifier SPRITE_SORT_HL = Identifier.fromNamespaceAndPath("lock-inventory", "sort_button_highlighted");
    private static final Identifier SPRITE_MOVE_SAME = Identifier.fromNamespaceAndPath("lock-inventory", "move_same_button");
    private static final Identifier SPRITE_MOVE_SAME_HL = Identifier.fromNamespaceAndPath("lock-inventory", "move_same_button_highlighted");
    private static final Identifier SPRITE_MOVE_ALL = Identifier.fromNamespaceAndPath("lock-inventory", "move_all_button");
    private static final Identifier SPRITE_MOVE_ALL_HL = Identifier.fromNamespaceAndPath("lock-inventory", "move_all_button_highlighted");
    private static final Identifier SPRITE_DROP_ALL = Identifier.fromNamespaceAndPath("lock-inventory", "drop_all_button");
    private static final Identifier SPRITE_DROP_ALL_HL = Identifier.fromNamespaceAndPath("lock-inventory", "drop_all_button_highlighted");
    private static final Identifier SPRITE_DIMMED_SLOT = Identifier.fromNamespaceAndPath("lock-inventory", "container/dimmed_slot");
    private static final Identifier SPRITE_HIGHLIGHTED_SLOT = Identifier.fromNamespaceAndPath("lock-inventory", "container/highlighted_slot");
    private static final Identifier SPRITE_FILTER_BOX = Identifier.fromNamespaceAndPath("lock-inventory", "widget/filter_box");
    private static final Identifier SPRITE_FILTER_BOX_HOVERED = Identifier.fromNamespaceAndPath("lock-inventory", "widget/filter_box_hovered");
    private static final Identifier SPRITE_FILTER_BOX_UNFOCUSED = Identifier.fromNamespaceAndPath("lock-inventory", "widget/filter_box_unfocused");

    private static final List<ActionButtonRect> ACTIVE_BUTTONS = new ArrayList<>();
    private static final Set<Integer> DRAGGED_SLOTS = new HashSet<>();
    private static final List<Slot> EVEN_DISTRIBUTE_SLOTS = new ArrayList<>();
    private static @Nullable EditBox searchBox;
    private static @Nullable AbstractContainerScreen<?> lastScreen;
    private static String lastSearchQuery = "";
    private static int dragMode = 0; // 0 = none, 2 = bundle-insert, 3 = bundle-empty, 4 = quick-move-stack, 5 = quick-move-matching, 6 = even-distribute-occupied-start
    private static @Nullable Slot oldSelectedSlot = null;
    private static boolean canDoLMBDrag = false;
    private static boolean lmbPickupFull = false;
    private static int initialCarriedCount = 0;

    private InventorySortingHandler() {
    }

    public static void onScreenOpened(AbstractContainerScreen<?> screen) {
        if (screen != lastScreen) {
            lastScreen = screen;
            ACTIVE_BUTTONS.clear();
            DRAGGED_SLOTS.clear();
            EVEN_DISTRIBUTE_SLOTS.clear();
            dragMode = 0;
            oldSelectedSlot = null;
            canDoLMBDrag = false;
            lmbPickupFull = false;
            initialCarriedCount = 0;
            searchBox = null;
        }
    }

    private static boolean isUnsupportedScreen(AbstractContainerScreen<?> screen) {
        return screen instanceof CreativeModeInventoryScreen creative && !creative.isInventoryOpen();
    }

    private static boolean isShiftDown(Minecraft mc) {
        return mc.hasShiftDown();
    }

    private static boolean isCtrlDown(Minecraft mc) {
        return mc.hasControlDown();
    }

    private static boolean isPlayerSlot(Slot slot, Inventory playerInv) {
        return SlotLockingHandler.isPlayerSlot(slot, playerInv);
    }

    private static boolean isHotbarSlot(Slot slot, Inventory playerInv) {
        return isPlayerSlot(slot, playerInv) && slot.getContainerSlot() >= 0 && slot.getContainerSlot() < 9;
    }

    private static boolean isSlotLocked(Slot slot, Inventory playerInv) {
        return SlotLockingHandler.isSlotLocked(slot, playerInv);
    }

    private static boolean isModifierDown(@Nullable KeyMapping mapping, boolean defaultFallback) {
        if (mapping != null && !mapping.isUnbound()) {
            InputConstants.Key key = InputConstants.getKey(mapping.saveString());
            if (key.getType() == InputConstants.Type.KEYBOARD) {
                return InputConstants.isKeyDown(key.getValue());
            }
        }
        return defaultFallback;
    }

    private static boolean isIncludeHotbarModifierDown(Minecraft mc) {
        return isModifierDown(LockInventoryClient.includeHotbarModifierKey, mc.hasControlDown());
    }

    private static boolean isQuickMoveStackDown(Minecraft mc) {
        return isModifierDown(LockInventoryClient.quickMoveStackKey, mc.hasControlDown());
    }

    private static boolean isQuickMoveMatchingDown(Minecraft mc) {
        return isModifierDown(LockInventoryClient.quickMoveMatchingKey, mc.hasShiftDown());
    }

    private static boolean isQuickMoveAllDown(Minecraft mc) {
        if (LockInventoryClient.quickMoveAllKey != null && !LockInventoryClient.quickMoveAllKey.isUnbound()
                && isModifierDown(LockInventoryClient.quickMoveAllKey, false)) {
            return true;
        }
        return isQuickMoveStackDown(mc) && isQuickMoveMatchingDown(mc);
    }

    private static boolean shouldIncludeHotbarForAction(Minecraft mc, ActionType action) {
        boolean base = InventoryConfig.INSTANCE.sortIncludeHotbarByDefault;
        if (action == ActionType.SORT_ASC || action == ActionType.SORT_DESC) {
            return isIncludeHotbarModifierDown(mc) != base;
        }
        return base;
    }

    private static int getSearchBoxY(AbstractContainerScreen<?> screen, int topPos, int boxH) {
        return (screen instanceof CreativeModeInventoryScreen) ? (topPos - boxH - 30) : (topPos - boxH - 2);
    }

    private static EditBox ensureSearchBox(AbstractContainerScreen<?> screen, Font font, int leftPos, int topPos, int imageWidth) {
        int boxW = 74;
        int boxH = 12;
        int boxX = leftPos + imageWidth - boxW;
        int boxY = getSearchBoxY(screen, topPos, boxH);
        if (searchBox == null || lastScreen != screen) {
            lastScreen = screen;
            searchBox = new EditBox(font, boxX + 3, boxY + 2, boxW - 6, boxH - 3, Component.literal("Search"));
            searchBox.setBordered(false);
            searchBox.setTextColor(0xFFFFFFFF);
            searchBox.setTextShadow(true);
            searchBox.setMaxLength(64);
            searchBox.setHint(Component.literal("Search...").withColor(0xFFD0D0D0));
            searchBox.setValue(lastSearchQuery);
            searchBox.setResponder(val -> lastSearchQuery = val);
        }
        searchBox.setX(boxX + 3);
        searchBox.setY(boxY + 2);
        return searchBox;
    }

    private static @Nullable LocalPlayer getSupportedPlayer(AbstractContainerScreen<?> screen) {
        return isUnsupportedScreen(screen) ? null : Minecraft.getInstance().player;
    }

    public static void renderSlotBackgrounds(
            GuiGraphicsExtractor graphics,
            AbstractContainerScreen<?> screen,
            AbstractContainerMenu menu,
            int leftPos,
            int topPos
    ) {
        LocalPlayer player = getSupportedPlayer(screen);
        if (player == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        InventoryConfig cfg = InventoryConfig.INSTANCE;
        String query = (cfg.enableContainerSearch && searchBox != null) ? searchBox.getValue().trim() : "";
        if (!query.isEmpty()) {
            for (Slot slot : menu.slots) {
                if (slot.isActive() && slot.hasItem() && matchesSearchQuery(mc, player, slot.getItem(), query)) {
                    graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SPRITE_HIGHLIGHTED_SLOT, leftPos + slot.x, topPos + slot.y, 16, 16);
                }
            }
        }
        if (dragMode == 6 && EVEN_DISTRIBUTE_SLOTS.size() > 1) {
            for (Slot target : EVEN_DISTRIBUTE_SLOTS) {
                graphics.fill(leftPos + target.x, topPos + target.y, leftPos + target.x + 16, topPos + target.y + 16, 0x80FFFFFF);
            }
        }
    }

    public static int getEvenDistributePreviewTotal(Slot slot, ItemStack carried) {
        if (dragMode != 6 || EVEN_DISTRIBUTE_SLOTS.size() <= 1 || carried.isEmpty() || !EVEN_DISTRIBUTE_SLOTS.contains(slot)) {
            return -1;
        }
        int sharePerSlot = carried.getCount() / EVEN_DISTRIBUTE_SLOTS.size();
        if (sharePerSlot <= 0) {
            return -1;
        }
        int current = slot.getItem().getCount();
        int added = Math.min(sharePerSlot, slot.getMaxStackSize(carried) - current);
        return current + added;
    }

    public static void renderForeground(
            GuiGraphicsExtractor graphics,
            AbstractContainerScreen<?> screen,
            AbstractContainerMenu menu,
            Font font,
            int leftPos,
            int topPos,
            int imageWidth,
            int imageHeight,
            int mouseX,
            int mouseY,
            float partialTick
    ) {
        LocalPlayer player = getSupportedPlayer(screen);
        if (player == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        InventoryConfig cfg = InventoryConfig.INSTANCE;
        Inventory playerInv = player.getInventory();

        // 1. Search Bar & Slot Dimming using native sprites
        if (cfg.enableContainerSearch) {
            int boxW = 74;
            int boxH = 12;
            int boxX = leftPos + imageWidth - boxW;
            int boxY = getSearchBoxY(screen, topPos, boxH);
            EditBox box = ensureSearchBox(screen, font, leftPos, topPos, imageWidth);
            boolean boxHovered = mouseX >= boxX && mouseX < (boxX + boxW) && mouseY >= boxY && mouseY < (boxY + boxH);
            Identifier boxSprite = box.isFocused()
                    ? SPRITE_FILTER_BOX
                    : (boxHovered ? SPRITE_FILTER_BOX_HOVERED : SPRITE_FILTER_BOX_UNFOCUSED);
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, boxSprite, boxX, boxY, boxW, boxH);
            box.extractRenderState(graphics, mouseX, mouseY, partialTick);

            String query = box.getValue().trim();
            if (!query.isEmpty()) {
                menu.slots.stream()
                        .filter(s -> s.isActive() && (!s.hasItem() || !matchesSearchQuery(mc, player, s.getItem(), query)))
                        .forEach(s -> graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SPRITE_DIMMED_SLOT, leftPos + s.x, topPos + s.y, 16, 16));
            }
        }

        // 2. Action Buttons rendered using native sprites (drawn before carried item so cursor stays on top)
        ACTIVE_BUTTONS.clear();
        if (cfg.inventorySortingEnabled && cfg.sortShowButtons) {
            boolean carryingItem = !menu.getCarried().isEmpty();
            buildActionButtons(screen, menu, playerInv, leftPos, topPos, imageWidth, imageHeight);
            for (ActionButtonRect btn : ACTIVE_BUTTONS) {
                boolean hovered = !carryingItem && btn.enabled && btn.contains(mouseX, mouseY);
                drawActionButtonSprite(graphics, btn, hovered);
            }
        }
    }

    public static void renderButtonTooltips(GuiGraphicsExtractor graphics, AbstractContainerMenu menu, Font font, int mouseX, int mouseY) {
        if (!InventoryConfig.INSTANCE.inventorySortingEnabled || !InventoryConfig.INSTANCE.sortShowButtons || !menu.getCarried().isEmpty()) {
            return;
        }
        for (ActionButtonRect btn : ACTIVE_BUTTONS) {
            if (btn.contains(mouseX, mouseY)) {
                graphics.setTooltipForNextFrame(font, Component.literal(btn.tooltip), mouseX, mouseY);
            }
        }
    }

    public static int getEvenDistributeCursorRemainder(ItemStack carried) {
        if (dragMode != 6 || EVEN_DISTRIBUTE_SLOTS.size() <= 1 || carried.isEmpty()) {
            return -1;
        }
        int sharePerSlot = carried.getCount() / EVEN_DISTRIBUTE_SLOTS.size();
        if (sharePerSlot <= 0) {
            return carried.getCount();
        }
        int remaining = carried.getCount();
        for (Slot target : EVEN_DISTRIBUTE_SLOTS) {
            int current = target.getItem().getCount();
            int added = Math.min(sharePerSlot, Math.min(target.getMaxStackSize(carried) - current, remaining));
            remaining -= added;
        }
        return remaining;
    }

    private static void drawActionButtonSprite(GuiGraphicsExtractor graphics, ActionButtonRect btn, boolean hovered) {
        Identifier sprite = switch (btn.action) {
            case SORT_ASC, SORT_DESC -> hovered ? SPRITE_SORT_HL : SPRITE_SORT;
            case MOVE_MATCHING -> hovered ? SPRITE_MOVE_SAME_HL : SPRITE_MOVE_SAME;
            case MOVE_ALL -> hovered ? SPRITE_MOVE_ALL_HL : SPRITE_MOVE_ALL;
            case DROP_ALL -> hovered ? SPRITE_DROP_ALL_HL : SPRITE_DROP_ALL;
        };
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, btn.x, btn.y, btn.w, btn.h);

        if (btn.action == ActionType.SORT_ASC || btn.action == ActionType.SORT_DESC) {
            // Clear the inner icon region of sort_button so only its outer frame & bevel remain
            int face = hovered ? 0xFF7E8CC0 : 0xFFC6C6C6;
            graphics.fill(btn.x + 2, btn.y + 2, btn.x + btn.w - 2, btn.y + btn.h - 2, face);

            int ix = btn.x + (btn.w - 5) / 2;
            int iy = btn.y + (btn.h - 5) / 2;
            int fg = 0xFF3F3F3F;
            if (btn.action == ActionType.SORT_ASC) {
                graphics.fill(ix + 1, iy, ix + 4, iy + 1, fg);
                graphics.fill(ix, iy + 1, ix + 1, iy + 5, fg);
                graphics.fill(ix + 4, iy + 1, ix + 5, iy + 5, fg);
                graphics.fill(ix + 1, iy + 2, ix + 4, iy + 3, fg);
            } else {
                graphics.fill(ix, iy, ix + 5, iy + 1, fg);
                graphics.fill(ix + 3, iy + 1, ix + 4, iy + 2, fg);
                graphics.fill(ix + 2, iy + 2, ix + 3, iy + 3, fg);
                graphics.fill(ix + 1, iy + 3, ix + 2, iy + 4, fg);
                graphics.fill(ix, iy + 4, ix + 5, iy + 5, fg);
            }
        }
    }

    public static void drawBeveledBox(GuiGraphicsExtractor graphics, int x, int y, int w, int h, int border, int face, int hi, int lo) {
        graphics.fill(x, y, x + w, y + h, border);
        graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, face);
        graphics.fill(x + 1, y + 1, x + w - 2, y + 2, hi);
        graphics.fill(x + 1, y + 1, x + 2, y + h - 2, hi);
        graphics.fill(x + 2, y + h - 2, x + w - 1, y + h - 1, lo);
        graphics.fill(x + w - 2, y + 2, x + w - 1, y + h - 1, lo);
    }

    private static void addFiveActionButtons(int rightEdge, int y, boolean isContainer) {
        int btnSize = 11;
        int gap = 2;
        int xDrop = rightEdge - btnSize;
        int xMoveAll = xDrop - (btnSize + gap);
        int xMoveMatch = xMoveAll - (btnSize + gap);
        int xSortDesc = xMoveMatch - (btnSize + gap);
        int xSortAsc = xSortDesc - (btnSize + gap);

        String targetLabel = isContainer ? "Container" : "Inventory";
        String oppositeLabel = isContainer ? "Inventory" : "Container";
        String sortHotbarHint = isContainer ? "" : " (Hold modifier: toggle hotbar)";

        ACTIVE_BUTTONS.add(new ActionButtonRect(xSortAsc, y, btnSize, btnSize, "Sort " + targetLabel + " (A -> Z)" + sortHotbarHint, ActionType.SORT_ASC, isContainer, true));
        ACTIVE_BUTTONS.add(new ActionButtonRect(xSortDesc, y, btnSize, btnSize, "Sort " + targetLabel + " (Z -> A)" + sortHotbarHint, ActionType.SORT_DESC, isContainer, true));
        ACTIVE_BUTTONS.add(new ActionButtonRect(xMoveMatch, y, btnSize, btnSize, "Move Matching to " + oppositeLabel, ActionType.MOVE_MATCHING, isContainer, true));
        ACTIVE_BUTTONS.add(new ActionButtonRect(xMoveAll, y, btnSize, btnSize, "Move All to " + oppositeLabel, ActionType.MOVE_ALL, isContainer, true));
        ACTIVE_BUTTONS.add(new ActionButtonRect(xDrop, y, btnSize, btnSize, "Drop All from " + targetLabel, ActionType.DROP_ALL, isContainer, true));
    }

    private static void addPlayerOnlyButtons(int rightEdge, int y) {
        int btnSize = 11;
        int gap = 2;
        int xDrop = rightEdge - btnSize;
        int xSortDesc = xDrop - (btnSize + gap);
        int xSortAsc = xSortDesc - (btnSize + gap);
        ACTIVE_BUTTONS.add(new ActionButtonRect(xSortAsc, y, btnSize, btnSize, "Sort Inventory (A -> Z) (Hold modifier: toggle hotbar)", ActionType.SORT_ASC, false, true));
        ACTIVE_BUTTONS.add(new ActionButtonRect(xSortDesc, y, btnSize, btnSize, "Sort Inventory (Z -> A) (Hold modifier: toggle hotbar)", ActionType.SORT_DESC, false, true));
        ACTIVE_BUTTONS.add(new ActionButtonRect(xDrop, y, btnSize, btnSize, "Drop All from Inventory", ActionType.DROP_ALL, false, true));
    }

    private static void buildActionButtons(AbstractContainerScreen<?> screen, AbstractContainerMenu menu, Inventory playerInv, int leftPos, int topPos, int imageWidth, int imageHeight) {
        Container topContainer = resolveTopContainer(screen, menu, playerInv);
        int rightEdge = findPlayerMainRightEdge(menu, playerInv, leftPos, leftPos + imageWidth - 7);

        if (topContainer != null) {
            addFiveActionButtons(rightEdge, topPos + 4, true);
            int playerTopY = findPlayerMainTopY(menu, playerInv, topPos, topPos + imageHeight - 82);
            addFiveActionButtons(rightEdge, playerTopY - 13, false);
        } else {
            int playerTopY = findPlayerMainTopY(menu, playerInv, topPos, topPos + 84);
            addPlayerOnlyButtons(rightEdge, playerTopY - 13);
        }
    }

    private static int findPlayerMainRightEdge(AbstractContainerMenu menu, Inventory playerInv, int leftPos, int fallbackRight) {
        int maxX = Integer.MIN_VALUE;
        for (Slot s : menu.slots) {
            if (s.isActive() && s.container == playerInv && s.getContainerSlot() >= 9 && s.getContainerSlot() < 36) {
                maxX = Math.max(maxX, s.x);
            }
        }
        return maxX == Integer.MIN_VALUE ? fallbackRight : (leftPos + maxX + 17);
    }

    private static int findPlayerMainTopY(AbstractContainerMenu menu, Inventory playerInv, int topPos, int fallbackY) {
        int minY = Integer.MAX_VALUE;
        for (Slot s : menu.slots) {
            if (s.isActive() && s.container == playerInv && s.getContainerSlot() >= 9 && s.getContainerSlot() < 36) {
                minY = Math.min(minY, s.y);
            }
        }
        return minY == Integer.MAX_VALUE ? fallbackY : (topPos + minY);
    }

    private static @Nullable Container resolveTopContainer(@Nullable AbstractContainerScreen<?> screen, AbstractContainerMenu menu, Inventory playerInv) {
        if (screen instanceof CreativeModeInventoryScreen || menu instanceof InventoryMenu || menu instanceof CraftingMenu) {
            return null;
        }
        for (Slot s : menu.slots) {
            if (s.container != playerInv && !(s instanceof ResultSlot) && s.mayPlace(ItemStack.EMPTY)) {
                return s.container;
            }
        }
        for (Slot s : menu.slots) {
            if (s.container != playerInv && !(s instanceof ResultSlot)) {
                return s.container;
            }
        }
        return null;
    }

    public static boolean handleMouseClicked(AbstractContainerScreen<?> screen, AbstractContainerMenu menu, @Nullable Slot hoveredSlot, MouseButtonEvent event) {
        if (isUnsupportedScreen(screen)) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return false;
        }
        InventoryConfig cfg = InventoryConfig.INSTANCE;
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        // 1. Search Box Click / Right-Click Clear
        if (cfg.enableContainerSearch && searchBox != null) {
            if (searchBox.isMouseOver(mouseX, mouseY)) {
                if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
                    searchBox.setValue("");
                }
                searchBox.setFocused(true);
                return searchBox.mouseClicked(event, false);
            } else {
                searchBox.setFocused(false);
            }
        }
        // 2. Action Button Click
        if (cfg.inventorySortingEnabled && cfg.sortShowButtons && button == InputConstants.MOUSE_BUTTON_LEFT) {
            for (ActionButtonRect btn : ACTIVE_BUTTONS) {
                if (btn.enabled && btn.contains(mouseX, mouseY)) {
                    executeAction(mc, screen, menu, btn.action, btn.isContainerSection);
                    return true;
                }
            }
        }
        // 2.5. Sort Inventory Key bound to a mouse button (default: Middle Click; Shift reverses Z -> A)
        if (cfg.inventorySortingEnabled && LockInventoryClient.sortInventoryKey != null
                && LockInventoryClient.sortInventoryKey.matchesMouse(event)
                && (searchBox == null || !searchBox.isFocused())) {
            boolean hoveredContainer = hoveredSlot != null && hoveredSlot.container != player.getInventory();
            ActionType sortDirection = isShiftDown(mc) ? ActionType.SORT_DESC : ActionType.SORT_ASC;
            executeAction(mc, screen, menu, sortDirection, hoveredContainer);
            return true;
        }
        DRAGGED_SLOTS.clear();
        dragMode = 0;
        if (screen instanceof CreativeModeInventoryScreen || hoveredSlot == null || !hoveredSlot.isActive()) {
            return false;
        }
        Inventory playerInv = player.getInventory();

        // 3. Ctrl + Shift + Left Click: Move everything (except locked) in that inventory section
        if (cfg.enableQuickMoveAll && button == InputConstants.MOUSE_BUTTON_LEFT
                && isQuickMoveAllDown(mc) && menu.getCarried().isEmpty() && !(hoveredSlot instanceof ResultSlot)) {
            if (mc.gameMode != null) {
                boolean sourceInPlayer = isPlayerSlot(hoveredSlot, playerInv);
                SlotLockingHandler.UnlockedCapacityTracker tracker = sourceInPlayer
                        ? null
                        : SlotLockingHandler.createUnlockedCapacityTracker(menu, playerInv);
                for (Slot s : menu.slots) {
                    if (!s.isActive() || s instanceof ResultSlot || !s.hasItem()) continue;
                    boolean sInPlayer = isPlayerSlot(s, playerInv);
                    if (sourceInPlayer == sInPlayer && !isSlotLocked(s, playerInv)
                            && (tracker == null || tracker.tryReserve(s.getItem()))) {
                        mc.gameMode.handleContainerInput(menu.containerId, s.index, 0, ContainerInput.QUICK_MOVE, player);
                    }
                }
                return true;
            }
        }

        // 4. Ctrl + Left Click (Draggable): Quick-move whole stack in clicked/dragged unlocked slots
        if (cfg.enableQuickMoveStack && button == InputConstants.MOUSE_BUTTON_LEFT
                && isQuickMoveStackDown(mc) && !isQuickMoveMatchingDown(mc) && menu.getCarried().isEmpty() && !(hoveredSlot instanceof ResultSlot)) {
            dragMode = 4;
            DRAGGED_SLOTS.add(hoveredSlot.index);
            if (hoveredSlot.hasItem() && !isSlotLocked(hoveredSlot, playerInv) && mc.gameMode != null
                    && (isPlayerSlot(hoveredSlot, playerInv) || SlotLockingHandler.canAcceptItemIntoUnlockedPlayerSlots(menu, playerInv, hoveredSlot.getItem()))) {
                mc.gameMode.handleContainerInput(menu.containerId, hoveredSlot.index, 0, ContainerInput.QUICK_MOVE, player);
                return true;
            }
        }

        // 5. Shift + Left Click (with EMPTY cursor, Draggable): Quick-move all stacks of the same item type (except locked)
        if (cfg.enableQuickMoveMatching && button == InputConstants.MOUSE_BUTTON_LEFT
                && isQuickMoveMatchingDown(mc) && !isQuickMoveStackDown(mc) && menu.getCarried().isEmpty() && !(hoveredSlot instanceof ResultSlot)) {
            dragMode = 5;
            DRAGGED_SLOTS.add(hoveredSlot.index);
            if (hoveredSlot.hasItem() && !isSlotLocked(hoveredSlot, playerInv) && mc.gameMode != null) {
                quickMoveMatchingStacks(mc.gameMode, menu, player, playerInv, hoveredSlot);
                return true;
            }
        }

        // 6. Bundle Drag Insert / Empty (with optional reverse toggle)
        if (cfg.enableBundleDragTransfer && (button == InputConstants.MOUSE_BUTTON_LEFT || button == InputConstants.MOUSE_BUTTON_RIGHT)
                && menu.getCarried().getItem() instanceof BundleItem) {
            boolean isLeft = button == InputConstants.MOUSE_BUTTON_LEFT;
            dragMode = (cfg.reverseBundleDragButtons != isLeft) ? 2 : 3;
            DRAGGED_SLOTS.add(hoveredSlot.index);
            return false;
        }

        // 7. LMB Drag arming:
        //    Rule 1: Carrying item + start on EMPTY slot -> let vanilla's even-split quick-craft handle it natively.
        //    Rule 2: EMPTY cursor + start on OCCUPIED slot -> pick up 1st stack immediately and collect matching stacks on drag.
        //    Rule 3: Carrying item + start on OCCUPIED SAME-ITEM slot -> custom even-split distribution across hovered slots.
        oldSelectedSlot = hoveredSlot;
        lmbPickupFull = false;
        EVEN_DISTRIBUTE_SLOTS.clear();
        initialCarriedCount = 0;
        if (button == InputConstants.MOUSE_BUTTON_LEFT && !isQuickMoveStackDown(mc) && !isQuickMoveAllDown(mc)) {
            ItemStack carried = menu.getCarried();
            if (carried.isEmpty()) {
                // Rule 2: Pick up the 1st stack immediately and return true so vanilla never sets clickedSlot/isQuickCrafting
                // (which otherwise causes vanilla mouseReleased to drop the stack onto the next hovered slot).
                if (!event.hasShiftDown() && hoveredSlot.hasItem() && !(hoveredSlot instanceof ResultSlot)
                        && !isSlotLocked(hoveredSlot, playerInv) && mc.gameMode != null) {
                    ItemStack picked = hoveredSlot.getItem();
                    canDoLMBDrag = true;
                    lmbPickupFull = picked.getCount() >= picked.getMaxStackSize();
                    mc.gameMode.handleContainerInput(menu.containerId, hoveredSlot.index, 0, ContainerInput.PICKUP, player);
                    return true;
                }
            } else if (!hoveredSlot.hasItem()) {
                // Rule 1: Holding item + starting on empty slot -> vanilla even-split handles it cleanly
                canDoLMBDrag = false;
            } else if (!(hoveredSlot instanceof ResultSlot)
                    && !isSlotLocked(hoveredSlot, playerInv)
                    && ItemStack.isSameItemSameComponents(hoveredSlot.getItem(), carried)) {
                if (isQuickMoveMatchingDown(mc)) {
                    canDoLMBDrag = cfg.enableLmbTweakWithItem;
                    if (canDoLMBDrag && screen instanceof AbstractContainerScreenQuickCraftAccessor acc) {
                        acc.lockInventory$disableQuickCrafting(0);
                    }
                } else {
                    // Rule 3: Holding item + starting on matching occupied slot -> single click swaps if one stack is full (64), drag distributes evenly
                    dragMode = 6;
                    initialCarriedCount = carried.getCount();
                    EVEN_DISTRIBUTE_SLOTS.add(hoveredSlot);
                    DRAGGED_SLOTS.add(hoveredSlot.index);
                    return true;
                }
            }
        }

        return false;
    }

    private static void quickMoveMatchingStacks(MultiPlayerGameMode gm, AbstractContainerMenu menu, LocalPlayer player, Inventory playerInv, Slot anchorSlot) {
        Item targetItem = anchorSlot.getItem().getItem();
        boolean sourceInPlayer = isPlayerSlot(anchorSlot, playerInv);
        SlotLockingHandler.UnlockedCapacityTracker tracker = sourceInPlayer
                ? null
                : SlotLockingHandler.createUnlockedCapacityTracker(menu, playerInv);
        for (Slot s : menu.slots) {
            if (!s.isActive() || s instanceof ResultSlot || !s.hasItem()) continue;
            boolean sInPlayer = isPlayerSlot(s, playerInv);
            if (sourceInPlayer == sInPlayer && !isSlotLocked(s, playerInv) && s.getItem().is(targetItem)
                    && (tracker == null || tracker.tryReserve(s.getItem()))) {
                gm.handleContainerInput(menu.containerId, s.index, 0, ContainerInput.QUICK_MOVE, player);
            }
        }
    }

    public static boolean handleMouseDragged(AbstractContainerScreen<?> screen, AbstractContainerMenu menu, @Nullable Slot hoveredSlot) {
        if (isUnsupportedScreen(screen)) {
            return false;
        }
        if (hoveredSlot == null || !hoveredSlot.isActive()) {
            return canDoLMBDrag || dragMode != 0;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        MultiPlayerGameMode gm = mc.gameMode;
        if (player == null || gm == null) {
            return false;
        }
        Inventory playerInv = player.getInventory();
        InventoryConfig cfg = InventoryConfig.INSTANCE;

        // 0. Rule 3: Evenly distribute ONLY the initially held stack across hovered empty or matching slots
        if (dragMode == 6) {
            if (!DRAGGED_SLOTS.contains(hoveredSlot.index)
                    && !(hoveredSlot instanceof ResultSlot)
                    && !isSlotLocked(hoveredSlot, playerInv)) {
                ItemStack carried = menu.getCarried();
                ItemStack slotStack = hoveredSlot.getItem();
                boolean canAddToSlot = (slotStack.isEmpty() && hoveredSlot.mayPlace(carried))
                        || (!slotStack.isEmpty()
                        && ItemStack.isSameItemSameComponents(slotStack, carried)
                        && slotStack.getCount() < hoveredSlot.getMaxStackSize(carried));
                if (canAddToSlot && EVEN_DISTRIBUTE_SLOTS.size() < initialCarriedCount) {
                    DRAGGED_SLOTS.add(hoveredSlot.index);
                    EVEN_DISTRIBUTE_SLOTS.add(hoveredSlot);
                }
            }
            return true;
        }

        // 1. Rule 2: LMB Drag matching collect (when started empty-handed on an occupied slot) / Shift+LMB quick-move
        if (canDoLMBDrag) {
            if (hoveredSlot != oldSelectedSlot) {
                oldSelectedSlot = hoveredSlot;
                if (screen instanceof AbstractContainerScreenQuickCraftAccessor acc) {
                    acc.lockInventory$disableQuickCrafting(0);
                }

                ItemStack carried = menu.getCarried();
                if (!carried.isEmpty() && !(hoveredSlot instanceof ResultSlot)) {
                    ItemStack slotStack = hoveredSlot.getItem();
                    if (!slotStack.isEmpty() && !isSlotLocked(hoveredSlot, playerInv)
                            && ItemStack.isSameItemSameComponents(slotStack, carried)) {
                        if (isQuickMoveMatchingDown(mc)) {
                            if (isPlayerSlot(hoveredSlot, playerInv) || SlotLockingHandler.canAcceptItemIntoUnlockedPlayerSlots(menu, playerInv, slotStack)) {
                                gm.handleContainerInput(menu.containerId, hoveredSlot.index, 0, ContainerInput.QUICK_MOVE, player);
                            }
                        } else if (!lmbPickupFull && carried.getCount() < carried.getMaxStackSize()) {
                            int cid = menu.containerId;
                            int numItemsInTargetSlot = slotStack.getCount();
                            int maxStack = carried.getMaxStackSize();
                            int space = maxStack - carried.getCount();
                            if (numItemsInTargetSlot >= maxStack) {
                                swapPartialCursorWithFullSlot(gm, menu, player, playerInv, hoveredSlot, carried);
                                lmbPickupFull = true;
                            } else if (numItemsInTargetSlot <= space) {
                                gm.handleContainerInput(cid, hoveredSlot.index, 0, ContainerInput.PICKUP, player);
                                gm.handleContainerInput(cid, hoveredSlot.index, 0, ContainerInput.PICKUP, player);
                                if (numItemsInTargetSlot == space) {
                                    lmbPickupFull = true;
                                }
                            } else {
                                for (int i = 0; i < space; i++) {
                                    gm.handleContainerInput(cid, hoveredSlot.index, 1, ContainerInput.PICKUP, player);
                                }
                                gm.handleContainerInput(cid, hoveredSlot.index, 0, ContainerInput.PICKUP, player);
                                swapPartialCursorWithFullSlot(gm, menu, player, playerInv, hoveredSlot, carried);
                                lmbPickupFull = true;
                            }
                        } else {
                            lmbPickupFull = true;
                        }
                    }
                }
            }
            return true;
        }

        if (dragMode == 0 || DRAGGED_SLOTS.contains(hoveredSlot.index)) {
            return dragMode != 0;
        }
        DRAGGED_SLOTS.add(hoveredSlot.index);

        if (dragMode == 4 && cfg.enableQuickMoveStack && isQuickMoveStackDown(mc) && menu.getCarried().isEmpty() && !(hoveredSlot instanceof ResultSlot)) {
            if (hoveredSlot.hasItem() && !isSlotLocked(hoveredSlot, playerInv)
                    && (isPlayerSlot(hoveredSlot, playerInv) || SlotLockingHandler.canAcceptItemIntoUnlockedPlayerSlots(menu, playerInv, hoveredSlot.getItem()))) {
                gm.handleContainerInput(menu.containerId, hoveredSlot.index, 0, ContainerInput.QUICK_MOVE, player);
            }
            return true;
        }
        if (dragMode == 5 && cfg.enableQuickMoveMatching && isQuickMoveMatchingDown(mc) && menu.getCarried().isEmpty() && !(hoveredSlot instanceof ResultSlot)) {
            if (hoveredSlot.hasItem() && !isSlotLocked(hoveredSlot, playerInv)) {
                quickMoveMatchingStacks(gm, menu, player, playerInv, hoveredSlot);
            }
            return true;
        }
        if ((dragMode == 2 || dragMode == 3) && cfg.enableBundleDragTransfer && menu.getCarried().getItem() instanceof BundleItem) {
            if (dragMode == 2 && hoveredSlot.hasItem()) {
                gm.handleContainerInput(menu.containerId, hoveredSlot.index, 0, ContainerInput.PICKUP, player);
                return true;
            }
            if (dragMode == 3 && !hoveredSlot.hasItem()) {
                gm.handleContainerInput(menu.containerId, hoveredSlot.index, 1, ContainerInput.PICKUP, player);
                return true;
            }
        }
        return false;
    }

    public static boolean handleMouseReleased() {
        boolean handled = canDoLMBDrag || dragMode != 0;
        if (dragMode == 6 && !EVEN_DISTRIBUTE_SLOTS.isEmpty()) {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            MultiPlayerGameMode gm = mc.gameMode;
            if (player != null && gm != null) {
                AbstractContainerMenu menu = player.containerMenu;
                ItemStack carried = menu.getCarried();
                if (!carried.isEmpty()) {
                    if (EVEN_DISTRIBUTE_SLOTS.size() == 1) {
                        Slot single = EVEN_DISTRIBUTE_SLOTS.getFirst();
                        int slotCount = single.getItem().getCount();
                        int carriedCount = carried.getCount();
                        int maxStack = single.getMaxStackSize(carried);
                        boolean oneIsFull = (slotCount == maxStack) != (carriedCount == maxStack);
                        if (oneIsFull) {
                            Inventory playerInv = player.getInventory();
                            Slot empty1 = null;
                            Slot empty2 = null;
                            for (Slot s : menu.slots) {
                                if (s.isActive() && !s.hasItem() && s != single && !(s instanceof ResultSlot)
                                        && (isPlayerSlot(s, playerInv) || s.container == single.container)
                                        && !isSlotLocked(s, playerInv) && s.mayPlace(carried)) {
                                    if (empty1 == null) {
                                        empty1 = s;
                                    } else {
                                        empty2 = s;
                                        break;
                                    }
                                }
                            }
                            if (empty1 != null && carriedCount < maxStack) {
                                swapPartialCursorWithFullSlot(gm, menu, player, playerInv, single, carried);
                            } else if (empty1 != null && empty2 != null) {
                                pickupClicks(gm, menu, player, empty1.index, single.index, empty2.index, empty1.index, single.index, empty2.index);
                            } else {
                                pickupClicks(gm, menu, player, single.index);
                            }
                        } else {
                            gm.handleContainerInput(menu.containerId, single.index, 0, ContainerInput.PICKUP, player);
                        }
                    } else {
                        int sharePerSlot = carried.getCount() / EVEN_DISTRIBUTE_SLOTS.size();
                        if (sharePerSlot > 0) {
                            for (Slot target : EVEN_DISTRIBUTE_SLOTS) {
                                int currentInSlot = target.getItem().getCount();
                                int maxInSlot = target.getMaxStackSize(carried);
                                int toPlace = Math.min(sharePerSlot, Math.min(maxInSlot - currentInSlot, menu.getCarried().getCount()));
                                for (int i = 0; i < toPlace; i++) {
                                    gm.handleContainerInput(menu.containerId, target.index, 1, ContainerInput.PICKUP, player);
                                }
                            }
                        }
                    }
                }
            }
        }
        dragMode = 0;
        DRAGGED_SLOTS.clear();
        EVEN_DISTRIBUTE_SLOTS.clear();
        oldSelectedSlot = null;
        canDoLMBDrag = false;
        lmbPickupFull = false;
        initialCarriedCount = 0;
        return handled;
    }

    private static void swapPartialCursorWithFullSlot(
            MultiPlayerGameMode gm,
            AbstractContainerMenu menu,
            LocalPlayer player,
            Inventory playerInv,
            Slot targetSlot,
            ItemStack carried
    ) {
        Slot tempEmpty = null;
        for (Slot s : menu.slots) {
            if (s.isActive() && !s.hasItem() && s != targetSlot && !(s instanceof ResultSlot)
                    && (isPlayerSlot(s, playerInv) || s.container == targetSlot.container)
                    && !isSlotLocked(s, playerInv) && s.mayPlace(carried)) {
                tempEmpty = s;
                break;
            }
        }
        if (tempEmpty != null) {
            pickupClicks(gm, menu, player, tempEmpty.index, targetSlot.index, tempEmpty.index, targetSlot.index, tempEmpty.index);
        }
    }

    private static void pickupClicks(MultiPlayerGameMode gm, AbstractContainerMenu menu, LocalPlayer player, int... slotIndices) {
        int cid = menu.containerId;
        for (int index : slotIndices) {
            gm.handleContainerInput(cid, index, 0, ContainerInput.PICKUP, player);
        }
    }

    public static boolean handleMouseScrolled(AbstractContainerScreen<?> screen, AbstractContainerMenu menu, @Nullable Slot hoveredSlot, double scrollY) {
        if (isUnsupportedScreen(screen) || !InventoryConfig.INSTANCE.enableScrollTransfer) {
            return false;
        }
        if (hoveredSlot == null || !hoveredSlot.isActive() || !hoveredSlot.hasItem() || !menu.getCarried().isEmpty() || scrollY == 0.0) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        MultiPlayerGameMode gm = mc.gameMode;
        if (player == null || gm == null) {
            return false;
        }
        Inventory playerInv = player.getInventory();
        if (isSlotLocked(hoveredSlot, playerInv)) {
            return false;
        }
        ItemStack source = hoveredSlot.getItem();
        if (source.getCount() <= 1 && !isShiftDown(mc)) {
            return true;
        }
        return transferOneItemFromSlot(mc, screen, menu, hoveredSlot, playerInv);
    }

    private static boolean transferOneItemFromSlot(
            Minecraft mc,
            AbstractContainerScreen<?> screen,
            AbstractContainerMenu menu,
            Slot sourceSlot,
            Inventory playerInv
    ) {
        LocalPlayer player = mc.player;
        MultiPlayerGameMode gm = mc.gameMode;
        if (player == null || gm == null || !sourceSlot.hasItem()) {
            return false;
        }
        List<Slot> targets = findOppositeSlots(screen, menu, sourceSlot, playerInv);
        if (targets.isEmpty()) {
            return false;
        }
        gm.handleContainerInput(menu.containerId, sourceSlot.index, 0, ContainerInput.PICKUP, player);
        if (menu.getCarried().isEmpty()) {
            return false;
        }
        boolean placed = false;
        for (Slot target : targets) {
            ItemStack ts = target.getItem();
            if (!ts.isEmpty() && ts.getCount() < ts.getMaxStackSize() && ItemStack.isSameItemSameComponents(ts, menu.getCarried()) && target.mayPlace(menu.getCarried())) {
                gm.handleContainerInput(menu.containerId, target.index, 1, ContainerInput.PICKUP, player);
                placed = true;
                break;
            }
        }
        if (!placed) {
            for (Slot target : targets) {
                if (target.getItem().isEmpty() && target.mayPlace(menu.getCarried())) {
                    gm.handleContainerInput(menu.containerId, target.index, 1, ContainerInput.PICKUP, player);
                    placed = true;
                    break;
                }
            }
        }
        if (!menu.getCarried().isEmpty()) {
            gm.handleContainerInput(menu.containerId, sourceSlot.index, 0, ContainerInput.PICKUP, player);
        }
        return placed;
    }

    private static List<Slot> findOppositeSlots(AbstractContainerScreen<?> screen, AbstractContainerMenu menu, Slot source, Inventory playerInv) {
        Container topContainer = resolveTopContainer(screen, menu, playerInv);
        List<Slot> targets = new ArrayList<>();
        if (topContainer != null) {
            boolean sourceInTop = source.container == topContainer;
            for (Slot s : menu.slots) {
                if (!s.isActive() || s == source || s instanceof ResultSlot) continue;
                if (sourceInTop && isPlayerSlot(s, playerInv)) {
                    targets.add(s);
                } else if (!sourceInTop && s.container == topContainer) {
                    targets.add(s);
                }
            }
        } else if (isPlayerSlot(source, playerInv)) {
            boolean sourceHotbar = isHotbarSlot(source, playerInv);
            for (Slot s : menu.slots) {
                if (!s.isActive() || s == source || !isPlayerSlot(s, playerInv)) continue;
                if (sourceHotbar && !isHotbarSlot(s, playerInv)) {
                    targets.add(s);
                } else if (!sourceHotbar && isHotbarSlot(s, playerInv)) {
                    targets.add(s);
                }
            }
        }
        return targets;
    }

    public static boolean handleKeyPressed(AbstractContainerScreen<?> screen, AbstractContainerMenu menu, @Nullable Slot hoveredSlot, KeyEvent event) {
        if (isUnsupportedScreen(screen)) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return false;
        }
        InventoryConfig cfg = InventoryConfig.INSTANCE;
        // 1. Ctrl + Search Key focuses search bar
        if (cfg.enableContainerSearch && searchBox != null) {
            if (isCtrlDown(mc) && matchesKey(LockInventoryClient.searchContainerKey, event, InputConstants.KEY_F)) {
                searchBox.setFocused(true);
                return true;
            }
            if (searchBox.isFocused()) {
                if (event.key() == InputConstants.KEY_ESCAPE) {
                    searchBox.setValue("");
                    searchBox.setFocused(false);
                    return true;
                }
                if (searchBox.keyPressed(event)) {
                    return true;
                }
                if (mc.options.keyInventory.matches(event)) {
                    return true;
                }
            }
        }
        if (!cfg.inventorySortingEnabled || (searchBox != null && searchBox.isFocused())) {
            return false;
        }
        boolean hoveredContainer = hoveredSlot != null && hoveredSlot.container != player.getInventory();
        if (matchesKey(LockInventoryClient.sortInventoryKey, event, InputConstants.UNKNOWN.getValue())) {
            ActionType sortDirection = isShiftDown(mc) ? ActionType.SORT_DESC : ActionType.SORT_ASC;
            executeAction(mc, screen, menu, sortDirection, hoveredContainer);
            return true;
        }
        if (matchesKey(LockInventoryClient.moveMatchingKey, event, InputConstants.UNKNOWN.getValue())) {
            executeAction(mc, screen, menu, ActionType.MOVE_MATCHING, hoveredContainer);
            return true;
        }
        if (matchesKey(LockInventoryClient.moveAllKey, event, InputConstants.UNKNOWN.getValue())) {
            executeAction(mc, screen, menu, ActionType.MOVE_ALL, hoveredContainer);
            return true;
        }
        if (matchesKey(LockInventoryClient.dropAllKey, event, InputConstants.UNKNOWN.getValue())) {
            executeAction(mc, screen, menu, ActionType.DROP_ALL, hoveredContainer);
            return true;
        }
        return false;
    }

    public static boolean handleCharTyped(AbstractContainerScreen<?> screen, CharacterEvent event) {
        if (isUnsupportedScreen(screen) || !InventoryConfig.INSTANCE.enableContainerSearch) {
            return false;
        }
        if (searchBox != null && searchBox.isFocused()) {
            return searchBox.charTyped(event);
        }
        return false;
    }

    private static boolean matchesKey(@Nullable KeyMapping mapping, KeyEvent event, int fallbackKey) {
        if (mapping != null) {
            return mapping.matches(event);
        }
        return fallbackKey != InputConstants.UNKNOWN.getValue() && event.key() == fallbackKey;
    }

    private static void syncCreativeInventoryIfNeeded(Minecraft mc, @Nullable AbstractContainerScreen<?> screen, LocalPlayer player) {
        if (screen instanceof CreativeModeInventoryScreen && mc.gameMode != null) {
            for (int i = 5; i < player.inventoryMenu.slots.size(); i++) {
                mc.gameMode.handleCreativeModeItemAdd(player.inventoryMenu.getSlot(i).getItem().copy(), i);
            }
        }
    }

    private static void executeAction(Minecraft mc, AbstractContainerScreen<?> screen, AbstractContainerMenu menu, ActionType action, boolean containerSection) {
        LocalPlayer player = mc.player;
        MultiPlayerGameMode gm = mc.gameMode;
        if (player == null || gm == null || !menu.getCarried().isEmpty()) {
            return;
        }
        AbstractContainerMenu actionMenu = (screen instanceof CreativeModeInventoryScreen) ? player.inventoryMenu : menu;
        Inventory playerInv = player.getInventory();
        Container topContainer = resolveTopContainer(screen, actionMenu, playerInv);
        boolean useTop = containerSection && topContainer != null;
        boolean includeHotbar = !useTop && shouldIncludeHotbarForAction(mc, action);
        List<Slot> targetSlots = new ArrayList<>();
        for (Slot s : actionMenu.slots) {
            if (!s.isActive() || s instanceof ResultSlot) continue;
            if (useTop) {
                if (s.container == topContainer) {
                    targetSlots.add(s);
                }
            } else if (isPlayerSlot(s, playerInv)) {
                if (!includeHotbar && isHotbarSlot(s, playerInv)) continue;
                if (isSlotLocked(s, playerInv)) continue;
                targetSlots.add(s);
            }
        }
        if (targetSlots.isEmpty()) {
            return;
        }
        switch (action) {
            case SORT_ASC -> performSort(gm, actionMenu, player, targetSlots, true);
            case SORT_DESC -> performSort(gm, actionMenu, player, targetSlots, false);
            case MOVE_MATCHING -> {
                if (topContainer == null) return;
                Set<Item> oppositeItems = new HashSet<>();
                for (Slot s : menu.slots) {
                    if (!s.isActive() || s instanceof ResultSlot || !s.hasItem()) continue;
                    if (useTop && isPlayerSlot(s, playerInv)) {
                        oppositeItems.add(s.getItem().getItem());
                    } else if (!useTop && s.container == topContainer) {
                        oppositeItems.add(s.getItem().getItem());
                    }
                }
                SlotLockingHandler.UnlockedCapacityTracker tracker = useTop
                        ? SlotLockingHandler.createUnlockedCapacityTracker(menu, playerInv)
                        : null;
                for (Slot s : targetSlots) {
                    if (s.hasItem() && oppositeItems.contains(s.getItem().getItem())
                            && (tracker == null || tracker.tryReserve(s.getItem()))) {
                        gm.handleContainerInput(menu.containerId, s.index, 0, ContainerInput.QUICK_MOVE, player);
                    }
                }
            }
            case MOVE_ALL -> {
                if (topContainer == null) return;
                SlotLockingHandler.UnlockedCapacityTracker tracker = useTop
                        ? SlotLockingHandler.createUnlockedCapacityTracker(menu, playerInv)
                        : null;
                for (Slot s : targetSlots) {
                    if (s.hasItem() && (tracker == null || tracker.tryReserve(s.getItem()))) {
                        gm.handleContainerInput(menu.containerId, s.index, 0, ContainerInput.QUICK_MOVE, player);
                    }
                }
            }
            case DROP_ALL -> {
                for (Slot s : targetSlots) {
                    if (s.hasItem()) {
                        gm.handleContainerInput(menu.containerId, s.index, 1, ContainerInput.THROW, player);
                    }
                }
            }
        }
        syncCreativeInventoryIfNeeded(mc, screen, player);
    }

    private static void performSort(MultiPlayerGameMode gm, AbstractContainerMenu menu, LocalPlayer player, List<Slot> slots, boolean ascending) {
        slots.sort(Comparator.comparingInt(Slot::getContainerSlot));
        // Phase 1: Merge partial matching stacks in-place
        for (int i = 0; i < slots.size(); i++) {
            Slot dst = slots.get(i);
            ItemStack dstStack = dst.getItem();
            if (dstStack.isEmpty() || dstStack.getCount() >= dstStack.getMaxStackSize()) continue;
            for (int j = i + 1; j < slots.size(); j++) {
                Slot src = slots.get(j);
                ItemStack srcStack = src.getItem();
                if (srcStack.isEmpty()) continue;
                if (ItemStack.isSameItemSameComponents(dstStack, srcStack)) {
                    moveSlotContents(gm, menu, player, slots, src, dst);
                    dstStack = dst.getItem();
                    if (dstStack.getCount() >= dstStack.getMaxStackSize()) break;
                }
            }
        }
        // Phase 2: Rank non-empty slot indices by sorted ItemStack order
        final Comparator<ItemStack> finalCmp = createItemComparator(ascending);

        List<Integer> nonEmptyPositions = new ArrayList<>();
        for (int i = 0; i < slots.size(); i++) {
            if (slots.get(i).hasItem()) {
                nonEmptyPositions.add(i);
            }
        }
        nonEmptyPositions.sort((a, b) -> finalCmp.compare(slots.get(a).getItem(), slots.get(b).getItem()));

        // desiredSourcePos[targetPos] = original position in `slots` whose item belongs at `targetPos` (-1 = empty)
        int n = slots.size();
        int[] desiredSourcePos = new int[n];
        java.util.Arrays.fill(desiredSourcePos, -1);
        for (int targetPos = 0; targetPos < nonEmptyPositions.size(); targetPos++) {
            desiredSourcePos[targetPos] = nonEmptyPositions.get(targetPos);
        }

        // currentSourceAt[pos] = which original slot's item is currently sitting at `pos`
        int[] currentSourceAt = new int[n];
        int[] posOfSource = new int[n];
        for (int i = 0; i < n; i++) {
            currentSourceAt[i] = slots.get(i).hasItem() ? i : -1;
            posOfSource[i] = i;
        }

        // Phase 3: Swap slots into exact target positions using live index tracking
        for (int targetPos = 0; targetPos < n; targetPos++) {
            int neededSource = desiredSourcePos[targetPos];
            int currentSource = currentSourceAt[targetPos];
            if (neededSource == currentSource) {
                continue;
            }
            if (neededSource < 0) {
                continue;
            }
            int fromPos = posOfSource[neededSource];
            if (fromPos == targetPos) {
                continue;
            }
            moveSlotContents(gm, menu, player, slots, slots.get(fromPos), slots.get(targetPos));

            // Update live tracking arrays after swapping fromPos <-> targetPos
            currentSourceAt[targetPos] = neededSource;
            posOfSource[neededSource] = targetPos;
            currentSourceAt[fromPos] = currentSource;
            if (currentSource >= 0) {
                posOfSource[currentSource] = fromPos;
            }
        }
    }

    private static Comparator<ItemStack> createItemComparator(boolean ascending) {
        Comparator<ItemStack> nameAndId = Comparator
                .comparing((ItemStack s) -> s.getHoverName().getString(), String.CASE_INSENSITIVE_ORDER)
                .thenComparing(s -> BuiltInRegistries.ITEM.getKey(s.getItem()).toString());
        if (!ascending) {
            nameAndId = nameAndId.reversed();
        }
        return nameAndId
                .thenComparingInt(s -> -s.getCount())
                .thenComparingInt(ItemStack::getDamageValue)
                .thenComparingInt(s -> s.getComponents().hashCode());
    }

    private static void moveSlotContents(MultiPlayerGameMode gm, AbstractContainerMenu menu, LocalPlayer player, List<Slot> sectionSlots, Slot fromSlot, Slot toSlot) {
        boolean involvesBundle = fromSlot.hasItem() && toSlot.hasItem()
                && (fromSlot.getItem().getItem() instanceof BundleItem
                || toSlot.getItem().getItem() instanceof BundleItem);
        if (involvesBundle) {
            Slot tempEmpty = null;
            for (Slot s : sectionSlots) {
                if (!s.hasItem() && s != fromSlot && s != toSlot) {
                    tempEmpty = s;
                    break;
                }
            }
            if (tempEmpty == null) {
                for (Slot s : menu.slots) {
                    if (s.isActive() && !s.hasItem() && s.container == player.getInventory() && s.getContainerSlot() >= 0 && s.getContainerSlot() < 36) {
                        tempEmpty = s;
                        break;
                    }
                }
            }
            if (tempEmpty != null) {
                // 3-way swap via empty slot so a Bundle and another item never click onto each other
                gm.handleContainerInput(menu.containerId, toSlot.index, 0, ContainerInput.PICKUP, player);
                gm.handleContainerInput(menu.containerId, tempEmpty.index, 0, ContainerInput.PICKUP, player);
                gm.handleContainerInput(menu.containerId, fromSlot.index, 0, ContainerInput.PICKUP, player);
                gm.handleContainerInput(menu.containerId, toSlot.index, 0, ContainerInput.PICKUP, player);
                gm.handleContainerInput(menu.containerId, tempEmpty.index, 0, ContainerInput.PICKUP, player);
                gm.handleContainerInput(menu.containerId, fromSlot.index, 0, ContainerInput.PICKUP, player);
                return;
            }
        }
        SlotLockingHandler.swapMenuSlots(gm, menu, player, fromSlot.index, toSlot.index);
    }

    private static boolean matchesSearchQuery(Minecraft mc, LocalPlayer player, ItemStack stack, String rawQuery) {
        String[] terms = rawQuery.split(",");
        for (String rawTerm : terms) {
            String term = rawTerm.trim().toLowerCase(Locale.ROOT);
            if (term.isEmpty()) continue;
            if (term.startsWith("#")) {
                String tagStr = term.substring(1);
                Identifier tagId = Identifier.tryParse(tagStr.contains(":") ? tagStr : "minecraft:" + tagStr);
                if (tagId != null) {
                    TagKey<Item> tagKey = TagKey.create(Registries.ITEM, tagId);
                    if (stack.is(tagKey)) {
                        return true;
                    }
                }
                continue;
            }
            if (stack.getHoverName().getString().toLowerCase(Locale.ROOT).contains(term)) {
                return true;
            }
            for (Component line : stack.getTooltipLines(Item.TooltipContext.of(mc.level), player, TooltipFlag.NORMAL)) {
                if (line.getString().toLowerCase(Locale.ROOT).contains(term)) {
                    return true;
                }
            }
        }
        return false;
    }

    private enum ActionType {
        SORT_ASC,
        SORT_DESC,
        MOVE_MATCHING,
        MOVE_ALL,
        DROP_ALL
    }

    private record ActionButtonRect(
            int x,
            int y,
            int w,
            int h,
            String tooltip,
            ActionType action,
            boolean isContainerSection,
            boolean enabled
    ) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < (x + w) && my >= y && my < (y + h);
        }
    }
}
