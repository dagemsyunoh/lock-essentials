package com.lockjinns.hud.client.hud;

import com.lockjinns.hud.client.config.HudConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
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

    private static final Identifier MAP_TEXTURE = Identifier.withDefaultNamespace("textures/item/map.png");
    private static final Identifier[] COMPASS_TEXTURES = buildIndexedItemTextures("compass", 32);
    private static final Identifier[] CLOCK_TEXTURES = buildIndexedItemTextures("clock", 64);
    private static java.lang.reflect.Field mainCameraField = null;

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
    private static boolean mainCameraFieldChecked = false;

    private static Identifier[] buildIndexedItemTextures(String baseName, int count) {
        Identifier[] arr = new Identifier[count];
        for (int i = 0; i < count; i++) {
            arr[i] = Identifier.withDefaultNamespace(String.format("textures/item/%s_%02d.png", baseName, i));
        }
        return arr;
    }

    private static net.minecraft.client.Camera resolveMainCamera(Minecraft mc) {
        try {
            if (!mainCameraFieldChecked) {
                mainCameraFieldChecked = true;
                for (java.lang.reflect.Field f : mc.gameRenderer.getClass().getDeclaredFields()) {
                    if (net.minecraft.client.Camera.class.isAssignableFrom(f.getType())) {
                        f.setAccessible(true);
                        mainCameraField = f;
                        break;
                    }
                }
            }
            if (mainCameraField != null) {
                return (net.minecraft.client.Camera) mainCameraField.get(mc.gameRenderer);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    public static void render(
            GuiGraphicsExtractor graphics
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
        net.minecraft.client.Camera mainCamera = resolveMainCamera(mc);
        boolean useDetachedCamera = mainCamera != null && mainCamera.isInitialized() && mainCamera.isDetached();
        BlockPos pos = useDetachedCamera ? mainCamera.blockPosition() : player.blockPosition();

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
            float yaw = useDetachedCamera ? mainCamera.yRot() : player.getYRot();
            directionText = getCardinalDirection(yaw, cfg.infoFullDirectionName);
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

        float activeYaw = useDetachedCamera ? mainCamera.yRot() : player.getYRot();
        Identifier compassTex = resolveCompassTexture(activeYaw);
        Identifier clockTex = resolveClockTexture(level);

        y = drawInfoRow(graphics, font, cfg, x, y, MAP_TEXTURE, locationText, WHITE);
        y = drawInfoRow(graphics, font, cfg, x, y, compassTex, directionText, LIGHT_GRAY);
        drawInfoRow(graphics, font, cfg, x, y, clockTex, timeText, CLOCK_COLOR);
    }

    private static Identifier resolveCompassTexture(float yawDegrees) {
        // Frame 16 points straight up (North); yaw = ±180° is North, 0° is South, 90° is West, -90° is East
        double normalized = Mth.positiveModulo((180.0 - yawDegrees) / 360.0 + 0.5, 1.0);
        int frame = Mth.clamp((int) Math.round(normalized * 32.0) & 31, 0, 31);
        return COMPASS_TEXTURES[frame];
    }

    private static Identifier resolveClockTexture(ClientLevel level) {
        double timeFraction;
        if (level.dimension() == net.minecraft.world.level.Level.OVERWORLD) {
            long dayTime = level.getDefaultClockTime();
            timeFraction = Mth.positiveModulo((dayTime / 24000.0) - 0.25, 1.0);
        } else {
            // Spin erratically in Nether/End just like vanilla clock
            double wobble = Math.sin(System.currentTimeMillis() / 220.0) * 0.4 + (System.currentTimeMillis() / 1500.0);
            timeFraction = Mth.positiveModulo(wobble, 1.0);
        }
        int frame = Mth.clamp((int) Math.floor(timeFraction * 64.0) & 63, 0, 63);
        return CLOCK_TEXTURES[frame];
    }

    private static int drawInfoRow(GuiGraphicsExtractor graphics, Font font, HudConfig cfg, int x, int y, Identifier iconTexture, String text, int color) {
        if (text == null) {
            return y;
        }
        int rowX = x;
        if (cfg.infoShowIcons) {
            graphics.blit(RenderPipelines.GUI_TEXTURED, iconTexture, rowX, y, 0.0f, 0.0f, ICON_SIZE, ICON_SIZE, 16, 16);
            rowX += ICON_SIZE + ICON_TEXT_GAP;
        }
        graphics.text(font, text, rowX, y + 4, color, true);
        return y + ROW_HEIGHT;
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

    @SuppressWarnings("resource")
    private static long resolveAuthoritativeDayTime(Minecraft mc, ClientLevel level, boolean hasNaturalClock) {
        if (hasNaturalClock) {
            long dt = level.getDefaultClockTime();
            lastKnownOverworldDayTime = dt;
            lastKnownOverworldRealMs = System.currentTimeMillis();
            return dt;
        }
        if (mc.getSingleplayerServer() != null) {
            long dt = mc.getSingleplayerServer().overworld().getDefaultClockTime();
            lastKnownOverworldDayTime = dt;
            lastKnownOverworldRealMs = System.currentTimeMillis();
            return dt;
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
            switch (id.getPath()) {
                case "the_nether" -> {
                    return "The Nether";
                }
                case "the_end" -> {
                    return "The End";
                }
                case "overworld" -> {
                    return "Overworld";
                }
            }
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