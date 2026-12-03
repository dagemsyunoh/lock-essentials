package com.lockjinns.core.render;

import com.lockjinns.core.config.ScreenAnchor;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;

public final class HudClearanceRegistry {
    private static final EnumMap<ScreenAnchor, LinkedHashMap<String, Integer>> ANCHOR_CLAIMS =
            new EnumMap<>(ScreenAnchor.class);

    private HudClearanceRegistry() {
    }

    /**
     * Clears all anchor claims for a specific widget ID (e.g., when disabled or hidden).
     */
    public static void clear(String sourceId) {
        for (LinkedHashMap<String, Integer> map : ANCHOR_CLAIMS.values()) {
            map.remove(sourceId);
        }
    }

    /**
     * Claims vertical space at the given anchor for a widget, clearing any stale claim on other anchors.
     */
    public static void claim(ScreenAnchor anchor, String sourceId, int heightWithPadding) {
        if (anchor == null || heightWithPadding <= 0) {
            clear(sourceId);
            return;
        }
        for (Map.Entry<ScreenAnchor, LinkedHashMap<String, Integer>> entry : ANCHOR_CLAIMS.entrySet()) {
            if (entry.getKey() != anchor) {
                entry.getValue().remove(sourceId);
            }
        }
        ANCHOR_CLAIMS.computeIfAbsent(anchor, _ -> new LinkedHashMap<>())
                .put(sourceId, heightWithPadding);
    }

    /**
     * Returns the cumulative height claimed by all widgets registered BEFORE sourceId at the same anchor.
     */
    public static int getPriorOffset(ScreenAnchor anchor, String sourceId) {
        if (anchor == null) return 0;
        LinkedHashMap<String, Integer> map = ANCHOR_CLAIMS.get(anchor);
        if (map == null || map.isEmpty()) return 0;

        int total = 0;
        for (Map.Entry<String, Integer> entry : map.entrySet()) {
            if (entry.getKey().equals(sourceId)) {
                break;
            }
            total += entry.getValue();
        }
        return total;
    }

    /**
     * Returns the total height claimed by ALL active widgets at the given anchor.
     */
    public static int getTotalOffset(ScreenAnchor anchor) {
        if (anchor == null) return 0;
        LinkedHashMap<String, Integer> map = ANCHOR_CLAIMS.get(anchor);
        if (map == null || map.isEmpty()) return 0;

        int total = 0;
        for (int height : map.values()) {
            total += height;
        }
        return total;
    }

    /**
     * Returns the total height claimed by active widgets at the given anchor whose ID does not start with excludePrefix.
     */
    public static int getExternalOffset(ScreenAnchor anchor, String excludePrefix) {
        if (anchor == null) return 0;
        LinkedHashMap<String, Integer> map = ANCHOR_CLAIMS.get(anchor);
        if (map == null || map.isEmpty()) return 0;

        int total = 0;
        for (Map.Entry<String, Integer> entry : map.entrySet()) {
            if (excludePrefix != null && entry.getKey().startsWith(excludePrefix)) {
                continue;
            }
            total += entry.getValue();
        }
        return total;
    }

    /**
     * Resolves the Y coordinate for an anchor while stacking away from the screen edge by priorOffset.
     */
    public static int resolveStackedY(ScreenAnchor anchor, int screenHeight, int elementHeight, int offsetY, int priorOffset) {
        int baseY = anchor.resolveY(screenHeight, elementHeight, offsetY);
        return switch (anchor) {
            case BOTTOM_LEFT, BOTTOM_CENTER, BOTTOM_RIGHT -> baseY - priorOffset;
            default -> baseY + priorOffset;
        };
    }
}
