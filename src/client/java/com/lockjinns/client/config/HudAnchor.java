package com.lockjinns.client.config;

public enum HudAnchor {
    TOP_LEFT("Top Left"),
    TOP_CENTER("Top Center"),
    TOP_RIGHT("Top Right"),
    MIDDLE_LEFT("Middle Left"),
    MIDDLE_CENTER("Middle Center"),
    MIDDLE_RIGHT("Middle Right"),
    BOTTOM_LEFT("Bottom Left"),
    BOTTOM_CENTER("Bottom Center"),
    BOTTOM_RIGHT("Bottom Right");

    private final String displayName;

    HudAnchor(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    /**
     * Computes the final top-left X coordinate for a widget of given width.
     */
    public int resolveX(int screenWidth, int elementWidth, int offsetX) {
        int baseX = switch (this) {
            case TOP_LEFT, MIDDLE_LEFT, BOTTOM_LEFT -> 6;
            case TOP_CENTER, MIDDLE_CENTER, BOTTOM_CENTER -> (screenWidth - elementWidth) / 2;
            case TOP_RIGHT, MIDDLE_RIGHT, BOTTOM_RIGHT -> screenWidth - elementWidth - 6;
        };
        return baseX + offsetX;
    }

    /**
     * Computes the final top-left Y coordinate for a widget of given height.
     */
    public int resolveY(int screenHeight, int elementHeight, int offsetY) {
        int baseY = switch (this) {
            case TOP_LEFT, TOP_CENTER, TOP_RIGHT -> 6;
            case MIDDLE_LEFT, MIDDLE_CENTER, MIDDLE_RIGHT -> (screenHeight - elementHeight) / 2;
            case BOTTOM_LEFT, BOTTOM_CENTER, BOTTOM_RIGHT -> screenHeight - elementHeight - 6;
        };
        return baseY + offsetY;
    }
}
