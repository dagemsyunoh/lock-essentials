package com.lockjinns.client.hud;

import com.lockjinns.client.config.HudConfig;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;

import java.util.function.Predicate;

public class WorldInfoHud {

    private static final int ROW_HEIGHT = 18;
    private static final int ICON_SIZE = 16;
    private static final int ICON_TEXT_GAP = 3;

    private static final int WHITE = 0xFFFFFFFF;
    private static final int LIGHT_GRAY = 0xFFDDDDDD;
    private static final int CLOCK_COLOR = 0xFFFFE484;

    private static final ItemStack MAP_ITEM = new ItemStack(Items.MAP);
    private static final ItemStack COMPASS_ITEM = new ItemStack(Items.COMPASS);
    private static final ItemStack CLOCK_ITEM = new ItemStack(Items.CLOCK);

    // =========================================================
    // SHARED LAYOUT HEIGHT HELPER
    // =========================================================

    public static int getCurrentHeight(LocalPlayer player) {
        HudConfig cfg = HudConfig.INSTANCE;
        if (!cfg.infoPanelEnabled || player == null) return 0;

        boolean canShowMapSection = !cfg.infoRequireItems || hasMatchingItem(player, WorldInfoHud::isMapItem);
        boolean canShowCompassSection = !cfg.infoRequireItems || hasMatchingItem(player, WorldInfoHud::isCompassItem);
        boolean canShowClockSection = !cfg.infoRequireItems || hasMatchingItem(player, WorldInfoHud::isClockItem);

        int lines = 0;
        if (canShowMapSection && (cfg.infoShowCoordinates || cfg.infoShowBiome)) lines++;
        if (canShowCompassSection && cfg.infoShowDirection) lines++;
        if (canShowClockSection && (cfg.infoShowDayCounter || cfg.infoShowGameTime)) lines++;

        return lines * ROW_HEIGHT;
    }

    // =========================================================
    // MAIN RENDER
    // =========================================================

