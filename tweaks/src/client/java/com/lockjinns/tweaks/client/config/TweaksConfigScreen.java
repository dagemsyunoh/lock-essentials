package com.lockjinns.tweaks.client.config;

import com.google.gson.Gson;
import com.lockjinns.core.config.BaseConfigScreen;
import com.lockjinns.core.config.LockConfigRegistry;
import com.lockjinns.tweaks.client.LockTweaksClient;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

public class TweaksConfigScreen extends BaseConfigScreen {
    public static final LockConfigRegistry.ModuleConfigProvider PROVIDER = new LockConfigRegistry.ModuleConfigProvider() {
        @Override
        public String getModuleName() {
            return "Lock's Tweaks";
        }

        @Override
        public void buildGroups(BaseConfigScreen screen, List<ConfigGroup> outGroups) {
            appendGroups(screen, outGroups);
        }

        @Override
        public void onSave() {
            TweaksConfig.save();
        }

        @Override
        public void onResetAll() {
            TweaksConfig.INSTANCE = new TweaksConfig();
            boolean changed = false;
            for (KeyMapping mapping : new KeyMapping[]{
                    LockTweaksClient.zoomKey,
                    LockTweaksClient.zoomOutKey,
                    LockTweaksClient.zoomInKey,
                    LockTweaksClient.fullbrightKey,
                    LockTweaksClient.freecamKey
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
            String zKey = LockTweaksClient.zoomKey != null ? LockTweaksClient.zoomKey.saveString() : "";
            String outKey = LockTweaksClient.zoomOutKey != null ? LockTweaksClient.zoomOutKey.saveString() : "";
            String inKey = LockTweaksClient.zoomInKey != null ? LockTweaksClient.zoomInKey.saveString() : "";
            String fbKey = LockTweaksClient.fullbrightKey != null ? LockTweaksClient.fullbrightKey.saveString() : "";
            String fcKey = LockTweaksClient.freecamKey != null ? LockTweaksClient.freecamKey.saveString() : "";
            return zKey + "|" + outKey + "|" + inKey + "|" + fbKey + "|" + fcKey + "\n" + SNAPSHOT_GSON.toJson(TweaksConfig.INSTANCE);
        }

        @Override
        public void restoreSnapshot(String snapshot) {
            if (snapshot == null) return;
            int nl = snapshot.indexOf('\n');
            String keysPart = nl >= 0 ? snapshot.substring(0, nl) : "";
            String json = nl >= 0 ? snapshot.substring(nl + 1) : snapshot;
            try {
                TweaksConfig restored = SNAPSHOT_GSON.fromJson(json, TweaksConfig.class);
                if (restored != null) {
                    TweaksConfig.INSTANCE = restored;
                }
            } catch (Exception ignored) {
            }
            String[] keys = keysPart.split("\\|", -1);
            KeyMapping[] mappings = {
                    LockTweaksClient.zoomKey,
                    LockTweaksClient.zoomOutKey,
                    LockTweaksClient.zoomInKey,
                    LockTweaksClient.fullbrightKey,
                    LockTweaksClient.freecamKey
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
    private static final TweaksConfig DEFAULTS = new TweaksConfig();
    private final String initialSnapshotJson;

    public TweaksConfigScreen(Screen parent) {
        super(Component.literal("Lock's Tweaks Settings"), parent);
        this.initialSnapshotJson = PROVIDER.createSnapshot();
    }

    public static void appendGroups(BaseConfigScreen screen, List<ConfigGroup> outGroups) {
        TweaksConfig cfg = TweaksConfig.INSTANCE;

        ConfigGroup zoom = new ConfigGroup("Camera Zoom");
        zoom.add(screen.toggle(
                "Camera Zoom",
                "Hold the Zoom key (default Z) to zoom in your camera view",
                () -> cfg.zoomEnabled,
                v -> cfg.zoomEnabled = v,
                () -> DEFAULTS.zoomEnabled
        ));
        zoom.add(screen.enumCycle(
                "Zoom Multiplier",
                "Default zoom magnification level (x2, x4, x8, x16)",
                ZoomLevel.values(),
                ZoomLevel::getDisplayName,
                () -> cfg.zoomDefaultLevel,
                v -> cfg.zoomDefaultLevel = v,
                () -> DEFAULTS.zoomDefaultLevel
        ).dependsOn(() -> cfg.zoomEnabled));
        zoom.add(screen.toggle(
                "Scroll Wheel Adjust",
                "Use the mouse scroll wheel while zooming to adjust magnification dynamically",
                () -> cfg.zoomScrollAdjust,
                v -> cfg.zoomScrollAdjust = v,
                () -> DEFAULTS.zoomScrollAdjust
        ).dependsOn(() -> cfg.zoomEnabled));
        zoom.add(screen.toggle(
                "Smooth Camera While Zooming",
                "Enables cinematic smooth mouse movement while zoomed in",
                () -> cfg.zoomSmoothCamera,
                v -> cfg.zoomSmoothCamera = v,
                () -> DEFAULTS.zoomSmoothCamera
        ).dependsOn(() -> cfg.zoomEnabled));
        zoom.add(screen.toggle(
                "Show Zoom Multiplier",
                "Displays the active zoom magnification badge on your HUD while zooming",
                () -> cfg.zoomShowIndicator,
                v -> cfg.zoomShowIndicator = v,
                () -> DEFAULTS.zoomShowIndicator
        ).dependsOn(() -> cfg.zoomEnabled));
        zoom.add(screen.scaleSlider(
                "Indicator Scale",
                "Scales the zoom multiplier badge from 50% to 200%",
                50,
                200,
                () -> cfg.zoomIndicatorScale,
                v -> cfg.zoomIndicatorScale = v,
                () -> DEFAULTS.zoomIndicatorScale
        ).dependsOn(() -> cfg.zoomEnabled && cfg.zoomShowIndicator));
        zoom.add(screen.anchor(
                "Screen corner or edge anchor for the zoom multiplier badge",
                () -> cfg.zoomIndicatorAnchor,
                v -> cfg.zoomIndicatorAnchor = v,
                () -> DEFAULTS.zoomIndicatorAnchor
        ).dependsOn(() -> cfg.zoomEnabled && cfg.zoomShowIndicator));
        zoom.add(screen.offset(
                "X Offset",
                "Horizontal pixel offset from anchor",
                () -> cfg.zoomIndicatorOffsetX,
                v -> cfg.zoomIndicatorOffsetX = v,
                () -> DEFAULTS.zoomIndicatorOffsetX
        ).dependsOn(() -> cfg.zoomEnabled && cfg.zoomShowIndicator));
        zoom.add(screen.offset(
                "Y Offset",
                "Vertical pixel offset from anchor",
                () -> cfg.zoomIndicatorOffsetY,
                v -> cfg.zoomIndicatorOffsetY = v,
                () -> DEFAULTS.zoomIndicatorOffsetY
        ).dependsOn(() -> cfg.zoomEnabled && cfg.zoomShowIndicator));
        outGroups.add(zoom);

        ConfigGroup fullbright = new ConfigGroup("Fullbright");
        fullbright.add(screen.toggle(
                "Fullbright",
                "Brightens dark caves, night, and underwater without needing torches or potions",
                () -> cfg.fullbrightEnabled,
                v -> cfg.fullbrightEnabled = v,
                () -> DEFAULTS.fullbrightEnabled
        ));
        fullbright.add(screen.modeSwitch(
                "Fullbright Mode",
                "Choose between adjustable Gamma brightness boost or clean visual Night Vision",
                "Night Vision",
                "Gamma",
                () -> cfg.fullbrightNightVisionMode,
                v -> cfg.fullbrightNightVisionMode = v,
                () -> DEFAULTS.fullbrightNightVisionMode
        ).dependsOn(() -> cfg.fullbrightEnabled));
        fullbright.add(screen.intSlider(
                "Gamma Level",
                "Effective brightness gamma percentage in Gamma mode (100% = vanilla max, 1000% = full bright)",
                100,
                () -> 1500,
                "%",
                () -> cfg.fullbrightGammaPercent,
                v -> cfg.fullbrightGammaPercent = v,
                () -> DEFAULTS.fullbrightGammaPercent
        ).dependsOn(() -> cfg.fullbrightEnabled && !cfg.fullbrightNightVisionMode));
        outGroups.add(fullbright);

        ConfigGroup boats = new ConfigGroup("Boat Tweaks");
        boats.add(screen.toggle(
                "Boat Hands Free",
                "Allows attacking, mining, using items, and interacting with blocks/entities while rowing a boat",
                () -> cfg.boatHandsFree,
                v -> cfg.boatHandsFree = v,
                () -> DEFAULTS.boatHandsFree
        ));
        boats.add(screen.toggle(
                "Boat Item View",
                "Keeps your held items, shield, and first-person hands visible while rowing a boat",
                () -> cfg.boatItemView,
                v -> cfg.boatItemView = v,
                () -> DEFAULTS.boatItemView
        ));
        boats.add(screen.toggle(
                "Boat View 360",
                "Unlocks full 360-degree horizontal camera rotation while riding in a boat",
                () -> cfg.boatView360,
                v -> cfg.boatView360 = v,
                () -> DEFAULTS.boatView360
        ));
        outGroups.add(boats);

        ConfigGroup freecam = new ConfigGroup("Freecam");
        freecam.add(screen.toggle(
                "Freecam",
                "Press the Freecam key (default F4) to detach your camera and fly freely around the world",
                () -> cfg.freecamEnabled,
                v -> cfg.freecamEnabled = v,
                () -> DEFAULTS.freecamEnabled
        ));
        freecam.add(screen.intSlider(
                "Flight Speed",
                "Base Freecam camera movement speed percentage",
                10,
                () -> 500,
                "%",
                () -> cfg.freecamSpeedPercent,
                v -> cfg.freecamSpeedPercent = v,
                () -> DEFAULTS.freecamSpeedPercent
        ).dependsOn(() -> cfg.freecamEnabled));
        freecam.add(screen.intSlider(
                "Sprint Speed Multiplier",
                "Speed multiplier while holding Sprint in Freecam",
                100,
                () -> 400,
                "%",
                () -> cfg.freecamSprintMultiplierPercent,
                v -> cfg.freecamSprintMultiplierPercent = v,
                () -> DEFAULTS.freecamSprintMultiplierPercent
        ).dependsOn(() -> cfg.freecamEnabled));
        freecam.add(screen.toggle(
                "Scroll Wheel Speed Adjust",
                "Use the mouse scroll wheel in Freecam to dynamically speed up or slow down flight",
                () -> cfg.freecamScrollSpeed,
                v -> cfg.freecamScrollSpeed = v,
                () -> DEFAULTS.freecamScrollSpeed
        ).dependsOn(() -> cfg.freecamEnabled));
        freecam.add(screen.modeSwitch(
                "Flight Mode",
                "Fly in full 3D camera direction or stay level on the horizontal plane",
                "Horizontal",
                "3D",
                () -> cfg.freecamHorizontalFlight,
                v -> cfg.freecamHorizontalFlight = v,
                () -> DEFAULTS.freecamHorizontalFlight
        ).dependsOn(() -> cfg.freecamEnabled));
        freecam.add(screen.toggle(
                "Allow Interaction",
                "Allows breaking blocks, attacking, and using items while in Freecam",
                () -> cfg.freecamAllowInteraction,
                v -> cfg.freecamAllowInteraction = v,
                () -> DEFAULTS.freecamAllowInteraction
        ).dependsOn(() -> cfg.freecamEnabled));
        outGroups.add(freecam);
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
