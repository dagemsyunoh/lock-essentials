package com.lockjinns.hud.client.hud;

public class HudBarState {
    public static boolean locatorWithExtraExpActive = false;

    /** Unified bar overlays XP onto the Locator Bar, so no extra vertical lift is needed. */
    public static int getExtraBarLift() {
        return 0;
    }
}
