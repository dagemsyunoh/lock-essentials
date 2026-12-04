package com.lockjinns.hud.client.hud;

import com.lockjinns.core.render.RenderUtils;
import com.lockjinns.hud.client.config.HudConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.*;

import java.util.*;

public class PickupNotifierHud {
    private static final int DISPLAY_TICKS = 70;
    private static final int MAX_ENTRIES = 6;
    private static final int ICON_SIZE = 16;
    private static final int ICON_GAP = 4;
    private static final int LINE_HEIGHT = 10;
    private static final int ENTRY_GAP = 3;

    private static final Map<Identifier, Integer> LAST_COUNTS = new HashMap<>();
    private static final Map<Identifier, ItemStack> SAMPLE_STACKS = new HashMap<>();
    private static final List<PickupEntry> ENTRIES = new ArrayList<>();
    private static LocalPlayer trackedPlayer = null;

    // Multi-tick swap buffer so server/client packet splits across ticks still suppress bucket/bottle/bowl swaps
    private static int pendingBucketSwaps = 0;
    private static int pendingBucketSwapTicks = 0;
    private static int pendingBottleSwaps = 0;
    private static int pendingBottleSwapTicks = 0;
    private static int pendingBowlSwaps = 0;
    private static int pendingBowlSwapTicks = 0;

