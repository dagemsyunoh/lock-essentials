package com.lockjinns.client.config;

import com.lockjinns.client.LockSHUDClient;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

@SuppressWarnings({"rawtypes", "unchecked"})
public class HudConfigScreen extends Screen {
    private static final com.google.gson.Gson SNAPSHOT_GSON = new com.google.gson.Gson();
    private static final HudConfig DEFAULTS = new HudConfig();
    private final Screen parent;
    private final String initialSnapshotJson;
    private final InputConstants.Key initialKeybind;
    private EditBox searchBox;
    private ConfigListWidget list;
    private final ArrayList groups = new ArrayList();
    private String searchQuery = "";
    private KeyMapping rebindingKey = null;
    private Button rebindingButton = null;

    public HudConfigScreen(Screen parent) {
        super(Component.literal("Lock's HUD Settings"));
        this.parent = parent;
        this.initialSnapshotJson = SNAPSHOT_GSON.toJson(HudConfig.INSTANCE);
        this.initialKeybind = LockSHUDClient.openConfigKey != null
                ? InputConstants.getKey(LockSHUDClient.openConfigKey.saveString())
                : InputConstants.UNKNOWN;
    }

    @Override
    protected void init() {
        buildGroups();

        int searchWidth = Math.min(320, this.width - 40);
        this.searchBox = new EditBox(this.font, (this.width - searchWidth) / 2, 22, searchWidth, 18, Component.literal("Search settings..."));
        this.searchBox.setHint(Component.literal("Search settings...").withStyle(ChatFormatting.DARK_GRAY));
        this.searchBox.setValue(this.searchQuery);
        this.searchBox.setResponder(query -> {
            this.searchQuery = query;
            this.rebuildList();
        });
        this.addRenderableWidget(this.searchBox);

        this.list = this.addRenderableWidget(new ConfigListWidget(this.minecraft, this.width, this.height - 80, 46, 26));
        this.rebuildList();

        int btnW = 100;
        int gap = 6;
        int totalW = btnW * 3 + gap * 2;
        int startBtnX = (this.width - totalW) / 2;
        int btnY = this.height - 26;

        this.addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> this.cancelAndClose())
                .bounds(startBtnX, btnY, btnW, 20)
                .build());

        this.addRenderableWidget(Button.builder(Component.literal("Reset All").withStyle(ChatFormatting.YELLOW), button -> this.resetAllToDefaults())
                .bounds(startBtnX + btnW + gap, btnY, btnW, 20)
                .build());

        this.addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> this.saveAndClose())
                .bounds(startBtnX + (btnW + gap) * 2, btnY, btnW, 20)
                .build());
    }

    private void cancelAndClose() {
        try {
            HudConfig restored = SNAPSHOT_GSON.fromJson(this.initialSnapshotJson, HudConfig.class);
            if (restored != null) {
                HudConfig.INSTANCE = restored;
            }
        } catch (Exception ignored) {
        }
        if (LockSHUDClient.openConfigKey != null) {
            LockSHUDClient.openConfigKey.setKey(this.initialKeybind);
            KeyMapping.resetMapping();
            if (this.minecraft != null) {
                this.minecraft.options.save();
            }
        }
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(this.parent);
        }
    }

    private void resetAllToDefaults() {
        HudConfig.INSTANCE = new HudConfig();
        if (LockSHUDClient.openConfigKey != null) {
            LockSHUDClient.openConfigKey.setKey(LockSHUDClient.openConfigKey.getDefaultKey());
            KeyMapping.resetMapping();
            if (this.minecraft != null) {
                this.minecraft.options.save();
            }
        }
        this.buildGroups();
        this.rebuildList();
    }

    private void buildGroups() {
        this.groups.clear();
        HudConfig cfg = HudConfig.INSTANCE;

        // 0. General & Keybind
        ConfigGroup general = new ConfigGroup("General & Keybind");
        general.add(new KeybindEntry(
                "Open HUD Config Key",
                "Keybind used to open this configuration screen",
                LockSHUDClient.openConfigKey
        ));
        this.groups.add(general);

        // 1. Experience & Locator Bar
        ConfigGroup expLocator = new ConfigGroup("Experience & Locator Bar");
        expLocator.add(toggle("Always Show XP & Level", "Keeps XP bar and level visible even when Locator Bar is active", () -> cfg.alwaysShowExpAndLevel, v -> cfg.alwaysShowExpAndLevel = v, () -> DEFAULTS.alwaysShowExpAndLevel));
        expLocator.add(toggle("Always Show Locator Icons", "Overlays Locator Bar player icons on top of XP and Jump bars", () -> cfg.alwaysShowLocator, v -> cfg.alwaysShowLocator = v, () -> DEFAULTS.alwaysShowLocator));
        expLocator.add(toggle("Player Heads on Locator", "Use player head icons on Locator Bar", () -> cfg.locatorPlayerHeads, v -> cfg.locatorPlayerHeads = v, () -> DEFAULTS.locatorPlayerHeads));
        expLocator.add(toggle("Hazard Outline on XP Bar", "Shows a frost or flame border around the XP bar when freezing or burning", () -> cfg.expHazardOverlay, v -> cfg.expHazardOverlay = v, () -> DEFAULTS.expHazardOverlay));
        this.groups.add(expLocator);

        // 2. Health Bar
        ConfigGroup health = new ConfigGroup("Health Points");
        health.add(toggle("Custom Health Points", "Replaces vanilla health with tiered single-row hearts", () -> cfg.healthEnabled, v -> cfg.healthEnabled = v, () -> DEFAULTS.healthEnabled));
        health.add(toggle("Health Multiplier Badge", "Shows 2x badge when total health exceeds 20 HP", () -> cfg.healthMultiplierBadge, v -> cfg.healthMultiplierBadge = v, () -> DEFAULTS.healthMultiplierBadge));
        health.add(toggle("Absorption Hearts", "Overlays golden absorption hearts on the health bar", () -> cfg.healthAbsorptionHearts, v -> cfg.healthAbsorptionHearts = v, () -> DEFAULTS.healthAbsorptionHearts));
        health.add(toggle("Numeric Health Points", "Displays exact HP above the health bar", () -> cfg.healthNumericText, v -> cfg.healthNumericText = v, () -> DEFAULTS.healthNumericText));
        this.groups.add(health);

        // 3. Hunger & Saturation
        ConfigGroup hunger = new ConfigGroup("Hunger & Saturation");
        hunger.add(toggle("Custom Hunger & Saturation", "Replaces vanilla hunger bar with custom saturation display", () -> cfg.hungerEnabled, v -> cfg.hungerEnabled = v, () -> DEFAULTS.hungerEnabled));
        hunger.add(toggle("Held Food Preview", "AppleSkin-style preview of hunger, saturation, and heal", () -> cfg.hungerFoodPreview, v -> cfg.hungerFoodPreview = v, () -> DEFAULTS.hungerFoodPreview));
        hunger.add(toggle("Numeric Hunger & Saturation", "Displays hunger+saturation/20 above the hunger bar", () -> cfg.hungerNumericText, v -> cfg.hungerNumericText = v, () -> DEFAULTS.hungerNumericText));
        this.groups.add(hunger);

        // 4. Mount Health
        ConfigGroup mountHealth = new ConfigGroup("Mount Health");
        mountHealth.add(toggle("Custom Mount Health", "Replaces vanilla mount hearts with custom configurable mount hearts", () -> cfg.mountHealthEnabled, v -> cfg.mountHealthEnabled = v, () -> DEFAULTS.mountHealthEnabled));
        mountHealth.add(toggle("Single-Row Heart Stacking", "Stacks mount HP >20 on one row with a 2x/3x badge (OFF = multi-row)", () -> cfg.mountHealthSingleRowStack, v -> cfg.mountHealthSingleRowStack = v, () -> DEFAULTS.mountHealthSingleRowStack));
        mountHealth.add(toggle("Numeric Mount Health Points", "Displays exact mount HP fraction above the mount hearts", () -> cfg.mountHealthNumericText, v -> cfg.mountHealthNumericText = v, () -> DEFAULTS.mountHealthNumericText));
        this.groups.add(mountHealth);

        // 5. Armor & Toughness
        ConfigGroup armor = new ConfigGroup("Armor & Toughness");
        armor.add(toggle("Custom Armor", "Replaces vanilla armor with tiered single-row armors", () -> cfg.armorEnabled, v -> cfg.armorEnabled = v, () -> DEFAULTS.armorEnabled));
        armor.add(toggle("Material-Based Colors", "Colors armor shields based on equipped gear materials", () -> cfg.armorMaterialColors, v -> cfg.armorMaterialColors = v, () -> DEFAULTS.armorMaterialColors));
        armor.add(toggle("Armor Multiplier Badge", "Shows 2x badge when armor exceeds 20 AP", () -> cfg.armorMultiplierBadge, v -> cfg.armorMultiplierBadge = v, () -> DEFAULTS.armorMultiplierBadge));
        armor.add(toggle("Numeric Armor", "Displays exact armor value above the armor bar", () -> cfg.armorNumericText, v -> cfg.armorNumericText = v, () -> DEFAULTS.armorNumericText));
        armor.add(toggle("Custom Toughness", "Displays custom armor toughness shields above hunger", () -> cfg.toughnessEnabled, v -> cfg.toughnessEnabled = v, () -> DEFAULTS.toughnessEnabled));
        armor.add(toggle("Hide Empty Toughness", "Only shows filled/half toughness icons instead of empty outlines", () -> cfg.toughnessHideEmpty, v -> cfg.toughnessHideEmpty = v, () -> DEFAULTS.toughnessHideEmpty));
        armor.add(toggle("Numeric Toughness", "Displays exact toughness value above the toughness bar", () -> cfg.toughnessNumericText, v -> cfg.toughnessNumericText = v, () -> DEFAULTS.toughnessNumericText));
        this.groups.add(armor);

        // 6. Bedrock Paperdoll
        ConfigGroup paperdoll = new ConfigGroup("Bedrock Paperdoll");
        paperdoll.add(toggle("Paperdoll", "Renders mini 3D player model on the HUD", () -> cfg.paperdollEnabled, v -> cfg.paperdollEnabled = v, () -> DEFAULTS.paperdollEnabled));
        paperdoll.add(toggle("Actions Only", "Show only while sprinting, sneaking, swimming, or gliding", () -> cfg.paperdollOnAction, v -> cfg.paperdollOnAction = v, () -> DEFAULTS.paperdollOnAction));
        paperdoll.add(scaleSlider("Size Scale", "Scales the paperdoll HUD from 50% to 200%", 50, 200, "%", () -> cfg.paperdollScale, v -> cfg.paperdollScale = v, () -> DEFAULTS.paperdollScale));
        paperdoll.add(anchor("Position Anchor", "Screen corner or edge anchor for the paperdoll HUD", () -> cfg.paperdollAnchor, v -> cfg.paperdollAnchor = v, () -> DEFAULTS.paperdollAnchor));
        paperdoll.add(offset("X Offset", "Horizontal pixel offset from anchor", () -> cfg.paperdollOffsetX, v -> cfg.paperdollOffsetX = v, () -> DEFAULTS.paperdollOffsetX));
        paperdoll.add(offset("Y Offset", "Vertical pixel offset from anchor", () -> cfg.paperdollOffsetY, v -> cfg.paperdollOffsetY = v, () -> DEFAULTS.paperdollOffsetY));
        this.groups.add(paperdoll);

        // 7. Equipment & Durability
        ConfigGroup durability = new ConfigGroup("Equipment & Durability");
        durability.add(toggle("Equipment & Durability HUD", "Shows equipped armor, held tools, totems, and ammo", () -> cfg.durabilityEnabled, v -> cfg.durabilityEnabled = v, () -> DEFAULTS.durabilityEnabled));
        durability.add(durabilityMode("Display Mode", "Switch between Icon Only, Percentage, or Current/Max Durability", () -> cfg.durabilityDisplayMode, v -> cfg.durabilityDisplayMode = v, () -> DEFAULTS.durabilityDisplayMode));
        durability.add(toggle("Color-Coded Status", "Colors durability text green, yellow, or red by condition", () -> cfg.durabilityColorCoded, v -> cfg.durabilityColorCoded = v, () -> DEFAULTS.durabilityColorCoded));
        durability.add(toggle("Low Durability Warning", "Alerts you when equipped armor or held tools drop below threshold", () -> cfg.durabilityWarningEnabled, v -> cfg.durabilityWarningEnabled = v, () -> DEFAULTS.durabilityWarningEnabled));
        durability.add(scaleSlider("Warning Threshold", "Durability percentage that triggers the first low-durability alert", 5, 50, "%", () -> cfg.durabilityWarningThreshold, v -> {
            cfg.durabilityWarningThreshold = v;
            if (cfg.durabilityWarningRepeatStep > v) {
                cfg.durabilityWarningRepeatStep = v;
            }
        }, () -> DEFAULTS.durabilityWarningThreshold));
        durability.add(dynamicMaxScaleSlider("Warn Again Every", "Repeats low-durability alert after each percentage spent (max = Warning Threshold)", 1, () -> Math.max(1, cfg.durabilityWarningThreshold), "%", () -> cfg.durabilityWarningRepeatStep, v -> cfg.durabilityWarningRepeatStep = v, () -> DEFAULTS.durabilityWarningRepeatStep));
        durability.add(scaleSlider("Size Scale", "Scales equipment & durability HUD from 50% to 200%", 50, 200, "%", () -> cfg.durabilityScale, v -> cfg.durabilityScale = v, () -> DEFAULTS.durabilityScale));
        durability.add(anchor("Position Anchor", "Screen corner or edge anchor for equipment & durability HUD", () -> cfg.durabilityAnchor, v -> cfg.durabilityAnchor = v, () -> DEFAULTS.durabilityAnchor));
        durability.add(offset("X Offset", "Horizontal pixel offset from anchor", () -> cfg.durabilityOffsetX, v -> cfg.durabilityOffsetX = v, () -> DEFAULTS.durabilityOffsetX));
        durability.add(offset("Y Offset", "Vertical pixel offset from anchor", () -> cfg.durabilityOffsetY, v -> cfg.durabilityOffsetY = v, () -> DEFAULTS.durabilityOffsetY));
        this.groups.add(durability);

        // 8. Held Item Tooltip
        ConfigGroup heldTooltip = new ConfigGroup("Held Item Tooltip");
        heldTooltip.add(toggle("Held Item Tooltip", "Briefly displays item details when switching hotbar items", () -> cfg.heldItemTooltipEnabled, v -> cfg.heldItemTooltipEnabled = v, () -> DEFAULTS.heldItemTooltipEnabled));
        heldTooltip.add(scaleSlider("Size Scale", "Scales the held-item tooltip from 50% to 200%", 50, 200, "%", () -> cfg.heldItemTooltipScale, v -> cfg.heldItemTooltipScale = v, () -> DEFAULTS.heldItemTooltipScale));
        heldTooltip.add(offset("X Offset", "Horizontal pixel offset for the held-item tooltip", () -> cfg.heldItemTooltipOffsetX, v -> cfg.heldItemTooltipOffsetX = v, () -> DEFAULTS.heldItemTooltipOffsetX));
        heldTooltip.add(offset("Y Offset", "Vertical pixel offset for the held-item tooltip", () -> cfg.heldItemTooltipOffsetY, v -> cfg.heldItemTooltipOffsetY = v, () -> DEFAULTS.heldItemTooltipOffsetY));
        this.groups.add(heldTooltip);

        // 9. Status Effects
        ConfigGroup effects = new ConfigGroup("Status Effects");
        effects.add(toggle("Status Effects", "Renders active status effects with timer bars", () -> cfg.effectsEnabled, v -> cfg.effectsEnabled = v, () -> DEFAULTS.effectsEnabled));
        effects.add(timerMode("Timer Display", "Switch between shrinking Bar, MM:SS Timer text, or Both", () -> cfg.effectsTimerMode, v -> cfg.effectsTimerMode = v, () -> DEFAULTS.effectsTimerMode));
        effects.add(scaleSlider("Size Scale", "Scales status effect boxes from 50% to 200%", 50, 200, "%", () -> cfg.effectsScale, v -> cfg.effectsScale = v, () -> DEFAULTS.effectsScale));
        effects.add(anchor("Position Anchor", "Screen corner or edge anchor for status effects", () -> cfg.effectsAnchor, v -> cfg.effectsAnchor = v, () -> DEFAULTS.effectsAnchor));
        effects.add(offset("X Offset", "Horizontal pixel offset from anchor", () -> cfg.effectsOffsetX, v -> cfg.effectsOffsetX = v, () -> DEFAULTS.effectsOffsetX));
        effects.add(offset("Y Offset", "Vertical pixel offset from anchor", () -> cfg.effectsOffsetY, v -> cfg.effectsOffsetY = v, () -> DEFAULTS.effectsOffsetY));
        this.groups.add(effects);

        // 10. Item Pickup Notifier
        ConfigGroup pickup = new ConfigGroup("Item Pickup Notifier");
        pickup.add(toggle("Pickup Notifier", "Displays a feed of recently collected items", () -> cfg.pickupEnabled, v -> cfg.pickupEnabled = v, () -> DEFAULTS.pickupEnabled));
        pickup.add(toggle("Stack Duplicate Pickups", "Combines repeated pickups of the same item into one row", () -> cfg.pickupStackDuplicates, v -> cfg.pickupStackDuplicates = v, () -> DEFAULTS.pickupStackDuplicates));
        pickup.add(scaleSlider("Size Scale", "Scales pickup notifications from 50% to 200%", 50, 200, "%", () -> cfg.pickupScale, v -> cfg.pickupScale = v, () -> DEFAULTS.pickupScale));
        pickup.add(anchor("Position Anchor", "Screen corner or edge anchor for pickup notifications", () -> cfg.pickupAnchor, v -> cfg.pickupAnchor = v, () -> DEFAULTS.pickupAnchor));
        pickup.add(offset("X Offset", "Horizontal pixel offset from anchor", () -> cfg.pickupOffsetX, v -> cfg.pickupOffsetX = v, () -> DEFAULTS.pickupOffsetX));
        pickup.add(offset("Y Offset", "Vertical pixel offset from anchor", () -> cfg.pickupOffsetY, v -> cfg.pickupOffsetY = v, () -> DEFAULTS.pickupOffsetY));
        this.groups.add(pickup);

        // 11. World Info Panel
        ConfigGroup worldInfo = new ConfigGroup("World Info Panel");
        worldInfo.add(toggle("World Info Panel", "Displays coordinates, biome, direction, and world clock", () -> cfg.infoPanelEnabled, v -> cfg.infoPanelEnabled = v, () -> DEFAULTS.infoPanelEnabled));
        worldInfo.add(toggle("Coordinates", "Shows current X, Y, Z block coordinates", () -> cfg.infoShowCoordinates, v -> cfg.infoShowCoordinates = v, () -> DEFAULTS.infoShowCoordinates));
        worldInfo.add(toggle("Biome", "Shows current biome name alongside coordinates", () -> cfg.infoShowBiome, v -> cfg.infoShowBiome = v, () -> DEFAULTS.infoShowBiome));
        worldInfo.add(toggle("Direction", "Shows 8-point cardinal facing direction", () -> cfg.infoShowDirection, v -> cfg.infoShowDirection = v, () -> DEFAULTS.infoShowDirection));
        worldInfo.add(modeSwitch("Direction Style", "Switch between full direction names (North) or initials (N)", "North", "N", () -> cfg.infoFullDirectionName, v -> cfg.infoFullDirectionName = v, () -> DEFAULTS.infoFullDirectionName));
        worldInfo.add(toggle("Day Counter", "Shows current world day number", () -> cfg.infoShowDayCounter, v -> cfg.infoShowDayCounter = v, () -> DEFAULTS.infoShowDayCounter));
        worldInfo.add(toggle("In-Game Clock", "Shows current 24-hour world time", () -> cfg.infoShowGameTime, v -> cfg.infoShowGameTime = v, () -> DEFAULTS.infoShowGameTime));
        worldInfo.add(modeSwitch("No-Clock Fallback", "Display when in dimensions without a day/night cycle", "Dimension", "--:--", () -> cfg.infoShowDimensionWithoutClock, v -> cfg.infoShowDimensionWithoutClock = v, () -> DEFAULTS.infoShowDimensionWithoutClock));
        worldInfo.add(toggle("Show Icons", "Shows map, compass, and clock item icons beside each row", () -> cfg.infoShowIcons, v -> cfg.infoShowIcons = v, () -> DEFAULTS.infoShowIcons));
        worldInfo.add(toggle("Require Items", "Requires carrying a Map, Compass, or Clock to reveal each row", () -> cfg.infoRequireItems, v -> cfg.infoRequireItems = v, () -> DEFAULTS.infoRequireItems));
        worldInfo.add(scaleSlider("Size Scale", "Scales the world info panel from 50% to 200%", 50, 200, "%", () -> cfg.infoPanelScale, v -> cfg.infoPanelScale = v, () -> DEFAULTS.infoPanelScale));
        worldInfo.add(anchor("Position Anchor", "Screen corner or edge anchor for world info panel", () -> cfg.infoPanelAnchor, v -> cfg.infoPanelAnchor = v, () -> DEFAULTS.infoPanelAnchor));
        worldInfo.add(offset("X Offset", "Horizontal pixel offset from anchor (drag or type)", () -> cfg.infoPanelOffsetX, v -> cfg.infoPanelOffsetX = v, () -> DEFAULTS.infoPanelOffsetX));
        worldInfo.add(offset("Y Offset", "Vertical pixel offset from anchor (drag or type)", () -> cfg.infoPanelOffsetY, v -> cfg.infoPanelOffsetY = v, () -> DEFAULTS.infoPanelOffsetY));
        this.groups.add(worldInfo);

        // 12. Target Block/Entity Information
        ConfigGroup targetInfo = new ConfigGroup("Target Block/Entity Information");
        targetInfo.add(toggle("Target Info HUD", "Shows block and entity details when looking at a target", () -> cfg.targetInfoEnabled, v -> cfg.targetInfoEnabled = v, () -> DEFAULTS.targetInfoEnabled));
        targetInfo.add(toggle("Harvest Tool & Check", "Shows required tool and whether your held item can harvest it", () -> cfg.targetShowHarvestTool, v -> cfg.targetShowHarvestTool = v, () -> DEFAULTS.targetShowHarvestTool));
        targetInfo.add(toggle("Entity Information", "Displays targeted entity name, HP, armor, and effects", () -> cfg.targetShowEntities, v -> cfg.targetShowEntities = v, () -> DEFAULTS.targetShowEntities));
        targetInfo.add(new ActionEntry(
                "Entity Portrait Calibration",
                "Customize scale, position, and head angle for individual adult and baby mobs",
                "Customize...",
                () -> {
                    if (this.minecraft != null) {
                        this.minecraft.gui.setScreen(new EntityPortraitConfigScreen(this));
                    }
                }
        ));
        targetInfo.add(modeSwitch("Entity Health Style", "Switch between a segmented Health Bar and single-row Hearts", "Hearts", "Health Bar", () -> cfg.targetEntityUseHearts, v -> cfg.targetEntityUseHearts = v, () -> DEFAULTS.targetEntityUseHearts));
        targetInfo.add(toggle("Hostility Bar Colors", "ON: Color bar by Friendly/Neutral/Hostile | OFF: Color by HP%", () -> cfg.targetHostilityBarColors, v -> cfg.targetHostilityBarColors = v, () -> DEFAULTS.targetHostilityBarColors));
        targetInfo.add(barColorOption("Friendly Bar Color", "Health bar color for passive and tamed mobs", () -> cfg.targetFriendlyBarColor, v -> cfg.targetFriendlyBarColor = v, () -> DEFAULTS.targetFriendlyBarColor));
        targetInfo.add(barColorOption("Neutral Bar Color", "Health bar color for neutral/provokable mobs", () -> cfg.targetNeutralBarColor, v -> cfg.targetNeutralBarColor = v, () -> DEFAULTS.targetNeutralBarColor));
        targetInfo.add(barColorOption("Hostile Bar Color", "Health bar color for hostile and aggroed mobs", () -> cfg.targetHostileBarColor, v -> cfg.targetHostileBarColor = v, () -> DEFAULTS.targetHostileBarColor));
        targetInfo.add(scaleSlider("Size Scale", "Scales the target info card from 50% to 200%", 50, 200, "%", () -> cfg.targetInfoScale, v -> cfg.targetInfoScale = v, () -> DEFAULTS.targetInfoScale));
        targetInfo.add(anchor("Position Anchor", "Screen corner or edge anchor for target info", () -> cfg.targetInfoAnchor, v -> cfg.targetInfoAnchor = v, () -> DEFAULTS.targetInfoAnchor));
        targetInfo.add(offset("X Offset", "Horizontal pixel offset from anchor", () -> cfg.targetInfoOffsetX, v -> cfg.targetInfoOffsetX = v, () -> DEFAULTS.targetInfoOffsetX));
        targetInfo.add(offset("Y Offset", "Vertical pixel offset from anchor", () -> cfg.targetInfoOffsetY, v -> cfg.targetInfoOffsetY = v, () -> DEFAULTS.targetInfoOffsetY));
        this.groups.add(targetInfo);
    }
    private void rebuildList() {
        if (this.list == null) return;
        this.list.clearAllEntries();
        String q = this.searchQuery.trim().toLowerCase(Locale.ROOT);
        for (int g = 0; g < this.groups.size(); g++) {
            ConfigGroup group = (ConfigGroup) this.groups.get(g);
            boolean groupMatches = !q.isEmpty() && group.title.toLowerCase(Locale.ROOT).contains(q);
            ArrayList matchedEntries = new ArrayList();
            for (int i = 0; i < group.entries.size(); i++) {
                ConfigEntry entry = (ConfigEntry) group.entries.get(i);
                if (q.isEmpty() || groupMatches || entry.matches(q)) {
                    matchedEntries.add(entry);
                }
            }
            if (!matchedEntries.isEmpty()) {
                this.list.addConfigEntry(new CategoryHeaderEntry(group.title));
                for (int i = 0; i < matchedEntries.size(); i++) {
                    this.list.addConfigEntry((ConfigEntry) matchedEntries.get(i));
                }
            }
        }
    }
    private ToggleEntry toggle(String title, String desc, BooleanSupplier getter, BooleanConsumer setter, BooleanSupplier defaultGetter) {
        return new ToggleEntry(title, desc, getter, setter, defaultGetter);
    }
    private CycleOptionEntry modeSwitch(
            String title,
            String desc,
            String trueLabel,
            String falseLabel,
            BooleanSupplier getter,
            BooleanConsumer setter,
            BooleanSupplier defaultGetter
    ) {
        return new CycleOptionEntry(
                title,
                desc,
                () -> getter.getAsBoolean() ? trueLabel : falseLabel,
                () -> setter.accept(!getter.getAsBoolean()),
                () -> setter.accept(defaultGetter.getAsBoolean()),
                () -> getter.getAsBoolean() != defaultGetter.getAsBoolean()
        );
    }
    private CycleOptionEntry barColorOption(
            String title,
            String desc,
            IntSupplier getter,
            IntConsumer setter,
            IntSupplier defaultGetter
    ) {
        int[] presets = {0x3EC954, 0xF2B029, 0xE03834, 0x38BDF8, 0x00D2FF, 0xA855F7, 0xFF3B9A, 0xE2E8F0};
        String[] names = {"Emerald Green", "Amber Gold", "Crimson Red", "Sky Blue", "Vivid Cyan", "Royal Purple", "Hot Pink", "Silver White"};
        return new CycleOptionEntry(
                title,
                desc,
                () -> {
                    int current = getter.getAsInt() & 0xFFFFFF;
                    for (int i = 0; i < presets.length; i++) {
                        if (presets[i] == current) return names[i];
                    }
                    return String.format("#%06X", current);
                },
                () -> {
                    int current = getter.getAsInt() & 0xFFFFFF;
                    int nextIdx = 0;
                    for (int i = 0; i < presets.length; i++) {
                        if (presets[i] == current) {
                            nextIdx = (i + 1) % presets.length;
                            break;
                        }
                    }
                    setter.accept(presets[nextIdx]);
                },
                () -> setter.accept(defaultGetter.getAsInt()),
                () -> (getter.getAsInt() & 0xFFFFFF) != (defaultGetter.getAsInt() & 0xFFFFFF)
        );
    }
    private CycleOptionEntry timerMode(String title, String desc, EffectTimerModeSupplier getter, EffectTimerModeConsumer setter, EffectTimerModeSupplier defaultGetter) {
        EffectTimerMode[] values = EffectTimerMode.values();
        return new CycleOptionEntry(
                title,
                desc,
                () -> getter.get().getDisplayName(),
                () -> {
                    EffectTimerMode current = getter.get();
                    int next = (current.ordinal() + 1) % values.length;
                    setter.accept(values[next]);
                },
                () -> setter.accept(defaultGetter.get()),
                () -> getter.get() != defaultGetter.get()
        );
    }

    private CycleOptionEntry durabilityMode(String title, String desc, DurabilityModeSupplier getter, DurabilityModeConsumer setter, DurabilityModeSupplier defaultGetter) {
        DurabilityDisplayMode[] values = DurabilityDisplayMode.values();
        return new CycleOptionEntry(
                title,
                desc,
                () -> getter.get().getDisplayName(),
                () -> {
                    DurabilityDisplayMode current = getter.get();
                    int next = (current.ordinal() + 1) % values.length;
                    setter.accept(values[next]);
                },
                () -> setter.accept(defaultGetter.get()),
                () -> getter.get() != defaultGetter.get()
        );
    }
    private CycleOptionEntry anchor(String title, String desc, AnchorSupplier getter, AnchorConsumer setter, AnchorSupplier defaultGetter) {
        HudAnchor[] values = HudAnchor.values();
        return new CycleOptionEntry(
                title,
                desc,
                () -> getter.get().getDisplayName(),
                () -> {
                    HudAnchor current = getter.get();
                    int next = (current.ordinal() + 1) % values.length;
                    setter.accept(values[next]);
                },
                () -> setter.accept(defaultGetter.get()),
                () -> getter.get() != defaultGetter.get()
        );
    }
    private OffsetEntry offset(String title, String desc, IntSupplier getter, IntConsumer setter, IntSupplier defaultGetter) {
        return new OffsetEntry(title, desc, -300, 300, getter, setter, defaultGetter);
    }
    private IntSliderEntry scaleSlider(String title, String desc, int min, int max, String suffix, IntSupplier getter, IntConsumer setter, IntSupplier defaultGetter) {
        return new IntSliderEntry(title, desc, min, () -> max, suffix, getter, setter, defaultGetter);
    }

    private IntSliderEntry dynamicMaxScaleSlider(String title, String desc, int min, IntSupplier maxSupplier, String suffix, IntSupplier getter, IntConsumer setter, IntSupplier defaultGetter) {
        return new IntSliderEntry(title, desc, min, maxSupplier, suffix, getter, setter, defaultGetter);
    }
    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.rebindingKey != null) {
            if (event.key() == InputConstants.KEY_ESCAPE) {
                this.rebindingKey.setKey(InputConstants.UNKNOWN);
            } else {
                this.rebindingKey.setKey(InputConstants.getKey(event));
            }
            KeyMapping.resetMapping();
            if (this.minecraft != null) {
                this.minecraft.options.save();
            }
            if (this.rebindingButton != null) {
                this.rebindingButton.setMessage(this.rebindingKey.getTranslatedKeyMessage());
            }
            this.rebindingKey = null;
            this.rebindingButton = null;
            return true;
        }
        return super.keyPressed(event);
    }
    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        graphics.centeredText(this.font, this.title, this.width / 2, 8, 0xFFFFFFFF);
    }
    private void saveAndClose() {
        HudConfig.save();
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(this.parent);
        }
    }

    @Override
    public void onClose() {
        EntityPortraitConfig.save();
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(this.parent);
        }
    }
    @FunctionalInterface
    private interface BooleanConsumer {
        void accept(boolean value);
    }
    @FunctionalInterface
    private interface StringSupplier {
        String get();
    }
    @FunctionalInterface
    private interface AnchorSupplier {
        HudAnchor get();
    }
    @FunctionalInterface
    private interface AnchorConsumer {
        void accept(HudAnchor value);
    }
    @FunctionalInterface
    private interface DurabilityModeSupplier {
        DurabilityDisplayMode get();
    }
    @FunctionalInterface
    private interface DurabilityModeConsumer {
        void accept(DurabilityDisplayMode value);
    }

    @FunctionalInterface
    private interface EffectTimerModeSupplier {
        EffectTimerMode get();
    }

    @FunctionalInterface
    private interface EffectTimerModeConsumer {
        void accept(EffectTimerMode value);
    }
    // =========================================================================
