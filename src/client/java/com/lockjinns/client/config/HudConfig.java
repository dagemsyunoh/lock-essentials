package com.lockjinns.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.util.Mth;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public class HudConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("lock-hud.json");

    public static HudConfig INSTANCE = new HudConfig();

    // ==========================================
    // 1. Health Bar Settings
    // ==========================================
    public boolean healthEnabled = true;
    public boolean healthMultiplierBadge = true;
    public boolean healthAbsorptionHearts = true;
    public boolean healthNumericText = false;

    // ==========================================
    // 2. Armor & Toughness Settings
    // ==========================================
    public boolean armorEnabled = true;
    public boolean armorNumericText = false;
    public boolean armorMaterialColors = true;
    public boolean armorMultiplierBadge = true;
    public boolean toughnessEnabled = true;
    public boolean toughnessHideEmpty = true;
    public boolean toughnessNumericText = false;

    // ==========================================
    // 3. Hunger & Saturation Settings
    // ==========================================
    public boolean hungerEnabled = true;
    public boolean hungerFoodPreview = true;
    public boolean hungerNumericText = false;

    // ==========================================
    // 4. Mount Health Settings
    // ==========================================
    /** Master toggle: replaces vanilla mount hearts with custom configurable mount hearts. */
    public boolean mountHealthEnabled = true;
    /** Stacks mount hearts >20 HP onto a single row with a 2x/3x multiplier badge (OFF = multi-row). */
    public boolean mountHealthSingleRowStack = true;
    /** Displays exact numeric mount HP (e.g., "24/30") above the mount health bar. */
    public boolean mountHealthNumericText = false;

    // ==========================================
    // 5. Conditional Paperdoll Settings
    // ==========================================
    public boolean paperdollEnabled = true;
    public boolean paperdollOnAction = true;
    public int paperdollScale = 100;
    public HudAnchor paperdollAnchor = HudAnchor.TOP_RIGHT;
    public int paperdollOffsetX = 0;
    public int paperdollOffsetY = 0;

    // ==========================================
    // 6. Equipment & Durability Settings
    // ==========================================
    public boolean durabilityEnabled = true;
    public DurabilityDisplayMode durabilityDisplayMode = DurabilityDisplayMode.PERCENTAGE;
    public boolean durabilityColorCoded = true;
    public boolean durabilityWarningEnabled = true;
    public int durabilityWarningThreshold = 20;
    public int durabilityWarningRepeatStep = 5;
    public int durabilityScale = 100;
    public HudAnchor durabilityAnchor = HudAnchor.MIDDLE_LEFT;
    public int durabilityOffsetX = 0;
    public int durabilityOffsetY = 0;

    // ==========================================
    // 7. Held Item Tooltip Settings
    // ==========================================
    public boolean heldItemTooltipEnabled = true;
    public boolean heldItemTooltipUseWhenAppliedForAbsorption = true;
    public boolean heldItemTooltipHideHeartRate = false;
    public boolean heldItemTooltipHideItemEffects = false;
    public int heldItemTooltipScale = 100;
    public int heldItemTooltipOffsetX = 0;
    public int heldItemTooltipOffsetY = 0;

    // ==========================================
    // 8. Status Effects Settings
    // ==========================================
    public boolean effectsEnabled = true;
    public EffectTimerMode effectsTimerMode = EffectTimerMode.BAR;
    public int effectsScale = 100;
    public HudAnchor effectsAnchor = HudAnchor.TOP_RIGHT;
    public int effectsOffsetX = 0;
    public int effectsOffsetY = 0;

    // ==========================================
    // 9. Item Pickup Notifier Settings
    // ==========================================
    public boolean pickupEnabled = true;
    public boolean pickupStackDuplicates = true;
    public int pickupScale = 100;
    public HudAnchor pickupAnchor = HudAnchor.BOTTOM_RIGHT;
    public int pickupOffsetX = 0;
    public int pickupOffsetY = 0;

    // ==========================================
    // 10. World Info Panel Settings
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
    public HudAnchor infoPanelAnchor = HudAnchor.TOP_RIGHT;
    public int infoPanelOffsetX = 0;
    public int infoPanelOffsetY = 0;

    // ==========================================
    // 11. Experience & Locator Bar Settings
    // ==========================================
    /** Always renders the XP progress bar and level number even when the Locator Bar is active. */
    public boolean alwaysShowExpAndLevel = true;
    /** Always overlays Locator Bar player icons on top of the XP and Jump bars. */
    public boolean alwaysShowLocator = true;
    /** Replaces colored player waypoint dots on the Locator Bar with each player's 2D skin head. */
    public boolean locatorPlayerHeads = true;
    /** Renders a frost or flame outline around the XP bar while freezing or burning. */
    public boolean expHazardOverlay = true;

    // ==========================================
    // 12. Target Info HUD
    // ==========================================
    public boolean targetInfoEnabled = true;
    public boolean targetShowBlocks = true;
    public boolean targetShowHarvestTool = true;
    public boolean targetShowEntities = true;
    public boolean targetEntityUseHearts = false;
    public boolean targetHostilityBarColors = true;
    public int targetFriendlyBarColor = 0x3EC954;
    public int targetNeutralBarColor = 0xF2B029;
    public int targetHostileBarColor = 0xE03834;
    public boolean targetShowModName = true;
    public int targetInfoScale = 100;
    public HudAnchor targetInfoAnchor = HudAnchor.TOP_CENTER;
    public int targetInfoOffsetX = 0;
    public int targetInfoOffsetY = 0;

    public static void load() {
        if (Files.exists(CONFIG_PATH)) {
            try {
                HudConfig loaded = GSON.fromJson(Files.readString(CONFIG_PATH), HudConfig.class);
                if (loaded != null) {
                    INSTANCE = loaded;
                }
            } catch (Exception ignored) {
            }
        }
        INSTANCE.paperdollScale = clampScale(INSTANCE.paperdollScale);
        INSTANCE.durabilityScale = clampScale(INSTANCE.durabilityScale);
        INSTANCE.effectsScale = clampScale(INSTANCE.effectsScale);
        INSTANCE.pickupScale = clampScale(INSTANCE.pickupScale);
        INSTANCE.infoPanelScale = clampScale(INSTANCE.infoPanelScale);
        INSTANCE.targetInfoScale = clampScale(INSTANCE.targetInfoScale);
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
