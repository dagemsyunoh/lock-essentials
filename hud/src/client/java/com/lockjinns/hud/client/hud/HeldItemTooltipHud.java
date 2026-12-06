package com.lockjinns.hud.client.hud;

import com.lockjinns.core.render.HudClearanceRegistry;
import com.lockjinns.core.render.ItemTooltipRenderer;
import com.lockjinns.core.render.RenderUtils;
import com.lockjinns.hud.client.config.HudConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.ArrayList;
import java.util.List;

public class HeldItemTooltipHud {

    private static int lastSelectedSlot = -1;
    private static ItemStack lastHeldStack = ItemStack.EMPTY;
    private static Component tooltipHeaderTitle = Component.empty();
    private static List<Component> tooltipExtraLines = new ArrayList<>();
    private static ItemTooltipRenderer.FoodStats tooltipFoodStats = null;
    private static List<ItemStack> tooltipContainerStacks = new ArrayList<>();
    private static int tooltipContainerExtraCount = 0;
    private static float tooltipShulkerFillRatio = -1.0f;
    private static int tooltipContainerFrameColor = 0xFF8B658B;
    private static int tooltipTicks = 0;
    private static int lastTooltipTopY = -1;

    private static LocalPlayer trackedPlayer = null;

    public static int getActiveTooltipTopY() {
        return (HudConfig.INSTANCE.heldItemTooltipEnabled && tooltipTicks > 0) ? lastTooltipTopY : -1;
    }

    public static void invalidate() {
        lastSelectedSlot = -1;
        lastHeldStack = ItemStack.EMPTY;
    }

    public static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        HudConfig cfg = HudConfig.INSTANCE;
        if (player == null) {
            reset();
            return;
        }
        if (trackedPlayer != player) {
            reset();
            trackedPlayer = player;
        }

        if (tooltipTicks > 0) {
            tooltipTicks--;
        }

