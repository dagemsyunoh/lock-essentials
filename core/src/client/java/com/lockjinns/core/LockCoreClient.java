package com.lockjinns.core;

import com.lockjinns.core.config.LockUnifiedConfigScreen;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

public class LockCoreClient implements ClientModInitializer {
    private static final KeyMapping.Category CORE_CATEGORY =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath("lock-core", "general"));
    public static KeyMapping openConfigKey;

    @Override
    public void onInitializeClient() {
        com.lockjinns.core.config.CoreConfig.load();
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.JOIN.register(
                (_, _, _) -> com.lockjinns.core.config.BaseConfigScreen.resetCollapsedState()
        );

        openConfigKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.lock-core.config",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_H,
                CORE_CATEGORY
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openConfigKey.consumeClick()) {
                client.gui.setScreen(new LockUnifiedConfigScreen(client.gui.screen()));
            }
        });
    }
}
