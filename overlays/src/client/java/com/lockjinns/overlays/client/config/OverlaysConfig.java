package com.lockjinns.overlays.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.util.Mth;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public class OverlaysConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("lock-overlays.json");

    public static OverlaysConfig INSTANCE = new OverlaysConfig();

    // ==========================================
    // 1. Floating Entity Health Bars
    // ==========================================
    public boolean entityHealthEnabled = true;
    public boolean entityHealthRequireLineOfSight = true;
    public boolean entityHealthFullBright = true;
    public boolean entityHealthUseHearts = false;
    public int entityHealthDividerPercent = 20;
    public boolean entityHealthNumericText = true;
    public boolean entityHealthShowArmor = true;
    public boolean entityHealthHostilityColors = true;
    public int entityHealthFriendlyColor = 0x3EC954;
    public int entityHealthNeutralColor = 0xF2B029;
    public int entityHealthHostileColor = 0xE03834;
    public int entityHealthMaxDistance = 24;
    public int entityHealthScale = 100;
    public int entityHealthOffsetY = 12;

    // ==========================================
    // 2. Light Level Overlay
    // ==========================================
    public boolean lightOverlayEnabled = false;
    public boolean lightOverlayAutoOnLightSource = true;
    public LightOverlayMode lightOverlayMode = LightOverlayMode.NUMBERS;
    public int lightOverlayNumberScale = 100;
    public SafeBlocksMode lightOverlaySafeMode = SafeBlocksMode.SAFE_SPAWNABLE;
    public int lightOverlayOpacity = 50;
    public int lightOverlayRange = 128;

    // ==========================================
    // 3. Redstone Overlay (Redstone Tweaks)
    // ==========================================
    public boolean redstoneOverlayEnabled = false;
    public boolean redstoneKeybindEnabled = true;
    public boolean redstoneOverlayAutoOnRedstoneItem = true;
    public int redstoneOverlayOpacity = 85;
    public int redstoneOverlayRange = 32;

    public static void load() {
        if (Files.exists(CONFIG_PATH)) {
            try {
                OverlaysConfig loaded = GSON.fromJson(Files.readString(CONFIG_PATH), OverlaysConfig.class);
                if (loaded != null) {
                    INSTANCE = loaded;
                }
            } catch (Exception ignored) {
            }
        }
        INSTANCE.entityHealthScale = clampScale(INSTANCE.entityHealthScale);
        INSTANCE.entityHealthDividerPercent = Mth.clamp(INSTANCE.entityHealthDividerPercent, 5, 100);
        if (INSTANCE.lightOverlayMode == null) {
            INSTANCE.lightOverlayMode = LightOverlayMode.NUMBERS;
        }
        INSTANCE.lightOverlayNumberScale = clampScale(INSTANCE.lightOverlayNumberScale);
        if (INSTANCE.lightOverlaySafeMode == null) {
            INSTANCE.lightOverlaySafeMode = SafeBlocksMode.SAFE_SPAWNABLE;
        }
        INSTANCE.lightOverlayOpacity = INSTANCE.lightOverlayOpacity <= 0 ? 50 : Mth.clamp(INSTANCE.lightOverlayOpacity, 20, 100);
        INSTANCE.lightOverlayRange = Math.max(24, INSTANCE.lightOverlayRange);

        save();
    }

    private static int clampScale(int scale) {
        return scale <= 0 ? 100 : Mth.clamp(scale, 50, 200);
    }

    public static void save() {
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            Files.writeString(CONFIG_PATH, GSON.toJson(INSTANCE));
        } catch (IOException ignored) {
        }
    }
}
