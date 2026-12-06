package com.lockjinns.inventory.client.config;

import com.google.gson.Gson;
import com.lockjinns.core.config.BaseConfigScreen;
import com.lockjinns.core.config.LockConfigRegistry;
import com.lockjinns.inventory.client.LockInventoryClient;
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
            InventoryConfig.INSTANCE = new InventoryConfig();
            boolean changed = false;
            for (KeyMapping mapping : new KeyMapping[]{
                    LockInventoryClient.cycleDownKey,
                    LockInventoryClient.cycleUpKey,
                    LockInventoryClient.wholeHotbarModifierKey,
                    LockInventoryClient.elytraQuickswapToggleKey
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
            String downStr = LockInventoryClient.cycleDownKey != null
                    ? LockInventoryClient.cycleDownKey.saveString()
                    : "";
            String upStr = LockInventoryClient.cycleUpKey != null
                    ? LockInventoryClient.cycleUpKey.saveString()
                    : "";
            String modStr = LockInventoryClient.wholeHotbarModifierKey != null
                    ? LockInventoryClient.wholeHotbarModifierKey.saveString()
                    : "";
            String swapToggleStr = LockInventoryClient.elytraQuickswapToggleKey != null
                    ? LockInventoryClient.elytraQuickswapToggleKey.saveString()
                    : "";
            return downStr + "|" + upStr + "|" + modStr + "|" + swapToggleStr + "\n" + SNAPSHOT_GSON.toJson(InventoryConfig.INSTANCE);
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
                    LockInventoryClient.elytraQuickswapToggleKey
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
