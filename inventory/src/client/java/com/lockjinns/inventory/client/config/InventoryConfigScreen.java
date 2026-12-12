package com.lockjinns.inventory.client.config;

import com.google.gson.Gson;
import com.lockjinns.core.config.BaseConfigScreen;
import com.lockjinns.core.config.LockConfigRegistry;
import com.lockjinns.inventory.client.LockInventoryClient;
import com.lockjinns.inventory.client.handler.AutoRefillHandler;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

public class InventoryConfigScreen extends BaseConfigScreen {
    public static final LockConfigRegistry.ModuleConfigProvider PROVIDER = new LockConfigRegistry.ModuleConfigProvider() {
        @Override
        public String getModuleName() {
            return "Lock's Inventory";
        }

        @Override
        public void buildGroups(BaseConfigScreen screen, List<ConfigGroup> outGroups) {
            appendGroups(screen, outGroups);
        }

        @Override
        public void onSave() {
            InventoryConfig.save();
        }

        @Override
        public void onResetAll() {
            java.util.Set<Integer> preservedLocks = new java.util.HashSet<>(InventoryConfig.INSTANCE.lockedPlayerSlots);
            java.util.Set<Integer> preservedEmptyLocks = new java.util.HashSet<>(InventoryConfig.INSTANCE.emptyLockedPlayerSlots);
            InventoryConfig.INSTANCE = new InventoryConfig();
            InventoryConfig.INSTANCE.lockedPlayerSlots = preservedLocks;
            InventoryConfig.INSTANCE.emptyLockedPlayerSlots = preservedEmptyLocks;
            boolean changed = false;
            for (KeyMapping mapping : new KeyMapping[]{
                    LockInventoryClient.cycleDownKey,
                    LockInventoryClient.cycleUpKey,
                    LockInventoryClient.wholeHotbarModifierKey,
                    LockInventoryClient.elytraQuickswapToggleKey,
                    LockInventoryClient.sortInventoryKey,
                    LockInventoryClient.moveMatchingKey,
                    LockInventoryClient.moveAllKey,
                    LockInventoryClient.dropAllKey,
                    LockInventoryClient.searchContainerKey,
                    LockInventoryClient.lockSlotModifierKey,
                    LockInventoryClient.includeHotbarModifierKey,
                    LockInventoryClient.quickMoveStackKey,
                    LockInventoryClient.quickMoveMatchingKey,
                    LockInventoryClient.quickMoveAllKey
            }) {
                if (mapping != null) {
                    mapping.setKey(mapping.getDefaultKey());
                    changed = true;
                }
            }
            if (changed) {
                KeyMapping.resetMapping();
                Minecraft.getInstance().options.save();
            }
        }

        @Override
        public String createSnapshot() {
            KeyMapping[] mappings = {
                    LockInventoryClient.cycleDownKey,
                    LockInventoryClient.cycleUpKey,
                    LockInventoryClient.wholeHotbarModifierKey,
                    LockInventoryClient.elytraQuickswapToggleKey,
                    LockInventoryClient.sortInventoryKey,
                    LockInventoryClient.moveMatchingKey,
                    LockInventoryClient.moveAllKey,
                    LockInventoryClient.dropAllKey,
                    LockInventoryClient.searchContainerKey,
                    LockInventoryClient.lockSlotModifierKey,
                    LockInventoryClient.includeHotbarModifierKey,
                    LockInventoryClient.quickMoveStackKey,
                    LockInventoryClient.quickMoveMatchingKey,
                    LockInventoryClient.quickMoveAllKey
            };
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < mappings.length; i++) {
                if (i > 0) sb.append('|');
                if (mappings[i] != null) sb.append(mappings[i].saveString());
            }
            return sb + "\n" + SNAPSHOT_GSON.toJson(InventoryConfig.INSTANCE);
        }

