package com.lockjinns.client.hud;

import com.lockjinns.client.config.HudConfig;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SolidBucketItem;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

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

        if (player.containerMenu != null) {
            addStackCount(currentCounts, player.containerMenu.getCarried());
        }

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

        ENTRIES.add(0, new PickupEntry(id, sample, amount, DISPLAY_TICKS));
        while (ENTRIES.size() > MAX_ENTRIES) {
            ENTRIES.remove(ENTRIES.size() - 1);
        }
    }

    public static boolean hasActiveEntries() {
        return !ENTRIES.isEmpty();
    }

    public static int getCurrentHeight() {
        if (ENTRIES.isEmpty()) return 0;
        return ENTRIES.size() * ICON_SIZE + Math.max(0, ENTRIES.size() - 1) * ENTRY_GAP;
    }

    public static void render(GuiGraphicsExtractor graphics, DeltaTracker tickCounter) {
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

        // Keep panel strictly clear of the hotbar (hotbar spans center +/- 91px, plus offhand slot 29px on left)
        int hotbarHalfWidth = 98;
        int sideClearance = Math.max(64, (screenWidth / 2) - hotbarHalfWidth - 8);
        int panelWidth = Math.min(135, sideClearance);
        int maxTextWidth = Math.max(36, panelWidth - ICON_SIZE - ICON_GAP);

        // Pre-wrap each entry's label so multi-line entries compute exact panel height without overlapping
        List<WrappedEntry> wrappedEntries = new ArrayList<>(ENTRIES.size());
        int totalPanelHeight = 0;

        for (int i = 0; i < ENTRIES.size(); i++) {
            PickupEntry entry = ENTRIES.get(i);
            String rawLabel = "+" + entry.count + " " + entry.stack.getHoverName().getString();
            List<FormattedCharSequence> lines = font.split(Component.literal(rawLabel), maxTextWidth);
            int entryHeight = Math.max(ICON_SIZE, lines.size() * LINE_HEIGHT);

            wrappedEntries.add(new WrappedEntry(entry, lines, entryHeight));
            totalPanelHeight += entryHeight;
            if (i < ENTRIES.size() - 1) {
                totalPanelHeight += ENTRY_GAP;
            }
        }

        int baseX = cfg.pickupAnchor.resolveX(screenWidth, panelWidth, cfg.pickupOffsetX);
        int baseY = HudLayoutManager.resolveStackedY(
                HudLayoutManager.Module.PICKUP,
                cfg.pickupAnchor,
                screenHeight,
                totalPanelHeight,
                cfg.pickupOffsetY
        );
// Clamp horizontally if anchored at bottom so it never overlaps the hotbar or offhand slot
        boolean isBottom = cfg.pickupAnchor.name().startsWith("BOTTOM");
        boolean alignRight = cfg.pickupAnchor.name().endsWith("RIGHT");
        boolean alignLeft = cfg.pickupAnchor.name().endsWith("LEFT");
        if (isBottom) {
            int hotbarLeft = (screenWidth / 2) - 120; // Includes offhand slot clearance
            int hotbarRight = (screenWidth / 2) + 95;
            if (alignRight && baseX < hotbarRight) {
                baseX = hotbarRight;
            } else if (alignLeft && (baseX + panelWidth) > hotbarLeft) {
                baseX = Math.max(4, hotbarLeft - panelWidth);
            }
        }
        int currentY = baseY;
        for (WrappedEntry wrapped : wrappedEntries) {
            PickupEntry entry = wrapped.entry;
            float alphaRatio = entry.ticksRemaining < 15 ? (entry.ticksRemaining / 15.0f) : 1.0f;
            int alpha = Math.max(25, Math.round(alphaRatio * 255.0f));
            int textColor = (alpha << 24) | 0x00FFFFFF;
            int textBlockHeight = wrapped.lines.size() * LINE_HEIGHT;
            int textStartY = currentY + Math.max(0, (wrapped.height - textBlockHeight) / 2) + 1;
            int iconY = currentY + Math.max(0, (wrapped.height - ICON_SIZE) / 2);

            int maxLineW = 0;
            for (int lineIdx = 0; lineIdx < wrapped.lines.size(); lineIdx++) {
                maxLineW = Math.max(maxLineW, font.width((FormattedCharSequence) wrapped.lines.get(lineIdx)));
            }
            int contentW = ICON_SIZE + ICON_GAP + maxLineW;
            int padX = 4;
            int padY = 2;
            int boxW = contentW + padX * 2;
            int boxH = wrapped.height + padY * 2;
            int boxX = alignRight ? (baseX + panelWidth - boxW) : baseX;
            int boxY = currentY - padY;

            drawPickupCard(graphics, boxX, boxY, boxW, boxH, alphaRatio);

            if (alignRight) {
                int rightEdge = baseX + panelWidth - padX;
                graphics.item(entry.stack, rightEdge - ICON_SIZE, iconY);
                for (int lineIdx = 0; lineIdx < wrapped.lines.size(); lineIdx++) {
                    FormattedCharSequence line = (FormattedCharSequence) wrapped.lines.get(lineIdx);
                    int lineWidth = font.width(line);
                    graphics.text(font, line, rightEdge - ICON_SIZE - ICON_GAP - lineWidth, textStartY + lineIdx * LINE_HEIGHT, textColor, true);
                }
            } else {
                int leftEdge = baseX + padX;
                graphics.item(entry.stack, leftEdge, iconY);
                for (int lineIdx = 0; lineIdx < wrapped.lines.size(); lineIdx++) {
                    FormattedCharSequence line = (FormattedCharSequence) wrapped.lines.get(lineIdx);
                    graphics.text(font, line, leftEdge + ICON_SIZE + ICON_GAP, textStartY + lineIdx * LINE_HEIGHT, textColor, true);
                }
            }
            currentY += wrapped.height + ENTRY_GAP + 2;
        }
    }

    private static void drawPickupCard(GuiGraphicsExtractor graphics, int x, int y, int w, int h, float alphaRatio) {
        int bgAlpha = Math.max(15, Math.round(0xAA * alphaRatio));
        int borderAlpha = Math.max(20, Math.round(0x88 * alphaRatio));
        int bg = (bgAlpha << 24) | 0x101218;
        int border = (borderAlpha << 24) | 0x3A4152;

        // Chamfered 1px-corner dark card matching TargetInfoHud
        graphics.fill(x + 1, y, x + w - 1, y + h, bg);
        graphics.fill(x, y + 1, x + 1, y + h - 1, bg);
        graphics.fill(x + w - 1, y + 1, x + w, y + h - 1, bg);

        graphics.fill(x + 1, y, x + w - 1, y + 1, border);
        graphics.fill(x + 1, y + h - 1, x + w - 1, y + h, border);
        graphics.fill(x, y + 1, x + 1, y + h - 1, border);
        graphics.fill(x + w - 1, y + 1, x + w, y + h - 1, border);
    }
    private static class WrappedEntry {
        final PickupEntry entry;
        final List lines;
        final int height;
        WrappedEntry(PickupEntry entry, List lines, int height) {
            this.entry = entry;
            this.lines = lines;
            this.height = height;
        }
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