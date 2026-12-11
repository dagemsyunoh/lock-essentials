package com.lockjinns.inventory.client.render;

import com.lockjinns.core.render.ItemTooltipRenderer;
import com.lockjinns.core.render.RenderUtils;
import com.lockjinns.inventory.client.config.InventoryConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import org.apache.commons.lang3.math.Fraction;
import org.joml.Vector2ic;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

public final class ContainerTooltipRenderer {
    private static final boolean ITEM_INTERACTIONS_LOADED = isBundleContainerInteractionModLoaded();

    private static boolean isBundleContainerInteractionModLoaded() {
        var loader = net.fabricmc.loader.api.FabricLoader.getInstance();
        for (String modId : new String[]{
                "iteminteractions",
                "easyshulkerboxes",
                "shulkerboxtooltip",
                "packedup",
                "enderpack",
                "inmis"
        }) {
            if (loader.isModLoaded(modId)) {
                return true;
            }
        }
        return false;
    }
    private static final NonNullList<ItemStack> CACHED_ENDER_CHEST = NonNullList.withSize(27, ItemStack.EMPTY);
    private static final Pattern BUNDLE_RATIO_LINE = Pattern.compile("^\\d+/\\d+\\s*\\(\\d+(?:\\.\\d+)?%\\)$");
    private static int trackedSlotIndex = -1;
    private static int trackedSelectionStep = -1;
    private static String loadedEnderCacheContext = "";

