package com.lockjinns.hud.client.config;

public enum DurabilityDisplayMode {
    ICON_ONLY("Icon Only"),
    PERCENTAGE("Percentage (%)"),
    DURABILITY_NUMBER("Durability (Number)");

    private final String displayName;

    DurabilityDisplayMode(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
