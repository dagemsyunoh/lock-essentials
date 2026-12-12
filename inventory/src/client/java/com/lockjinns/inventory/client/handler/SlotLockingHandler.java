package com.lockjinns.inventory.client.handler;

import com.lockjinns.core.event.PickupSuppressionBridge;
import com.lockjinns.inventory.client.LockInventoryClient;
import com.lockjinns.inventory.client.config.InventoryConfig;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class SlotLockingHandler {
    private static final Identifier SPRITE_LOCKED_SLOT = Identifier.fromNamespaceAndPath("lock-inventory", "container/locked_slot");
    private static final Identifier TEX_LOCK_ATLAS = Identifier.fromNamespaceAndPath("lock-inventory", "textures/gui/sprites/overlay.png");

    // 4 padlock styles from overlay.png (8x10 crops, rendered at 4x5 in top-right corner)
    private static final float[] ICON_U = {56.0f, 56.0f, 56.0f, 56.0f};
    private static final float[] ICON_V = {150.0f, 114.0f, 126.0f, 138.0f};

    private static final Set<Integer> DRAGGED_SLOTS = new HashSet<>();
    private static boolean configOverlayToggled = false;
    private static boolean isDraggingLock = false;
    private static boolean dragTargetLockState = true;
    private static boolean carriedFromLockedSlot = false;

    private SlotLockingHandler() {
    }

    public static void onScreenOpened() {
        DRAGGED_SLOTS.clear();
        isDraggingLock = false;
        carriedFromLockedSlot = false;
        if (!InventoryConfig.INSTANCE.lockSlotToggleMode) {
            configOverlayToggled = false;
        }
    }

    private static int resolvePlayerContainerSlot(Slot slot, Inventory playerInv) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() instanceof CreativeModeInventoryScreen creative) {
            int idx = slot.getContainerSlot();
            if (creative.isInventoryOpen()) {
                if (slot.y > 90 && slot.x >= 9 && slot.x <= 153) {
                    return (slot.x - 9) / 18;
                }
                if (slot.y >= 54 && slot.y <= 90 && idx >= 9 && idx < 36) {
                    return idx;
                }
            } else {
                if (idx >= 0 && idx < 9 && slot.index >= 45 && slot.index <= 53) {
                    return idx;
                }
            }
            return -1;
        }
        if (slot.container == playerInv) {
            int idx = slot.getContainerSlot();
            return (idx >= 0 && idx < 36) ? idx : -1;
        }
        return -1;
    }

    public static boolean isPlayerSlot(Slot slot, Inventory playerInv) {
        return resolvePlayerContainerSlot(slot, playerInv) >= 0;
    }

    public static boolean isSlotLocked(Slot slot, Inventory playerInv) {
        if (!InventoryConfig.INSTANCE.enableSlotLocking) {
            return false;
        }
        int invSlot = resolvePlayerContainerSlot(slot, playerInv);
        return invSlot >= 0 && InventoryConfig.INSTANCE.lockedPlayerSlots.contains(invSlot);
    }

    public static boolean isPlayerInventorySlotLocked(int containerSlot) {
        return InventoryConfig.INSTANCE.enableSlotLocking
                && containerSlot >= 0
                && containerSlot < 36
                && InventoryConfig.INSTANCE.lockedPlayerSlots.contains(containerSlot);
    }

    public static boolean isLockModifierDown(Minecraft mc) {
        KeyMapping mapping = LockInventoryClient.lockSlotModifierKey;
        if (mapping != null && !mapping.isUnbound()) {
            InputConstants.Key key = InputConstants.getKey(mapping.saveString());
            if (key.getType() == InputConstants.Type.KEYBOARD) {
                return InputConstants.isKeyDown(key.getValue());
            }
        }
        return mc.hasAltDown();
    }

    public static boolean isLockConfigActive(Minecraft mc) {
        InventoryConfig cfg = InventoryConfig.INSTANCE;
        if (!cfg.enableSlotLocking) {
            return false;
        }
        return cfg.lockSlotToggleMode ? configOverlayToggled : isLockModifierDown(mc);
    }

    public static void renderSlotBackgrounds(
            GuiGraphicsExtractor graphics,
            AbstractContainerMenu menu,
            @Nullable Slot hoveredSlot,
            int leftPos,
            int topPos
    ) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        InventoryConfig cfg = InventoryConfig.INSTANCE;
        if (player == null || !cfg.enableSlotLocking || !cfg.showLockedSlotsBackground) {
            return;
        }
        Inventory playerInv = player.getInventory();
        boolean configActive = isLockConfigActive(mc);
        if (!configActive && !cfg.alwaysShowLockedSlotBackground) {
            return;
        }

        for (Slot slot : menu.slots) {
            if (!slot.isActive() || !isPlayerSlot(slot, playerInv)) continue;
            boolean locked = isSlotLocked(slot, playerInv);
            boolean hoverPreview = configActive && slot == hoveredSlot;
            if (locked || hoverPreview) {
                int sx = leftPos + slot.x;
                int sy = topPos + slot.y;
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SPRITE_LOCKED_SLOT, sx, sy, 16, 16);
                if (cfg.lockedSlotBgColor != 0x55FF3B3B) {
                    graphics.fill(sx, sy, sx + 16, sy + 16, cfg.lockedSlotBgColor);
                }
            }
        }
    }

    public static void renderSlotForegrounds(
            GuiGraphicsExtractor graphics,
            AbstractContainerMenu menu,
            int leftPos,
            int topPos
    ) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        InventoryConfig cfg = InventoryConfig.INSTANCE;
        if (player == null || !cfg.enableSlotLocking || !cfg.showLockedSlotsForeground) {
            return;
        }
        Inventory playerInv = player.getInventory();
        int style = Math.clamp(cfg.lockedSlotIconStyle, 0, ICON_U.length - 1);
        float u = ICON_U[style];
        float v = ICON_V[style];

        for (Slot slot : menu.slots) {
            if (!slot.isActive() || !isSlotLocked(slot, playerInv)) continue;
            int lockX = leftPos + slot.x + 12;
            int lockY = topPos + slot.y;
            graphics.blit(RenderPipelines.GUI_TEXTURED, TEX_LOCK_ATLAS, lockX, lockY, u, v, 4, 5, 8, 10, 256, 256);
        }
    }

    private static @Nullable LocalPlayer getLockingPlayer() {
        if (!InventoryConfig.INSTANCE.enableSlotLocking) {
            return null;
        }
        return Minecraft.getInstance().player;
    }

    public static boolean handleMouseClicked(AbstractContainerMenu menu, @Nullable Slot hoveredSlot, MouseButtonEvent event) {
        LocalPlayer player = getLockingPlayer();
        if (player == null) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        InventoryConfig cfg = InventoryConfig.INSTANCE;
        Inventory playerInv = player.getInventory();
        int button = event.button();

        DRAGGED_SLOTS.clear();
        isDraggingLock = false;

        if (hoveredSlot == null) {
            // Prevent tossing an item picked up from a locked slot outside the GUI
            return !menu.getCarried().isEmpty() && carriedFromLockedSlot;
        }
        if (!hoveredSlot.isActive()) {
            return false;
        }

        boolean configActive = isLockConfigActive(mc);

        // 1. Lock / Unlock toggle via Click + Drag when Lock Config is active
        if (configActive && button == InputConstants.MOUSE_BUTTON_LEFT && isPlayerSlot(hoveredSlot, playerInv)) {
            int invSlot = resolvePlayerContainerSlot(hoveredSlot, playerInv);
            boolean nowLocked = !cfg.lockedPlayerSlots.contains(invSlot);
            setSlotLockedState(invSlot, nowLocked, hoveredSlot.getItem());
            isDraggingLock = true;
            dragTargetLockState = nowLocked;
            DRAGGED_SLOTS.add(hoveredSlot.index);
            return true;
        }

        // Block vanilla Shift + Click quick-move from a container into player inventory if only empty locked slots are free
        if (!isPlayerSlot(hoveredSlot, playerInv) && hoveredSlot.hasItem() && mc.hasShiftDown()
                && !canAcceptItemIntoUnlockedPlayerSlots(menu, playerInv, hoveredSlot.getItem())) {
            return true;
        }

        // 2. User Interaction & Quick-Move Protection on Locked Slots
        if (isPlayerSlot(hoveredSlot, playerInv) && isSlotLocked(hoveredSlot, playerInv) && !isLockModifierDown(mc)) {
            if (cfg.lockSlotDisableUserInteraction) {
                return true;
            }
            if (cfg.lockSlotDisableQuickMoveAndThrow && mc.hasShiftDown()) {
                return true;
            }
            if (menu.getCarried().isEmpty() && hoveredSlot.hasItem()) {
                carriedFromLockedSlot = true;
            }
        } else if (!menu.getCarried().isEmpty() && !hoveredSlot.hasItem()) {
            carriedFromLockedSlot = false;
        }

        // Update memorized template whenever a locked slot is manually filled or emptied
        if (isPlayerSlot(hoveredSlot, playerInv) && isSlotLocked(hoveredSlot, playerInv) && !configActive) {
            int invSlot = resolvePlayerContainerSlot(hoveredSlot, playerInv);
            if (!menu.getCarried().isEmpty()) {
                setSlotLockedState(invSlot, true, menu.getCarried());
            } else if (hoveredSlot.hasItem() && button == InputConstants.MOUSE_BUTTON_LEFT) {
                setSlotLockedState(invSlot, true, ItemStack.EMPTY);
            }
        }

        return false;
    }

    public static boolean handleMouseDragged(@Nullable Slot hoveredSlot) {
        if (!isDraggingLock || hoveredSlot == null || !hoveredSlot.isActive()) {
            return false;
        }
        if (DRAGGED_SLOTS.contains(hoveredSlot.index)) {
            return true;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !isLockConfigActive(mc)) {
            return false;
        }
        Inventory playerInv = player.getInventory();
        DRAGGED_SLOTS.add(hoveredSlot.index);
        if (isPlayerSlot(hoveredSlot, playerInv)) {
            setSlotLockedState(resolvePlayerContainerSlot(hoveredSlot, playerInv), dragTargetLockState, hoveredSlot.getItem());
            return true;
        }
        return false;
    }

    public static void handleMouseReleased() {
        isDraggingLock = false;
        DRAGGED_SLOTS.clear();
    }

    public static boolean handleKeyPressed(@Nullable Slot hoveredSlot, KeyEvent event) {
        LocalPlayer player = getLockingPlayer();
        if (player == null) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        InventoryConfig cfg = InventoryConfig.INSTANCE;
        Inventory playerInv = player.getInventory();
        // Toggle mode keybind when lockSlotToggleMode is enabled
        if (cfg.lockSlotToggleMode && LockInventoryClient.lockSlotModifierKey != null && LockInventoryClient.lockSlotModifierKey.matches(event)) {
            configOverlayToggled = !configOverlayToggled;
            return true;
        }
        // Prevent Q / Ctrl+Q drop on locked slots
        return cfg.lockSlotDisableQuickMoveAndThrow && mc.options.keyDrop.matches(event)
                && hoveredSlot != null && isSlotLocked(hoveredSlot, playerInv);
    }

    // ==========================================
    // Empty Locked Slot Protection & Template Matching
    // ==========================================
    private static InventoryConfig.LockedSlotTemplate createTemplate(ItemStack stack) {
        String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        String enchants = "";
        if (stack.isDamageableItem() || stack.has(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS)) {
            var e1 = stack.get(net.minecraft.core.component.DataComponents.ENCHANTMENTS);
            var e2 = stack.get(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS);
            enchants = e1 + "|" + e2;
        }
        return new InventoryConfig.LockedSlotTemplate(id, enchants);
    }

    private static boolean isContainerRemainderOf(ItemStack incoming, String templateItemId) {
        if (incoming.is(net.minecraft.world.item.Items.BUCKET)) {
            return templateItemId.endsWith("_bucket") || templateItemId.equals("minecraft:bucket");
        }
        if (incoming.is(net.minecraft.world.item.Items.GLASS_BOTTLE)) {
            return templateItemId.equals("minecraft:potion")
                    || templateItemId.equals("minecraft:honey_bottle")
                    || templateItemId.equals("minecraft:dragon_breath")
                    || templateItemId.equals("minecraft:experience_bottle")
                    || templateItemId.equals("minecraft:glass_bottle");
        }
        if (incoming.is(net.minecraft.world.item.Items.BOWL)) {
            return templateItemId.endsWith("_stew")
                    || templateItemId.equals("minecraft:mushroom_stew")
                    || templateItemId.equals("minecraft:beetroot_soup")
                    || templateItemId.equals("minecraft:suspicious_stew")
                    || templateItemId.equals("minecraft:rabbit_stew")
                    || templateItemId.equals("minecraft:bowl");
        }
        return false;
    }

    private static boolean matchesTemplate(ItemStack stack, @Nullable InventoryConfig.LockedSlotTemplate tpl) {
        if (stack.isEmpty() || tpl == null || tpl.itemId == null || tpl.itemId.isEmpty()) {
            return false;
        }
        if (isContainerRemainderOf(stack, tpl.itemId)) {
            return true;
        }
        InventoryConfig.LockedSlotTemplate incoming = createTemplate(stack);
        if (!tpl.itemId.equals(incoming.itemId)) {
            return false;
        }
        if (stack.isDamageableItem() || stack.has(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS)) {
            return tpl.enchantSignature != null && tpl.enchantSignature.equals(incoming.enchantSignature);
        }
        return true;
    }

    public static boolean interceptEmptyLockedSlotPacket(int containerId, int menuSlotIndex, ItemStack incomingStack) {
        InventoryConfig cfg = InventoryConfig.INSTANCE;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        MultiPlayerGameMode gm = mc.gameMode;
        if (!cfg.enableSlotLocking || cfg.lockSlotAllowPickupIntoEmpty || player == null || gm == null || cfg.lockedPlayerSlots.isEmpty()) {
            return false;
        }
        AbstractContainerMenu menu = player.containerMenu;
        if (incomingStack.isEmpty() || containerId != menu.containerId || !menu.getCarried().isEmpty()) {
            return false;
        }
        if (menuSlotIndex < 0 || menuSlotIndex >= menu.slots.size()) {
            return false;
        }
        Slot menuSlot = menu.slots.get(menuSlotIndex);
        Inventory inv = player.getInventory();
        if (menuSlot.container != inv) {
            return false;
        }
        int invSlot = menuSlot.getContainerSlot();
        if (!cfg.lockedPlayerSlots.contains(invSlot) || !cfg.emptyLockedPlayerSlots.contains(invSlot)) {
            return false;
        }
        if (matchesTemplate(incomingStack, cfg.lockedSlotTemplates.get(invSlot))) {
            cfg.emptyLockedPlayerSlots.remove(invSlot);
            InventoryConfig.save();
            return false;
        }
        Slot unlockedTarget = findAvailableUnlockedSlot(menu, inv, incomingStack);
        if (unlockedTarget != null) {
            menuSlot.set(incomingStack);
            swapMenuSlots(gm, menu, player, menuSlot.index, unlockedTarget.index);
            return true;
        }
        PickupSuppressionBridge.suppressPickup(incomingStack);
        menuSlot.set(incomingStack);
        gm.handleContainerInput(menu.containerId, menuSlot.index, 1, ContainerInput.THROW, player);
        return true;
    }

    public static void enforceEmptyLockedSlots(@Nullable LocalPlayer player) {
        InventoryConfig cfg = InventoryConfig.INSTANCE;
        Minecraft mc = Minecraft.getInstance();
        MultiPlayerGameMode gm = mc.gameMode;
        if (!cfg.enableSlotLocking || cfg.lockSlotAllowPickupIntoEmpty || player == null || gm == null || cfg.lockedPlayerSlots.isEmpty()) {
            return;
        }
        AbstractContainerMenu menu = player.containerMenu;
        if (!menu.getCarried().isEmpty()) {
            return;
        }
        Inventory inv = player.getInventory();
        for (int lockedIdx : cfg.lockedPlayerSlots) {
            if (lockedIdx < 0 || lockedIdx >= 36) continue;
            ItemStack inLocked = inv.getItem(lockedIdx);
            if (inLocked.isEmpty()) {
                continue;
            }
            if (!cfg.emptyLockedPlayerSlots.contains(lockedIdx)) {
                continue;
            }
            if (matchesTemplate(inLocked, cfg.lockedSlotTemplates.get(lockedIdx))) {
                cfg.emptyLockedPlayerSlots.remove(lockedIdx);
                InventoryConfig.save();
                continue;
            }
            Slot lockedMenuSlot = null;
            for (Slot s : menu.slots) {
                if (s.isActive() && s.container == inv && s.getContainerSlot() == lockedIdx) {
                    lockedMenuSlot = s;
                    break;
                }
            }
            if (lockedMenuSlot == null) continue;
            Slot unlockedTarget = findAvailableUnlockedSlot(menu, inv, inLocked);
            if (unlockedTarget != null) {
                swapMenuSlots(gm, menu, player, lockedMenuSlot.index, unlockedTarget.index);
                return;
            }
            PickupSuppressionBridge.suppressPickup(inLocked);
            gm.handleContainerInput(menu.containerId, lockedMenuSlot.index, 1, ContainerInput.THROW, player);
            return;
        }
    }

    public static boolean canAcceptItemIntoUnlockedPlayerSlots(AbstractContainerMenu menu, Inventory inv, ItemStack stack) {
        InventoryConfig cfg = InventoryConfig.INSTANCE;
        if (!cfg.enableSlotLocking || cfg.lockSlotAllowPickupIntoEmpty || cfg.lockedPlayerSlots.isEmpty() || stack.isEmpty()) {
            return true;
        }
        return createUnlockedCapacityTracker(menu, inv).tryReserve(stack);
    }

    public static UnlockedCapacityTracker createUnlockedCapacityTracker(AbstractContainerMenu menu, Inventory inv) {
        return new UnlockedCapacityTracker(menu, inv);
    }

    private static @Nullable Slot findAvailableUnlockedSlot(AbstractContainerMenu menu, Inventory inv, ItemStack stack) {
        InventoryConfig cfg = InventoryConfig.INSTANCE;
        Slot firstEmpty = null;
        for (Slot s : menu.slots) {
            if (!s.isActive() || s.container != inv) continue;
            int cSlot = s.getContainerSlot();
            if (cSlot < 0 || cSlot >= 36 || cfg.lockedPlayerSlots.contains(cSlot)) continue;
            ItemStack existing = s.getItem();
            if (existing.isEmpty()) {
                if (firstEmpty == null) {
                    firstEmpty = s;
                }
            } else if (existing.getCount() < existing.getMaxStackSize() && ItemStack.isSameItemSameComponents(existing, stack)) {
                return s;
            }
        }
        return firstEmpty;
    }

    static void swapMenuSlots(MultiPlayerGameMode gm, AbstractContainerMenu menu, LocalPlayer player, int fromIndex, int toIndex) {
        int cid = menu.containerId;
        gm.handleContainerInput(cid, fromIndex, 0, ContainerInput.PICKUP, player);
        gm.handleContainerInput(cid, toIndex, 0, ContainerInput.PICKUP, player);
        if (!menu.getCarried().isEmpty()) {
            gm.handleContainerInput(cid, fromIndex, 0, ContainerInput.PICKUP, player);
        }
    }

    public static void cycleLockedRing(List<Integer> ring) {
        InventoryConfig cfg = InventoryConfig.INSTANCE;
        int size = ring.size();
        if (!cfg.enableSlotLocking || cfg.lockedPlayerSlots.isEmpty() || size < 2) {
            return;
        }
        boolean[] wasLocked = new boolean[size];
        boolean[] wasEmptyLocked = new boolean[size];
        InventoryConfig.LockedSlotTemplate[] wasTemplate = new InventoryConfig.LockedSlotTemplate[size];
        for (int i = 0; i < size; i++) {
            int slot = ring.get(i);
            wasLocked[i] = cfg.lockedPlayerSlots.contains(slot);
            wasEmptyLocked[i] = cfg.emptyLockedPlayerSlots.contains(slot);
            wasTemplate[i] = cfg.lockedSlotTemplates.get(slot);
        }
        boolean changed = false;
        for (int i = 0; i < size; i++) {
            int dstSlot = ring.get(i);
            int srcIdx = (i - 1 + size) % size;
            boolean lockChanged = setFlag(cfg.lockedPlayerSlots, dstSlot, wasLocked[srcIdx]);
            boolean emptyChanged = setFlag(cfg.emptyLockedPlayerSlots, dstSlot, wasEmptyLocked[srcIdx]);
            if (wasTemplate[srcIdx] != null) {
                cfg.lockedSlotTemplates.put(dstSlot, wasTemplate[srcIdx]);
            } else {
                cfg.lockedSlotTemplates.remove(dstSlot);
            }
            if (lockChanged || emptyChanged) {
                changed = true;
            }
        }
        if (changed) {
            InventoryConfig.save();
        }
    }

    private static boolean setFlag(Set<Integer> set, int slot, boolean active) {
        return active ? set.add(slot) : set.remove(slot);
    }

    private static void setSlotLockedState(int invSlot, boolean locked, ItemStack currentStack) {
        InventoryConfig cfg = InventoryConfig.INSTANCE;
        setFlag(cfg.lockedPlayerSlots, invSlot, locked);
        if (locked) {
            if (currentStack.isEmpty()) {
                cfg.emptyLockedPlayerSlots.add(invSlot);
                cfg.lockedSlotTemplates.remove(invSlot);
            } else {
                cfg.emptyLockedPlayerSlots.remove(invSlot);
                cfg.lockedSlotTemplates.put(invSlot, createTemplate(currentStack));
            }
        } else {
            cfg.emptyLockedPlayerSlots.remove(invSlot);
            cfg.lockedSlotTemplates.remove(invSlot);
        }
        InventoryConfig.save();
    }

    public static final class UnlockedCapacityTracker {
        private final boolean bypass;
        private final List<ItemStack> simulatedSlots = new ArrayList<>(36);

        private UnlockedCapacityTracker(AbstractContainerMenu menu, Inventory inv) {
            InventoryConfig cfg = InventoryConfig.INSTANCE;
            this.bypass = !cfg.enableSlotLocking || cfg.lockSlotAllowPickupIntoEmpty || cfg.lockedPlayerSlots.isEmpty();
            if (!this.bypass) {
                for (Slot s : menu.slots) {
                    if (!s.isActive() || s.container != inv) continue;
                    int cSlot = s.getContainerSlot();
                    if (cSlot < 0 || cSlot >= 36 || cfg.lockedPlayerSlots.contains(cSlot)) continue;
                    simulatedSlots.add(s.getItem().copy());
                }
            }
        }

        public boolean tryReserve(ItemStack incoming) {
            if (bypass || incoming.isEmpty()) {
                return true;
            }
            int remaining = incoming.getCount();
            int maxStack = incoming.getMaxStackSize();
            // 1. Fill existing partial stacks first (matching vanilla quickMoveStack order)
            for (ItemStack existing : simulatedSlots) {
                if (!existing.isEmpty() && existing.getCount() < maxStack && ItemStack.isSameItemSameComponents(existing, incoming)) {
                    int space = maxStack - existing.getCount();
                    int take = Math.min(space, remaining);
                    existing.grow(take);
                    remaining -= take;
                    if (remaining <= 0) {
                        return true;
                    }
                }
            }
            // 2. Fill empty unlocked slots next
            for (int i = 0; i < simulatedSlots.size(); i++) {
                if (simulatedSlots.get(i).isEmpty()) {
                    int take = Math.min(maxStack, remaining);
                    simulatedSlots.set(i, incoming.copyWithCount(take));
                    remaining -= take;
                    if (remaining <= 0) {
                        return true;
                    }
                }
            }
            // Only allow if the entire stack fits without spilling any remainder into an empty locked slot
            return false;
        }
    }
}