package com.lockjinns.overlays.client.config;

import com.google.gson.Gson;
import com.lockjinns.core.config.BaseConfigScreen;
import com.lockjinns.core.config.LockConfigRegistry;
import com.lockjinns.overlays.client.LockOverlaysClient;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

public class OverlaysConfigScreen extends BaseConfigScreen {
    public static final LockConfigRegistry.ModuleConfigProvider PROVIDER = new LockConfigRegistry.ModuleConfigProvider() {
        @Override
        public String getModuleName() {
            return "Lock's Overlays";
        }

        @Override
        public void buildGroups(BaseConfigScreen screen, List<ConfigGroup> outGroups) {
            appendGroups(screen, outGroups);
        }

        @Override
        public void onSave() {
            OverlaysConfig.save();
        }

        @Override
        public void onResetAll() {
            OverlaysConfig.INSTANCE = new OverlaysConfig();
            boolean changed = false;
            if (LockOverlaysClient.toggleLightOverlayKey != null) {
                LockOverlaysClient.toggleLightOverlayKey.setKey(LockOverlaysClient.toggleLightOverlayKey.getDefaultKey());
                changed = true;
            }
            if (LockOverlaysClient.toggleRedstoneOverlayKey != null) {
                LockOverlaysClient.toggleRedstoneOverlayKey.setKey(LockOverlaysClient.toggleRedstoneOverlayKey.getDefaultKey());
                changed = true;
            }
            if (changed) {
                KeyMapping.resetMapping();
                Minecraft.getInstance().options.save();
            }
        }

        @Override
        public String createSnapshot() {
            String lightKey = LockOverlaysClient.toggleLightOverlayKey != null
                    ? LockOverlaysClient.toggleLightOverlayKey.saveString()
                    : "";
            String redstoneKey = LockOverlaysClient.toggleRedstoneOverlayKey != null
                    ? LockOverlaysClient.toggleRedstoneOverlayKey.saveString()
                    : "";
            return lightKey + "|" + redstoneKey + "\n" + SNAPSHOT_GSON.toJson(OverlaysConfig.INSTANCE);
        }

        @Override
        public void restoreSnapshot(String snapshot) {
            if (snapshot == null) return;
            int nl = snapshot.indexOf('\n');
            String keysPart = nl >= 0 ? snapshot.substring(0, nl) : "";
            String json = nl >= 0 ? snapshot.substring(nl + 1) : snapshot;
            try {
                OverlaysConfig restored = SNAPSHOT_GSON.fromJson(json, OverlaysConfig.class);
                if (restored != null) {
                    OverlaysConfig.INSTANCE = restored;
                }
            } catch (Exception ignored) {
            }
            String[] keys = keysPart.split("\\|", -1);
            boolean changed = false;
            if (LockOverlaysClient.toggleLightOverlayKey != null && keys.length > 0 && !keys[0].isEmpty()) {
                try {
                    LockOverlaysClient.toggleLightOverlayKey.setKey(InputConstants.getKey(keys[0]));
                    changed = true;
                } catch (Exception ignored) {
                }
            }
            if (LockOverlaysClient.toggleRedstoneOverlayKey != null && keys.length > 1 && !keys[1].isEmpty()) {
                try {
                    LockOverlaysClient.toggleRedstoneOverlayKey.setKey(InputConstants.getKey(keys[1]));
                    changed = true;
                } catch (Exception ignored) {
                }
            }
            if (changed) {
                KeyMapping.resetMapping();
                Minecraft.getInstance().options.save();
            }
        }
    };
    private static final Gson SNAPSHOT_GSON = new Gson();
    private static final OverlaysConfig DEFAULTS = new OverlaysConfig();
    private final String initialSnapshotJson;

    public OverlaysConfigScreen(Screen parent) {
        super(Component.literal("Lock's Overlays Settings"), parent);
        this.initialSnapshotJson = PROVIDER.createSnapshot();
    }

