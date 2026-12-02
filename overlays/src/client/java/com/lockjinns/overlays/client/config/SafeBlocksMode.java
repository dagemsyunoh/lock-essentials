package com.lockjinns.overlays.client.config;

public enum SafeBlocksMode {
    OFF("Off"),
    SAFE_SPAWNABLE("Safe Spawnable"),
    ALL_SAFE("All Safe");

    private final String displayName;

    SafeBlocksMode(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return this.displayName;
    }
}
