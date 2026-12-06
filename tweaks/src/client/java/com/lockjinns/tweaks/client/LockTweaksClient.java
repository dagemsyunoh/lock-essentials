package com.lockjinns.tweaks.client;

import com.lockjinns.core.config.LockConfigRegistry;
import com.lockjinns.tweaks.client.config.TweaksConfig;
import com.lockjinns.tweaks.client.config.TweaksConfigScreen;
import com.lockjinns.tweaks.client.handler.FreecamHandler;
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
    public static KeyMapping fullbrightKey;
    public static KeyMapping freecamKey;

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

        fullbrightKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.lock-tweaks.fullbright",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_V,
                TWEAKS_CATEGORY
        ));
        LockConfigRegistry.registerKeybind(
                "Toggle Fullbright Key",
                "Toggle Fullbright brightness boost on or off",
                fullbrightKey
        );

        freecamKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.lock-tweaks.freecam",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_F4,
                TWEAKS_CATEGORY
        ));
        LockConfigRegistry.registerKeybind(
                "Toggle Freecam Key",
                "Toggle Freecam free-flight camera on or off",
                freecamKey
        );

        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((_, client) ->
                FreecamHandler.disable(client)
        );

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            ZoomHandler.tick(client);
            FreecamHandler.tick(client);
            if (fullbrightKey != null) {
                while (fullbrightKey.consumeClick()) {
                    TweaksConfig.INSTANCE.fullbrightEnabled = !TweaksConfig.INSTANCE.fullbrightEnabled;
                    TweaksConfig.save();
                }
            }
        });

        HudElementRegistry.attachElementAfter(
                VanillaHudElements.HOTBAR,
                Identifier.fromNamespaceAndPath("lock-tweaks", "zoom_indicator"),
                (graphics, _) -> ZoomHandler.renderHud(graphics)
        );
    }
}