    public static void appendGroups(BaseConfigScreen screen, List<ConfigGroup> outGroups) {
        OverlaysConfig cfg = OverlaysConfig.INSTANCE;

        // 1. Floating Entity Health Bars
        ConfigGroup entityHealth = new ConfigGroup("Floating Entity Health Bars");
        entityHealth.add(screen.toggle("Floating Entity Bars", "Shows name and health bar/hearts above nearby entities", () -> cfg.entityHealthEnabled, v -> cfg.entityHealthEnabled = v, () -> DEFAULTS.entityHealthEnabled));
        entityHealth.add(screen.toggle("Only Physically Visible", "Hides plates when the entity is blocked by walls or invisible", () -> cfg.entityHealthRequireLineOfSight, v -> cfg.entityHealthRequireLineOfSight = v, () -> DEFAULTS.entityHealthRequireLineOfSight).dependsOn(() -> cfg.entityHealthEnabled));
        entityHealth.add(screen.toggle("Full Bright Health Bar", "Renders health bars and text at full brightness in dark caves", () -> cfg.entityHealthFullBright, v -> cfg.entityHealthFullBright = v, () -> DEFAULTS.entityHealthFullBright).dependsOn(() -> cfg.entityHealthEnabled));
        entityHealth.add(screen.modeSwitch("Entity Health Style", "Switch between a segmented Health Bar and single-row Hearts", "Hearts", "Health Bar", () -> cfg.entityHealthUseHearts, v -> cfg.entityHealthUseHearts = v, () -> DEFAULTS.entityHealthUseHearts).dependsOn(() -> cfg.entityHealthEnabled));
        entityHealth.add(screen.scaleSlider("Health Bar Dividers", "Percentage of max HP marked by each health bar divider (100% = off)", 5, 100, () -> cfg.entityHealthDividerPercent, v -> cfg.entityHealthDividerPercent = v, () -> DEFAULTS.entityHealthDividerPercent).dependsOn(() -> cfg.entityHealthEnabled && !cfg.entityHealthUseHearts));
        entityHealth.add(screen.toggle("Numeric Health Points", "Displays exact HP/MaxHP fraction on the health bar or beside hearts", () -> cfg.entityHealthNumericText, v -> cfg.entityHealthNumericText = v, () -> DEFAULTS.entityHealthNumericText).dependsOn(() -> cfg.entityHealthEnabled));
        entityHealth.add(screen.toggle("Show Entity Armor", "Displays the entity's armor icon and value beside its name", () -> cfg.entityHealthShowArmor, v -> cfg.entityHealthShowArmor = v, () -> DEFAULTS.entityHealthShowArmor).dependsOn(() -> cfg.entityHealthEnabled));
        entityHealth.add(screen.toggle("Hostility Bar Colors", "ON: Color bar by Friendly/Neutral/Hostile | OFF: Color by HP%", () -> cfg.entityHealthHostilityColors, v -> cfg.entityHealthHostilityColors = v, () -> DEFAULTS.entityHealthHostilityColors).dependsOn(() -> cfg.entityHealthEnabled && !cfg.entityHealthUseHearts));
        entityHealth.add(screen.barColorOption("Friendly Bar Color", "Health bar color for passive and tamed mobs", () -> cfg.entityHealthFriendlyColor, v -> cfg.entityHealthFriendlyColor = v, () -> DEFAULTS.entityHealthFriendlyColor).dependsOn(() -> cfg.entityHealthEnabled && !cfg.entityHealthUseHearts && cfg.entityHealthHostilityColors));
        entityHealth.add(screen.barColorOption("Neutral Bar Color", "Health bar color for neutral/provokable mobs", () -> cfg.entityHealthNeutralColor, v -> cfg.entityHealthNeutralColor = v, () -> DEFAULTS.entityHealthNeutralColor).dependsOn(() -> cfg.entityHealthEnabled && !cfg.entityHealthUseHearts && cfg.entityHealthHostilityColors));
        entityHealth.add(screen.barColorOption("Hostile Bar Color", "Health bar color for hostile and aggroed mobs", () -> cfg.entityHealthHostileColor, v -> cfg.entityHealthHostileColor = v, () -> DEFAULTS.entityHealthHostileColor).dependsOn(() -> cfg.entityHealthEnabled && !cfg.entityHealthUseHearts && cfg.entityHealthHostilityColors));
        entityHealth.add(screen.intSlider("Max Distance", "Maximum block range to display entity plates", 4, () -> 64, "m", () -> cfg.entityHealthMaxDistance, v -> cfg.entityHealthMaxDistance = v, () -> DEFAULTS.entityHealthMaxDistance).dependsOn(() -> cfg.entityHealthEnabled));
        entityHealth.add(screen.scaleSlider("Size Scale", "Scales floating entity plates from 50% to 200%", 50, 200, () -> cfg.entityHealthScale, v -> cfg.entityHealthScale = v, () -> DEFAULTS.entityHealthScale).dependsOn(() -> cfg.entityHealthEnabled));
        entityHealth.add(screen.offset("Height Offset", "Vertical pixel offset above the mob's head", () -> cfg.entityHealthOffsetY, v -> cfg.entityHealthOffsetY = v, () -> DEFAULTS.entityHealthOffsetY).dependsOn(() -> cfg.entityHealthEnabled));
        outGroups.add(entityHealth);

        // 2. Light Level Overlay
        ConfigGroup lightOverlay = new ConfigGroup("Light Level Overlay");
        lightOverlay.add(screen.toggle("Light Level Overlay", "Shows mob spawn light levels on nearby block surfaces (Red = anytime, Orange = night)", () -> cfg.lightOverlayEnabled, v -> cfg.lightOverlayEnabled = v, () -> DEFAULTS.lightOverlayEnabled));
        lightOverlay.add(screen.toggle("Auto-Show on Light Source", "Automatically shows the overlay whenever holding a torch, lantern, or other light source", () -> cfg.lightOverlayAutoOnLightSource, v -> cfg.lightOverlayAutoOnLightSource = v, () -> DEFAULTS.lightOverlayAutoOnLightSource));
        lightOverlay.add(screen.enumCycle("Display Mode", "Switch between Numbers (0-15), Crosses (X), or colored Carpet tiles", LightOverlayMode.values(), LightOverlayMode::getDisplayName, () -> cfg.lightOverlayMode, v -> cfg.lightOverlayMode = v, () -> DEFAULTS.lightOverlayMode));
        lightOverlay.add(screen.scaleSlider("Number Scale", "Scales the rendered light numbers in Numbers mode from 50% to 200%", 50, 200, () -> cfg.lightOverlayNumberScale, v -> cfg.lightOverlayNumberScale = v, () -> DEFAULTS.lightOverlayNumberScale).dependsOn(() -> cfg.lightOverlayMode == LightOverlayMode.NUMBERS));
        lightOverlay.add(screen.enumCycle("Safe Blocks", "Off = spawnable dark blocks only | Safe Spawnable = all spawnable blocks | All Safe = every exposed block", SafeBlocksMode.values(), SafeBlocksMode::getDisplayName, () -> cfg.lightOverlaySafeMode, v -> cfg.lightOverlaySafeMode = v, () -> DEFAULTS.lightOverlaySafeMode));
        lightOverlay.add(screen.scaleSlider("Overlay Opacity", "Adjusts translucency of the light level overlay from 20% to 100%", 20, 100, () -> cfg.lightOverlayOpacity, v -> cfg.lightOverlayOpacity = v, () -> DEFAULTS.lightOverlayOpacity));
        lightOverlay.add(screen.intInput("Scan Radius", "Spherical scan radius (min = 24m spawn min, default = 128m max spawn, max = Render Distance)", 24, () -> {
            int chunks = Minecraft.getInstance().options.getEffectiveRenderDistance();
            return Math.max(24, chunks * 16);
        }, "m", () -> cfg.lightOverlayRange, v -> cfg.lightOverlayRange = v, () -> DEFAULTS.lightOverlayRange));
        outGroups.add(lightOverlay);

        // 3. Redstone Overlay
        ConfigGroup redstoneOverlay = new ConfigGroup("Redstone Overlay");
        redstoneOverlay.add(screen.toggle("Redstone Overlay", "Shows power levels, delays, lock states, and facing arrows on redstone blocks", () -> cfg.redstoneOverlayEnabled, v -> cfg.redstoneOverlayEnabled = v, () -> DEFAULTS.redstoneOverlayEnabled));
        redstoneOverlay.add(screen.toggle("Allow Keybind Toggle", "Allows the Toggle Redstone Overlay keybind to switch the overlay on and off", () -> cfg.redstoneKeybindEnabled, v -> cfg.redstoneKeybindEnabled = v, () -> DEFAULTS.redstoneKeybindEnabled));
        redstoneOverlay.add(screen.toggle("Auto-Show on Redstone Item", "Automatically shows the overlay whenever holding redstone dust, repeaters, observers, pistons, or hoppers", () -> cfg.redstoneOverlayAutoOnRedstoneItem, v -> cfg.redstoneOverlayAutoOnRedstoneItem = v, () -> DEFAULTS.redstoneOverlayAutoOnRedstoneItem));
        redstoneOverlay.add(screen.scaleSlider("Overlay Opacity", "Adjusts translucency of the redstone overlay from 20% to 100%", 20, 100, () -> cfg.redstoneOverlayOpacity, v -> cfg.redstoneOverlayOpacity = v, () -> DEFAULTS.redstoneOverlayOpacity));
        redstoneOverlay.add(screen.intInput("Scan Radius", "Spherical scan radius for redstone components (8m to 96m)", 8, () -> 96, "m", () -> cfg.redstoneOverlayRange, v -> cfg.redstoneOverlayRange = v, () -> DEFAULTS.redstoneOverlayRange));
        outGroups.add(redstoneOverlay);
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
}