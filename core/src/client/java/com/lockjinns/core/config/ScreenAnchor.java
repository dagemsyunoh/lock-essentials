package com.lockjinns.core.config;

public enum ScreenAnchor {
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

    ScreenAnchor(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    /**
     * Computes the final top-left X coordinate for a widget of given width.
     */
    public int resolveX(int screenWidth, int elementWidth, int offsetX) {
        return resolveAxis(screenWidth, elementWidth, offsetX, ordinal() % 3);
    }

    /**
     * Computes the final top-left Y coordinate for a widget of given height.
     */
    public int resolveY(int screenHeight, int elementHeight, int offsetY) {
        return resolveAxis(screenHeight, elementHeight, offsetY, ordinal() / 3);
    }

    private static int resolveAxis(int screenSize, int elementSize, int offset, int alignment) {
        int base = switch (alignment) {
            case 0 -> 6;
            case 1 -> (screenSize - elementSize) / 2;
            default -> screenSize - elementSize - 6;
        };
        return base + offset;
    }
}