        @Override
        public void restoreSnapshot(String snapshot) {
            if (snapshot == null) return;
            int nl = snapshot.indexOf('\n');
            String keysPart = nl >= 0 ? snapshot.substring(0, nl) : "";
            String json = nl >= 0 ? snapshot.substring(nl + 1) : snapshot;
            try {
                InventoryConfig restored = SNAPSHOT_GSON.fromJson(json, InventoryConfig.class);
                if (restored != null) {
                    InventoryConfig.INSTANCE = restored;
                }
            } catch (Exception ignored) {
            }
            String[] keys = keysPart.split("\\|", -1);
            KeyMapping[] mappings = {
                    LockInventoryClient.cycleDownKey,
                    LockInventoryClient.cycleUpKey,
                    LockInventoryClient.wholeHotbarModifierKey,
                    LockInventoryClient.elytraQuickswapToggleKey,
                    LockInventoryClient.sortInventoryKey,
                    LockInventoryClient.moveMatchingKey,
                    LockInventoryClient.moveAllKey,
                    LockInventoryClient.dropAllKey,
                    LockInventoryClient.searchContainerKey,
                    LockInventoryClient.lockSlotModifierKey,
                    LockInventoryClient.includeHotbarModifierKey,
                    LockInventoryClient.quickMoveStackKey,
                    LockInventoryClient.quickMoveMatchingKey,
                    LockInventoryClient.quickMoveAllKey
            };
            boolean changed = false;
            for (int i = 0; i < mappings.length && i < keys.length; i++) {
                if (mappings[i] != null && !keys[i].isEmpty()) {
                    try {
                        mappings[i].setKey(InputConstants.getKey(keys[i]));
                        changed = true;
                    } catch (Exception ignored) {
                    }
                }
            }
            if (changed) {
                KeyMapping.resetMapping();
                Minecraft.getInstance().options.save();
            }
        }
    };
    private static final Gson SNAPSHOT_GSON = new Gson();
    private static final InventoryConfig DEFAULTS = new InventoryConfig();
    private String snapshotBeforeEdit;

    public InventoryConfigScreen(Screen parent) {
        super(Component.literal("Lock's Inventory Settings"), parent);
    }

    private static String keyDisplayName(KeyMapping mapping, String fallback) {
        if (mapping == null) return fallback;
        String name = mapping.getTranslatedKeyMessage().getString();
        return name.isBlank() ? fallback : name;
    }

    public static void appendGroups(BaseConfigScreen screen, List<ConfigGroup> outGroups) {
        InventoryConfig cfg = InventoryConfig.INSTANCE;
        String downKey = keyDisplayName(LockInventoryClient.cycleDownKey, "J");
        String upKey = keyDisplayName(LockInventoryClient.cycleUpKey, "K");
        String modKey = keyDisplayName(LockInventoryClient.wholeHotbarModifierKey, "Left Alt");

        ConfigGroup cycler = new ConfigGroup("Slot Cycler");
        cycler.add(screen.toggle(
                "Slot Cycler",
                "Cycle items from your inventory column into your active hotbar slot using " + downKey + " and " + upKey + " (hold " + modKey + " for whole hotbar)",
                () -> cfg.slotCyclerEnabled,
                v -> cfg.slotCyclerEnabled = v,
                () -> DEFAULTS.slotCyclerEnabled
        ));
        cycler.add(screen.toggle(
                "Skip Empty Slots",
                "Skips empty rows in the column unless all inventory slots in that column are empty",
                () -> cfg.slotCyclerSkipEmpty,
                v -> cfg.slotCyclerSkipEmpty = v,
                () -> DEFAULTS.slotCyclerSkipEmpty
        ).dependsOn(() -> cfg.slotCyclerEnabled));
        cycler.add(screen.toggle(
                "Cycle Whole Hotbar",
                "Rotates all 9 hotbar columns at once instead of only your currently selected hotbar slot",
                () -> cfg.slotCyclerWholeHotbar,
                v -> cfg.slotCyclerWholeHotbar = v,
                () -> DEFAULTS.slotCyclerWholeHotbar
        ).dependsOn(() -> cfg.slotCyclerEnabled));
        cycler.add(screen.toggle(
                "Whole Hotbar Preview",
                "Pop up two preview rows above and below the main hotbar when using " + modKey + " + " + downKey + " and " + modKey + " + " + upKey + " (when OFF, items slide directly inside the main hotbar)",
                () -> cfg.slotCyclerWholeHotbarPreview,
                v -> cfg.slotCyclerWholeHotbarPreview = v,
                () -> DEFAULTS.slotCyclerWholeHotbarPreview
        ).dependsOn(() -> cfg.slotCyclerEnabled));
        cycler.add(screen.toggle(
                "Scroll to Cycle Whole Hotbar",
                "Use the mouse scroll wheel while holding " + modKey + " to cycle all 9 hotbar columns",
                () -> cfg.slotCyclerScrollWhileHolding,
                v -> cfg.slotCyclerScrollWhileHolding = v,
                () -> DEFAULTS.slotCyclerScrollWhileHolding
        ).dependsOn(() -> cfg.slotCyclerEnabled));
        cycler.add(screen.toggle(
                "Show Cycler HUD Slot",
                "Displays the Before, On-Hand, and After items on the opposite side of your offhand slot",
                () -> cfg.slotCyclerShowHud,
                v -> cfg.slotCyclerShowHud = v,
                () -> DEFAULTS.slotCyclerShowHud
        ).dependsOn(() -> cfg.slotCyclerEnabled));
        cycler.add(screen.modeSwitch(
                "HUD Orientation",
                "Arrange the 3 preview slots horizontally side-by-side or stacked vertically",
                "Horizontal",
                "Vertical",
                () -> cfg.slotCyclerHudHorizontal,
                v -> cfg.slotCyclerHudHorizontal = v,
                () -> DEFAULTS.slotCyclerHudHorizontal
        ).dependsOn(() -> cfg.slotCyclerEnabled && cfg.slotCyclerShowHud));
        cycler.add(screen.modeSwitch(
                "HUD Visibility Mode",
                "Keep the preview slots visible at all times or only briefly after cycling",
                "On Cycle Only",
                "Always",
                () -> cfg.slotCyclerHudOnlyWhenCycling,
                v -> cfg.slotCyclerHudOnlyWhenCycling = v,
                () -> DEFAULTS.slotCyclerHudOnlyWhenCycling
        ).dependsOn(() -> cfg.slotCyclerEnabled && cfg.slotCyclerShowHud));
        outGroups.add(cycler);

        ConfigGroup previews = new ConfigGroup("Tooltip Previews");
        previews.add(screen.toggle(
                "Container Tooltip Previews",
                "Show visual slot grids when hovering over Shulker Boxes or Bundles in inventories",
                () -> cfg.containerPreviewEnabled,
                v -> cfg.containerPreviewEnabled = v,
                () -> DEFAULTS.containerPreviewEnabled
        ));
        previews.add(screen.toggle(
                "Shulker Box Preview",
                "Render a visual 9x3 slot grid inside Shulker Box inventory tooltips",
                () -> cfg.containerPreviewShulkerBox,
                v -> cfg.containerPreviewShulkerBox = v,
                () -> DEFAULTS.containerPreviewShulkerBox
        ).dependsOn(() -> cfg.containerPreviewEnabled));
        previews.add(screen.toggle(
                "Hide Empty Shulker Slots",
                "Compact the Shulker Box grid to show only occupied slots",
                () -> cfg.containerPreviewHideEmptyShulkerSlots,
                v -> cfg.containerPreviewHideEmptyShulkerSlots = v,
                () -> DEFAULTS.containerPreviewHideEmptyShulkerSlots
        ).dependsOn(() -> cfg.containerPreviewEnabled && cfg.containerPreviewShulkerBox));
        previews.add(screen.toggle(
                "Bundle Preview",
                "Render a visual item grid inside Bundle inventory tooltips (replacing vanilla's bundle preview)",
                () -> cfg.containerPreviewBundle,
                v -> cfg.containerPreviewBundle = v,
                () -> DEFAULTS.containerPreviewBundle
        ).dependsOn(() -> cfg.containerPreviewEnabled));
        previews.add(screen.toggle(
                "Container Fill Bar",
                "Show a color-coded capacity bar below Shulker Box and Bundle slot grids",
                () -> cfg.containerPreviewShowShulkerBar,
                v -> cfg.containerPreviewShowShulkerBar = v,
                () -> DEFAULTS.containerPreviewShowShulkerBar
        ).dependsOn(() -> cfg.containerPreviewEnabled && (cfg.containerPreviewShulkerBox || cfg.containerPreviewBundle)));
        previews.add(screen.toggle(
                "Enhanced Item Tooltips",
                "Displays visual food drumsticks, saturation overlays, absorption/heal/damage hearts, and clean item formatting in inventory tooltips",
                () -> cfg.enhancedItemTooltipsEnabled,
                v -> cfg.enhancedItemTooltipsEnabled = v,
                () -> DEFAULTS.enhancedItemTooltipsEnabled
        ));
        previews.add(screen.toggle(
                "Absorption 'When Applied' Text",
                "Shows vanilla 'When Applied' text instead of golden absorption hearts",
                () -> cfg.enhancedTooltipUseWhenAppliedForAbsorption,
                v -> cfg.enhancedTooltipUseWhenAppliedForAbsorption = v,
                () -> DEFAULTS.enhancedTooltipUseWhenAppliedForAbsorption
        ).dependsOn(() -> cfg.enhancedItemTooltipsEnabled));
        previews.add(screen.toggle(
                "Hide Heart/Sec Rate",
                "Hides regeneration, poison, and wither heart/sec rate icons",
                () -> cfg.enhancedTooltipHideHeartRate,
                v -> cfg.enhancedTooltipHideHeartRate = v,
                () -> DEFAULTS.enhancedTooltipHideHeartRate
        ).dependsOn(() -> cfg.enhancedItemTooltipsEnabled));
        previews.add(screen.toggle(
                "Hide Item Effects",
                "Hides status effect lines from the inventory item tooltip",
                () -> cfg.enhancedTooltipHideItemEffects,
                v -> cfg.enhancedTooltipHideItemEffects = v,
                () -> DEFAULTS.enhancedTooltipHideItemEffects
        ).dependsOn(() -> cfg.enhancedItemTooltipsEnabled));
        outGroups.add(previews);

        String jumpKey = keyDisplayName(Minecraft.getInstance().options.keyJump, "Space");
        String swapToggleKey = keyDisplayName(LockInventoryClient.elytraQuickswapToggleKey, "N");
        ConfigGroup quickswap = new ConfigGroup("Armor / Elytra Quickswap");
        quickswap.add(screen.toggle(
                "Armor / Elytra Quickswap",
                "Press " + jumpKey + " while airborne (double " + jumpKey + ") to swap to your Elytra and automatically re-equip your Chestplate on landing (toggle with " + swapToggleKey + ")",
                () -> cfg.elytraQuickswapEnabled,
                v -> cfg.elytraQuickswapEnabled = v,
                () -> DEFAULTS.elytraQuickswapEnabled
        ));
        outGroups.add(quickswap);

        ConfigGroup autoRefill = new ConfigGroup("Auto Refill");
        autoRefill.add(screen.toggle(
                "Auto Refill",
                "Automatically refills depleted hotbar and offhand slots from matching items in your main inventory",
                () -> cfg.autoRefillEnabled,
                v -> cfg.autoRefillEnabled = v,
                () -> DEFAULTS.autoRefillEnabled
        ));
        autoRefill.add(screen.toggle(
                "Refill Dropped Items",
                "Also refill hotbar and offhand slots when throwing items out with your Drop key",
                () -> cfg.autoRefillDroppedItems,
                v -> cfg.autoRefillDroppedItems = v,
                () -> DEFAULTS.autoRefillDroppedItems
        ).dependsOn(() -> cfg.autoRefillEnabled));
        autoRefill.add(screen.intSlider(
                "Stack Refill Threshold",
                "Refill stackable items when remaining count reaches or drops below this number (0 = refill when empty)",
                0,
                () -> 63,
                " items",
                () -> cfg.autoRefillStackThreshold,
                v -> cfg.autoRefillStackThreshold = v,
                () -> DEFAULTS.autoRefillStackThreshold
        ).dependsOn(() -> cfg.autoRefillEnabled));
        autoRefill.add(screen.toggle(
                "Refill Gear Before Breaking",
                "Automatically swaps damaged armor, tools, and weapons with a healthier replacement from your inventory before they break",
                () -> cfg.autoRefillBeforeBreak,
                v -> cfg.autoRefillBeforeBreak = v,
                () -> DEFAULTS.autoRefillBeforeBreak
        ).dependsOn(() -> cfg.autoRefillEnabled));
        autoRefill.add(screen.intSlider(
                "Damage Refill Threshold",
                "Remaining durability threshold at or below which armor and tools are replaced before breaking",
                1,
                () -> 100,
                cfg.autoRefillDamagePercentage ? "%" : " pts",
                () -> cfg.autoRefillDamageThreshold,
                v -> cfg.autoRefillDamageThreshold = v,
                () -> DEFAULTS.autoRefillDamageThreshold
        ).dependsOn(() -> cfg.autoRefillEnabled && cfg.autoRefillBeforeBreak));
        autoRefill.add(screen.modeSwitch(
                "Damage Threshold Units",
                "Measure the pre-break durability threshold in percentage (%) or absolute durability points",
                "Percentage (%)",
                "Durability Points",
                () -> cfg.autoRefillDamagePercentage,
                v -> cfg.autoRefillDamagePercentage = v,
                () -> DEFAULTS.autoRefillDamagePercentage
        ).dependsOn(() -> cfg.autoRefillEnabled && cfg.autoRefillBeforeBreak));
        autoRefill.add(screen.toggle(
                "Allow Unenchanted Gear to Break",
                "Skip pre-break replacement for unenchanted armor and tools so they break normally",
                () -> cfg.autoRefillAllowUnenchantedBreak,
                v -> cfg.autoRefillAllowUnenchantedBreak = v,
                () -> DEFAULTS.autoRefillAllowUnenchantedBreak
        ).dependsOn(() -> cfg.autoRefillEnabled && cfg.autoRefillBeforeBreak));
        autoRefill.add(screen.toggle(
                "Allow Tier & Below to Break",
                "Skip pre-break replacement for armor and tools at or below the selected material tier",
                () -> cfg.autoRefillAllowTierBreak,
                v -> cfg.autoRefillAllowTierBreak = v,
                () -> DEFAULTS.autoRefillAllowTierBreak
        ).dependsOn(() -> cfg.autoRefillEnabled && cfg.autoRefillBeforeBreak));
        autoRefill.add(screen.enumCycle(
                "Max Breakable Tier",
                "Highest gear tier allowed to break without pre-break refill (e.g., Gold allows Gold, Iron, Copper, Stone, and Wood/Leather to break)",
                InventoryConfig.BreakableGearTier.values(),
                InventoryConfig.BreakableGearTier::getDisplayName,
                () -> cfg.autoRefillMaxBreakTier,
                v -> cfg.autoRefillMaxBreakTier = v,
                () -> DEFAULTS.autoRefillMaxBreakTier
        ).dependsOn(() -> cfg.autoRefillEnabled && cfg.autoRefillBeforeBreak && cfg.autoRefillAllowTierBreak));
        autoRefill.add(screen.toggle(
                "Refill Loyalty Equipment",
                "Allow throwing a Loyalty-enchanted Trident to refill that slot from your inventory before it returns",
                () -> cfg.autoRefillAllowLoyalty,
                v -> cfg.autoRefillAllowLoyalty = v,
                () -> DEFAULTS.autoRefillAllowLoyalty
        ).dependsOn(() -> cfg.autoRefillEnabled));
        autoRefill.add(screen.toggle(
                "Refill Food With Any Food",
                "When a food stack runs out and no identical food is available, refill with another edible food from your inventory",
                () -> cfg.autoRefillAnyFood,
                v -> cfg.autoRefillAnyFood = v,
                () -> DEFAULTS.autoRefillAnyFood
        ).dependsOn(() -> cfg.autoRefillEnabled));
        autoRefill.add(screen.modeSwitch(
                "Food Refill Priority",
                "Choose whether 'Refill Food With Any Food' prefers higher-hunger or lower-hunger foods first",
                "Higher Hunger First",
                "Lower Hunger First",
                () -> cfg.autoRefillFoodHigherHungerFirst,
                v -> cfg.autoRefillFoodHigherHungerFirst = v,
                () -> DEFAULTS.autoRefillFoodHigherHungerFirst
        ).dependsOn(() -> cfg.autoRefillEnabled && cfg.autoRefillAnyFood));
        autoRefill.add(screen.tagList(
                "Refill Blacklist",
                "Items, #namespace:tag, or item[component=value] entries excluded from Auto Refill",
                "item, #tag, or item[nbt]",
                () -> cfg.autoRefillBlacklist,
                AutoRefillHandler::getAllBlacklistSuggestions,
                AutoRefillHandler::isValidBlacklistEntry,
                null,
                () -> DEFAULTS.autoRefillBlacklist
        ).dependsOn(() -> cfg.autoRefillEnabled));
        outGroups.add(autoRefill);

        String sortKey = keyDisplayName(LockInventoryClient.sortInventoryKey, "R");
        String searchKey = keyDisplayName(LockInventoryClient.searchContainerKey, "F");
        String lockModKey = keyDisplayName(LockInventoryClient.lockSlotModifierKey, "Left Alt");
        ConfigGroup sorting = new ConfigGroup("Inventory Sorting & Quick Move");
        sorting.add(screen.toggle(
                "Inventory Sorting & Actions",
                "Adds Sort (" + sortKey + "), Move Matching, Move All, and Drop All buttons & keybinds to player, creative, and container screens",
                () -> cfg.inventorySortingEnabled,
                v -> cfg.inventorySortingEnabled = v,
                () -> DEFAULTS.inventorySortingEnabled
        ));
        sorting.add(screen.toggle(
                "Show Action Buttons",
                "Displays compact Sort, Move Matching, Move All, and Drop All buttons above container and player inventories",
                () -> cfg.sortShowButtons,
                v -> cfg.sortShowButtons = v,
                () -> DEFAULTS.sortShowButtons
        ).dependsOn(() -> cfg.inventorySortingEnabled));
        sorting.add(screen.toggle(
                "Include Hotbar by Default",
                "Includes your hotbar (slots 1–9) when sorting, moving, or dropping without holding Shift (Shift then excludes the hotbar)",
                () -> cfg.sortIncludeHotbarByDefault,
                v -> cfg.sortIncludeHotbarByDefault = v,
                () -> DEFAULTS.sortIncludeHotbarByDefault
        ).dependsOn(() -> cfg.inventorySortingEnabled));
        sorting.add(screen.toggle(
                "Container Search & Highlight",
                "Adds a search bar (Ctrl + " + searchKey + ") supporting item names, tooltip text/enchantments, #tags, and comma-separated OR queries",
                () -> cfg.enableContainerSearch,
                v -> cfg.enableContainerSearch = v,
                () -> DEFAULTS.enableContainerSearch
        ));
        String stackMod = keyDisplayName(LockInventoryClient.quickMoveStackKey, "Left Ctrl");
        String matchMod = keyDisplayName(LockInventoryClient.quickMoveMatchingKey, "Left Shift");
        sorting.add(screen.toggle(
                "Quick-Move Stack (" + stackMod + " + Click/Drag)",
                "Hold " + stackMod + " and Left-Click (or drag) to quick-move the entire stack in each unlocked slot",
                () -> cfg.enableQuickMoveStack,
                v -> cfg.enableQuickMoveStack = v,
                () -> DEFAULTS.enableQuickMoveStack
        ));
        sorting.add(screen.toggle(
                "Quick-Move Matching (" + matchMod + " + Click/Drag)",
                "Hold " + matchMod + " and Left-Click (or drag) to quick-move all unlocked stacks of that item type",
                () -> cfg.enableQuickMoveMatching,
                v -> cfg.enableQuickMoveMatching = v,
                () -> DEFAULTS.enableQuickMoveMatching
        ));
        sorting.add(screen.toggle(
                "Quick-Move Everything (" + stackMod + " + " + matchMod + " + Click)",
                "Hold " + stackMod + " + " + matchMod + " (or your Quick-Move Everything key) + Left-Click to move all unlocked items",
                () -> cfg.enableQuickMoveAll,
                v -> cfg.enableQuickMoveAll = v,
                () -> DEFAULTS.enableQuickMoveAll
        ));
        sorting.add(screen.toggle(
                "Bundle Drag Insert / Empty",
                "Hold a mouse button while carrying a Bundle and drag across slots to insert or empty items as you pass over them",
                () -> cfg.enableBundleDragTransfer,
                v -> cfg.enableBundleDragTransfer = v,
                () -> DEFAULTS.enableBundleDragTransfer
        ));
        sorting.add(screen.toggle(
                "Reverse Bundle Drag Mouse Buttons",
                "Swap Bundle drag buttons so Right-Click inserts items and Left-Click empties items into slots",
                () -> cfg.reverseBundleDragButtons,
                v -> cfg.reverseBundleDragButtons = v,
                () -> DEFAULTS.reverseBundleDragButtons
        ).dependsOn(() -> cfg.enableBundleDragTransfer));
        sorting.add(screen.toggle(
                "LMB Drag Matching Pickup / Quick-Move",
                "Hold Left-Click while carrying an item and drag across matching stacks to collect them (hold " + matchMod + " to quick-move them instead)",
                () -> cfg.enableLmbTweakWithItem,
                v -> cfg.enableLmbTweakWithItem = v,
                () -> DEFAULTS.enableLmbTweakWithItem
        ));
        sorting.add(screen.toggle(
                "Scroll Wheel Item Transfer",
                "Scroll Up/Down over a slot to transfer 1 item (keeping at least 1 in source; hold Shift + Scroll to also transfer the last item)",
                () -> cfg.enableScrollTransfer,
                v -> cfg.enableScrollTransfer = v,
                () -> DEFAULTS.enableScrollTransfer
        ));
        outGroups.add(sorting);

        ConfigGroup locking = new ConfigGroup("Slot Locking");
        locking.add(screen.toggle(
                "Enable Slot Locking",
                "Protect player inventory slots from sorting, moving, dropping, and unwanted pickups",
                () -> cfg.enableSlotLocking,
                v -> cfg.enableSlotLocking = v,
                () -> DEFAULTS.enableSlotLocking
        ));
        locking.add(screen.toggle(
                "Toggle Mode (Instead of Hold)",
                "Press " + lockModKey + " once to toggle Slot Lock editing mode on/off instead of holding the key",
                () -> cfg.lockSlotToggleMode,
                v -> cfg.lockSlotToggleMode = v,
                () -> DEFAULTS.lockSlotToggleMode
        ).dependsOn(() -> cfg.enableSlotLocking));
        locking.add(screen.toggle(
                "Show Locked Slot Background",
                "Highlight locked slots with a background tint while in Slot Lock editing mode",
                () -> cfg.showLockedSlotsBackground,
                v -> cfg.showLockedSlotsBackground = v,
                () -> DEFAULTS.showLockedSlotsBackground
        ).dependsOn(() -> cfg.enableSlotLocking));
        locking.add(screen.toggle(
                "Always Show Background Tint",
                "Keep the background tint visible on locked slots at all times without holding " + lockModKey,
                () -> cfg.alwaysShowLockedSlotBackground,
                v -> cfg.alwaysShowLockedSlotBackground = v,
                () -> DEFAULTS.alwaysShowLockedSlotBackground
        ).dependsOn(() -> cfg.enableSlotLocking && cfg.showLockedSlotsBackground));
        locking.add(screen.toggle(
                "Show Lock Icon Overlay",
                "Display a compact padlock badge in the top-right corner of locked slots",
                () -> cfg.showLockedSlotsForeground,
                v -> cfg.showLockedSlotsForeground = v,
                () -> DEFAULTS.showLockedSlotsForeground
        ).dependsOn(() -> cfg.enableSlotLocking));
        locking.add(screen.intSlider(
                "Lock Icon Style",
                "Select which padlock style from the overlay sheet is shown on locked slots",
                0,
                () -> 3,
                "",
                () -> cfg.lockedSlotIconStyle,
                v -> cfg.lockedSlotIconStyle = v,
                () -> DEFAULTS.lockedSlotIconStyle
        ).dependsOn(() -> cfg.enableSlotLocking && cfg.showLockedSlotsForeground));
        locking.add(screen.toggle(
                "Block Manual Interaction on Locked Slots",
                "Prevent picking up or moving items in locked slots unless holding " + lockModKey,
                () -> cfg.lockSlotDisableUserInteraction,
                v -> cfg.lockSlotDisableUserInteraction = v,
                () -> DEFAULTS.lockSlotDisableUserInteraction
        ).dependsOn(() -> cfg.enableSlotLocking));
        locking.add(screen.toggle(
                "Block Quick-Move & Drop on Locked Slots",
                "Prevent Shift-Click quick-moving and Q / Ctrl+Q throwing items from locked slots",
                () -> cfg.lockSlotDisableQuickMoveAndThrow,
                v -> cfg.lockSlotDisableQuickMoveAndThrow = v,
                () -> DEFAULTS.lockSlotDisableQuickMoveAndThrow
        ).dependsOn(() -> cfg.enableSlotLocking));
        locking.add(screen.toggle(
                "Allow Pickups Into Empty Locked Slots",
                "Allow newly picked up items to enter empty locked slots instead of redirecting or dropping them",
                () -> cfg.lockSlotAllowPickupIntoEmpty,
                v -> cfg.lockSlotAllowPickupIntoEmpty = v,
                () -> DEFAULTS.lockSlotAllowPickupIntoEmpty
        ).dependsOn(() -> cfg.enableSlotLocking));
        outGroups.add(locking);
    }

    @Override
    protected void init() {
        this.snapshotBeforeEdit = PROVIDER.createSnapshot();
        super.init();
    }

    @Override
    protected void buildGroups() {
        this.groups.clear();
        appendGroups(this, this.groups);
    }

    @Override
    protected void onCancel() {
        PROVIDER.restoreSnapshot(this.snapshotBeforeEdit);
    }

    @Override
    protected void onResetAll() {
        PROVIDER.onResetAll();
    }

    @Override
    protected void onSave() {
        PROVIDER.onSave();
    }
}
