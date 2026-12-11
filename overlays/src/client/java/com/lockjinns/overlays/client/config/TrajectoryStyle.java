package com.lockjinns.overlays.client.config;

public enum TrajectoryStyle {
    DASHED("Dashed"),
    DOTTED("Dotted"),
    SOLID("Solid");

    private final String displayName;

    TrajectoryStyle(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