    private static Optional<ExtractedContainer> applyItemInteractionsSelection(ItemStack stack, ExtractedContainer base) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return Optional.of(base);
        }
        try {
            Class<?> holderCls = Class.forName("fuzs.iteminteractions.common.api.v2.world.item.storage.ItemStorageHolder");
            Object holder = holderCls.getMethod("ofItem", ItemStack.class).invoke(null, stack);
            if (holder == null) {
                return Optional.of(base);
            }
            Object storage = holderCls.getMethod("storage").invoke(holder);
            if (storage == null) {
                return Optional.of(base);
            }
            java.lang.reflect.Method getSelectedItem = storage.getClass().getMethod("getSelectedItem", ItemStack.class, net.minecraft.world.entity.player.Player.class);
            int rawIdx = (int) getSelectedItem.invoke(storage, stack, mc.player);

            java.lang.reflect.Method getItemContainer = holderCls.getMethod("getItemContainer", ItemStack.class, net.minecraft.world.entity.player.Player.class);
            Object containerObj = getItemContainer.invoke(holder, stack, mc.player);
            if (!(containerObj instanceof Container nativeContainer)) {
                return Optional.of(base);
            }

            if (rawIdx < 0 || rawIdx >= nativeContainer.getContainerSize() || nativeContainer.getItem(rawIdx).isEmpty()) {
                return Optional.of(base);
            }

            ItemStack chosen = nativeContainer.getItem(rawIdx);
            if (chosen.isEmpty()) {
                return Optional.of(base);
            }

            List<ItemStack> display = base.stacks();
            // 1. Direct slot match when full 27-slot layout is shown
            if (rawIdx < display.size()
                    && ItemStack.isSameItemSameComponents(display.get(rawIdx), chosen)
                    && display.get(rawIdx).getCount() == chosen.getCount()) {
                return Optional.of(new ExtractedContainer(display, base.totalSlots(), base.cols(), base.isBundle(), base.fillRatio(), base.frameColor(), rawIdx, chosen));
            }

            // 2. Match exact nth occurrence when empty slots are hidden
            int targetOccurrence = 0;
            for (int i = 0; i < rawIdx; i++) {
                ItemStack prev = nativeContainer.getItem(i);
                if (!prev.isEmpty() && ItemStack.isSameItemSameComponents(prev, chosen) && prev.getCount() == chosen.getCount()) {
                    targetOccurrence++;
                }
            }
            int seen = 0;
            for (int i = 0; i < display.size(); i++) {
                ItemStack s = display.get(i);
                if (!s.isEmpty() && ItemStack.isSameItemSameComponents(s, chosen) && s.getCount() == chosen.getCount()) {
                    if (seen == targetOccurrence) {
                        return Optional.of(new ExtractedContainer(display, base.totalSlots(), base.cols(), base.isBundle(), base.fillRatio(), base.frameColor(), i, s));
                    }
                    seen++;
                }
            }
        } catch (Throwable ignored) {
        }
        return Optional.of(base);
    }

    private ContainerTooltipRenderer() {
    }

    private static String resolveEnderCacheContextKey(Minecraft mc) {
        String playerUuid = mc.player != null ? mc.player.getStringUUID() : "unknown";
        if (mc.getCurrentServer() != null) {
            String ip = mc.getCurrentServer().ip.replaceAll("[^a-zA-Z0-9._-]", "_");
            return "mp_" + ip + "_" + playerUuid;
        }
        if (mc.hasSingleplayerServer() && mc.getSingleplayerServer() != null) {
            String worldName = mc.getSingleplayerServer().getWorldData().getLevelName().replaceAll("[^a-zA-Z0-9._-]", "_");
            return "sp_" + worldName + "_" + playerUuid;
        }
        return "default_" + playerUuid;
    }

    private static java.nio.file.Path getEnderCachePath(String contextKey) {
        return net.fabricmc.loader.api.FabricLoader.getInstance()
                .getConfigDir()
                .resolve("lock-inventory-enderchest")
                .resolve(contextKey + ".nbt");
    }

    private static void ensureEnderCacheLoaded(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            return;
        }
        String ctxKey = resolveEnderCacheContextKey(mc);
        if (ctxKey.equals(loadedEnderCacheContext)) {
            return;
        }
        loadedEnderCacheContext = ctxKey;
        for (int i = 0; i < 27; i++) {
            CACHED_ENDER_CHEST.set(i, ItemStack.EMPTY);
        }

        java.nio.file.Path path = getEnderCachePath(ctxKey);
        if (!java.nio.file.Files.exists(path)) {
            return;
        }
        try {
            CompoundTag root = net.minecraft.nbt.NbtIo.readCompressed(path, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
            var listOpt = root.getList("Slots");
            if (listOpt.isEmpty()) {
                return;
            }
            ListTag list = listOpt.get();
            var ops = mc.level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
            for (int i = 0; i < list.size(); i++) {
                var entryOpt = list.getCompound(i);
                if (entryOpt.isEmpty()) continue;
                CompoundTag entry = entryOpt.get();
                int slot = entry.getInt("Slot").orElse(-1);
                if (slot < 0 || slot >= 27) continue;
                var stackTagOpt = entry.getCompound("Item");
                if (stackTagOpt.isEmpty()) continue;
                ItemStack decoded = ItemStack.CODEC.parse(ops, stackTagOpt.get()).result().orElse(ItemStack.EMPTY);
                CACHED_ENDER_CHEST.set(slot, decoded);
            }
        } catch (Exception ignored) {
        }
    }

    private static void saveEnderChestCache(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            return;
        }
        String ctxKey = resolveEnderCacheContextKey(mc);
        loadedEnderCacheContext = ctxKey;
        try {
            CompoundTag root = new CompoundTag();
            ListTag list = new ListTag();
            var ops = mc.level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
            for (int i = 0; i < 27; i++) {
                ItemStack stack = CACHED_ENDER_CHEST.get(i);
                if (stack.isEmpty()) continue;
                var encodedOpt = ItemStack.CODEC.encodeStart(ops, stack).result();
                if (encodedOpt.isPresent() && encodedOpt.get() instanceof CompoundTag itemTag) {
                    CompoundTag entry = new CompoundTag();
                    entry.putInt("Slot", i);
                    entry.put("Item", itemTag);
                    list.add(entry);
                }
            }
            root.put("Slots", list);
            java.nio.file.Path path = getEnderCachePath(ctxKey);
            java.nio.file.Files.createDirectories(path.getParent());
            net.minecraft.nbt.NbtIo.writeCompressed(root, path);
        } catch (Exception ignored) {
        }
    }

    public static void updateEnderChestCache(Container container) {
        Minecraft mc = Minecraft.getInstance();
        ensureEnderCacheLoaded(mc);

        int limit = Math.min(27, container.getContainerSize());
        boolean changed = false;
        for (int i = 0; i < 27; i++) {
            ItemStack next = i < limit ? container.getItem(i) : ItemStack.EMPTY;
            ItemStack prev = CACHED_ENDER_CHEST.get(i);
            if (!ItemStack.matches(prev, next)) {
                CACHED_ENDER_CHEST.set(i, next.copy());
                changed = true;
            }
        }
        if (changed) {
            saveEnderChestCache(mc);
        }
    }

    private static List<ItemStack> resolveEnderChestSlots(Minecraft mc) {
        ensureEnderCacheLoaded(mc);
        if (mc.player != null) {
            Container enderInv = mc.player.getEnderChestInventory();
            int size = enderInv.getContainerSize();
            boolean hasLiveItems = false;
            List<ItemStack> live = new ArrayList<>(size);
            for (int i = 0; i < size; i++) {
                ItemStack s = enderInv.getItem(i);
                live.add(s);
                if (!s.isEmpty()) {
                    hasLiveItems = true;
                }
            }
            if (hasLiveItems) {
                updateEnderChestCache(enderInv);
                return live;
            }
        }
        return new ArrayList<>(CACHED_ENDER_CHEST);
    }

    public static void resetContainerSelection() {
        trackedSlotIndex = -1;
        trackedSelectionStep = -1;
    }

    public static boolean handleContainerScroll(@Nullable Slot hoveredSlot, double verticalDelta) {
        if (hoveredSlot == null || !hoveredSlot.hasItem() || verticalDelta == 0.0) {
            return false;
        }
        InventoryConfig cfg = InventoryConfig.INSTANCE;
        if (!cfg.containerPreviewEnabled) {
            return false;
        }

        ItemStack stack = hoveredSlot.getItem();
        // When Easy Shulker Boxes / iteminteractions is loaded, let iteminteractions handle non-Bundle scrolling natively
        BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        if (ITEM_INTERACTIONS_LOADED && (bundle == null || bundle.isEmpty())) {
            return false;
        }

        Optional<ExtractedContainer> previewOpt = extractContainerData(stack, false, -1);
        if (previewOpt.isEmpty()) {
            return false;
        }

        ExtractedContainer preview = previewOpt.get();
        int count = 0;
        for (ItemStack s : preview.stacks()) {
            if (!s.isEmpty()) {
                count++;
            }
        }
        if (count == 0) {
            return false;
        }

        if (trackedSlotIndex != hoveredSlot.index) {
            trackedSlotIndex = hoveredSlot.index;
            trackedSelectionStep = -1;
        }

        int step = verticalDelta > 0 ? -1 : 1;
        int next = trackedSelectionStep + step;
        if (next < 0) {
            next = count - 1;
        } else if (next >= count) {
            next = 0;
        }
        trackedSelectionStep = next;

        // Sync vanilla Bundle selection + server packet so items can be pulled out
        if (bundle != null && !bundle.isEmpty()) {
            BundleContents.Mutable mutable = new BundleContents.Mutable();
            var templates = bundle.items();
            for (int i = templates.size() - 1; i >= 0; i--) {
                mutable.tryInsert(templates.get(i).create());
            }
            mutable.toggleSelectedItem(next);
            stack.set(DataComponents.BUNDLE_CONTENTS, mutable.toImmutable());

            Minecraft mc = Minecraft.getInstance();
            if (mc.getConnection() != null) {
                mc.getConnection().send(new net.minecraft.network.protocol.game.ServerboundSelectBundleItemPacket(hoveredSlot.index, next));
            }
            return true;
        }
        return true;
    }

    private static boolean isSupportedInsertableContainer(ItemStack stack, InventoryConfig cfg) {
        if (stack.isEmpty()) return false;
        if (stack.get(DataComponents.BUNDLE_CONTENTS) != null && cfg.containerPreviewBundle) {
            return true;
        }
        if (ITEM_INTERACTIONS_LOADED && cfg.containerPreviewShulkerBox) {
            if (stack.is(ItemTags.SHULKER_BOXES) || Block.byItem(stack.getItem()) instanceof ShulkerBoxBlock) {
                return true;
            }
            return stack.is(Items.ENDER_CHEST);
        }
        return false;
    }

    public static void renderSlotPlusBadges(
            GuiGraphicsExtractor graphics,
            Font font,
            List<Slot> slots,
            ItemStack carriedStack
    ) {
        InventoryConfig cfg = InventoryConfig.INSTANCE;
        if (!cfg.containerPreviewEnabled || carriedStack.isEmpty()) {
            return;
        }
        boolean carriedIsContainer = isSupportedInsertableContainer(carriedStack, cfg);
        for (Slot slot : slots) {
            if (!slot.hasItem()) continue;
            ItemStack slotStack = slot.getItem();
            int badgeColor = 0;

            // Direction 1: Carried stack is an item being inserted into a container in the inventory
            if (isSupportedInsertableContainer(slotStack, cfg)) {
                badgeColor = evaluateInsertStatusColor(slotStack, carriedStack, cfg);
            }

            // Direction 2: Carried stack is a container taking compatible items from the inventory
            if (badgeColor == 0 && carriedIsContainer && !isSupportedInsertableContainer(slotStack, cfg)) {
                int insertColor = evaluateInsertStatusColor(carriedStack, slotStack, cfg);
                if (insertColor == 0xFF55FF55 || insertColor == 0xFFFFFF55) {
                    badgeColor = insertColor;
                }
            }

            if (badgeColor == 0) continue;
            graphics.text(font, "+", slot.x + 11, slot.y + 9, badgeColor, true);
        }
    }

    private static int evaluateInsertStatusColor(ItemStack containerStack, ItemStack candidateItem, InventoryConfig cfg) {
        BundleContents bundle = containerStack.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null && cfg.containerPreviewBundle) {
            if (!candidateItem.getItem().canFitInsideContainerItems()) {
                return 0xFFFF5555;
            }
            float currentWeight = bundle.weight().map(Fraction::floatValue).result().orElse(0.0f);
            float itemUnitWeight = 1.0f / Math.max(1, candidateItem.getMaxStackSize());
            if (currentWeight + itemUnitWeight > 1.0001f) {
                return 0xFFFF5555;
            }
            boolean hasMatch = false;
            for (var template : bundle.items()) {
                ItemStack existing = template.create();
                if (ItemStack.isSameItemSameComponents(existing, candidateItem)) {
                    hasMatch = true;
                    break;
                }
            }
            return hasMatch ? 0xFF55FF55 : 0xFFFFFF55;
        }

        if (!ITEM_INTERACTIONS_LOADED || !cfg.containerPreviewShulkerBox) {
            return 0;
        }

        if (containerStack.is(ItemTags.SHULKER_BOXES) || Block.byItem(containerStack.getItem()) instanceof ShulkerBoxBlock) {
            if (!candidateItem.getItem().canFitInsideContainerItems()) {
                return 0xFFFF5555;
            }
            var container = containerStack.get(DataComponents.CONTAINER);
            if (container == null) {
                return 0xFFFFFF55;
            }
            NonNullList<ItemStack> allSlots = NonNullList.withSize(27, ItemStack.EMPTY);
            container.copyInto(allSlots);
            return evaluateSlotListInsertColor(allSlots, candidateItem);
        }

        if (containerStack.is(Items.ENDER_CHEST)) {
            return evaluateSlotListInsertColor(resolveEnderChestSlots(Minecraft.getInstance()), candidateItem);
        }

        return 0;
    }

    private static int evaluateSlotListInsertColor(List<ItemStack> slots, ItemStack carried) {
        boolean hasEmpty = false;
        boolean hasMergeableMatch = false;
        boolean hasAnyMatch = false;
        for (ItemStack s : slots) {
            if (s.isEmpty()) {
                hasEmpty = true;
            } else if (ItemStack.isSameItemSameComponents(s, carried)) {
                hasAnyMatch = true;
                if (s.getCount() < s.getMaxStackSize()) {
                    hasMergeableMatch = true;
                }
            }
        }
        if (hasMergeableMatch || (hasAnyMatch && hasEmpty)) {
            return 0xFF55FF55;
        }
        return hasEmpty ? 0xFFFFFF55 : 0xFFFF5555;
    }

    private static Optional<ExtractedContainer> extractContainerData(ItemStack stack, boolean nestedPreview) {
        if (nestedPreview) {
            return extractContainerData(stack, true, -1);
        }
        if (ITEM_INTERACTIONS_LOADED && stack.get(DataComponents.BUNDLE_CONTENTS) == null) {
            Optional<ExtractedContainer> baseOpt = extractContainerData(stack, false, -1);
            return baseOpt.flatMap(extractedContainer -> applyItemInteractionsSelection(stack, extractedContainer));
        }
        int activeStep = (trackedSlotIndex >= 0) ? trackedSelectionStep : -1;
        return extractContainerData(stack, false, activeStep);
    }

    private static Optional<ExtractedContainer> extractContainerData(ItemStack stack, boolean nestedPreview, int selectionStep) {
        InventoryConfig cfg = InventoryConfig.INSTANCE;
        if (!cfg.containerPreviewEnabled || stack.isEmpty()) {
            return Optional.empty();
        }

        // 1. Vanilla & Modded DataComponents.CONTAINER (Shulker Boxes, NBT Chests/Barrels, modded component containers)
        var container = stack.get(DataComponents.CONTAINER);
        if (container != null && cfg.containerPreviewShulkerBox) {
            NonNullList<ItemStack> allSlots = NonNullList.withSize(27, ItemStack.EMPTY);
            container.copyInto(allSlots);

            List<ItemStack> nonEmpty = new ArrayList<>();
            for (ItemStack s : allSlots) {
                if (!s.isEmpty()) {
                    nonEmpty.add(s);
                }
            }
            if (nonEmpty.isEmpty()) {
                return Optional.empty();
            }
            float fillRatio = (!nestedPreview && cfg.containerPreviewShowShulkerBar)
                    ? Mth.clamp(nonEmpty.size() / 27.0f, 0.0f, 1.0f)
                    : -1.0f;
            List<ItemStack> display = (nestedPreview || cfg.containerPreviewHideEmptyShulkerSlots) ? nonEmpty : allSlots;
            int cols = Math.min(9, display.size());
            int frameColor = resolveContainerFrameColor(stack, false);

            return Optional.of(applyScrollSelection(display, 27, cols, false, fillRatio, frameColor, nestedPreview ? -1 : selectionStep));
        }

        // 2. Vanilla Bundles (and modded items using BUNDLE_CONTENTS)
        BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null && !bundle.isEmpty() && cfg.containerPreviewBundle) {
            List<ItemStack> bundleItems = new ArrayList<>();
            bundle.items().forEach(template -> bundleItems.add(template.create()));
            if (bundleItems.isEmpty()) {
                return Optional.empty();
            }

            int effectiveStep = selectionStep;
            if (!nestedPreview && effectiveStep < 0) {
                var selectedTemplate = bundle.getSelectedItem();
                if (selectedTemplate != null) {
                    ItemStack chosen = selectedTemplate.create();
                    for (int i = 0; i < bundleItems.size(); i++) {
                        if (ItemStack.isSameItemSameComponents(bundleItems.get(i), chosen)) {
                            effectiveStep = i;
                            break;
                        }
                    }
                }
            }

            float fillRatio = -1.0f;
            if (!nestedPreview && cfg.containerPreviewShowShulkerBar) {
                float rawWeight = bundle.weight()
                        .map(Fraction::floatValue)
                        .result()
                        .orElse(0.0f);
                fillRatio = Mth.clamp(rawWeight, 0.0f, 1.0f);
            }
            int cols = Math.min(9, bundleItems.size());
            int frameColor = resolveContainerFrameColor(stack, true);
            return Optional.of(applyScrollSelection(bundleItems, bundleItems.size(), cols, true, fillRatio, frameColor, nestedPreview ? -1 : effectiveStep));
        }

        // 3. Ender Chest (live + cached player Ender Chest inventory preview)
        if (stack.is(Items.ENDER_CHEST) && cfg.containerPreviewShulkerBox) {
            List<ItemStack> allSlots = resolveEnderChestSlots(Minecraft.getInstance());
            int size = allSlots.size();
            List<ItemStack> nonEmpty = new ArrayList<>();
            for (ItemStack s : allSlots) {
                if (!s.isEmpty()) {
                    nonEmpty.add(s);
                }
            }
            if (!nonEmpty.isEmpty()) {
                float fillRatio = (!nestedPreview && cfg.containerPreviewShowShulkerBar)
                        ? Mth.clamp((float) nonEmpty.size() / size, 0.0f, 1.0f)
                        : -1.0f;
                List<ItemStack> display = (nestedPreview || cfg.containerPreviewHideEmptyShulkerSlots) ? nonEmpty : allSlots;
                int cols = Math.min(9, display.size());
                return Optional.of(applyScrollSelection(display, size, cols, false, fillRatio, 0xFF28484D, nestedPreview ? -1 : selectionStep));
            }
        }

        // 4. Universal Modded Container Fallback (CUSTOM_DATA "Items" / "Inventory" list tags)
        if (cfg.containerPreviewShulkerBox) {
            CustomData customData = stack.get(DataComponents.CUSTOM_DATA);
            if (customData != null) {
                Optional<ExtractedContainer> modded = extractFromCustomNbt(customData.copyTag(), cfg, nestedPreview, selectionStep);
                if (modded.isPresent()) {
                    return modded;
                }
            }
        }
        return Optional.empty();
    }

    private static ExtractedContainer applyScrollSelection(
            List<ItemStack> display,
            int totalSlots,
            int cols,
            boolean isBundle,
            float fillRatio,
            int frameColor,
            int selectionStep
    ) {
        int selectedIndex = -1;
        ItemStack selectedStack = ItemStack.EMPTY;
        if (selectionStep >= 0) {
            List<Integer> occupiedIndices = new ArrayList<>();
            for (int i = 0; i < display.size(); i++) {
                if (!display.get(i).isEmpty()) {
                    occupiedIndices.add(i);
                }
            }
            if (!occupiedIndices.isEmpty()) {
                int wrapped = Math.floorMod(selectionStep, occupiedIndices.size());
                selectedIndex = occupiedIndices.get(wrapped);
                selectedStack = display.get(selectedIndex);
            }
        }
        return new ExtractedContainer(display, totalSlots, cols, isBundle, fillRatio, frameColor, selectedIndex, selectedStack);
    }

    private static int resolveContainerFrameColor(ItemStack stack, boolean isBundle) {
        if (isBundle) {
            if (stack.is(ItemTags.BUNDLES)) {
                DyeColor dye = extractDyeFromItemId(stack);
                if (dye != null) {
                    return 0xFF000000 | dye.getTextureDiffuseColor();
                }
            }
            return 0xFF9E663B;
        }
        Block block = Block.byItem(stack.getItem());
        if (block instanceof ShulkerBoxBlock shulker) {
            DyeColor color = shulker.getColor();
            if (color != null) {
                return 0xFF000000 | color.getTextureDiffuseColor();
            }
            return 0xFF8B658B;
        }
        return 0xFF7B6346;
    }

    private static @Nullable DyeColor extractDyeFromItemId(ItemStack stack) {
        String path = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        for (DyeColor color : DyeColor.values()) {
            if (path.startsWith(color.getName() + "_")) {
                return color;
            }
        }
        return null;
    }

    private static Optional<ExtractedContainer> extractFromCustomNbt(CompoundTag tag, InventoryConfig cfg, boolean nestedPreview, int selectionStep) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return Optional.empty();
        }
        String[] listKeys = {"Items", "Inventory", "items", "inventory", "Contents", "contents"};
        for (String key : listKeys) {
            var listOpt = tag.getList(key);
            if (listOpt.isEmpty()) continue;
            ListTag itemsTag = listOpt.get();
            if (itemsTag.isEmpty()) continue;
            List<ItemStack> parsed = new ArrayList<>();
            var ops = mc.level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
            for (int i = 0; i < itemsTag.size(); i++) {
                var entryOpt = itemsTag.getCompound(i);
                if (entryOpt.isEmpty()) continue;
                CompoundTag itemTag = entryOpt.get();
                ItemStack decoded = ItemStack.CODEC.parse(ops, itemTag).result().orElse(ItemStack.EMPTY);
                if (!decoded.isEmpty()) {
                    parsed.add(decoded);
                }
            }
            if (!parsed.isEmpty()) {
                int declaredSlots = tag.getInt("Slots").orElse(tag.getInt("Size").orElse(parsed.size()));
                int capacity = Math.max(parsed.size(), declaredSlots);
                float fillRatio = (!nestedPreview && cfg.containerPreviewShowShulkerBar)
                        ? Mth.clamp((float) parsed.size() / capacity, 0.0f, 1.0f)
                        : -1.0f;
                int cols = Math.min(9, parsed.size());
                return Optional.of(applyScrollSelection(parsed, capacity, cols, false, fillRatio, 0xFF7B6346, nestedPreview ? -1 : selectionStep));
            }
        }
        return Optional.empty();
    }

    public static boolean tryRenderTooltip(
            GuiGraphicsExtractor graphics,
            Font font,
            ItemStack stack,
            int mouseX,
            int mouseY
    ) {
        InventoryConfig cfg = InventoryConfig.INSTANCE;
        Optional<ExtractedContainer> extractedOpt = extractContainerData(stack, false);
        boolean hasContainerPreview = extractedOpt.isPresent();

        if (!hasContainerPreview && !cfg.enhancedItemTooltipsEnabled) {
            return false;
        }

        Minecraft mc = Minecraft.getInstance();
        TooltipFlag flag = mc.options.advancedItemTooltips ? TooltipFlag.Default.ADVANCED : TooltipFlag.Default.NORMAL;
        List<Component> rawLines = stack.getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, flag);

        boolean suppressContainerText = hasContainerPreview
                || (!cfg.containerPreviewEnabled && (stack.has(DataComponents.CONTAINER) || stack.has(DataComponents.BUNDLE_CONTENTS)));

        List<ClientTooltipComponent> components = new ArrayList<>(rawLines.size() + 2);
        if (cfg.enhancedItemTooltipsEnabled) {
            var enhanced = ItemTooltipRenderer.buildTooltipData(
                    mc,
                    stack,
                    rawLines,
                    suppressContainerText,
                    cfg.enhancedTooltipHideItemEffects,
                    cfg.enhancedTooltipUseWhenAppliedForAbsorption,
                    cfg.enhancedTooltipHideHeartRate,
                    null
            );
            components.add(ClientTooltipComponent.create(enhanced.title().getVisualOrderText()));
            for (Component extraLine : enhanced.extraLines()) {
                components.add(ClientTooltipComponent.create(extraLine.getVisualOrderText()));
            }
            if (!enhanced.foodStats().isEmpty()) {
                components.add(new ItemTooltipRenderer.FoodStatsTooltipComponent(enhanced.foodStats()));
            }
        } else {
            for (int i = 0; i < rawLines.size(); i++) {
                Component line = rawLines.get(i);
                if (i > 0 && suppressContainerText && isContainerSummaryLine(line)) {
                    continue;
                }
                Component sanitized = RenderUtils.sanitizeTooltipLine(line);
                components.add(ClientTooltipComponent.create(sanitized.getVisualOrderText()));
            }
        }

        ExtractedContainer data = extractedOpt.orElse(null);
        if (data != null) {
            int rows = (int) Math.ceil((double) data.stacks().size() / data.cols());
            boolean showBar = cfg.containerPreviewShowShulkerBar && data.fillRatio() >= 0.0f;
            components.add(new ContainerGridTooltipComponent(
                    data.stacks(),
                    data.cols(),
                    rows,
                    showBar,
                    data.fillRatio(),
                    data.frameColor(),
                    data.selectedIndex()
            ));
        }

        int[] resolvedBox = new int[]{-1, -1, 0, 0};
        ClientTooltipPositioner trackingPositioner = (screenWidth, screenHeight, cursorX, cursorY, tooltipWidth, tooltipHeight) -> {
            Vector2ic pos = DefaultTooltipPositioner.INSTANCE.positionTooltip(screenWidth, screenHeight, cursorX, cursorY, tooltipWidth, tooltipHeight);
            resolvedBox[0] = pos.x();
            resolvedBox[1] = pos.y();
            resolvedBox[2] = tooltipWidth;
            resolvedBox[3] = tooltipHeight;
            return pos;
        };

        graphics.tooltip(
                font,
                components,
                mouseX,
                mouseY,
                trackingPositioner,
                stack.get(DataComponents.TOOLTIP_STYLE),
                false
        );

        if (data != null && data.selectedIndex() >= 0 && !data.selectedStack().isEmpty() && resolvedBox[0] >= 0) {
            graphics.nextStratum();
            renderSelectedItemPopup(graphics, font, data.selectedStack(), resolvedBox[0], resolvedBox[1], resolvedBox[2]);
        }

        return true;
    }

    private static void renderSelectedItemPopup(
            GuiGraphicsExtractor graphics,
            Font font,
            ItemStack selectedStack,
            int tooltipX,
            int tooltipY,
            int tooltipW
    ) {
        InventoryConfig cfg = InventoryConfig.INSTANCE;
        Minecraft mc = Minecraft.getInstance();
        TooltipFlag flag = mc.options.advancedItemTooltips ? TooltipFlag.Default.ADVANCED : TooltipFlag.Default.NORMAL;
        List<Component> rawLines = selectedStack.getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, flag);

        Optional<ExtractedContainer> nestedOpt = extractContainerData(selectedStack, true);
        ExtractedContainer nested = nestedOpt.orElse(null);

        Component title;
        List<Component> extraLines = new ArrayList<>();
        ItemTooltipRenderer.FoodStats foodStats = null;

        if (cfg.enhancedItemTooltipsEnabled) {
            var enhanced = ItemTooltipRenderer.buildTooltipData(
                    mc,
                    selectedStack,
                    rawLines,
                    nested != null,
                    cfg.enhancedTooltipHideItemEffects,
                    cfg.enhancedTooltipUseWhenAppliedForAbsorption,
                    cfg.enhancedTooltipHideHeartRate,
                    null
            );
            title = enhanced.title();
            extraLines.addAll(enhanced.extraLines());
            if (!enhanced.foodStats().isEmpty()) {
                foodStats = enhanced.foodStats();
            }
        } else {
            title = !rawLines.isEmpty() ? rawLines.getFirst() : selectedStack.getHoverName();
            for (int i = 1; i < rawLines.size(); i++) {
                Component line = rawLines.get(i);
                if (nested != null && isContainerSummaryLine(line)) {
                    continue;
                }
                extraLines.add(RenderUtils.sanitizeTooltipLine(line));
            }
        }

        int lineH = font.lineHeight + 1;
        int innerW = font.width(title);
        for (Component extra : extraLines) {
            innerW = Math.max(innerW, font.width(extra));
        }

        int foodH = ItemTooltipRenderer.computeFoodStatsHeight(foodStats);
        if (foodH > 0) {
            innerW = Math.max(innerW, ItemTooltipRenderer.computeFoodStatsWidth(font, foodStats));
        }

        int innerH = font.lineHeight + extraLines.size() * lineH + foodH;

        int nestedCols = 0;
        int nestedRows = 0;
        int nestedFrameW = 0;
        if (nested != null && !nested.stacks().isEmpty()) {
            nestedCols = nested.cols();
            nestedRows = (int) Math.ceil((double) nested.stacks().size() / nestedCols);
            nestedFrameW = nestedCols * 18 + 8;
            int nestedFrameH = nestedRows * 18 + 8;
            innerW = Math.max(innerW, nestedFrameW);
            innerH += 4 + nestedFrameH;
        }

        boolean hasRichDetails = !extraLines.isEmpty() || foodH > 0 || (nested != null && !nested.stacks().isEmpty());
        int padX = 4;
        int padY = 4;
        int popupW = innerW + padX * 2;
        int popupH = innerH + padY * 2;
        int popupX = Mth.clamp(tooltipX - 3 + ((tooltipW + 6) - popupW) / 2, 4, Math.max(4, graphics.guiWidth() - popupW - 4));
        int popupY = Math.max(4, tooltipY - popupH - 6);

        int bg = 0xF0100010;
        int borderTop = 0x505000FF;
        int borderBottom = 0x5028007F;

        graphics.fill(popupX - 1, popupY, popupX + popupW + 1, popupY + popupH, bg);
        graphics.fill(popupX, popupY - 1, popupX + popupW, popupY + popupH + 1, bg);
        graphics.fill(popupX, popupY, popupX + popupW, popupY + 1, borderTop);
        graphics.fill(popupX, popupY + popupH - 1, popupX + popupW, popupY + popupH, borderBottom);
        graphics.fill(popupX, popupY + 1, popupX + 1, popupY + popupH - 1, borderTop);
        graphics.fill(popupX + popupW - 1, popupY + 1, popupX + popupW, popupY + popupH - 1, borderTop);

        int contentX = popupX + padX;
        int titleX = hasRichDetails ? contentX : (popupX + (popupW - font.width(title)) / 2);
        int curY = popupY + padY;
        graphics.text(font, title, titleX, curY, 0xFFFFFFFF, true);
        curY += font.lineHeight + 1;

        for (Component extra : extraLines) {
            graphics.text(font, extra, contentX, curY, 0xFFFFFFFF, true);
            curY += lineH;
        }

        if (foodH > 0) {
            ItemTooltipRenderer.drawFoodStats(graphics, font, contentX, curY - 1, foodStats, 0xFFFFFFFF);
            curY += foodH;
        }

        if (nested != null && !nested.stacks().isEmpty()) {
            int gridX = popupX + (popupW - nestedFrameW) / 2;
            int gridY = curY + 3;
            drawBeveledGrid(graphics, font, gridX, gridY, nested.stacks(), nestedCols, nestedRows, nested.frameColor(), -1);
        }
    }

    private static boolean isContainerSummaryLine(Component line) {
        if (line.getContents() instanceof TranslatableContents tc) {
            String key = tc.getKey();
            if (key.startsWith("item.container.")
                    || key.startsWith("container.shulkerBox.")
                    || key.startsWith("item.minecraft.bundle.")) {
                return true;
            }
        }
        String trimmed = net.minecraft.ChatFormatting.stripFormatting(line.getString()).trim();
        return BUNDLE_RATIO_LINE.matcher(trimmed).matches() || trimmed.contains("/64 (");
    }

    private static void drawBeveledGrid(
            GuiGraphicsExtractor graphics,
            Font font,
            int frameX,
            int frameY,
            List<ItemStack> stacks,
            int cols,
            int rows,
            int frameColor,
            int selectedIndex
    ) {
        int gridW = cols * 18;
        int gridH = rows * 18;
        int frameW = gridW + 8;
        int frameH = gridH + 8;

        int highlight = ARGB.scaleRGB(frameColor, 1.25f);
        int shadow = ARGB.scaleRGB(frameColor, 0.55f);
        int darkOutline = 0xFF14161D;

        graphics.fill(frameX, frameY, frameX + frameW, frameY + frameH, darkOutline);
        graphics.fill(frameX + 1, frameY + 1, frameX + frameW - 1, frameY + frameH - 1, frameColor);
        graphics.fill(frameX + 1, frameY + 1, frameX + frameW - 2, frameY + 2, highlight);
        graphics.fill(frameX + 1, frameY + 1, frameX + 2, frameY + frameH - 2, highlight);
        graphics.fill(frameX + 2, frameY + frameH - 2, frameX + frameW - 1, frameY + frameH - 1, shadow);
        graphics.fill(frameX + frameW - 2, frameY + 2, frameX + frameW - 1, frameY + frameH - 1, shadow);

        int startX = frameX + 4;
        int startY = frameY + 4;
        int slotBg = ARGB.scaleRGB(frameColor, 0.72f);
        int slotBorderDark = ARGB.scaleRGB(frameColor, 0.45f);
        int slotBorderLight = ARGB.scaleRGB(frameColor, 1.12f);

        for (int i = 0; i < stacks.size(); i++) {
            int col = i % cols;
            int row = i / cols;
            int sx = startX + col * 18;
            int sy = startY + row * 18;

            graphics.fill(sx, sy, sx + 18, sy + 18, slotBg);
            graphics.fill(sx, sy, sx + 17, sy + 1, slotBorderDark);
            graphics.fill(sx, sy, sx + 1, sy + 17, slotBorderDark);
            graphics.fill(sx + 1, sy + 17, sx + 18, sy + 18, slotBorderLight);
            graphics.fill(sx + 17, sy + 1, sx + 18, sy + 18, slotBorderLight);

            if (i == selectedIndex) {
                graphics.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0x38FFFFFF);
            }

            ItemStack slotStack = stacks.get(i);
            if (!slotStack.isEmpty()) {
                graphics.item(slotStack, sx + 1, sy + 1);
                graphics.itemDecorations(font, slotStack, sx + 1, sy + 1);
            }
        }
    }

    public record ExtractedContainer(
            List<ItemStack> stacks,
            int totalSlots,
            int cols,
            boolean isBundle,
            float fillRatio,
            int frameColor,
            int selectedIndex,
            ItemStack selectedStack
    ) {
    }

    @NullMarked
    private record ContainerGridTooltipComponent(
            List<ItemStack> stacks,
            int cols,
            int rows,
            boolean showBar,
            float fillRatio,
            int frameColor,
            int selectedIndex
    ) implements ClientTooltipComponent {
        @Override
        public int getHeight(Font font) {
            return 10 + rows * 18 + (showBar ? 5 : 0);
        }

        @Override
        public int getWidth(Font font) {
            return 8 + cols * 18;
        }

        @Override
        public void extractImage(Font font, int x, int y, int width, int height, GuiGraphicsExtractor graphics) {
            int frameY = y + 2;
            int frameW = cols * 18 + 8;
            int frameH = rows * 18 + 8;
            drawBeveledGrid(graphics, font, x, frameY, stacks, cols, rows, frameColor, selectedIndex);
            if (showBar) {
                int barY = frameY + frameH + 2;
                int bg = 0xFF090B10;
                int fillRgb = fillRatio >= 0.999f ? 0xE03834 : (fillRatio >= 0.75f ? 0xF2B029 : 0x3EC954);
                int fill = 0xFF000000 | fillRgb;
                graphics.fill(x, barY, x + frameW, barY + 3, bg);
                int fillW = Math.round((frameW - 2) * fillRatio);
                if (fillW > 0) {
                    graphics.fill(x + 1, barY + 1, x + 1 + fillW, barY + 2, fill);
                }
            }
        }
    }
}