    public static void render(
            GuiGraphicsExtractor graphics,
            DeltaTracker tickCounter
    ) {
        HudConfig cfg = HudConfig.INSTANCE;

        if (!cfg.infoPanelEnabled) {
            HudLayoutManager.resetModule(HudLayoutManager.Module.WORLD_INFO);
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;

        if (player == null || level == null) {
            HudLayoutManager.resetModule(HudLayoutManager.Module.WORLD_INFO);
            return;
        }

        Font font = mc.font;
        BlockPos pos = player.blockPosition();

        boolean canShowMapSection = !cfg.infoRequireItems || hasMatchingItem(player, WorldInfoHud::isMapItem);
        boolean canShowCompassSection = !cfg.infoRequireItems || hasMatchingItem(player, WorldInfoHud::isCompassItem);
        boolean canShowClockSection = !cfg.infoRequireItems || hasMatchingItem(player, WorldInfoHud::isClockItem);

        // =====================================================
        // BUILD DISPLAY STRINGS
        // =====================================================

        String locationText = null;
        if (canShowMapSection && (cfg.infoShowCoordinates || cfg.infoShowBiome)) {
            StringBuilder locBuilder = new StringBuilder();
            if (cfg.infoShowCoordinates) {
                locBuilder.append(String.format("%d, %d, %d", pos.getX(), pos.getY(), pos.getZ()));
            }
            if (cfg.infoShowBiome) {
                if (!locBuilder.isEmpty()) {
                    locBuilder.append(", ");
                }
                locBuilder.append(getBiomeName(level, pos));
            }
            locationText = locBuilder.toString();
        }

        String directionText = null;
        if (canShowCompassSection && cfg.infoShowDirection) {
            directionText = getCardinalDirection(player.getYRot(), cfg.infoFullDirectionName);
        }

        String timeText = null;
        if (canShowClockSection && (cfg.infoShowDayCounter || cfg.infoShowGameTime)) {
            boolean hasNaturalClock = level.dimension() == net.minecraft.world.level.Level.OVERWORLD;
            long dayTime = resolveAuthoritativeDayTime(mc, level, hasNaturalClock);
            long dayNumber = (dayTime / 24000L) + 1;
            long timeOfDay = dayTime % 24000L;

            StringBuilder timeBuilder = new StringBuilder();
            if (cfg.infoShowDayCounter) {
                timeBuilder.append("Day ").append(dayNumber);
            }
            if (cfg.infoShowGameTime) {
                if (!timeBuilder.isEmpty()) {
                    timeBuilder.append(" • ");
                }
                if (!hasNaturalClock) {
                    timeBuilder.append(cfg.infoShowDimensionWithoutClock ? getDimensionName(level) : "--:--");
                } else {
                    int hours = (int) ((timeOfDay / 1000L + 6) % 24);
                    int minutes = (int) ((timeOfDay % 1000L) * 60 / 1000L);
                    timeBuilder.append(String.format("%02d:%02d", hours, minutes));
                }
            }
            timeText = timeBuilder.toString();
        }

        // =====================================================
        // PANEL DIMENSIONS
        // =====================================================

        boolean renderMapRow = locationText != null;
        boolean renderCompassRow = directionText != null;
        boolean renderClockRow = timeText != null;

        int lines = 0;
        if (renderMapRow) lines++;
        if (renderCompassRow) lines++;
        if (renderClockRow) lines++;

        if (lines == 0) {
            HudLayoutManager.resetModule(HudLayoutManager.Module.WORLD_INFO);
            return;
        }

        int iconPrefixW = cfg.infoShowIcons ? (ICON_SIZE + ICON_TEXT_GAP) : 0;
        int panelWidth = 60;

        if (renderMapRow) {
            panelWidth = Math.max(panelWidth, iconPrefixW + font.width(locationText) + 4);
        }
        if (renderCompassRow) {
            panelWidth = Math.max(panelWidth, iconPrefixW + font.width(directionText) + 4);
        }
        if (renderClockRow) {
            panelWidth = Math.max(panelWidth, iconPrefixW + font.width(timeText) + 4);
        }

        int panelHeight = lines * ROW_HEIGHT;

        int x = cfg.infoPanelAnchor.resolveX(
                graphics.guiWidth(),
                panelWidth,
                cfg.infoPanelOffsetX
        );

        int y = HudLayoutManager.resolveStackedY(
                HudLayoutManager.Module.WORLD_INFO,
                cfg.infoPanelAnchor,
                graphics.guiHeight(),
                panelHeight,
                cfg.infoPanelOffsetY
        );

        // =====================================================
        // LINE 1: MAP ICON + COORDINATES / BIOME
        // =====================================================

        if (renderMapRow) {
            int rowX = x;
            if (cfg.infoShowIcons) {
                graphics.item(MAP_ITEM, rowX, y);
                rowX += ICON_SIZE + ICON_TEXT_GAP;
            }
            graphics.text(font, locationText, rowX, y + 4, WHITE, true);
            y += ROW_HEIGHT;
        }

        // =====================================================
        // LINE 2: COMPASS ICON + DIRECTION
        // =====================================================

        if (renderCompassRow) {
            int rowX = x;
            if (cfg.infoShowIcons) {
                graphics.item(COMPASS_ITEM, rowX, y);
                rowX += ICON_SIZE + ICON_TEXT_GAP;
            }
            graphics.text(font, directionText, rowX, y + 4, LIGHT_GRAY, true);
            y += ROW_HEIGHT;
        }

        // =====================================================
        // LINE 3: CLOCK ICON + DAY COUNTER / TIME
        // =====================================================

        if (renderClockRow) {
            int rowX = x;
            if (cfg.infoShowIcons) {
                graphics.item(CLOCK_ITEM, rowX, y);
                rowX += ICON_SIZE + ICON_TEXT_GAP;
            }
            graphics.text(font, timeText, rowX, y + 4, CLOCK_COLOR, true);
        }
    }

    // =========================================================
    // RECURSIVE INVENTORY SCAN (INVENTORY, BUNDLES, SHULKERS)
    // =========================================================

    private static boolean hasMatchingItem(LocalPlayer player, Predicate<Item> matcher) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (stackContainsItem(inv.getItem(i), matcher, 0)) {
                return true;
            }
        }
        return false;
    }

    private static boolean stackContainsItem(ItemStack stack, Predicate<Item> matcher, int depth) {
        if (stack.isEmpty() || depth > 5) return false;
        if (matcher.test(stack.getItem())) return true;

        BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null) {
            for (ItemStackTemplate nestedTemplate : bundle.items()) {
                if (stackContainsItem(nestedTemplate.create(), matcher, depth + 1)) {
                    return true;
                }
            }
        }
        ItemContainerContents container = stack.get(DataComponents.CONTAINER);
        if (container != null) {
            for (ItemStackTemplate nestedTemplate : container.nonEmptyItems()) {
                if (stackContainsItem(nestedTemplate.create(), matcher, depth + 1)) {
                    return true;
                }
            }
        }
        return false;
    }
    private static boolean isMapItem(Item item) {
        return item == Items.FILLED_MAP || item == Items.MAP;
    }
    private static boolean isCompassItem(Item item) {
        return item == Items.COMPASS || item == Items.RECOVERY_COMPASS;
    }
    private static boolean isClockItem(Item item) {
        return item == Items.CLOCK;
    }
    // =========================================================
