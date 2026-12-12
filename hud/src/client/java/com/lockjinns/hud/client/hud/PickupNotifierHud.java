package com.lockjinns.hud.client.hud;

import com.lockjinns.core.event.PickupSuppressionBridge;
import com.lockjinns.core.render.RenderUtils;
import com.lockjinns.hud.client.config.HudConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public class PickupNotifierHud {
    private static final int DISPLAY_TICKS = 70;
    private static final int MAX_ENTRIES = 6;
    private static final int ICON_SIZE = 16;
    private static final int ICON_GAP = 4;
    private static final int LINE_HEIGHT = 10;
    private static final int ENTRY_GAP = 3;

    private static final List<PickupEntry> ENTRIES = new ArrayList<>();

    static {
        PickupSuppressionBridge.setRollbackListener(PickupNotifierHud::rollbackPickup);
    }

    public static void tick(Minecraft mc) {
        synchronized (ENTRIES) {
            if (mc.player == null || !HudConfig.INSTANCE.pickupEnabled) {
                ENTRIES.clear();
                return;
            }

            Iterator<PickupEntry> it = ENTRIES.iterator();
            while (it.hasNext()) {
                PickupEntry entry = it.next();
                entry.ticksRemaining--;
                if (entry.ticksRemaining <= 0) {
                    it.remove();
                }
            }
        }
    }

    public static void onGroundItemPickedUp(ItemStack stack, int amount) {
        if (!HudConfig.INSTANCE.pickupEnabled || stack == null || stack.isEmpty() || amount <= 0) {
            return;
        }
        if (PickupSuppressionBridge.isSuppressed(stack)) {
            return;
        }
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        recordPickup(id, stack.copyWithCount(1), amount);
    }

    private static void rollbackPickup(Identifier id, int amount) {
        if (amount <= 0) {
            return;
        }
        synchronized (ENTRIES) {
            Iterator<PickupEntry> it = ENTRIES.iterator();
            while (it.hasNext()) {
                PickupEntry entry = it.next();
                if (entry.itemId.equals(id)) {
                    entry.count -= amount;
                    if (entry.count <= 0) {
                        it.remove();
                    }
                    return;
                }
            }
        }
    }

    private static void recordPickup(Identifier id, ItemStack sample, int amount) {
        synchronized (ENTRIES) {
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
    }

    public static boolean hasActiveEntries() {
        synchronized (ENTRIES) {
            return !ENTRIES.isEmpty();
        }
    }

    public static int getCurrentHeight() {
        synchronized (ENTRIES) {
            if (ENTRIES.isEmpty()) return 0;
            float scale = (HudConfig.INSTANCE.pickupScale <= 0 ? 100 : HudConfig.INSTANCE.pickupScale) / 100.0f;
            int padY = 2;
            int cardH = ICON_SIZE + padY * 2;
            int baseH = ENTRIES.size() * cardH + Math.max(0, ENTRIES.size() - 1) * (ENTRY_GAP + 2);
            return Math.round(baseH * scale);
        }
    }

    public static void render(GuiGraphicsExtractor graphics) {
        HudConfig cfg = HudConfig.INSTANCE;
        List<PickupEntry> snapshot;
        synchronized (ENTRIES) {
            if (!cfg.pickupEnabled || ENTRIES.isEmpty()) {
                HudLayoutManager.resetModule(HudLayoutManager.Module.PICKUP);
                return;
            }
            snapshot = new ArrayList<>(ENTRIES);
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

        List<WrappedEntry> wrappedEntries = new ArrayList<>(snapshot.size());
        int totalBaseHeight = 0;
        int maxBaseWidth = 0;
        int padX = 4;
        int padY = 2;

        for (int i = 0; i < snapshot.size(); i++) {
            PickupEntry entry = snapshot.get(i);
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
            if (i < snapshot.size() - 1) {
                totalBaseHeight += ENTRY_GAP + 2;
            }
            wrappedEntries.add(new WrappedEntry(entry, lines, innerHeight, maxLineW));
        }

        int scaledPanelW = Math.round(maxBaseWidth * scale);
        int scaledPanelH = Math.round(totalBaseHeight * scale);
        int baseX = cfg.pickupAnchor.resolveX(screenWidth, scaledPanelW, cfg.pickupOffsetX);
        int currentY = HudLayoutManager.resolveStackedY(
                HudLayoutManager.Module.PICKUP,
                cfg.pickupAnchor,
                screenHeight,
                scaledPanelH,
                cfg.pickupOffsetY
        );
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