    public static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || !HudConfig.INSTANCE.pickupEnabled) {
            LAST_COUNTS.clear();
            SAMPLE_STACKS.clear();
            ENTRIES.clear();
            trackedPlayer = null;
            pendingBucketSwaps = 0;
            pendingBottleSwaps = 0;
            pendingBowlSwaps = 0;
            return;
        }

        if (pendingBucketSwapTicks > 0 && --pendingBucketSwapTicks == 0) pendingBucketSwaps = 0;
        if (pendingBottleSwapTicks > 0 && --pendingBottleSwapTicks == 0) pendingBottleSwaps = 0;
        if (pendingBowlSwapTicks > 0 && --pendingBowlSwapTicks == 0) pendingBowlSwaps = 0;

        Iterator<PickupEntry> it = ENTRIES.iterator();
        while (it.hasNext()) {
            PickupEntry entry = it.next();
            entry.ticksRemaining--;
            if (entry.ticksRemaining <= 0) {
                it.remove();
            }
        }

        Map<Identifier, Integer> currentCounts = new HashMap<>();
        SAMPLE_STACKS.clear();
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            addStackCount(currentCounts, inv.getItem(i));
        }

        addStackCount(currentCounts, player.containerMenu.getCarried());

        if (trackedPlayer != player) {
            trackedPlayer = player;
            LAST_COUNTS.clear();
            LAST_COUNTS.putAll(currentCounts);
            return;
        }

        // Track lost containers first (e.g., Bucket lost when scooping water/lava, or Water Bucket lost when placing)
        for (Map.Entry<Identifier, Integer> prevEntry : LAST_COUNTS.entrySet()) {
            Identifier id = prevEntry.getKey();
            int prev = prevEntry.getValue();
            int now = currentCounts.getOrDefault(id, 0);
            if (prev > now) {
                int lost = prev - now;
                Item item = BuiltInRegistries.ITEM.getValue(id);
                if (isBucketContainer(item)) {
                    pendingBucketSwaps += lost;
                    pendingBucketSwapTicks = 10;
                } else if (isBottleContainer(item)) {
                    pendingBottleSwaps += lost;
                    pendingBottleSwapTicks = 10;
                } else if (isBowlContainer(item)) {
                    pendingBowlSwaps += lost;
                    pendingBowlSwapTicks = 10;
                }
            }
        }

        // Ignore gained items that are just 1-for-1 swaps of a lost container
        for (Map.Entry<Identifier, Integer> entry : currentCounts.entrySet()) {
            Identifier id = entry.getKey();
            int now = entry.getValue();
            int prev = LAST_COUNTS.getOrDefault(id, 0);
            if (now > prev) {
                int gained = now - prev;
                ItemStack sample = SAMPLE_STACKS.get(id);
                if (sample == null) continue;

                Item item = sample.getItem();
                if (isBucketContainer(item) && pendingBucketSwaps > 0) {
                    int swapped = Math.min(gained, pendingBucketSwaps);
                    gained -= swapped;
                    pendingBucketSwaps -= swapped;
                } else if (isBottleContainer(item) && pendingBottleSwaps > 0) {
                    int swapped = Math.min(gained, pendingBottleSwaps);
                    gained -= swapped;
                    pendingBottleSwaps -= swapped;
                } else if (isBowlContainer(item) && pendingBowlSwaps > 0) {
                    int swapped = Math.min(gained, pendingBowlSwaps);
                    gained -= swapped;
                    pendingBowlSwaps -= swapped;
                }

                if (gained > 0) {
                    recordPickup(id, sample, gained);
                }
            }
        }

        LAST_COUNTS.clear();
        LAST_COUNTS.putAll(currentCounts);
    }

    private static void addStackCount(Map<Identifier, Integer> counts, ItemStack stack) {
        if (stack == null || stack.isEmpty()) return;
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        counts.merge(id, stack.getCount(), Integer::sum);
        SAMPLE_STACKS.putIfAbsent(id, stack.copyWithCount(1));
    }

    private static boolean isBucketContainer(Item item) {
        return item == Items.BUCKET
                || item == Items.MILK_BUCKET
                || item instanceof BucketItem
                || item instanceof SolidBucketItem;
    }

    private static boolean isBottleContainer(Item item) {
        return item == Items.GLASS_BOTTLE
                || item == Items.POTION
                || item == Items.HONEY_BOTTLE
                || item == Items.DRAGON_BREATH
                || item == Items.EXPERIENCE_BOTTLE;
    }

    private static boolean isBowlContainer(Item item) {
        return item == Items.BOWL
                || item == Items.MUSHROOM_STEW
                || item == Items.RABBIT_STEW
                || item == Items.BEETROOT_SOUP
                || item == Items.SUSPICIOUS_STEW;
    }

    private static void recordPickup(Identifier id, ItemStack sample, int amount) {
        if (HudConfig.INSTANCE.pickupStackDuplicates) {
            for (PickupEntry existing : ENTRIES) {
                if (existing.itemId.equals(id)) {
                    existing.count += amount;
                    existing.ticksRemaining = DISPLAY_TICKS;
                    return;
                }
            }
        }

        ENTRIES.addFirst(new PickupEntry(id, sample, amount, DISPLAY_TICKS));
        while (ENTRIES.size() > MAX_ENTRIES) {
            ENTRIES.removeLast();
        }
    }

    public static boolean hasActiveEntries() {
        return !ENTRIES.isEmpty();
    }

    public static int getCurrentHeight() {
        if (ENTRIES.isEmpty()) return 0;
        float scale = (HudConfig.INSTANCE.pickupScale <= 0 ? 100 : HudConfig.INSTANCE.pickupScale) / 100.0f;
        int padY = 2;
        int cardH = ICON_SIZE + padY * 2;
        int baseH = ENTRIES.size() * cardH + Math.max(0, ENTRIES.size() - 1) * (ENTRY_GAP + 2);
        return Math.round(baseH * scale);
    }

    public static void render(GuiGraphicsExtractor graphics) {
        HudConfig cfg = HudConfig.INSTANCE;
        if (!cfg.pickupEnabled || ENTRIES.isEmpty()) {
            HudLayoutManager.resetModule(HudLayoutManager.Module.PICKUP);
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            HudLayoutManager.resetModule(HudLayoutManager.Module.PICKUP);
            return;
        }

        Font font = mc.font;
        int screenWidth = graphics.guiWidth();
        int screenHeight = graphics.guiHeight();
        float scale = (cfg.pickupScale <= 0 ? 100 : cfg.pickupScale) / 100.0f;
        boolean alignRight = cfg.pickupAnchor.name().endsWith("RIGHT");
        boolean alignLeft = cfg.pickupAnchor.name().endsWith("LEFT");
        boolean isSideCorner = alignLeft || alignRight;

        int hotbarHalfWidth = 98;
        int sideClearance = Math.max(64, (screenWidth / 2) - hotbarHalfWidth - 8);
        int maxTextWidth = isSideCorner
                ? Math.max(36, Math.min(135, sideClearance) - ICON_SIZE - ICON_GAP)
                : Math.max(120, screenWidth - 40);

        List<WrappedEntry> wrappedEntries = new ArrayList<>(ENTRIES.size());
        int totalBaseHeight = 0;
        int maxBaseWidth = 0;
        int padX = 4;
        int padY = 2;

        for (int i = 0; i != ENTRIES.size(); i++) {
            PickupEntry entry = ENTRIES.get(i);
            String rawLabel = "+" + entry.count + " " + RenderUtils.resolveCleanItemName(entry.stack);
            List<FormattedCharSequence> lines = font.split(Component.literal(rawLabel), maxTextWidth);
            int innerHeight = Math.max(ICON_SIZE, lines.size() * LINE_HEIGHT);
            int maxLineW = 0;
            for (FormattedCharSequence line : lines) {
                maxLineW = Math.max(maxLineW, font.width(line));
            }
            int boxW = padX * 2 + ICON_SIZE + ICON_GAP + maxLineW;
            int boxH = innerHeight + padY * 2;
            maxBaseWidth = Math.max(maxBaseWidth, boxW);
            totalBaseHeight += boxH;
            if (i != ENTRIES.size() - 1) {
                totalBaseHeight += ENTRY_GAP + 2;
            }
            wrappedEntries.add(new WrappedEntry(entry, lines, innerHeight, maxLineW));
        }

        int scaledPanelW = Math.round(maxBaseWidth * scale);
        int scaledPanelH = Math.round(totalBaseHeight * scale);
        int baseX = cfg.pickupAnchor.resolveX(screenWidth, scaledPanelW, cfg.pickupOffsetX);
        int baseY = HudLayoutManager.resolveStackedY(
                HudLayoutManager.Module.PICKUP,
                cfg.pickupAnchor,
                screenHeight,
                scaledPanelH,
                cfg.pickupOffsetY
        );
        baseX = HudLayoutManager.clampBottomClearanceX(cfg.pickupAnchor, screenWidth, baseX, scaledPanelW);

        int currentY = baseY;
        for (WrappedEntry wrapped : wrappedEntries) {
            PickupEntry entry = wrapped.entry;
            float alphaRatio = entry.ticksRemaining < 15 ? (entry.ticksRemaining / 15.0f) : 1.0f;
            int boxH = wrapped.height + padY * 2;
            HudLayoutManager.drawScaledNotificationCard(
                    graphics, font, baseX, currentY, scaledPanelW, scale,
                    alignLeft, alignRight, entry.stack, wrapped.lines,
                    wrapped.height, wrapped.maxLineW, alphaRatio, 0x3A4152
            );
            currentY += Math.round((boxH + ENTRY_GAP + 2) * scale);
        }
    }

    private record WrappedEntry(PickupEntry entry, List<FormattedCharSequence> lines, int height, int maxLineW) {
    }
    private static class PickupEntry {
        final Identifier itemId;
        final ItemStack stack;
        int count;
        int ticksRemaining;
        PickupEntry(Identifier itemId, ItemStack stack, int count, int ticksRemaining) {
            this.itemId = itemId;
            this.stack = stack;
            this.count = count;
            this.ticksRemaining = ticksRemaining;
        }
    }
}