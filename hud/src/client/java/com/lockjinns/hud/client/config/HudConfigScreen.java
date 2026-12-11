package com.lockjinns.hud.client.config;

import com.google.gson.Gson;
import com.lockjinns.core.config.BaseConfigScreen;
import com.lockjinns.core.config.LockConfigRegistry;
import com.lockjinns.core.config.WarningSoundType;
import com.lockjinns.hud.client.hud.HeldItemTooltipHud;
import com.lockjinns.hud.client.hud.NotificationWarningHud;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

public class HudConfigScreen extends BaseConfigScreen {
    public static final LockConfigRegistry.ModuleConfigProvider PROVIDER = new LockConfigRegistry.ModuleConfigProvider() {
        @Override
        public String getModuleName() {
            return "Lock's HUD";
        }

        @Override
        public void buildGroups(BaseConfigScreen screen, List<ConfigGroup> outGroups) {
            appendGroups(screen, outGroups);
        }

        @Override
        public void onSave() {
            HudConfig.save();
            HeldItemTooltipHud.invalidate();
            EntityPortraitConfig.save();
        }

        @Override
        public void onResetAll() {
            HudConfig.INSTANCE = new HudConfig();
        }

        @Override
        public String createSnapshot() {
            return SNAPSHOT_GSON.toJson(HudConfig.INSTANCE);
        }

        @Override
        public void restoreSnapshot(String snapshot) {
            try {
                HudConfig restored = SNAPSHOT_GSON.fromJson(snapshot, HudConfig.class);
                if (restored != null) {
                    HudConfig.INSTANCE = restored;
                }
            } catch (Exception ignored) {
            }
        }
    };
    private static final HudConfig DEFAULTS = new HudConfig();
    private final String initialSnapshotJson;
    private static final Gson SNAPSHOT_GSON = new Gson();

    public HudConfigScreen(Screen parent) {
        super(Component.literal("Lock's HUD Settings"), parent);
        this.initialSnapshotJson = SNAPSHOT_GSON.toJson(HudConfig.INSTANCE);
    }