// BIOME NAME
// =========================================================
    private static String getBiomeName(
            ClientLevel level,
            BlockPos pos
    ) {
        return level.getBiome(pos)
                .unwrapKey()
                .map(key -> {
                    Identifier id = key.identifier();
                    String translationKey =
                            "biome."
                                    + id.getNamespace()
                                    + "."
                                    + id.getPath().replace('/', '.');
                    String translated =
                            Component.translatable(translationKey).getString();
                    if (translated.equals(translationKey)) {
                        return formatBiomeId(id.getPath());
                    }
                    return translated;
                })
                .orElse("Unknown");
    }
    private static long lastKnownOverworldDayTime = 0L;
    private static long lastKnownOverworldRealMs = 0L;

    private static long resolveAuthoritativeDayTime(Minecraft mc, ClientLevel level, boolean hasNaturalClock) {
        if (hasNaturalClock) {
            long dt = level.getDefaultClockTime();
            lastKnownOverworldDayTime = dt;
            lastKnownOverworldRealMs = System.currentTimeMillis();
            return dt;
        }
        if (mc.getSingleplayerServer() != null) {
            var overworld = mc.getSingleplayerServer().overworld();
            if (overworld != null) {
                long dt = overworld.getDefaultClockTime();
                lastKnownOverworldDayTime = dt;
                lastKnownOverworldRealMs = System.currentTimeMillis();
                return dt;
            }
        }
        if (lastKnownOverworldRealMs > 0L) {
            long elapsedTicks = (System.currentTimeMillis() - lastKnownOverworldRealMs) / 50L;
            return lastKnownOverworldDayTime + elapsedTicks;
        }
        return level.getGameTime();
    }
    private static String getDimensionName(ClientLevel level) {
        Identifier id = level.dimension().identifier();
        if ("minecraft".equals(id.getNamespace())) {
            if ("the_nether".equals(id.getPath())) return "The Nether";
            if ("the_end".equals(id.getPath())) return "The End";
            if ("overworld".equals(id.getPath())) return "Overworld";
        }
        String translationKey = "dimension." + id.getNamespace() + "." + id.getPath().replace('/', '.');
        String translated = Component.translatable(translationKey).getString();
        if (!translated.equals(translationKey)) {
            return translated;
        }
        return formatBiomeId(id.getPath());
    }
    private static String formatBiomeId(String path) {
        String[] words = path.replace('_', ' ').split(" ");
        StringBuilder result = new StringBuilder();
        for (String word : words) {
            if (word.isEmpty()) continue;
            if (!result.isEmpty()) {
                result.append(" ");
            }
            result.append(Character.toUpperCase(word.charAt(0)));
            if (word.length() > 1) {
                result.append(word.substring(1));
            }
        }
        return result.toString();
    }
    // =========================================================
// CARDINAL DIRECTION
// =========================================================
    private static String getCardinalDirection(float yaw, boolean fullNames) {
        float wrapped = Mth.wrapDegrees(yaw);
        if (wrapped >= -22.5F && wrapped < 22.5F) {
            return fullNames ? "South" : "S";
        }
        if (wrapped >= 22.5F && wrapped < 67.5F) {
            return fullNames ? "Southwest" : "SW";
        }
        if (wrapped >= 67.5F && wrapped < 112.5F) {
            return fullNames ? "West" : "W";
        }
        if (wrapped >= 112.5F && wrapped < 157.5F) {
            return fullNames ? "Northwest" : "NW";
        }
        if (wrapped >= 157.5F || wrapped < -157.5F) {
            return fullNames ? "North" : "N";
        }
        if (wrapped >= -157.5F && wrapped < -112.5F) {
            return fullNames ? "Northeast" : "NE";
        }
        if (wrapped >= -112.5F && wrapped < -67.5F) {
            return fullNames ? "East" : "E";
        }
        return fullNames ? "Southeast" : "SE";
    }
}