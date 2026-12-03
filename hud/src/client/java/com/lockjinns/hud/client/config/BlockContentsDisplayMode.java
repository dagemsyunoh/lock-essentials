package com.lockjinns.hud.client.config;

public enum BlockContentsDisplayMode {
    BOTH("Both"),
    ICON_ONLY("Icon Only"),
    TEXT_ONLY("Text Only"),
    OFF("Off");

    private final String displayName;

    BlockContentsDisplayMode(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    public boolean showsIcon() {
        return this == BOTH || this == ICON_ONLY;
    }

    public boolean showsText() {
        return this == BOTH || this == TEXT_ONLY;
    }
}
