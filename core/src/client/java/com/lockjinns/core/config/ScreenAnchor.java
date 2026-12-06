package com.lockjinns.core.config;

public enum ScreenAnchor {
    TOP_LEFT("Top Left", 0, 0),
    TOP_CENTER("Top Center", 1, 0),
    TOP_RIGHT("Top Right", 2, 0),
    MIDDLE_LEFT("Middle Left", 0, 1),
    MIDDLE_RIGHT("Middle Right", 2, 1),
    BOTTOM_LEFT("Bottom Left", 0, 2),
    BOTTOM_CENTER("Bottom Center", 1, 2),
    BOTTOM_RIGHT("Bottom Right", 2, 2);

    private final String displayName;
    private final int col;
    private final int row;

    ScreenAnchor(String displayName, int col, int row) {
        this.displayName = displayName;
        this.col = col;
        this.row = row;
    }

    public String getDisplayName() {
        return displayName;
    }

    /**
     * Computes the final top-left X coordinate for a widget of given width.
     */
    public int resolveX(int screenWidth, int elementWidth, int offsetX) {
        return resolveAxis(screenWidth, elementWidth, offsetX, this.col);
    }

    /**
     * Computes the final top-left Y coordinate for a widget of given height.
     */
    public int resolveY(int screenHeight, int elementHeight, int offsetY) {
        return resolveAxis(screenHeight, elementHeight, offsetY, this.row);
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
