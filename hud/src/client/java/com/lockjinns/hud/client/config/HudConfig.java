package com.lockjinns.hud.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.lockjinns.core.config.ScreenAnchor;
import com.lockjinns.core.config.WarningSoundType;
import net.minecraft.util.Mth;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public class HudConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = com.lockjinns.core.config.LockConfigRegistry.getConfigFile("lock-hud.json");

    public static HudConfig INSTANCE = new HudConfig();

    // ==========================================
    // 1. Experience & Locator Bar
    // ==========================================
    public boolean expLocatorEnabled = true;
    public boolean alwaysShowExpAndLevel = true;
    public boolean customTinyExpLevel = true;
    public boolean alwaysShowLocator = true;
    public boolean locatorPlayerHeads = true;
    public boolean expHazardOverlay = true;

    // ==========================================
    // 2. Health Points
    // ==========================================
    public boolean healthEnabled = true;
    public boolean healthMultiplierBadge = true;
    public boolean healthAbsorptionHearts = true;
    public boolean healthNumericText = false;

    // ==========================================
    // 3. Hunger & Saturation
    // ==========================================
    public boolean hungerEnabled = true;
    public boolean hungerFoodPreview = true;
    public boolean hungerNumericText = false;

    // ==========================================
    // 4. Mount Health
    // ==========================================
    public boolean mountHealthEnabled = true;
    public boolean mountHealthSingleRowStack = true;
    public boolean mountHealthNumericText = false;

    // ==========================================
    // 5. Armor & Toughness
    // ==========================================
    public boolean armorEnabled = true;
    public boolean armorMaterialColors = true;
    public boolean armorMultiplierBadge = true;
    public boolean armorNumericText = false;
    public boolean toughnessEnabled = true;
    public boolean toughnessHideEmpty = true;
    public boolean toughnessNumericText = false;

    // ==========================================
    // 6. Bedrock Paperdoll
    // ==========================================
    public boolean paperdollEnabled = true;
    public boolean paperdollOnAction = true;
    public int paperdollScale = 100;
    public ScreenAnchor paperdollAnchor = ScreenAnchor.TOP_RIGHT;
    public int paperdollOffsetX = 0;
    public int paperdollOffsetY = 0;

    // ==========================================
    // 7. Equipment & Durability
    // ==========================================
    public boolean durabilityEnabled = true;
    public DurabilityDisplayMode durabilityDisplayMode = DurabilityDisplayMode.PERCENTAGE;
    public boolean durabilityColorCoded = true;
    public ScreenAnchor durabilityAnchor = ScreenAnchor.BOTTOM_LEFT;
    public int durabilityOffsetX = 0;
    public int durabilityOffsetY = 0;

    // ==========================================
    // 8. Notification Warnings
    // ==========================================
    public boolean durabilityWarningEnabled = true;
    public int durabilityWarningThreshold = 20;
    public int durabilityWarningRepeatStep = 5;
    public WarningSoundType durabilityWarningSound = WarningSoundType.BELL;
    public int durabilityWarningNote = 20; // 0-24 vanilla note block clicks (18 = F#4)
    public int durabilityWarningRings = 1; // 0 = off, 1-3 rings
    public int durabilityWarningSpacingMs = 200;
    public int durabilityWarningVolume = 85;
    public boolean inventoryWarningEnabled = true;
    public int inventoryWarningThreshold = 90;
    public int inventoryWarningRepeatStep = 5;
    public WarningSoundType inventoryWarningSound = WarningSoundType.BELL;
    public int inventoryWarningNote = 20; // 0-24 vanilla note block clicks (20 = G#4)
    public int inventoryWarningRings = 1; // 0 = off, 1-3 rings
    public int inventoryWarningSpacingMs = 200;
    public int inventoryWarningVolume = 85;
    public int warningScale = 90;
    public ScreenAnchor warningAnchor = ScreenAnchor.BOTTOM_CENTER;
    public int warningOffsetX = 0;
    public int warningOffsetY = 0;

    // ==========================================
    // 9. Held Item Tooltip
    // ==========================================
    public boolean heldItemTooltipEnabled = true;
    public boolean heldItemTooltipShowContainerContents = true;
    public boolean heldItemTooltipShulkerIcons = true;
    public boolean heldItemTooltipHideEmptyShulkerSlots = false;
    public boolean heldItemTooltipShowShulkerBar = false;
    public boolean heldItemTooltipShowAllContainerContents = true;
    public boolean heldItemTooltipUseWhenAppliedForAbsorption = true;
    public boolean heldItemTooltipHideHeartRate = false;
    public boolean heldItemTooltipHideItemEffects = false;
    public int heldItemTooltipScale = 100;
    public int heldItemTooltipOffsetX = 0;
    public int heldItemTooltipOffsetY = 0;

    // ==========================================
    // 10. Status Effects
    // ==========================================
    public boolean effectsEnabled = true;
    public EffectTimerMode effectsTimerMode = EffectTimerMode.BAR;
    public int effectsScale = 100;
    public ScreenAnchor effectsAnchor = ScreenAnchor.TOP_RIGHT;
    public int effectsOffsetX = 0;
    public int effectsOffsetY = 0;

    // ==========================================
    // 11. Item Pickup Notifier
    // ==========================================
    public boolean pickupEnabled = true;
    public boolean pickupStackDuplicates = true;
    public int pickupScale = 100;
    public ScreenAnchor pickupAnchor = ScreenAnchor.BOTTOM_RIGHT;
    public int pickupOffsetX = 0;
    public int pickupOffsetY = 0;

    // ==========================================
    // 12. World Info Panel
    // ==========================================
    public boolean infoPanelEnabled = true;
    public boolean infoShowCoordinates = true;
    public boolean infoShowBiome = true;
    public boolean infoShowDirection = true;
    public boolean infoFullDirectionName = true;
    public boolean infoShowDayCounter = true;
    public boolean infoShowGameTime = true;
    public boolean infoShowDimensionWithoutClock = true;
    public boolean infoShowIcons = true;
    public boolean infoRequireItems = false;
    public int infoPanelScale = 100;
    public ScreenAnchor infoPanelAnchor = ScreenAnchor.TOP_LEFT;
    public int infoPanelOffsetX = 0;
    public int infoPanelOffsetY = 0;

    // ==========================================
    // 13. Target Block/Entity Information
    // ==========================================
    public boolean targetInfoEnabled = true;
    public boolean targetShowBlocks = true;
    public boolean targetShowLiquids = false;
    public int targetPresyncRadius = 6;
    public boolean targetShowHarvestTool = true;
    public BlockContentsDisplayMode targetBlockContentsMode = BlockContentsDisplayMode.BOTH;
    public boolean targetSmallContainerExactLayout = true;
    public ChiseledBookshelfDisplayMode targetChiseledBookshelfMode = ChiseledBookshelfDisplayMode.ALL_SLOTS;
    public int targetContainerMaxSlots = 9;
    public boolean targetShowModName = true;
    public boolean targetShowEntities = true;
    public boolean targetEntityUseHearts = false;
    public int targetHealthDividerPercent = 20;
    public boolean targetHostilityBarColors = true;
    public int targetFriendlyBarColor = 0x3EC954;
    public int targetNeutralBarColor = 0xF2B029;
    public int targetHostileBarColor = 0xE03834;
    public int targetInfoScale = 100;
    public ScreenAnchor targetInfoAnchor = ScreenAnchor.TOP_CENTER;
    public int targetInfoOffsetX = 0;
    public int targetInfoOffsetY = 0;

    public static void load() {
        if (Files.exists(CONFIG_PATH)) {
            try {
                String rawJson = Files.readString(CONFIG_PATH);
                HudConfig loaded = GSON.fromJson(rawJson, HudConfig.class);
                if (loaded != null) {
                    if (!rawJson.contains("\"durabilityWarningSpacingMs\"")) {
                        loaded.durabilityWarningSpacingMs = 200;
                    }
                    if (!rawJson.contains("\"durabilityWarningVolume\"")) {
                        loaded.durabilityWarningVolume = 85;
                    }
                    if (!rawJson.contains("\"inventoryWarningSpacingMs\"")) {
                        loaded.inventoryWarningSpacingMs = 200;
                    }
                    if (!rawJson.contains("\"inventoryWarningVolume\"")) {
                        loaded.inventoryWarningVolume = 85;
                    }
                    INSTANCE = loaded;
                }
            } catch (Exception ignored) {
            }
        }
        INSTANCE.paperdollScale = clampScale(INSTANCE.paperdollScale);
        if (INSTANCE.durabilityWarningSound == null) {
            INSTANCE.durabilityWarningSound = WarningSoundType.BELL;
        }
        INSTANCE.durabilityWarningNote = Mth.clamp(INSTANCE.durabilityWarningNote, 0, 24);
        INSTANCE.durabilityWarningRings = Mth.clamp(INSTANCE.durabilityWarningRings, 0, 3);
        INSTANCE.durabilityWarningSpacingMs = Mth.clamp(INSTANCE.durabilityWarningSpacingMs, 50, 1000);
        INSTANCE.durabilityWarningVolume = Mth.clamp(INSTANCE.durabilityWarningVolume, 0, 100);
        if (INSTANCE.inventoryWarningSound == null) {
            INSTANCE.inventoryWarningSound = WarningSoundType.CHIME;
        }
        INSTANCE.inventoryWarningNote = Mth.clamp(INSTANCE.inventoryWarningNote, 0, 24);
        INSTANCE.inventoryWarningRings = Mth.clamp(INSTANCE.inventoryWarningRings, 0, 3);
        INSTANCE.inventoryWarningSpacingMs = Mth.clamp(INSTANCE.inventoryWarningSpacingMs, 50, 1000);
        INSTANCE.inventoryWarningVolume = Mth.clamp(INSTANCE.inventoryWarningVolume, 0, 100);
        INSTANCE.warningScale = clampScale(INSTANCE.warningScale);
        INSTANCE.heldItemTooltipScale = clampScale(INSTANCE.heldItemTooltipScale);
        INSTANCE.effectsScale = clampScale(INSTANCE.effectsScale);
        INSTANCE.pickupScale = clampScale(INSTANCE.pickupScale);
        INSTANCE.infoPanelScale = clampScale(INSTANCE.infoPanelScale);
        INSTANCE.targetInfoScale = clampScale(INSTANCE.targetInfoScale);
        if (INSTANCE.warningAnchor == null) {
            INSTANCE.warningAnchor = ScreenAnchor.BOTTOM_CENTER;
        }
        if (INSTANCE.targetBlockContentsMode == null) {
            INSTANCE.targetBlockContentsMode = BlockContentsDisplayMode.BOTH;
        }
        if (INSTANCE.targetChiseledBookshelfMode == null) {
            INSTANCE.targetChiseledBookshelfMode = ChiseledBookshelfDisplayMode.ALL_SLOTS;
        }
        INSTANCE.targetContainerMaxSlots = Mth.clamp(INSTANCE.targetContainerMaxSlots, 0, 54);
        INSTANCE.targetPresyncRadius = Mth.clamp(INSTANCE.targetPresyncRadius, 0, 10);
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