    public static void appendGroups(BaseConfigScreen screen, List<ConfigGroup> outGroups) {
        HudConfig cfg = HudConfig.INSTANCE;

        // 1. Experience & Locator Bar
        ConfigGroup expLocator = new ConfigGroup("Experience & Locator Bar");
        expLocator.add(screen.toggle("Custom Experience & Locator Bar", "Enables custom XP bar, locator icons, player heads, and hazard outlines", () -> cfg.expLocatorEnabled, v -> cfg.expLocatorEnabled = v, () -> DEFAULTS.expLocatorEnabled));
        expLocator.add(screen.toggle("Always Show XP & Level", "Keeps XP bar and level visible even when Locator Bar is active", () -> cfg.alwaysShowExpAndLevel, v -> cfg.alwaysShowExpAndLevel = v, () -> DEFAULTS.alwaysShowExpAndLevel).dependsOn(() -> cfg.expLocatorEnabled));
        expLocator.add(screen.modeSwitch("EXP Level Style", "Render the center experience level using compact tiny numbers or vanilla's large font", "Custom", "Vanilla", () -> cfg.customTinyExpLevel, v -> cfg.customTinyExpLevel = v, () -> DEFAULTS.customTinyExpLevel).dependsOn(() -> cfg.expLocatorEnabled && cfg.alwaysShowExpAndLevel));
        expLocator.add(screen.toggle("Always Show Locator Icons", "Overlays Locator Bar player icons on top of XP and Jump bars", () -> cfg.alwaysShowLocator, v -> cfg.alwaysShowLocator = v, () -> DEFAULTS.alwaysShowLocator).dependsOn(() -> cfg.expLocatorEnabled));
        expLocator.add(screen.toggle("Player Heads on Locator", "Use player head icons on Locator Bar", () -> cfg.locatorPlayerHeads, v -> cfg.locatorPlayerHeads = v, () -> DEFAULTS.locatorPlayerHeads).dependsOn(() -> cfg.expLocatorEnabled));
        expLocator.add(screen.toggle("Hazard Outline on XP Bar", "Shows a frost or flame border around the XP bar when freezing or burning", () -> cfg.expHazardOverlay, v -> cfg.expHazardOverlay = v, () -> DEFAULTS.expHazardOverlay).dependsOn(() -> cfg.expLocatorEnabled));
        outGroups.add(expLocator);

        // 2. Health Points
        ConfigGroup health = new ConfigGroup("Health Points");
        health.add(screen.toggle("Custom Health Points", "Replaces vanilla health with tiered single-row hearts", () -> cfg.healthEnabled, v -> cfg.healthEnabled = v, () -> DEFAULTS.healthEnabled));
        health.add(screen.toggle("Health Multiplier Badge", "Shows 2x badge when total health exceeds 20 HP", () -> cfg.healthMultiplierBadge, v -> cfg.healthMultiplierBadge = v, () -> DEFAULTS.healthMultiplierBadge).dependsOn(() -> cfg.healthEnabled));
        health.add(screen.toggle("Absorption Hearts", "Overlays golden absorption hearts on the health bar", () -> cfg.healthAbsorptionHearts, v -> cfg.healthAbsorptionHearts = v, () -> DEFAULTS.healthAbsorptionHearts).dependsOn(() -> cfg.healthEnabled));
        health.add(screen.toggle("Numeric Health Points", "Displays exact HP above the health bar", () -> cfg.healthNumericText, v -> cfg.healthNumericText = v, () -> DEFAULTS.healthNumericText).dependsOn(() -> cfg.healthEnabled));
        outGroups.add(health);

        // 3. Hunger & Saturation
        ConfigGroup hunger = new ConfigGroup("Hunger & Saturation");
        hunger.add(screen.toggle("Custom Hunger & Saturation", "Replaces vanilla hunger bar with custom saturation display", () -> cfg.hungerEnabled, v -> cfg.hungerEnabled = v, () -> DEFAULTS.hungerEnabled));
        hunger.add(screen.toggle("Held Food Preview", "Show preview of hunger, saturation, and heal", () -> cfg.hungerFoodPreview, v -> cfg.hungerFoodPreview = v, () -> DEFAULTS.hungerFoodPreview).dependsOn(() -> cfg.hungerEnabled));
        hunger.add(screen.toggle("Numeric Hunger & Saturation", "Displays hunger+saturation/20 above the hunger bar", () -> cfg.hungerNumericText, v -> cfg.hungerNumericText = v, () -> DEFAULTS.hungerNumericText).dependsOn(() -> cfg.hungerEnabled));
        outGroups.add(hunger);

        // 4. Mount Health
        ConfigGroup mountHealth = new ConfigGroup("Mount Health");
        mountHealth.add(screen.toggle("Custom Mount Health", "Replaces vanilla mount hearts with custom configurable mount hearts", () -> cfg.mountHealthEnabled, v -> cfg.mountHealthEnabled = v, () -> DEFAULTS.mountHealthEnabled));
        mountHealth.add(screen.toggle("Single-Row Heart Stacking", "Stacks mount HP >20 on one row with a 2x/3x badge (OFF = multi-row)", () -> cfg.mountHealthSingleRowStack, v -> cfg.mountHealthSingleRowStack = v, () -> DEFAULTS.mountHealthSingleRowStack).dependsOn(() -> cfg.mountHealthEnabled));
        mountHealth.add(screen.toggle("Numeric Mount Health Points", "Displays exact mount HP fraction above the mount hearts", () -> cfg.mountHealthNumericText, v -> cfg.mountHealthNumericText = v, () -> DEFAULTS.mountHealthNumericText).dependsOn(() -> cfg.mountHealthEnabled));
        outGroups.add(mountHealth);

        // 5. Armor & Toughness
        ConfigGroup armor = new ConfigGroup("Armor & Toughness");
        armor.add(screen.toggle("Custom Armor", "Replaces vanilla armor with tiered single-row armors", () -> cfg.armorEnabled, v -> cfg.armorEnabled = v, () -> DEFAULTS.armorEnabled));
        armor.add(screen.toggle("Material-Based Colors", "Colors armor shields based on equipped gear materials", () -> cfg.armorMaterialColors, v -> cfg.armorMaterialColors = v, () -> DEFAULTS.armorMaterialColors).dependsOn(() -> cfg.armorEnabled));
        armor.add(screen.toggle("Armor Multiplier Badge", "Shows 2x badge when armor exceeds 20 AP", () -> cfg.armorMultiplierBadge, v -> cfg.armorMultiplierBadge = v, () -> DEFAULTS.armorMultiplierBadge).dependsOn(() -> cfg.armorEnabled));
        armor.add(screen.toggle("Numeric Armor", "Displays exact armor value above the armor bar", () -> cfg.armorNumericText, v -> cfg.armorNumericText = v, () -> DEFAULTS.armorNumericText).dependsOn(() -> cfg.armorEnabled));
        armor.add(screen.toggle("Custom Toughness", "Displays custom armor toughness shields above hunger", () -> cfg.toughnessEnabled, v -> cfg.toughnessEnabled = v, () -> DEFAULTS.toughnessEnabled));
        armor.add(screen.toggle("Hide Empty Toughness", "Only shows filled/half toughness icons instead of empty outlines", () -> cfg.toughnessHideEmpty, v -> cfg.toughnessHideEmpty = v, () -> DEFAULTS.toughnessHideEmpty).dependsOn(() -> cfg.toughnessEnabled));
        armor.add(screen.toggle("Numeric Toughness", "Displays exact toughness value above the toughness bar", () -> cfg.toughnessNumericText, v -> cfg.toughnessNumericText = v, () -> DEFAULTS.toughnessNumericText).dependsOn(() -> cfg.toughnessEnabled));
        outGroups.add(armor);

        // 6. Bedrock Paperdoll
        ConfigGroup paperdoll = new ConfigGroup("Bedrock Paperdoll");
        paperdoll.add(screen.toggle("Paperdoll", "Renders mini 3D player model on the HUD", () -> cfg.paperdollEnabled, v -> cfg.paperdollEnabled = v, () -> DEFAULTS.paperdollEnabled));
        paperdoll.add(screen.toggle("Actions Only", "Show only while sprinting, sneaking, swimming, or gliding", () -> cfg.paperdollOnAction, v -> cfg.paperdollOnAction = v, () -> DEFAULTS.paperdollOnAction).dependsOn(() -> cfg.paperdollEnabled));
        paperdoll.add(screen.scaleSlider("Size Scale", "Scales the paperdoll HUD from 50% to 200%", 50, 200, () -> cfg.paperdollScale, v -> cfg.paperdollScale = v, () -> DEFAULTS.paperdollScale).dependsOn(() -> cfg.paperdollEnabled));
        paperdoll.add(screen.anchor("Screen corner or edge anchor for the paperdoll HUD", () -> cfg.paperdollAnchor, v -> cfg.paperdollAnchor = v, () -> DEFAULTS.paperdollAnchor).dependsOn(() -> cfg.paperdollEnabled));
        paperdoll.add(screen.offset("X Offset", "Horizontal pixel offset from anchor", () -> cfg.paperdollOffsetX, v -> cfg.paperdollOffsetX = v, () -> DEFAULTS.paperdollOffsetX).dependsOn(() -> cfg.paperdollEnabled));
        paperdoll.add(screen.offset("Y Offset", "Vertical pixel offset from anchor", () -> cfg.paperdollOffsetY, v -> cfg.paperdollOffsetY = v, () -> DEFAULTS.paperdollOffsetY).dependsOn(() -> cfg.paperdollEnabled));
        outGroups.add(paperdoll);

        // 7. Equipment & Durability
        ConfigGroup durability = new ConfigGroup("Equipment & Durability");
        durability.add(screen.toggle("Equipment & Durability HUD", "Shows equipped armor, held tools, totems, and ammo", () -> cfg.durabilityEnabled, v -> cfg.durabilityEnabled = v, () -> DEFAULTS.durabilityEnabled));
        durability.add(screen.enumCycle("Display Mode", "Switch between Icon Only, Percentage, or Current/Max Durability", DurabilityDisplayMode.values(), DurabilityDisplayMode::getDisplayName, () -> cfg.durabilityDisplayMode, v -> cfg.durabilityDisplayMode = v, () -> DEFAULTS.durabilityDisplayMode).dependsOn(() -> cfg.durabilityEnabled));
        durability.add(screen.toggle("Color-Coded Status", "Colors durability text green, yellow, or red by condition", () -> cfg.durabilityColorCoded, v -> cfg.durabilityColorCoded = v, () -> DEFAULTS.durabilityColorCoded).dependsOn(() -> cfg.durabilityEnabled));
        durability.add(screen.anchor("Screen corner or edge anchor for equipment & durability HUD", () -> cfg.durabilityAnchor, v -> cfg.durabilityAnchor = v, () -> DEFAULTS.durabilityAnchor).dependsOn(() -> cfg.durabilityEnabled));
        durability.add(screen.offset("X Offset", "Horizontal pixel offset from anchor", () -> cfg.durabilityOffsetX, v -> cfg.durabilityOffsetX = v, () -> DEFAULTS.durabilityOffsetX).dependsOn(() -> cfg.durabilityEnabled));
        durability.add(screen.offset("Y Offset", "Vertical pixel offset from anchor", () -> cfg.durabilityOffsetY, v -> cfg.durabilityOffsetY = v, () -> DEFAULTS.durabilityOffsetY).dependsOn(() -> cfg.durabilityEnabled));
        outGroups.add(durability);
        // 8. Notification Warnings
        ConfigGroup warnings = new ConfigGroup("Notification Warnings");
        warnings.add(screen.toggle("Low Durability Warning", "Alerts you when equipped armor or held tools drop below threshold", () -> cfg.durabilityWarningEnabled, v -> cfg.durabilityWarningEnabled = v, () -> DEFAULTS.durabilityWarningEnabled));
        warnings.add(screen.scaleSlider("Durability Threshold", "Durability percentage that triggers the first low-durability alert", 5, 50, () -> cfg.durabilityWarningThreshold, v -> {
            cfg.durabilityWarningThreshold = v;
            if (cfg.durabilityWarningRepeatStep - v == Math.abs(cfg.durabilityWarningRepeatStep - v) && cfg.durabilityWarningRepeatStep != v) {
                cfg.durabilityWarningRepeatStep = v;
            }
        }, () -> DEFAULTS.durabilityWarningThreshold).dependsOn(() -> cfg.durabilityWarningEnabled));
        warnings.add(screen.intSlider("Durability Warn Every", "Repeats low-durability alert after each percentage spent (max = Durability Threshold)", 1, () -> Math.max(1, cfg.durabilityWarningThreshold), "%", () -> cfg.durabilityWarningRepeatStep, v -> cfg.durabilityWarningRepeatStep = v, () -> DEFAULTS.durabilityWarningRepeatStep).dependsOn(() -> cfg.durabilityWarningEnabled));
        Runnable previewDurability = () -> NotificationWarningHud.previewAlertSound(
                cfg.durabilityWarningSound,
                cfg.durabilityWarningNote,
                cfg.durabilityWarningRings,
                cfg.durabilityWarningSpacingMs,
                cfg.durabilityWarningVolume
        );
        warnings.add(screen.intSlider("Durability Sound Rings", "Number of note-block rings for low durability alerts (0 = Off, 1–3 = Rings)", 0, () -> 3, " rings", () -> cfg.durabilityWarningRings, v -> {
            if (cfg.durabilityWarningRings != v) {
                cfg.durabilityWarningRings = v;
                previewDurability.run();
            }
        }, () -> DEFAULTS.durabilityWarningRings).dependsOn(() -> cfg.durabilityWarningEnabled));
        warnings.add(screen.intSlider("Durability Ring Spacing", "Delay in milliseconds between each warning ring (50ms to 1000ms; default 200ms)", 50, () -> 1000, "ms", () -> cfg.durabilityWarningSpacingMs, v -> {
            if (cfg.durabilityWarningSpacingMs != v) {
                cfg.durabilityWarningSpacingMs = v;
                previewDurability.run();
            }
        }, () -> DEFAULTS.durabilityWarningSpacingMs).dependsOn(() -> cfg.durabilityWarningEnabled && cfg.durabilityWarningRings != 0));
        warnings.add(screen.enumCycle("Durability Instrument", "Note-block instrument played for low durability alerts", WarningSoundType.values(), WarningSoundType::getDisplayName, () -> cfg.durabilityWarningSound, v -> {
            if (cfg.durabilityWarningSound != v) {
                cfg.durabilityWarningSound = v;
                previewDurability.run();
            }
        }, () -> DEFAULTS.durabilityWarningSound).dependsOn(() -> cfg.durabilityWarningEnabled && cfg.durabilityWarningRings != 0));
        warnings.add(screen.intSlider("Durability Note", "Note-block pitch clicks (0–24, identical to right-clicking a Note Block)", 0, () -> 24, " note", () -> cfg.durabilityWarningNote, v -> {
            if (cfg.durabilityWarningNote != v) {
                cfg.durabilityWarningNote = v;
                previewDurability.run();
            }
        }, () -> DEFAULTS.durabilityWarningNote).dependsOn(() -> cfg.durabilityWarningEnabled && cfg.durabilityWarningRings != 0));
        warnings.add(screen.scaleSlider("Durability Alert Volume", "Volume of the low durability warning sound from 0% to 100%", 0, 100, () -> cfg.durabilityWarningVolume, v -> {
            if (cfg.durabilityWarningVolume != v) {
                cfg.durabilityWarningVolume = v;
                previewDurability.run();
            }
        }, () -> DEFAULTS.durabilityWarningVolume).dependsOn(() -> cfg.durabilityWarningEnabled && cfg.durabilityWarningRings != 0));

        Runnable previewInventory = () -> NotificationWarningHud.previewAlertSound(
                cfg.inventoryWarningSound,
                cfg.inventoryWarningNote,
                cfg.inventoryWarningRings,
                cfg.inventoryWarningSpacingMs,
                cfg.inventoryWarningVolume
        );
        warnings.add(screen.toggle("Inventory Full Warning", "Alerts you when your inventory slots fill past the configured threshold", () -> cfg.inventoryWarningEnabled, v -> cfg.inventoryWarningEnabled = v, () -> DEFAULTS.inventoryWarningEnabled));
        warnings.add(screen.scaleSlider("Inventory Threshold", "Occupied inventory percentage that triggers the alert (100% = full only)", 50, 100, () -> cfg.inventoryWarningThreshold, v -> cfg.inventoryWarningThreshold = v, () -> DEFAULTS.inventoryWarningThreshold).dependsOn(() -> cfg.inventoryWarningEnabled));
        warnings.add(screen.intSlider("Inventory Warn Every", "Repeats alert as more inventory slots fill up", 1, () -> 25, "%", () -> cfg.inventoryWarningRepeatStep, v -> cfg.inventoryWarningRepeatStep = v, () -> DEFAULTS.inventoryWarningRepeatStep).dependsOn(() -> cfg.inventoryWarningEnabled));
        warnings.add(screen.intSlider("Inventory Sound Rings", "Number of note-block rings for inventory full alerts (0 = Off, 1–3 = Rings)", 0, () -> 3, " rings", () -> cfg.inventoryWarningRings, v -> {
            if (cfg.inventoryWarningRings != v) {
                cfg.inventoryWarningRings = v;
                previewInventory.run();
            }
        }, () -> DEFAULTS.inventoryWarningRings).dependsOn(() -> cfg.inventoryWarningEnabled));
        warnings.add(screen.intSlider("Inventory Ring Spacing", "Delay in milliseconds between each warning ring (50ms to 1000ms; default 200ms)", 50, () -> 1000, "ms", () -> cfg.inventoryWarningSpacingMs, v -> {
            if (cfg.inventoryWarningSpacingMs != v) {
                cfg.inventoryWarningSpacingMs = v;
                previewInventory.run();
            }
        }, () -> DEFAULTS.inventoryWarningSpacingMs).dependsOn(() -> cfg.inventoryWarningEnabled && cfg.inventoryWarningRings != 0));
        warnings.add(screen.enumCycle("Inventory Instrument", "Note-block instrument played for inventory full alerts", WarningSoundType.values(), WarningSoundType::getDisplayName, () -> cfg.inventoryWarningSound, v -> {
            if (cfg.inventoryWarningSound != v) {
                cfg.inventoryWarningSound = v;
                previewInventory.run();
            }
        }, () -> DEFAULTS.inventoryWarningSound).dependsOn(() -> cfg.inventoryWarningEnabled && cfg.inventoryWarningRings != 0));
        warnings.add(screen.intSlider("Inventory Note", "Note-block pitch clicks (0–24, identical to right-clicking a Note Block)", 0, () -> 24, " note", () -> cfg.inventoryWarningNote, v -> {
            if (cfg.inventoryWarningNote != v) {
                cfg.inventoryWarningNote = v;
                previewInventory.run();
            }
        }, () -> DEFAULTS.inventoryWarningNote).dependsOn(() -> cfg.inventoryWarningEnabled && cfg.inventoryWarningRings != 0));
        warnings.add(screen.scaleSlider("Inventory Alert Volume", "Volume of the inventory warning sound from 0% to 100%", 0, 100, () -> cfg.inventoryWarningVolume, v -> {
            if (cfg.inventoryWarningVolume != v) {
                cfg.inventoryWarningVolume = v;
                previewInventory.run();
            }
        }, () -> DEFAULTS.inventoryWarningVolume).dependsOn(() -> cfg.inventoryWarningEnabled && cfg.inventoryWarningRings != 0));

        warnings.add(screen.scaleSlider("Size Scale", "Scales warning notifications from 50% to 200%", 50, 200, () -> cfg.warningScale, v -> cfg.warningScale = v, () -> DEFAULTS.warningScale).dependsOn(() -> cfg.durabilityWarningEnabled || cfg.inventoryWarningEnabled));
        warnings.add(screen.anchor("Screen corner or edge anchor for warning notifications", () -> cfg.warningAnchor, v -> cfg.warningAnchor = v, () -> DEFAULTS.warningAnchor).dependsOn(() -> cfg.durabilityWarningEnabled || cfg.inventoryWarningEnabled));
        warnings.add(screen.offset("X Offset", "Horizontal pixel offset from anchor", () -> cfg.warningOffsetX, v -> cfg.warningOffsetX = v, () -> DEFAULTS.warningOffsetX).dependsOn(() -> cfg.durabilityWarningEnabled || cfg.inventoryWarningEnabled));
        warnings.add(screen.offset("Y Offset", "Vertical pixel offset from anchor", () -> cfg.warningOffsetY, v -> cfg.warningOffsetY = v, () -> DEFAULTS.warningOffsetY).dependsOn(() -> cfg.durabilityWarningEnabled || cfg.inventoryWarningEnabled));
        outGroups.add(warnings);
        // 9. Held Item Tooltip
        ConfigGroup heldTooltip = new ConfigGroup("Held Item Tooltip");
        heldTooltip.add(screen.toggle("Held Item Tooltip", "Briefly displays item details when switching hotbar items", () -> cfg.heldItemTooltipEnabled, v -> cfg.heldItemTooltipEnabled = v, () -> DEFAULTS.heldItemTooltipEnabled));
        heldTooltip.add(screen.toggle("Container Contents Preview", "Shows contents preview for Shulker Boxes and Bundles", () -> cfg.heldItemTooltipShowContainerContents, v -> cfg.heldItemTooltipShowContainerContents = v, () -> DEFAULTS.heldItemTooltipShowContainerContents).dependsOn(() -> cfg.heldItemTooltipEnabled));
        heldTooltip.add(screen.modeSwitch("Shulker Preview Style", "Display Shulker Box contents as an item icon grid or vanilla text lines", "Icons", "Text", () -> cfg.heldItemTooltipShulkerIcons, v -> cfg.heldItemTooltipShulkerIcons = v, () -> DEFAULTS.heldItemTooltipShulkerIcons).dependsOn(() -> cfg.heldItemTooltipEnabled && cfg.heldItemTooltipShowContainerContents));
        heldTooltip.add(screen.toggle("Hide Empty Shulker Slots", "Only shows occupied item slots instead of empty boxes in Extended icon view", () -> cfg.heldItemTooltipHideEmptyShulkerSlots, v -> cfg.heldItemTooltipHideEmptyShulkerSlots = v, () -> DEFAULTS.heldItemTooltipHideEmptyShulkerSlots).dependsOn(() -> cfg.heldItemTooltipEnabled && cfg.heldItemTooltipShowContainerContents && cfg.heldItemTooltipShulkerIcons && cfg.heldItemTooltipShowAllContainerContents));
        heldTooltip.add(screen.toggle("Container Fill Bar", "Shows a color-coded capacity bar below Shulker Box and Bundle slot grids", () -> cfg.heldItemTooltipShowShulkerBar, v -> cfg.heldItemTooltipShowShulkerBar = v, () -> DEFAULTS.heldItemTooltipShowShulkerBar).dependsOn(() -> cfg.heldItemTooltipEnabled && cfg.heldItemTooltipShowContainerContents && cfg.heldItemTooltipShulkerIcons));
        heldTooltip.add(screen.modeSwitch("Container Preview Mode", "Show all items inside Shulker Boxes & Bundles or match vanilla's preview limit", "Extended", "Vanilla", () -> cfg.heldItemTooltipShowAllContainerContents, v -> cfg.heldItemTooltipShowAllContainerContents = v, () -> DEFAULTS.heldItemTooltipShowAllContainerContents).dependsOn(() -> cfg.heldItemTooltipEnabled && cfg.heldItemTooltipShowContainerContents));
        heldTooltip.add(screen.toggle("Absorption 'When Applied' Text", "Shows vanilla 'When Applied' text instead of golden absorption hearts", () -> cfg.heldItemTooltipUseWhenAppliedForAbsorption, v -> cfg.heldItemTooltipUseWhenAppliedForAbsorption = v, () -> DEFAULTS.heldItemTooltipUseWhenAppliedForAbsorption).dependsOn(() -> cfg.heldItemTooltipEnabled));
        heldTooltip.add(screen.toggle("Hide Heart/Sec Rate", "Hides regeneration, poison, and wither heart/sec rate icons", () -> cfg.heldItemTooltipHideHeartRate, v -> cfg.heldItemTooltipHideHeartRate = v, () -> DEFAULTS.heldItemTooltipHideHeartRate).dependsOn(() -> cfg.heldItemTooltipEnabled));
        heldTooltip.add(screen.toggle("Hide Item Effects", "Hides status effect lines from the held-item tooltip", () -> cfg.heldItemTooltipHideItemEffects, v -> cfg.heldItemTooltipHideItemEffects = v, () -> DEFAULTS.heldItemTooltipHideItemEffects).dependsOn(() -> cfg.heldItemTooltipEnabled));
        heldTooltip.add(screen.scaleSlider("Size Scale", "Scales the held-item tooltip from 50% to 200%", 50, 200, () -> cfg.heldItemTooltipScale, v -> cfg.heldItemTooltipScale = v, () -> DEFAULTS.heldItemTooltipScale).dependsOn(() -> cfg.heldItemTooltipEnabled));
        heldTooltip.add(screen.offset("X Offset", "Horizontal pixel offset for the held-item tooltip", () -> cfg.heldItemTooltipOffsetX, v -> cfg.heldItemTooltipOffsetX = v, () -> DEFAULTS.heldItemTooltipOffsetX).dependsOn(() -> cfg.heldItemTooltipEnabled));
        heldTooltip.add(screen.offset("Y Offset", "Vertical pixel offset for the held-item tooltip", () -> cfg.heldItemTooltipOffsetY, v -> cfg.heldItemTooltipOffsetY = v, () -> DEFAULTS.heldItemTooltipOffsetY).dependsOn(() -> cfg.heldItemTooltipEnabled));
        outGroups.add(heldTooltip);
        // 10. Status Effects
        ConfigGroup effects = new ConfigGroup("Status Effects");
        effects.add(screen.toggle("Status Effects", "Renders active status effects with timer bars", () -> cfg.effectsEnabled, v -> cfg.effectsEnabled = v, () -> DEFAULTS.effectsEnabled));
        effects.add(screen.enumCycle("Timer Display", "Switch between shrinking Bar, MM:SS Timer text, or Both", EffectTimerMode.values(), EffectTimerMode::getDisplayName, () -> cfg.effectsTimerMode, v -> cfg.effectsTimerMode = v, () -> DEFAULTS.effectsTimerMode).dependsOn(() -> cfg.effectsEnabled));
        effects.add(screen.scaleSlider("Size Scale", "Scales status effect boxes from 50% to 200%", 50, 200, () -> cfg.effectsScale, v -> cfg.effectsScale = v, () -> DEFAULTS.effectsScale).dependsOn(() -> cfg.effectsEnabled));
        effects.add(screen.anchor("Screen corner or edge anchor for status effects", () -> cfg.effectsAnchor, v -> cfg.effectsAnchor = v, () -> DEFAULTS.effectsAnchor).dependsOn(() -> cfg.effectsEnabled));
        effects.add(screen.offset("X Offset", "Horizontal pixel offset from anchor", () -> cfg.effectsOffsetX, v -> cfg.effectsOffsetX = v, () -> DEFAULTS.effectsOffsetX).dependsOn(() -> cfg.effectsEnabled));
        effects.add(screen.offset("Y Offset", "Vertical pixel offset from anchor", () -> cfg.effectsOffsetY, v -> cfg.effectsOffsetY = v, () -> DEFAULTS.effectsOffsetY).dependsOn(() -> cfg.effectsEnabled));
        outGroups.add(effects);
        // 11. Item Pickup Notifier
        ConfigGroup pickup = new ConfigGroup("Item Pickup Notifier");
        pickup.add(screen.toggle("Pickup Notifier", "Displays a feed of recently collected items", () -> cfg.pickupEnabled, v -> cfg.pickupEnabled = v, () -> DEFAULTS.pickupEnabled));
        pickup.add(screen.toggle("Stack Duplicate Pickups", "Combines repeated pickups of the same item into one row", () -> cfg.pickupStackDuplicates, v -> cfg.pickupStackDuplicates = v, () -> DEFAULTS.pickupStackDuplicates).dependsOn(() -> cfg.pickupEnabled));
        pickup.add(screen.scaleSlider("Size Scale", "Scales pickup notifications from 50% to 200%", 50, 200, () -> cfg.pickupScale, v -> cfg.pickupScale = v, () -> DEFAULTS.pickupScale).dependsOn(() -> cfg.pickupEnabled));
        pickup.add(screen.anchor("Screen corner or edge anchor for pickup notifications", () -> cfg.pickupAnchor, v -> cfg.pickupAnchor = v, () -> DEFAULTS.pickupAnchor).dependsOn(() -> cfg.pickupEnabled));
        pickup.add(screen.offset("X Offset", "Horizontal pixel offset from anchor", () -> cfg.pickupOffsetX, v -> cfg.pickupOffsetX = v, () -> DEFAULTS.pickupOffsetX).dependsOn(() -> cfg.pickupEnabled));
        pickup.add(screen.offset("Y Offset", "Vertical pixel offset from anchor", () -> cfg.pickupOffsetY, v -> cfg.pickupOffsetY = v, () -> DEFAULTS.pickupOffsetY).dependsOn(() -> cfg.pickupEnabled));
        outGroups.add(pickup);
        // 12. World Info Panel
        ConfigGroup worldInfo = new ConfigGroup("World Info Panel");
        worldInfo.add(screen.toggle("World Info Panel", "Displays coordinates, biome, direction, and world clock", () -> cfg.infoPanelEnabled, v -> cfg.infoPanelEnabled = v, () -> DEFAULTS.infoPanelEnabled));
        worldInfo.add(screen.toggle("Coordinates", "Shows current X, Y, Z block coordinates", () -> cfg.infoShowCoordinates, v -> cfg.infoShowCoordinates = v, () -> DEFAULTS.infoShowCoordinates).dependsOn(() -> cfg.infoPanelEnabled));
        worldInfo.add(screen.toggle("Biome", "Shows current biome name alongside coordinates", () -> cfg.infoShowBiome, v -> cfg.infoShowBiome = v, () -> DEFAULTS.infoShowBiome).dependsOn(() -> cfg.infoPanelEnabled));
        worldInfo.add(screen.toggle("Direction", "Shows 8-point cardinal facing direction", () -> cfg.infoShowDirection, v -> cfg.infoShowDirection = v, () -> DEFAULTS.infoShowDirection).dependsOn(() -> cfg.infoPanelEnabled));
        worldInfo.add(screen.modeSwitch("Direction Style", "Switch between full direction names (North) or initials (N)", "North", "N", () -> cfg.infoFullDirectionName, v -> cfg.infoFullDirectionName = v, () -> DEFAULTS.infoFullDirectionName).dependsOn(() -> cfg.infoPanelEnabled && cfg.infoShowDirection));
        worldInfo.add(screen.toggle("Day Counter", "Shows current world day number", () -> cfg.infoShowDayCounter, v -> cfg.infoShowDayCounter = v, () -> DEFAULTS.infoShowDayCounter).dependsOn(() -> cfg.infoPanelEnabled));
        worldInfo.add(screen.toggle("In-Game Clock", "Shows current 24-hour world time", () -> cfg.infoShowGameTime, v -> cfg.infoShowGameTime = v, () -> DEFAULTS.infoShowGameTime).dependsOn(() -> cfg.infoPanelEnabled));
        worldInfo.add(screen.modeSwitch("No-Clock Fallback", "Display when in dimensions without a day/night cycle", "Dimension", "--:--", () -> cfg.infoShowDimensionWithoutClock, v -> cfg.infoShowDimensionWithoutClock = v, () -> DEFAULTS.infoShowDimensionWithoutClock).dependsOn(() -> cfg.infoPanelEnabled && cfg.infoShowGameTime));
        worldInfo.add(screen.toggle("Show Icons", "Shows map, compass, and clock item icons beside each row", () -> cfg.infoShowIcons, v -> cfg.infoShowIcons = v, () -> DEFAULTS.infoShowIcons).dependsOn(() -> cfg.infoPanelEnabled));
        worldInfo.add(screen.toggle("Require Items", "Requires carrying a Map, Compass, or Clock to reveal each row", () -> cfg.infoRequireItems, v -> cfg.infoRequireItems = v, () -> DEFAULTS.infoRequireItems).dependsOn(() -> cfg.infoPanelEnabled));
        worldInfo.add(screen.scaleSlider("Size Scale", "Scales the world info panel from 50% to 200%", 50, 200, () -> cfg.infoPanelScale, v -> cfg.infoPanelScale = v, () -> DEFAULTS.infoPanelScale).dependsOn(() -> cfg.infoPanelEnabled));
        worldInfo.add(screen.anchor("Screen corner or edge anchor for world info panel", () -> cfg.infoPanelAnchor, v -> cfg.infoPanelAnchor = v, () -> DEFAULTS.infoPanelAnchor).dependsOn(() -> cfg.infoPanelEnabled));
        worldInfo.add(screen.offset("X Offset", "Horizontal pixel offset from anchor (drag or type)", () -> cfg.infoPanelOffsetX, v -> cfg.infoPanelOffsetX = v, () -> DEFAULTS.infoPanelOffsetX).dependsOn(() -> cfg.infoPanelEnabled));
        worldInfo.add(screen.offset("Y Offset", "Vertical pixel offset from anchor (drag or type)", () -> cfg.infoPanelOffsetY, v -> cfg.infoPanelOffsetY = v, () -> DEFAULTS.infoPanelOffsetY).dependsOn(() -> cfg.infoPanelEnabled));
        outGroups.add(worldInfo);
        // 13. Target Block/Entity Information
        ConfigGroup targetInfo = new ConfigGroup("Target Block/Entity Information");
        targetInfo.add(screen.toggle("Target Info HUD", "Shows block and entity details when looking at a target", () -> cfg.targetInfoEnabled, v -> cfg.targetInfoEnabled = v, () -> DEFAULTS.targetInfoEnabled));
        targetInfo.add(screen.toggle("Show Liquids", "Displays target info when looking at Water, Lava, and other fluids", () -> cfg.targetShowLiquids, v -> cfg.targetShowLiquids = v, () -> DEFAULTS.targetShowLiquids).dependsOn(() -> cfg.targetInfoEnabled));
        targetInfo.add(screen.intSlider("Container Pre-Sync Radius", "Quietly pre-syncs containers within this block radius on Jade-enabled servers", 0, () -> 10, " blocks", () -> cfg.targetPresyncRadius, v -> cfg.targetPresyncRadius = v, () -> DEFAULTS.targetPresyncRadius).dependsOn(() -> cfg.targetInfoEnabled));
        targetInfo.add(screen.toggle("Harvest Tool & Check", "Shows required tool and whether your held item can harvest it", () -> cfg.targetShowHarvestTool, v -> cfg.targetShowHarvestTool = v, () -> DEFAULTS.targetShowHarvestTool).dependsOn(() -> cfg.targetInfoEnabled));
        targetInfo.add(screen.enumCycle("Block Contents Display", "Show item icons, text details, both, or turn off stored block contents", BlockContentsDisplayMode.values(), BlockContentsDisplayMode::getDisplayName, () -> cfg.targetBlockContentsMode, v -> cfg.targetBlockContentsMode = v, () -> DEFAULTS.targetBlockContentsMode).dependsOn(() -> cfg.targetInfoEnabled));
        targetInfo.add(screen.toggle("Exact GUI Slots (≤9 Slots)", "Show every slot in its exact GUI layout for Chiseled Bookshelves, Furnaces, Brewing Stands, Hoppers, Dispensers, and Campfires", () -> cfg.targetSmallContainerExactLayout, v -> cfg.targetSmallContainerExactLayout = v, () -> DEFAULTS.targetSmallContainerExactLayout).dependsOn(() -> cfg.targetInfoEnabled && cfg.targetBlockContentsMode != null && cfg.targetBlockContentsMode.showsIcon()));
        targetInfo.add(screen.enumCycle("Chiseled Bookshelf Icon", "When Exact GUI Slots is OFF, choose between all 6 shelf slots or only the active hovered book", ChiseledBookshelfDisplayMode.values(), ChiseledBookshelfDisplayMode::getDisplayName, () -> cfg.targetChiseledBookshelfMode, v -> cfg.targetChiseledBookshelfMode = v, () -> DEFAULTS.targetChiseledBookshelfMode).dependsOn(() -> cfg.targetInfoEnabled && cfg.targetBlockContentsMode != null && cfg.targetBlockContentsMode.showsIcon() && !cfg.targetSmallContainerExactLayout));
        targetInfo.add(screen.intSlider("Large Container Max Icons", "Maximum merged item icons shown for Chests, Barrels, and Shulker Boxes (0 = none)", 0, () -> 54, " slots", () -> cfg.targetContainerMaxSlots, v -> cfg.targetContainerMaxSlots = v, () -> DEFAULTS.targetContainerMaxSlots).dependsOn(() -> cfg.targetInfoEnabled && cfg.targetBlockContentsMode != null && cfg.targetBlockContentsMode != BlockContentsDisplayMode.OFF));
        targetInfo.add(screen.toggle("Entity Information", "Displays targeted entity name, HP, armor, and effects", () -> cfg.targetShowEntities, v -> cfg.targetShowEntities = v, () -> DEFAULTS.targetShowEntities).dependsOn(() -> cfg.targetInfoEnabled));
        targetInfo.add(screen.action(
                "Entity Portrait Calibration",
                "Customize scale, position, and head angle for individual adult and baby mobs",
                "Customize...",
                () -> screen.getClient().gui.setScreen(new EntityPortraitConfigScreen(screen))
        ).dependsOn(() -> cfg.targetInfoEnabled && cfg.targetShowEntities));
        targetInfo.add(screen.modeSwitch("Entity Health Style", "Switch between a segmented Health Bar and single-row Hearts", "Hearts", "Health Bar", () -> cfg.targetEntityUseHearts, v -> cfg.targetEntityUseHearts = v, () -> DEFAULTS.targetEntityUseHearts).dependsOn(() -> cfg.targetInfoEnabled && cfg.targetShowEntities));
        targetInfo.add(screen.scaleSlider("Health Bar Dividers", "Percentage of max HP marked by each health bar divider (100% = off)", 5, 100, () -> cfg.targetHealthDividerPercent, v -> cfg.targetHealthDividerPercent = v, () -> DEFAULTS.targetHealthDividerPercent).dependsOn(() -> cfg.targetInfoEnabled && cfg.targetShowEntities && !cfg.targetEntityUseHearts));
        targetInfo.add(screen.toggle("Hostility Bar Colors", "ON: Color bar by Friendly/Neutral/Hostile | OFF: Color by HP%", () -> cfg.targetHostilityBarColors, v -> cfg.targetHostilityBarColors = v, () -> DEFAULTS.targetHostilityBarColors).dependsOn(() -> cfg.targetInfoEnabled && cfg.targetShowEntities && !cfg.targetEntityUseHearts));
        targetInfo.add(screen.barColorOption("Friendly Bar Color", "Health bar color for passive and tamed mobs", () -> cfg.targetFriendlyBarColor, v -> cfg.targetFriendlyBarColor = v, () -> DEFAULTS.targetFriendlyBarColor).dependsOn(() -> cfg.targetInfoEnabled && cfg.targetShowEntities && !cfg.targetEntityUseHearts && cfg.targetHostilityBarColors));
        targetInfo.add(screen.barColorOption("Neutral Bar Color", "Health bar color for neutral/provokable mobs", () -> cfg.targetNeutralBarColor, v -> cfg.targetNeutralBarColor = v, () -> DEFAULTS.targetNeutralBarColor).dependsOn(() -> cfg.targetInfoEnabled && cfg.targetShowEntities && !cfg.targetEntityUseHearts && cfg.targetHostilityBarColors));
        targetInfo.add(screen.barColorOption("Hostile Bar Color", "Health bar color for hostile and aggroed mobs", () -> cfg.targetHostileBarColor, v -> cfg.targetHostileBarColor = v, () -> DEFAULTS.targetHostileBarColor).dependsOn(() -> cfg.targetInfoEnabled && cfg.targetShowEntities && !cfg.targetEntityUseHearts && cfg.targetHostilityBarColors));
        targetInfo.add(screen.scaleSlider("Size Scale", "Scales the target info card from 50% to 200%", 50, 200, () -> cfg.targetInfoScale, v -> cfg.targetInfoScale = v, () -> DEFAULTS.targetInfoScale).dependsOn(() -> cfg.targetInfoEnabled));
        targetInfo.add(screen.anchor("Screen corner or edge anchor for target info", () -> cfg.targetInfoAnchor, v -> cfg.targetInfoAnchor = v, () -> DEFAULTS.targetInfoAnchor).dependsOn(() -> cfg.targetInfoEnabled));
        targetInfo.add(screen.offset("X Offset", "Horizontal pixel offset from anchor", () -> cfg.targetInfoOffsetX, v -> cfg.targetInfoOffsetX = v, () -> DEFAULTS.targetInfoOffsetX).dependsOn(() -> cfg.targetInfoEnabled));
        targetInfo.add(screen.offset("Y Offset", "Vertical pixel offset from anchor", () -> cfg.targetInfoOffsetY, v -> cfg.targetInfoOffsetY = v, () -> DEFAULTS.targetInfoOffsetY).dependsOn(() -> cfg.targetInfoEnabled));
        outGroups.add(targetInfo);
    }
    @Override
    protected void buildGroups() {
        this.groups.clear();
        appendGroups(this, this.groups);
    }
    @Override
    protected void onCancel() {
        PROVIDER.restoreSnapshot(this.initialSnapshotJson);
    }

    @Override
    protected void onResetAll() {
        PROVIDER.onResetAll();
    }

    @Override
    protected void onSave() {
        PROVIDER.onSave();
    }
    @Override
    public void onClose() {
        EntityPortraitConfig.save();
        super.onClose();
    }
}