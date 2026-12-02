package com.lockjinns.overlays.client.config;

public enum LightOverlayMode {
    NUMBERS("Numbers"),
    CROSSES("Crosses"),
    CARPET("Carpet");

    private final String displayName;

    LightOverlayMode(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return this.displayName;
    }
}
