package com.lockjinns.inventory.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.lockjinns.core.config.LockConfigRegistry;

import java.nio.file.Files;
import java.nio.file.Path;

public class InventoryConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = LockConfigRegistry.getConfigFile("lock-inventory.json");

    public static InventoryConfig INSTANCE = new InventoryConfig();

    // ==========================================
    // 1. Slot Cycler
    // ==========================================
    public boolean slotCyclerEnabled = true;
    public boolean slotCyclerSkipEmpty = true;
    public boolean slotCyclerWholeHotbar = false;
    public boolean slotCyclerWholeHotbarPreview = true;
    public boolean slotCyclerScrollWhileHolding = false;
    public boolean slotCyclerShowHud = true;
    public boolean slotCyclerHudHorizontal = false; // false = Vertical, true = Horizontal
    public boolean slotCyclerHudOnlyWhenCycling = false; // false = Always visible, true = Fade out after cycling

    // ==========================================
    // 2. Container Tooltip Previews & Enhanced Tooltips
    // ==========================================
    public boolean containerPreviewEnabled = true;
    public boolean containerPreviewShulkerBox = true;
    public boolean containerPreviewHideEmptyShulkerSlots = false;
    public boolean containerPreviewShowShulkerBar = true;
    public boolean containerPreviewBundle = true;
    public boolean enhancedItemTooltipsEnabled = true;
    public boolean enhancedTooltipHideItemEffects = false;
    public boolean enhancedTooltipUseWhenAppliedForAbsorption = true;
    public boolean enhancedTooltipHideHeartRate = false;

    // ==========================================
    // 3. Armor / Elytra Quickswap
    // ==========================================
    public boolean elytraQuickswapEnabled = true;

    // ==========================================
    // 4. Hotbar & Offhand Auto Refill
    // ==========================================
    public boolean autoRefillEnabled = true;
    public boolean autoRefillDroppedItems = false;
    public int autoRefillStackThreshold = 0; // 0 = refill when empty, 1..63 = refill at or below count
    public boolean autoRefillBeforeBreak = true;
    public int autoRefillDamageThreshold = 10; // 1..100
    public boolean autoRefillDamagePercentage = false; // false = Durability Points, true = Percentage (%)
    public boolean autoRefillAllowUnenchantedBreak = false;
    public boolean autoRefillAllowTierBreak = false;
    public BreakableGearTier autoRefillMaxBreakTier = BreakableGearTier.GOLD;
    public boolean autoRefillAllowLoyalty = false;
    public boolean autoRefillAnyFood = false;
    public boolean autoRefillFoodHigherHungerFirst = true; // true = Higher hunger first, false = Lower hunger first
    public java.util.List<String> autoRefillBlacklist = new java.util.ArrayList<>();

    // ==========================================
    // 5. Inventory Sorting & Quick Move
    // ==========================================
    public boolean inventorySortingEnabled = true;
    public boolean sortShowButtons = true;
    public boolean sortIncludeHotbarByDefault = false;
    public boolean enableContainerSearch = true;
    public boolean enableQuickMoveStack = true;
    public boolean enableQuickMoveMatching = true;
    public boolean enableQuickMoveAll = true;
    public boolean enableBundleDragTransfer = true;
    public boolean reverseBundleDragButtons = false;
    public boolean enableLmbTweakWithItem = true;
    public boolean enableScrollTransfer = true;

    // ==========================================
    // 6. Slot Locking
    // ==========================================
    public boolean enableSlotLocking = true;
    public boolean lockSlotToggleMode = false;
    public boolean showLockedSlotsBackground = true;
    public boolean alwaysShowLockedSlotBackground = false;
    public int lockedSlotBgColor = 0x55FF3B3B;
    public boolean showLockedSlotsForeground = true;
    public int lockedSlotIconStyle = 0;
    public boolean lockSlotDisableUserInteraction = false;
    public boolean lockSlotDisableQuickMoveAndThrow = true;
    public boolean lockSlotAllowPickupIntoEmpty = false;
    public java.util.Set<Integer> lockedPlayerSlots = new java.util.HashSet<>();
    public java.util.Set<Integer> emptyLockedPlayerSlots = new java.util.HashSet<>();
    public java.util.Map<Integer, LockedSlotTemplate> lockedSlotTemplates = new java.util.HashMap<>();

    public static void load() {
        if (Files.exists(CONFIG_PATH)) {
            try {
                String rawJson = Files.readString(CONFIG_PATH);
                InventoryConfig loaded = GSON.fromJson(rawJson, InventoryConfig.class);
                if (loaded != null) {
                    if (!rawJson.contains("\"containerPreviewEnabled\"")) {
                        loaded.containerPreviewEnabled = true;
                        loaded.containerPreviewShulkerBox = true;
                        loaded.containerPreviewShowShulkerBar = true;
                        loaded.containerPreviewBundle = true;
                    }
                    if (!rawJson.contains("\"enhancedItemTooltipsEnabled\"")) {
                        loaded.enhancedItemTooltipsEnabled = true;
                        loaded.enhancedTooltipHideItemEffects = false;
                        loaded.enhancedTooltipUseWhenAppliedForAbsorption = true;
                        loaded.enhancedTooltipHideHeartRate = false;
                    }
                    if (!rawJson.contains("\"elytraQuickswapEnabled\"")) {
                        loaded.elytraQuickswapEnabled = true;
                    }
                    if (!rawJson.contains("\"autoRefillEnabled\"")) {
                        loaded.autoRefillEnabled = true;
                        loaded.autoRefillDroppedItems = false;
                        loaded.autoRefillStackThreshold = 0;
                        loaded.autoRefillBeforeBreak = true;
                        loaded.autoRefillDamageThreshold = 10;
                        loaded.autoRefillDamagePercentage = false;
                        loaded.autoRefillAllowUnenchantedBreak = false;
                        loaded.autoRefillAllowTierBreak = false;
                        loaded.autoRefillMaxBreakTier = BreakableGearTier.GOLD;
                        loaded.autoRefillAllowLoyalty = false;
                        loaded.autoRefillAnyFood = false;
                        loaded.autoRefillFoodHigherHungerFirst = true;
                    }
                    if (loaded.autoRefillMaxBreakTier == null) {
                        loaded.autoRefillMaxBreakTier = BreakableGearTier.GOLD;
                    }
                    if (loaded.autoRefillBlacklist == null) {
                        loaded.autoRefillBlacklist = new java.util.ArrayList<>();
                    }
                    if (!rawJson.contains("\"inventorySortingEnabled\"")) {
                        loaded.inventorySortingEnabled = true;
                        loaded.sortShowButtons = true;
                        loaded.sortIncludeHotbarByDefault = false;
                        loaded.enableSlotLocking = true;
                        loaded.showLockedSlotsBackground = true;
                        loaded.showLockedSlotsForeground = true;
                        loaded.lockSlotDisableQuickMoveAndThrow = true;
                        loaded.enableContainerSearch = true;
                        loaded.enableQuickMoveStack = true;
                        loaded.enableQuickMoveMatching = true;
                        loaded.enableQuickMoveAll = true;
                        loaded.enableBundleDragTransfer = true;
                        loaded.reverseBundleDragButtons = false;
                        loaded.enableScrollTransfer = true;
                    }
                    if (loaded.lockedPlayerSlots == null) {
                        loaded.lockedPlayerSlots = new java.util.HashSet<>();
                    }
                    if (loaded.emptyLockedPlayerSlots == null) {
                        loaded.emptyLockedPlayerSlots = new java.util.HashSet<>();
                    }
                    INSTANCE = loaded;
                }
            } catch (Exception ignored) {
            }
        }
        save();
    }

    public static final class LockedSlotTemplate {
        public String itemId;
        public String enchantSignature;

        public LockedSlotTemplate(String itemId, String enchantSignature) {
            this.itemId = itemId;
            this.enchantSignature = enchantSignature;
        }
    }

    public enum BreakableGearTier {
        WOOD_LEATHER("Wood / Leather"),
        STONE_CHAIN("Stone / Chainmail"),
        COPPER("Copper"),
        IRON("Iron"),
        GOLD("Gold"),
        DIAMOND("Diamond"),
        NETHERITE("Netherite");

        private final String displayName;

        BreakableGearTier(String displayName) {
            this.displayName = displayName;
        }

        public String getDisplayName() {
            return this.displayName;
        }
    }

    public static void save() {
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            Files.writeString(CONFIG_PATH, GSON.toJson(INSTANCE));
        } catch (Exception ignored) {
        }
    }
}
