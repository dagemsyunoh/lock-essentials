package com.lockjinns.overlays.client.config;

public enum TrajectoryColor {
    WHITE("White", 0xFFFFFF),
    GREEN("Green", 0x3EC954),
    RED("Red", 0xEF4444),
    GOLD("Gold", 0xF59E0B),
    CYAN("Cyan", 0x38BDF8),
    BLUE("Blue", 0x3B82F6),
    PURPLE("Purple", 0xA855F7),
    MAGENTA("Magenta", 0xEC4899);

    private final String displayName;
    private final int rgb;

    TrajectoryColor(String displayName, int rgb) {
        this.displayName = displayName;
        this.rgb = rgb;
    }

    public static TrajectoryColor fromRgb(int rgb) {
        int masked = rgb & 0xFFFFFF;
        for (TrajectoryColor color : values()) {
            if (color.rgb == masked) {
                return color;
            }
        }
        return WHITE;
    }

    public String getDisplayName() {
        return displayName;
    }

    public int getRgb() {
        return rgb;
    }
}