        if (cfg.heldItemTooltipEnabled) {
            int currentSlot = player.getInventory().getSelectedSlot();
            ItemStack currentHeld = player.getMainHandItem();

            boolean slotChanged = (currentSlot != lastSelectedSlot);
            boolean itemChanged = !isSameTooltipItem(currentHeld, lastHeldStack);

            if (slotChanged || itemChanged) {
                lastSelectedSlot = currentSlot;
                lastHeldStack = currentHeld.copy();

                if (currentHeld.isEmpty()) {
                    tooltipTicks = 0;
                    tooltipExtraLines.clear();
                } else {
                    populateHeldTooltip(mc, player, currentHeld);
                }
            }
        } else {
            tooltipTicks = 0;
        }
    }

    private static boolean isSameTooltipItem(ItemStack a, ItemStack b) {
        if (a.isEmpty() && b.isEmpty()) return true;
        if (a.isEmpty() || b.isEmpty()) return false;
        if (!a.is(b.getItem())) return false;
        ItemStack copyA = a.copy();
        ItemStack copyB = b.copy();
        copyA.remove(DataComponents.DAMAGE);
        copyB.remove(DataComponents.DAMAGE);
        return ItemStack.isSameItemSameComponents(copyA, copyB);
    }

    private static void populateHeldTooltip(Minecraft mc, LocalPlayer player, ItemStack stack) {
        List<Component> vanillaLines = stack.getTooltipLines(
                Item.TooltipContext.of(mc.level),
                player,
                TooltipFlag.NORMAL
        );

        HudConfig cfg = HudConfig.INSTANCE;

        List<ItemStack> containerStacks = new ArrayList<>();
        boolean isBundle = false;
        int extraCount = 0;
        float shulkerFillRatio = -1.0f;
        List<Component> expandedShulkerTextLines = new ArrayList<>();
        boolean hasShulkerContainer = false;

        if (cfg.heldItemTooltipShowContainerContents) {
            var container = stack.get(DataComponents.CONTAINER);
            var bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
            if (container != null) {
                hasShulkerContainer = true;
                net.minecraft.core.NonNullList<ItemStack> allSlots = net.minecraft.core.NonNullList.withSize(27, ItemStack.EMPTY);
                container.copyInto(allSlots);

                List<ItemStack> nonEmpty = new ArrayList<>();
                for (ItemStack s : allSlots) {
                    if (!s.isEmpty()) {
                        nonEmpty.add(s);
                    }
                }

                if (!nonEmpty.isEmpty()) {
                    if (cfg.heldItemTooltipShulkerIcons) {
                        if (cfg.heldItemTooltipShowShulkerBar) {
                            shulkerFillRatio = Mth.clamp(nonEmpty.size() / 27.0f, 0.0f, 1.0f);
                        }
                        if (cfg.heldItemTooltipShowAllContainerContents) {
                            if (cfg.heldItemTooltipHideEmptyShulkerSlots) {
                                containerStacks.addAll(nonEmpty);
                            } else {
                                containerStacks.addAll(allSlots);
                            }
                        } else {
                            int limit = Math.min(5, nonEmpty.size());
                            for (int i = 0; i < limit; i++) {
                                containerStacks.add(nonEmpty.get(i));
                            }
                            extraCount = Math.max(0, nonEmpty.size() - limit);
                        }
                    } else if (cfg.heldItemTooltipShowAllContainerContents) {
                        for (ItemStack s : nonEmpty) {
                            Component cleanItemName = RenderUtils.isUntranslatedKey(s.getHoverName().getString(), s.getItem().getDescriptionId())
                                    ? Component.literal(RenderUtils.resolveCleanItemName(s)).withStyle(s.getHoverName().getStyle())
                                    : s.getHoverName();
                            expandedShulkerTextLines.add(Component.translatable("item.container.item_count", cleanItemName, s.getCount()));
                        }
                    }
                }
            } else if (bundle != null && !bundle.isEmpty()) {
                isBundle = true;
                if (cfg.heldItemTooltipShowShulkerBar) {
                    float rawWeight = bundle.weight()
                            .map(org.apache.commons.lang3.math.Fraction::floatValue)
                            .result()
                            .orElse(0.0f);
                    shulkerFillRatio = Mth.clamp(rawWeight, 0.0f, 1.0f);
                }
                List<ItemStack> bundleItems = new ArrayList<>();
                bundle.items().forEach(template -> bundleItems.add(template.create()));

                if (cfg.heldItemTooltipShowAllContainerContents) {
                    containerStacks.addAll(bundleItems);
                } else {
                    int limit = Math.min(9, bundleItems.size());
                    for (int i = 0; i < limit; i++) {
                        containerStacks.add(bundleItems.get(i));
                    }
                    extraCount = Math.max(0, bundleItems.size() - limit);
                }
            }
        }
        int frameColor = resolveHeldContainerFrameColor(stack, isBundle);

        boolean suppressContainerText = !containerStacks.isEmpty()
                || !expandedShulkerTextLines.isEmpty()
                || (!cfg.heldItemTooltipShowContainerContents && (stack.has(DataComponents.CONTAINER) || stack.has(DataComponents.BUNDLE_CONTENTS)));
        List<Component> appendedLines = (hasShulkerContainer && !cfg.heldItemTooltipShulkerIcons && !expandedShulkerTextLines.isEmpty())
                ? expandedShulkerTextLines
                : null;

        var built = ItemTooltipRenderer.buildTooltipData(
                mc,
                stack,
                vanillaLines,
                suppressContainerText,
                cfg.heldItemTooltipHideItemEffects,
                cfg.heldItemTooltipUseWhenAppliedForAbsorption,
                cfg.heldItemTooltipHideHeartRate,
                appendedLines
        );

        tooltipHeaderTitle = built.title();
        tooltipExtraLines = built.extraLines();
        tooltipFoodStats = built.foodStats();
        tooltipContainerStacks = containerStacks;
        tooltipContainerExtraCount = extraCount;
        tooltipShulkerFillRatio = shulkerFillRatio;
        tooltipContainerFrameColor = frameColor;
        tooltipTicks = 55;
    }

    public static void render(GuiGraphicsExtractor graphics) {
        lastTooltipTopY = -1;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.screen() != null) return;

        HudConfig cfg = HudConfig.INSTANCE;
        if (!cfg.heldItemTooltipEnabled || tooltipTicks <= 0) return;

        Font font = mc.font;
        int screenWidth = graphics.guiWidth();
        int screenHeight = graphics.guiHeight();

        int bottomAnchorY = computeHotbarClearanceY(mc, cfg, screenHeight);

        float alphaRatio = tooltipTicks < 12 ? (tooltipTicks / 12.0f) : 1.0f;
        int alpha = Math.max(25, Math.round(alphaRatio * 255.0f));
        int tint = (alpha << 24) | 0x00FFFFFF;

        int maxTextW = font.width(tooltipHeaderTitle);
        for (Component line : tooltipExtraLines) {
            maxTextW = Math.max(maxTextW, font.width(line));
        }

        boolean hasFoodRow = tooltipFoodStats != null && !tooltipFoodStats.isEmpty();
        int foodRowW = ItemTooltipRenderer.computeFoodStatsWidth(font, tooltipFoodStats);
        if (hasFoodRow) {
            maxTextW = Math.max(maxTextW, foodRowW);
        }

        boolean hasContainerGrid = cfg.heldItemTooltipShowContainerContents && !tooltipContainerStacks.isEmpty();
        int gridCols = 0;
        int gridRows = 0;
        int containerGridW;
        int containerGridH = 0;
        if (hasContainerGrid) {
            int count = tooltipContainerStacks.size();
            gridCols = cfg.heldItemTooltipShowAllContainerContents ? Math.min(9, count) : Math.min(5, count);
            gridRows = (int) Math.ceil((double) count / gridCols);
            containerGridW = 8 + gridCols * 18;
            if (tooltipContainerExtraCount > 0) {
                String moreLabel = "+" + tooltipContainerExtraCount + " more";
                containerGridW += 4 + font.width(moreLabel);
            }
            boolean hasShulkerBar = cfg.heldItemTooltipShowShulkerBar && tooltipShulkerFillRatio >= 0.0f;
            containerGridH = 10 + gridRows * 18 + (hasShulkerBar ? 5 : 0);
            maxTextW = Math.max(maxTextW, containerGridW);
        }
        int totalTextLines = 1 + tooltipExtraLines.size();
        int padX = 7;
        int padY = 4;
        int lineH = 10;
        int foodRowH = ItemTooltipRenderer.computeFoodStatsHeight(tooltipFoodStats);
        int boxW = padX * 2 + maxTextW;
        int boxH = padY * 2 + totalTextLines * lineH + foodRowH + containerGridH - 1;
        float scale = Mth.clamp((cfg.heldItemTooltipScale / 100.0f) * 0.75f, 0.35f, 2.0f);
        float pivotX = (screenWidth / 2.0f) + cfg.heldItemTooltipOffsetX;
        float pivotY = (float) (bottomAnchorY + cfg.heldItemTooltipOffsetY);
        int boxX = Math.round(pivotX - (boxW / 2.0f));
        int boxY = Math.round(pivotY - boxH);
        graphics.pose().pushMatrix();
        graphics.pose().translate(pivotX, pivotY);
        graphics.pose().scale(scale, scale);
        graphics.pose().translate(-pivotX, -pivotY);
        drawCard(graphics, boxX, boxY, boxW, boxH, alphaRatio, 0x3A4152);
        int textX = boxX + padX;
        int textStartY = boxY + padY;
        graphics.text(font, tooltipHeaderTitle, textX, textStartY, tint, true);
        for (int i = 0; i < tooltipExtraLines.size(); i++) {
            graphics.text(font, tooltipExtraLines.get(i), textX, textStartY + (i + 1) * lineH, tint, true);
        }
        int curSectionY = textStartY + totalTextLines * lineH;
        if (hasFoodRow) {
            ItemTooltipRenderer.drawFoodStats(graphics, font, textX, curSectionY, tooltipFoodStats, tint);
            curSectionY += foodRowH;
        }
        if (hasContainerGrid) {
            drawContainerGrid(graphics, font, textX, curSectionY + 2, gridCols, gridRows, alpha);
        }
        graphics.pose().popMatrix();
        int scaledBoxH = Math.round(boxH * scale);
        lastTooltipTopY = Math.round(pivotY - scaledBoxH);
    }
    static int computeHotbarClearanceY(Minecraft mc, HudConfig cfg, int screenHeight) {
        int extraClearance = HudClearanceRegistry.getTotalOffset(com.lockjinns.core.config.ScreenAnchor.BOTTOM_CENTER);
        LocalPlayer player = mc.player;
        if (player == null) {
            return screenHeight - 28 - extraClearance;
        }
        boolean hasSurvivalStatusBars = (mc.gameMode != null && mc.gameMode.canHurtPlayer())
                && (cfg.healthEnabled || cfg.armorEnabled || cfg.hungerEnabled);
        boolean hasContextualBar = (mc.gameMode != null && mc.gameMode.hasExperience()
                && (cfg.alwaysShowExpAndLevel || player.experienceDisplayStartTick > 0))
                || (cfg.alwaysShowLocator && player.connection.getWaypointManager().hasWaypoints())
                || (player.jumpableVehicle() != null && player.getJumpRidingScale() > 0.0f);
        if (hasSurvivalStatusBars) {
            return screenHeight - 58 - HudBarState.getExtraBarLift() - extraClearance;
        } else if (hasContextualBar) {
            return screenHeight - 38 - extraClearance;
        } else {
            return screenHeight - 28 - extraClearance;
        }
    }
    private static int resolveHeldContainerFrameColor(ItemStack stack, boolean isBundle) {
        if (isBundle) {
            if (stack.is(net.minecraft.tags.ItemTags.BUNDLES)) {
                String path = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
                for (net.minecraft.world.item.DyeColor color : net.minecraft.world.item.DyeColor.values()) {
                    if (path.startsWith(color.getName() + "_")) {
                        return 0xFF000000 | color.getTextureDiffuseColor();
                    }
                }
            }
            return 0xFF9E663B;
        }
        net.minecraft.world.level.block.Block block = net.minecraft.world.level.block.Block.byItem(stack.getItem());
        if (block instanceof net.minecraft.world.level.block.ShulkerBoxBlock shulker) {
            net.minecraft.world.item.DyeColor color = shulker.getColor();
            if (color != null) {
                return 0xFF000000 | color.getTextureDiffuseColor();
            }
            return 0xFF8B658B;
        }
        return 0xFF7B6346;
    }
    private static void drawContainerGrid(GuiGraphicsExtractor graphics, Font font, int frameX, int frameY, int cols, int rows, int alpha) {
        int gridW = cols * 18;
        int gridH = rows * 18;
        int frameW = gridW + 8;
        int frameH = gridH + 8;
        int baseRgb = tooltipContainerFrameColor & 0x00FFFFFF;
        int highlightRgb = net.minecraft.util.ARGB.scaleRGB(0xFF000000 | baseRgb, 1.25f) & 0x00FFFFFF;
        int shadowRgb = net.minecraft.util.ARGB.scaleRGB(0xFF000000 | baseRgb, 0.55f) & 0x00FFFFFF;
        int mainCol = (alpha << 24) | baseRgb;
        int highlight = (alpha << 24) | highlightRgb;
        int shadow = (alpha << 24) | shadowRgb;
        int darkOutline = (alpha << 24) | 0x14161D;
        graphics.fill(frameX, frameY, frameX + frameW, frameY + frameH, darkOutline);
        graphics.fill(frameX + 1, frameY + 1, frameX + frameW - 1, frameY + frameH - 1, mainCol);
        graphics.fill(frameX + 1, frameY + 1, frameX + frameW - 2, frameY + 2, highlight);
        graphics.fill(frameX + 1, frameY + 1, frameX + 2, frameY + frameH - 2, highlight);
        graphics.fill(frameX + 2, frameY + frameH - 2, frameX + frameW - 1, frameY + frameH - 1, shadow);
        graphics.fill(frameX + frameW - 2, frameY + 2, frameX + frameW - 1, frameY + frameH - 1, shadow);
        int startX = frameX + 4;
        int startY = frameY + 4;
        int slotBg = (alpha << 24) | (net.minecraft.util.ARGB.scaleRGB(0xFF000000 | baseRgb, 0.72f) & 0x00FFFFFF);
        int slotBorderDark = (alpha << 24) | (net.minecraft.util.ARGB.scaleRGB(0xFF000000 | baseRgb, 0.45f) & 0x00FFFFFF);
        int slotBorderLight = (alpha << 24) | (net.minecraft.util.ARGB.scaleRGB(0xFF000000 | baseRgb, 1.12f) & 0x00FFFFFF);
        for (int i = 0; i < tooltipContainerStacks.size(); i++) {
            int col = i % cols;
            int row = i / cols;
            int sx = startX + col * 18;
            int sy = startY + row * 18;
            graphics.fill(sx, sy, sx + 18, sy + 18, slotBg);
            graphics.fill(sx, sy, sx + 17, sy + 1, slotBorderDark);
            graphics.fill(sx, sy, sx + 1, sy + 17, slotBorderDark);
            graphics.fill(sx + 1, sy + 17, sx + 18, sy + 18, slotBorderLight);
            graphics.fill(sx + 17, sy + 1, sx + 18, sy + 18, slotBorderLight);
            ItemStack slotStack = tooltipContainerStacks.get(i);
            if (!slotStack.isEmpty()) {
                graphics.item(slotStack, sx + 1, sy + 1);
                graphics.itemDecorations(font, slotStack, sx + 1, sy + 1);
            }
        }
        if (tooltipContainerExtraCount > 0) {
            String moreLabel = "+" + tooltipContainerExtraCount + " more";
            int textX = frameX + frameW + 4;
            int textY = frameY + (frameH - 8) / 2;
            graphics.text(font, moreLabel, textX, textY, (alpha << 24) | 0xA0A8B8, true);
        }
        if (HudConfig.INSTANCE.heldItemTooltipShowShulkerBar && tooltipShulkerFillRatio >= 0.0f) {
            int barY = frameY + frameH + 2;
            int bg = (alpha << 24) | 0x090B10;
            int fillRgb = tooltipShulkerFillRatio >= 0.999f ? 0xE03834 : (tooltipShulkerFillRatio >= 0.75f ? 0xF2B029 : 0x3EC954);
            int fill = (alpha << 24) | fillRgb;
            graphics.fill(frameX, barY, frameX + frameW, barY + 3, bg);
            int fillW = Math.round((frameW - 2) * tooltipShulkerFillRatio);
            if (fillW > 0) {
                graphics.fill(frameX + 1, barY + 1, frameX + 1 + fillW, barY + 2, fill);
            }
        }
    }
    public static void drawCard(GuiGraphicsExtractor graphics, int x, int y, int w, int h, float alphaRatio, int borderRgb) {
        int bgAlpha = Math.max(15, Math.round(0xB8 * alphaRatio));
        int borderAlpha = Math.max(20, Math.round(0xCC * alphaRatio));
        int bg = (bgAlpha << 24) | 0x101218;
        int border = (borderAlpha << 24) | (borderRgb & 0xFFFFFF);
        graphics.fill(x + 1, y, x + w - 1, y + h, bg);
        graphics.fill(x, y + 1, x + 1, y + h - 1, bg);
        graphics.fill(x + w - 1, y + 1, x + w, y + h - 1, bg);
        TargetInfoHud.drawChamferedBorder(graphics, x, y, w, h, border, border);
    }
    private static void reset() {
        lastSelectedSlot = -1;
        lastHeldStack = ItemStack.EMPTY;
        tooltipHeaderTitle = Component.empty();
        tooltipExtraLines.clear();
        tooltipFoodStats = null;
        tooltipContainerStacks.clear();
        tooltipContainerExtraCount = 0;
        tooltipShulkerFillRatio = -1.0f;
        tooltipTicks = 0;
        lastTooltipTopY = -1;
        trackedPlayer = null;
    }
}