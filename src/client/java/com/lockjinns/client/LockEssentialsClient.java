package com.lockjinns.client;

import net.fabricmc.api.ClientModInitializer;

public class LockEssentialsClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
        // Umbrella bundle mod: Lock's Core, Lock's HUD, Lock's Overlays, Lock's Inventory, and Lock's Tweaks initialize via their own entrypoints.
    }
}
