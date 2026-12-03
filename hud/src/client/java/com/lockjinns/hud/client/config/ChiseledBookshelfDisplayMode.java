package com.lockjinns.hud.client.config;

public enum ChiseledBookshelfDisplayMode {
    ALL_SLOTS("All 6 Slots"),
    HOVERED_ONLY("Active Book Only");

    private final String displayName;

    ChiseledBookshelfDisplayMode(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
