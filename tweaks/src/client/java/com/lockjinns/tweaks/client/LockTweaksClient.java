package com.lockjinns.tweaks.client;

import com.lockjinns.core.config.LockConfigRegistry;
import com.lockjinns.tweaks.client.config.TweaksConfig;
import com.lockjinns.tweaks.client.config.TweaksConfigScreen;
import com.lockjinns.tweaks.client.handler.ZoomHandler;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

public class LockTweaksClient implements ClientModInitializer {
    private static final KeyMapping.Category TWEAKS_CATEGORY =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath("lock-tweaks", "general"));
    public static KeyMapping zoomKey;
    public static KeyMapping zoomOutKey;
    public static KeyMapping zoomInKey;

    @Override
    public void onInitializeClient() {
        TweaksConfig.load();
        LockConfigRegistry.register(TweaksConfigScreen.PROVIDER);

        zoomKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.lock-tweaks.zoom",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_Z,
                TWEAKS_CATEGORY
        ));
        LockConfigRegistry.registerKeybind(
                "Zoom Key",
                "Hold to zoom in your camera view",
                zoomKey
        );

        zoomOutKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.lock-tweaks.zoom_out",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_X,
                TWEAKS_CATEGORY
        ));
        LockConfigRegistry.registerKeybind(
                "Zoom Out Key",
                "Decrease zoom level while zooming (x2, x4, x8, x16)",
                zoomOutKey
        );

        zoomInKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.lock-tweaks.zoom_in",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_C,
                TWEAKS_CATEGORY
        ));
        LockConfigRegistry.registerKeybind(
                "Zoom In Key",
                "Increase zoom level while zooming (x2, x4, x8, x16)",
                zoomInKey
        );

        ClientTickEvents.END_CLIENT_TICK.register(ZoomHandler::tick);

        HudElementRegistry.attachElementAfter(
                VanillaHudElements.HOTBAR,
                Identifier.fromNamespaceAndPath("lock-tweaks", "zoom_indicator"),
                (graphics, _) -> ZoomHandler.renderHud(graphics)
        );
    }
}
