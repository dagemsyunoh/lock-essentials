package com.lockjinns.tweaks.client.config;

public enum ZoomLevel {
    X2(2.0, "x2"),
    X4(4.0, "x4"),
    X8(8.0, "x8"),
    X16(16.0, "x16");

    private final double multiplier;
    private final String displayName;

    ZoomLevel(double multiplier, String displayName) {
        this.multiplier = multiplier;
        this.displayName = displayName;
    }

    public double getMultiplier() {
        return this.multiplier;
    }

    public String getDisplayName() {
        return this.displayName;
    }

    public ZoomLevel lower() {
        ZoomLevel[] values = values();
        return values[Math.max(0, this.ordinal() - 1)];
    }

    public ZoomLevel higher() {
        ZoomLevel[] values = values();
        return values[Math.min(values.length - 1, this.ordinal() + 1)];
    }
}