// LIST & ENTRY WIDGETS
// =========================================================================
    private static class ConfigGroup {
        final String title;
        final ArrayList entries = new ArrayList();
        ConfigGroup(String title) {
            this.title = title;
        }
        void add(ConfigEntry entry) {
            this.entries.add(entry);
        }
    }
    private static class ConfigListWidget extends ContainerObjectSelectionList {
        public ConfigListWidget(Minecraft minecraft, int width, int height, int y, int itemHeight) {
            super(minecraft, width, height, y, itemHeight);
        }
        @Override
        public int getRowWidth() {
            return Math.min(380, this.width - 20);
        }
        public void clearAllEntries() {
            this.clearEntries();
        }
        public void addConfigEntry(ConfigEntry entry) {
            this.addEntry(entry);
        }
    }
    private abstract static class ConfigEntry extends ContainerObjectSelectionList.Entry {
        protected final String title;
        protected final String description;
        protected ConfigEntry(String title, String description) {
            this.title = title;
            this.description = description;
        }
        public boolean matches(String lowerQuery) {
            return this.title.toLowerCase(Locale.ROOT).contains(lowerQuery)
                    || this.description.toLowerCase(Locale.ROOT).contains(lowerQuery);
        }
        private long hoverStartMs = 0L;

        protected void drawLeftLabel(GuiGraphicsExtractor graphics, Font font, int x, int y, int maxTextWidth, boolean isHovered) {
            int safeWidth = Math.max(20, maxTextWidth);
            graphics.text(font, this.title, x, y + 2, 0xFFFFFFFF, true);
            if (this.description.isEmpty()) return;

            int fullWidth = font.width(this.description);
            if (!isHovered || fullWidth <= safeWidth) {
                this.hoverStartMs = 0L;
                String trimmed = font.plainSubstrByWidth(this.description, safeWidth);
                graphics.text(font, trimmed, x, y + 13, 0xFF9E9EA8, false);
                return;
            }

            long now = net.minecraft.util.Util.getMillis();
            if (this.hoverStartMs == 0L) {
                this.hoverStartMs = now;
            }

            int overflow = fullWidth - safeWidth;
            double speedPxPerSec = 28.0;
            double pauseSec = 0.7;
            double travelSec = overflow / speedPxPerSec;
            double cycleSec = (pauseSec + travelSec) * 2.0;
            double elapsedSec = ((now - this.hoverStartMs) / 1000.0) % cycleSec;

            double scrollOffset;
            if (elapsedSec < pauseSec) {
                scrollOffset = 0.0;
            } else if (elapsedSec < pauseSec + travelSec) {
                scrollOffset = (elapsedSec - pauseSec) * speedPxPerSec;
            } else if (elapsedSec < (pauseSec * 2.0) + travelSec) {
                scrollOffset = overflow;
            } else {
                scrollOffset = overflow - (elapsedSec - (pauseSec * 2.0) - travelSec) * speedPxPerSec;
            }

            graphics.enableScissor(x, y + 11, x + safeWidth, y + 23);
            graphics.text(font, this.description, x - (int) Math.round(scrollOffset), y + 13, 0xFFCBD5E1, false);
            graphics.disableScissor();
        }
    }
    private static class CategoryHeaderEntry extends ConfigEntry {
        CategoryHeaderEntry(String title) {
            super(title, "");
        }
        @Override
        public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean isHovered, float partialTick) {
            Font font = Minecraft.getInstance().font;
            int x = this.getX();
            int y = this.getY();
            int width = this.getWidth();
            int textW = font.width(this.title);
            int centerX = x + width / 2;
            int lineY = y + 13;
            graphics.fill(x + 4, lineY, centerX - textW / 2 - 6, lineY + 1, 0x668899AA);
            graphics.fill(centerX + textW / 2 + 6, lineY, x + width - 4, lineY + 1, 0x668899AA);
            graphics.centeredText(font, Component.literal(this.title).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), centerX, y + 9, 0xFFFFD54F);
        }
        @Override
        public List children() {
            return Collections.emptyList();
        }
        @Override
        public List narratables() {
            return Collections.emptyList();
        }
    }
    private static class ToggleEntry extends ConfigEntry {
        private final BooleanSupplier getter;
        private final BooleanConsumer setter;
        private final BooleanSupplier defaultGetter;
        private final Button button;
        private final Button resetBtn;
        ToggleEntry(String title, String desc, BooleanSupplier getter, BooleanConsumer setter, BooleanSupplier defaultGetter) {
            super(title, desc);
            this.getter = getter;
            this.setter = setter;
            this.defaultGetter = defaultGetter;
            this.button = Button.builder(formatToggleLabel(getter.getAsBoolean()), btn -> {
                boolean next = !this.getter.getAsBoolean();
                this.setter.accept(next);
                btn.setMessage(formatToggleLabel(next));
            }).bounds(0, 0, 56, 20).build();
            this.resetBtn = Button.builder(Component.literal("↺"), btn -> {
                boolean def = this.defaultGetter.getAsBoolean();
                this.setter.accept(def);
                this.button.setMessage(formatToggleLabel(def));
            }).bounds(0, 0, 18, 20).build();
        }
        private static Component formatToggleLabel(boolean enabled) {
            return enabled
                    ? Component.literal("ON").withStyle(ChatFormatting.GREEN)
                    : Component.literal("OFF").withStyle(ChatFormatting.RED);
        }
        @Override
        public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean isHovered, float partialTick) {
            Font font = Minecraft.getInstance().font;
            int x = this.getX();
            int y = this.getY();
            int width = this.getWidth();
            if (isHovered) {
                graphics.fill(x, y, x + width, y + this.getHeight(), 0x22FFFFFF);
            }
            int controlW = 76;
            drawLeftLabel(graphics, font, x + 6, y + 2, width - controlW - 18, isHovered);
            int resetX = x + width - 22;
            int btnX = resetX - 58;
            this.button.setX(btnX);
            this.button.setY(y + 3);
            this.button.extractRenderState(graphics, mouseX, mouseY, partialTick);
            this.resetBtn.active = this.getter.getAsBoolean() != this.defaultGetter.getAsBoolean();
            this.resetBtn.setX(resetX);
            this.resetBtn.setY(y + 3);
            this.resetBtn.extractRenderState(graphics, mouseX, mouseY, partialTick);
        }
        @Override
        public List children() {
            return List.of(this.button, this.resetBtn);
        }
        @Override
        public List narratables() {
            return List.of(this.button, this.resetBtn);
        }
    }
    private static class CycleOptionEntry extends ConfigEntry {
        private final Button button;
        private final Button resetBtn;
        private final BooleanSupplier isModified;
        CycleOptionEntry(String title, String desc, StringSupplier labelSupplier, Runnable onCycle, Runnable onReset, BooleanSupplier isModified) {
            super(title, desc);
            this.isModified = isModified;
            this.button = Button.builder(Component.literal(labelSupplier.get()), btn -> {
                onCycle.run();
                btn.setMessage(Component.literal(labelSupplier.get()));
            }).bounds(0, 0, 106, 20).build();
            this.resetBtn = Button.builder(Component.literal("↺"), btn -> {
                onReset.run();
                this.button.setMessage(Component.literal(labelSupplier.get()));
            }).bounds(0, 0, 18, 20).build();
        }
        @Override
        public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean isHovered, float partialTick) {
            Font font = Minecraft.getInstance().font;
            int x = this.getX();
            int y = this.getY();
            int width = this.getWidth();
            if (isHovered) {
                graphics.fill(x, y, x + width, y + this.getHeight(), 0x22FFFFFF);
            }
            int controlW = 126;
            drawLeftLabel(graphics, font, x + 6, y + 2, width - controlW - 18, isHovered);
            int resetX = x + width - 22;
            int btnX = resetX - 108;
            this.button.setX(btnX);
            this.button.setY(y + 3);
            this.button.extractRenderState(graphics, mouseX, mouseY, partialTick);
            this.resetBtn.active = this.isModified.getAsBoolean();
            this.resetBtn.setX(resetX);
            this.resetBtn.setY(y + 3);
            this.resetBtn.extractRenderState(graphics, mouseX, mouseY, partialTick);
        }
        @Override
        public List children() {
            return List.of(this.button, this.resetBtn);
        }
        @Override
        public List narratables() {
            return List.of(this.button, this.resetBtn);
        }
    }
    private static class IntSliderEntry extends ConfigEntry {
        private final IntSupplier getter;
        private final IntConsumer setter;
        private final IntSupplier defaultGetter;
        private final IntSupplier maxSupplier;
        private final IntSliderWidget slider;
        private final Button resetBtn;
        IntSliderEntry(String title, String desc, int min, IntSupplier maxSupplier, String suffix, IntSupplier getter, IntConsumer setter, IntSupplier defaultGetter) {
            super(title, desc);
            this.getter = getter;
            this.setter = setter;
            this.defaultGetter = defaultGetter;
            this.maxSupplier = maxSupplier;
            this.slider = new IntSliderWidget(min, maxSupplier.getAsInt(), suffix, getter.getAsInt(), setter);
            this.resetBtn = Button.builder(Component.literal("↺"), btn -> {
                int def = Math.min(this.defaultGetter.getAsInt(), this.maxSupplier.getAsInt());
                this.setter.accept(def);
                this.slider.setMax(this.maxSupplier.getAsInt(), def);
            }).bounds(0, 0, 18, 20).build();
        }
        @Override
        public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean isHovered, float partialTick) {
            Font font = Minecraft.getInstance().font;
            int x = this.getX();
            int y = this.getY();
            int width = this.getWidth();
            if (isHovered) {
                graphics.fill(x, y, x + width, y + this.getHeight(), 0x22FFFFFF);
            }
            int currentMax = this.maxSupplier.getAsInt();
            int currentVal = this.getter.getAsInt();
            if (currentVal > currentMax) {
                currentVal = currentMax;
                this.setter.accept(currentVal);
            }
            this.slider.setMax(currentMax, currentVal);

            int controlW = 126;
            drawLeftLabel(graphics, font, x + 6, y + 2, width - controlW - 18, isHovered);
            int resetX = x + width - 22;
            int sliderX = resetX - 108;
            this.slider.setX(sliderX);
            this.slider.setY(y + 3);
            this.slider.extractRenderState(graphics, mouseX, mouseY, partialTick);
            this.resetBtn.active = currentVal != Math.min(this.defaultGetter.getAsInt(), currentMax);
            this.resetBtn.setX(resetX);
            this.resetBtn.setY(y + 3);
            this.resetBtn.extractRenderState(graphics, mouseX, mouseY, partialTick);
        }
        @Override
        public List children() {
            return List.of(this.slider, this.resetBtn);
        }
        @Override
        public List narratables() {
            return List.of(this.slider, this.resetBtn);
        }
    }
    private static class OffsetEntry extends ConfigEntry {
        private final int min;
        private final int max;
        private final IntSupplier getter;
        private final IntConsumer setter;
        private final IntSupplier defaultGetter;
        private final EditBox textField;
        private final IntSliderWidget slider;
        private final Button modeToggleBtn;
        private final Button resetBtn;
        private boolean typingMode = false;
        OffsetEntry(String title, String desc, int min, int max, IntSupplier getter, IntConsumer setter, IntSupplier defaultGetter) {
            super(title, desc);
            this.min = min;
            this.max = max;
            this.getter = getter;
            this.setter = setter;
            this.defaultGetter = defaultGetter;
            Font font = Minecraft.getInstance().font;
            int initial = getter.getAsInt();
            this.textField = new EditBox(font, 0, 0, 82, 18, Component.literal(title));
            this.textField.setValue(String.valueOf(initial));
            this.slider = new IntSliderWidget(min, max, "px", initial, val -> {
                this.setter.accept(val);
                if (!this.textField.getValue().equals(String.valueOf(val))) {
                    this.textField.setValue(String.valueOf(val));
                }
            });
            this.textField.setResponder(raw -> {
                if (!this.typingMode) return;
                String cleaned = raw.trim();
                if (cleaned.isEmpty() || cleaned.equals("-")) return;
                try {
                    int parsed = Mth.clamp(Integer.parseInt(cleaned), this.min, this.max);
                    this.setter.accept(parsed);
                    this.slider.setFromInt(parsed);
                } catch (NumberFormatException ignored) {
                }
            });
            this.modeToggleBtn = Button.builder(Component.literal("✎"), btn -> {
                this.typingMode = !this.typingMode;
                btn.setMessage(Component.literal(this.typingMode ? "⇄" : "✎"));
                if (this.typingMode) {
                    this.textField.setValue(String.valueOf(this.getter.getAsInt()));
                } else {
                    this.slider.setFromInt(this.getter.getAsInt());
                }
            }).bounds(0, 0, 20, 20).build();
            this.resetBtn = Button.builder(Component.literal("↺"), btn -> {
                int def = this.defaultGetter.getAsInt();
                this.setter.accept(def);
                this.slider.setFromInt(def);
                this.textField.setValue(String.valueOf(def));
            }).bounds(0, 0, 18, 20).build();
        }
        @Override
        public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean isHovered, float partialTick) {
            Font font = Minecraft.getInstance().font;
            int x = this.getX();
            int y = this.getY();
            int width = this.getWidth();
            if (isHovered) {
                graphics.fill(x, y, x + width, y + this.getHeight(), 0x22FFFFFF);
            }
            int totalControlW = 126;
            drawLeftLabel(graphics, font, x + 6, y + 2, width - totalControlW - 18, isHovered);
            int resetX = x + width - 22;
            int btnX = resetX - 22;
            int inputX = btnX - 84;
            this.resetBtn.active = this.getter.getAsInt() != this.defaultGetter.getAsInt();
            this.resetBtn.setX(resetX);
            this.resetBtn.setY(y + 3);
            this.resetBtn.extractRenderState(graphics, mouseX, mouseY, partialTick);
            this.modeToggleBtn.setX(btnX);
            this.modeToggleBtn.setY(y + 3);
            this.modeToggleBtn.extractRenderState(graphics, mouseX, mouseY, partialTick);
            if (this.typingMode) {
                this.textField.setX(inputX);
                this.textField.setY(y + 4);
                this.textField.extractRenderState(graphics, mouseX, mouseY, partialTick);
            } else {
                this.slider.setX(inputX);
                this.slider.setY(y + 3);
                this.slider.setWidth(82);
                this.slider.extractRenderState(graphics, mouseX, mouseY, partialTick);
            }
        }
        @Override
        public List children() {
            return this.typingMode
                    ? List.of(this.textField, this.modeToggleBtn, this.resetBtn)
                    : List.of(this.slider, this.modeToggleBtn, this.resetBtn);
        }
        @Override
        public List narratables() {
            return this.typingMode
                    ? List.of(this.textField, this.modeToggleBtn, this.resetBtn)
                    : List.of(this.slider, this.modeToggleBtn, this.resetBtn);
        }
    }
    private class KeybindEntry extends ConfigEntry {
        private final KeyMapping key;
        private final Button bindBtn;
        private final Button resetBtn;
        KeybindEntry(String title, String desc, KeyMapping key) {
            super(title, desc);
            this.key = key;
            Component initialLabel = key != null ? key.getTranslatedKeyMessage() : Component.literal("Unbound");
            this.bindBtn = Button.builder(initialLabel, btn -> {
                if (key == null) return;
                HudConfigScreen.this.rebindingKey = key;
                HudConfigScreen.this.rebindingButton = btn;
                btn.setMessage(Component.literal("> ").withStyle(ChatFormatting.YELLOW)
                        .append(key.getTranslatedKeyMessage().copy().withStyle(ChatFormatting.WHITE, ChatFormatting.UNDERLINE))
                        .append(Component.literal(" <").withStyle(ChatFormatting.YELLOW)));
            }).bounds(0, 0, 84, 20).build();
            this.resetBtn = Button.builder(Component.literal("↺"), btn -> {
                if (this.key == null) return;
                this.key.setKey(this.key.getDefaultKey());
                KeyMapping.resetMapping();
                if (HudConfigScreen.this.minecraft != null) {
                    HudConfigScreen.this.minecraft.options.save();
                }
                this.bindBtn.setMessage(this.key.getTranslatedKeyMessage());
            }).bounds(0, 0, 18, 20).build();
        }
        @Override
        public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean isHovered, float partialTick) {
            Font font = Minecraft.getInstance().font;
            int x = this.getX();
            int y = this.getY();
            int width = this.getWidth();
            if (isHovered) {
                graphics.fill(x, y, x + width, y + this.getHeight(), 0x22FFFFFF);
            }
            int controlW = 104;
            drawLeftLabel(graphics, font, x + 6, y + 2, width - controlW - 18, isHovered);
            int resetX = x + width - 22;
            int bindX = resetX - 86;
            this.bindBtn.setX(bindX);
            this.bindBtn.setY(y + 3);
            this.bindBtn.extractRenderState(graphics, mouseX, mouseY, partialTick);
            this.resetBtn.active = this.key != null && !this.key.isDefault();
            this.resetBtn.setX(resetX);
            this.resetBtn.setY(y + 3);
            this.resetBtn.extractRenderState(graphics, mouseX, mouseY, partialTick);
        }
        @Override
        public List children() {
            return List.of(this.bindBtn, this.resetBtn);
        }
        @Override
        public List narratables() {
            return List.of(this.bindBtn, this.resetBtn);
        }
    }
    private static class IntSliderWidget extends AbstractSliderButton {
        private final int min;
        private int max;
        private final String suffix;
        private final IntConsumer setter;
        public IntSliderWidget(int min, int max, String suffix, int initialValue, IntConsumer setter) {
            super(0, 0, 106, 20, Component.empty(), max <= min ? 1.0 : Mth.clamp((double) (initialValue - min) / (max - min), 0.0, 1.0));
            this.min = min;
            this.max = Math.max(min, max);
            this.suffix = suffix;
            this.setter = setter;
            this.updateMessage();
        }
        public void setMax(int newMax, int currentVal) {
            int safeMax = Math.max(this.min, newMax);
            if (this.max != safeMax || getIntValue() != currentVal) {
                this.max = safeMax;
                this.setFromInt(currentVal);
            }
        }
        public void setFromInt(int val) {
            this.value = (this.max <= this.min) ? 1.0 : Mth.clamp((double) (val - this.min) / (this.max - this.min), 0.0, 1.0);
            this.updateMessage();
        }
        private int getIntValue() {
            return (int) Math.round(Mth.lerp(this.value, this.min, this.max));
        }
        @Override
        protected void updateMessage() {
            this.setMessage(Component.literal(getIntValue() + this.suffix));
        }
        @Override
        protected void applyValue() {
            this.setter.accept(getIntValue());
        }
    }

    private static class ActionEntry extends ConfigEntry {
        private final Button button;

        ActionEntry(String title, String desc, String buttonLabel, Runnable onClick) {
            super(title, desc);
            this.button = Button.builder(Component.literal(buttonLabel), btn -> onClick.run())
                    .bounds(0, 0, 106, 20)
                    .build();
        }

        @Override
        public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean isHovered, float partialTick) {
            Font font = Minecraft.getInstance().font;
            int x = this.getX();
            int y = this.getY();
            int width = this.getWidth();
            if (isHovered) {
                graphics.fill(x, y, x + width, y + this.getHeight(), 0x22FFFFFF);
            }
            int controlW = 126;
            drawLeftLabel(graphics, font, x + 6, y + 2, width - controlW - 18, isHovered);
            int btnX = x + width - 22 - 108;
            this.button.setX(btnX);
            this.button.setY(y + 3);
            this.button.extractRenderState(graphics, mouseX, mouseY, partialTick);
        }

        @Override
        public List children() {
            return List.of(this.button);
        }

        @Override
        public List narratables() {
            return List.of(this.button);
        }
    }
}
