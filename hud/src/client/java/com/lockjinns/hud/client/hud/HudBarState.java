package com.lockjinns.hud.client.hud;

import com.lockjinns.core.config.ScreenAnchor;
import com.lockjinns.core.render.HudClearanceRegistry;

public class HudBarState {
    public static boolean locatorWithExtraExpActive = false;

    /**
     * Returns vertical clearance claimed at BOTTOM_CENTER (e.g., by Lock's Inventory whole-hotbar preview).
     */
    public static int getExtraBarLift() {
        return HudClearanceRegistry.getTotalOffset(ScreenAnchor.BOTTOM_CENTER);
    }
}
