package com.lockjinns.hud.client.config;

public enum EffectTimerMode {
    BAR("Bar"),
    TIMER("Timer"),
    BOTH("Both");

    private final String displayName;

    EffectTimerMode(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return this.displayName;
    }

    public boolean showsBar() {
        return this == BAR || this == BOTH;
    }

    public boolean showsText() {
        return this == TIMER || this == BOTH;
    }
}
