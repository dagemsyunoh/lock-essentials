package com.lockjinns.overlays.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.lockjinns.core.config.WarningSoundType;
import net.minecraft.util.Mth;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public class OverlaysConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = com.lockjinns.core.config.LockConfigRegistry.getConfigFile("lock-overlays.json");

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

    // ==========================================
    // 4. Projectile Trajectory Arc
    // ==========================================
    public boolean projectileTrajectoryEnabled = true;
    public boolean projectileTrajectoryOnlyWhenAiming = true;
    public boolean projectileTrajectoryShowImpactBox = true;
    public boolean projectileTrajectoryShowBlastRadius = true;
    public int projectileTrajectoryBlastOpacity = 35;
    public boolean projectileTrajectoryMultishot = true;
    public TrajectoryStyle projectileTrajectoryStyle = TrajectoryStyle.DASHED;
    public int projectileTrajectoryOpacity = 50;
    public int projectileTrajectoryColor = 0xFFFFFF;
    public int projectileTrajectoryEntityColor = 0xFFFFFF;

    // ==========================================
    // 5. Mace / Spear / Riptide Aim & Damage
    // ==========================================
    public boolean meleeDiveAimEnabled = true;
    public boolean meleeDiveShowTargetHighlight = true;
    public boolean meleeDiveCrosshairBrackets = true;
    public boolean meleeDiveDamageIndicator = true;
    public boolean meleeDiveDamageUseHearts = false;
    public int meleeDiveDamageLingerMs = 2000;
    public boolean meleeDiveDisplayRecords = true;
    public com.lockjinns.core.config.WarningSoundType meleeDiveRecordSound = WarningSoundType.BELL;
    public int meleeDiveRecordNote = 20;
    public int meleeDiveRecordRings = 3;
    public int meleeDiveRecordSpacingMs = 200;
    public int meleeDiveRecordVolume = 85;
    public float meleeDiveBestMaceNonCritDamage = 0.0f;
    public float meleeDiveBestMaceCritDamage = 0.0f;
    public float meleeDiveBestPvpBreachNonCritDamage = 0.0f;
    public float meleeDiveBestPvpBreachCritDamage = 0.0f;
    public float meleeDiveBestSpearDamage = 0.0f;

    public static boolean recordMeleeDamage(MeleeRecordCategory category, float damage) {
        if (damage <= 0.0f) {
            return false;
        }
        damage = (float) Math.max(1, Math.round(damage - 0.001f));
        boolean updated = switch (category) {
            case MACE_NON_CRIT -> {
                if (damage > INSTANCE.meleeDiveBestMaceNonCritDamage) {
                    INSTANCE.meleeDiveBestMaceNonCritDamage = damage;
                    yield true;
                }
                yield false;
            }
            case MACE_CRIT -> {
                if (damage > INSTANCE.meleeDiveBestMaceCritDamage) {
                    INSTANCE.meleeDiveBestMaceCritDamage = damage;
                    yield true;
                }
                yield false;
            }
            case PVP_BREACH_NON_CRIT -> {
                if (damage > INSTANCE.meleeDiveBestPvpBreachNonCritDamage) {
                    INSTANCE.meleeDiveBestPvpBreachNonCritDamage = damage;
                    yield true;
                }
                yield false;
            }
            case PVP_BREACH_CRIT -> {
                if (damage > INSTANCE.meleeDiveBestPvpBreachCritDamage) {
                    INSTANCE.meleeDiveBestPvpBreachCritDamage = damage;
                    yield true;
                }
                yield false;
            }
            case SPEAR_CHARGE -> {
                if (damage > INSTANCE.meleeDiveBestSpearDamage) {
                    INSTANCE.meleeDiveBestSpearDamage = damage;
                    yield true;
                }
                yield false;
            }
        };
        if (updated) {
            save();
        }
        return updated;
    }

    public static void resetMeleeRecord(MeleeRecordCategory category) {
        switch (category) {
            case MACE_NON_CRIT -> INSTANCE.meleeDiveBestMaceNonCritDamage = 0.0f;
            case MACE_CRIT -> INSTANCE.meleeDiveBestMaceCritDamage = 0.0f;
            case PVP_BREACH_NON_CRIT -> INSTANCE.meleeDiveBestPvpBreachNonCritDamage = 0.0f;
            case PVP_BREACH_CRIT -> INSTANCE.meleeDiveBestPvpBreachCritDamage = 0.0f;
            case SPEAR_CHARGE -> INSTANCE.meleeDiveBestSpearDamage = 0.0f;
        }
        save();
    }

    public static void load() {
        if (Files.exists(CONFIG_PATH)) {
            try {
                String rawJson = Files.readString(CONFIG_PATH);
                OverlaysConfig loaded = GSON.fromJson(rawJson, OverlaysConfig.class);
                if (loaded != null) {
                    if (!rawJson.contains("\"projectileTrajectoryEnabled\"")) {
                        loaded.projectileTrajectoryEnabled = true;
                        loaded.projectileTrajectoryOnlyWhenAiming = true;
                        loaded.projectileTrajectoryShowImpactBox = true;
                        loaded.projectileTrajectoryShowBlastRadius = true;
                        loaded.projectileTrajectoryMultishot = true;
                        loaded.projectileTrajectoryStyle = TrajectoryStyle.DASHED;
                        loaded.projectileTrajectoryOpacity = 90;
                        loaded.projectileTrajectoryColor = 0xFFFFFF;
                        loaded.projectileTrajectoryEntityColor = 0xFFFFFF;
                    } else {
                        if (!rawJson.contains("\"projectileTrajectoryEntityColor\"")) {
                            loaded.projectileTrajectoryEntityColor = 0xFFFFFF;
                        }
                        if (!rawJson.contains("\"projectileTrajectoryShowBlastRadius\"")) {
                            loaded.projectileTrajectoryShowBlastRadius = true;
                        }
                        if (!rawJson.contains("\"projectileTrajectoryBlastOpacity\"")) {
                            loaded.projectileTrajectoryBlastOpacity = 35;
                        }
                        if (!rawJson.contains("\"meleeDiveDamageLingerMs\"")) {
                            loaded.meleeDiveDamageLingerMs = 2000;
                        }
                        if (!rawJson.contains("\"meleeDiveDisplayRecords\"")) {
                            loaded.meleeDiveDisplayRecords = true;
                        }
                        if (!rawJson.contains("\"meleeDiveRecordNote\"")) {
                            loaded.meleeDiveRecordNote = 20;
                        }
                        if (!rawJson.contains("\"meleeDiveRecordRings\"")) {
                            loaded.meleeDiveRecordRings = 3;
                        }
                        if (!rawJson.contains("\"meleeDiveRecordSpacingMs\"")) {
                            loaded.meleeDiveRecordSpacingMs = 200;
                        }
                        if (!rawJson.contains("\"meleeDiveRecordVolume\"")) {
                            loaded.meleeDiveRecordVolume = 85;
                        }
                    }
                    if (!rawJson.contains("\"meleeDiveAimEnabled\"")) {
                        loaded.meleeDiveAimEnabled = true;
                        loaded.meleeDiveShowTargetHighlight = true;
                        loaded.meleeDiveCrosshairBrackets = true;
                        loaded.meleeDiveDamageIndicator = true;
                        loaded.meleeDiveDamageUseHearts = true;
                    } else if (!rawJson.contains("\"meleeDiveDamageUseHearts\"")) {
                        loaded.meleeDiveDamageUseHearts = true;
                    }
                    INSTANCE = loaded;
                }
            } catch (Exception ignored) {
            }
        }
        INSTANCE.entityHealthScale = clampScale(INSTANCE.entityHealthScale);
        if (INSTANCE.projectileTrajectoryStyle == null) {
            INSTANCE.projectileTrajectoryStyle = TrajectoryStyle.DASHED;
        }
        INSTANCE.projectileTrajectoryOpacity = INSTANCE.projectileTrajectoryOpacity <= 0
                ? 90
                : Mth.clamp(INSTANCE.projectileTrajectoryOpacity, 10, 100);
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
        if (INSTANCE.meleeDiveRecordSound == null) {
            INSTANCE.meleeDiveRecordSound = com.lockjinns.core.config.WarningSoundType.CHIME;
        }
        INSTANCE.meleeDiveDamageLingerMs = Mth.clamp(INSTANCE.meleeDiveDamageLingerMs, 250, 5000);
        INSTANCE.meleeDiveRecordNote = Mth.clamp(INSTANCE.meleeDiveRecordNote, 0, 24);
        INSTANCE.meleeDiveRecordRings = Mth.clamp(INSTANCE.meleeDiveRecordRings, 0, 3);
        INSTANCE.meleeDiveRecordSpacingMs = Mth.clamp(INSTANCE.meleeDiveRecordSpacingMs, 50, 1000);
        INSTANCE.meleeDiveRecordVolume = Mth.clamp(INSTANCE.meleeDiveRecordVolume, 0, 100);

        save();
    }

    public enum MeleeRecordCategory {
        MACE_NON_CRIT,
        MACE_CRIT,
        PVP_BREACH_NON_CRIT,
        PVP_BREACH_CRIT,
        SPEAR_CHARGE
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
