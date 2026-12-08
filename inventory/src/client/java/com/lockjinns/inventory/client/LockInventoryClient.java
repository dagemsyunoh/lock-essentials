package com.lockjinns.inventory.client;

import com.lockjinns.core.config.LockConfigRegistry;
import com.lockjinns.inventory.client.config.InventoryConfig;
import com.lockjinns.inventory.client.config.InventoryConfigScreen;
import com.lockjinns.inventory.client.handler.AutoRefillHandler;
import com.lockjinns.inventory.client.handler.ElytraQuickswapHandler;
import com.lockjinns.inventory.client.handler.SlotCyclerHandler;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

public class LockInventoryClient implements ClientModInitializer {
    private static final KeyMapping.Category INVENTORY_CATEGORY =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath("lock-inventory", "general"));
    public static KeyMapping cycleDownKey;
    public static KeyMapping cycleUpKey;
    public static KeyMapping wholeHotbarModifierKey;
    public static KeyMapping elytraQuickswapToggleKey;

    @Override
    public void onInitializeClient() {
        InventoryConfig.load();
        LockConfigRegistry.register(InventoryConfigScreen.PROVIDER);

        cycleDownKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.lock-inventory.cycle_down",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_J,
                INVENTORY_CATEGORY
        ));
        LockConfigRegistry.registerKeybind(
                "Cycle Slot Down Key",
                "Rotate inventory column downward into your active hotbar slot",
                cycleDownKey
        );

        cycleUpKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.lock-inventory.cycle_up",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_K,
                INVENTORY_CATEGORY
        ));
        LockConfigRegistry.registerKeybind(
                "Cycle Slot Up Key",
                "Rotate inventory column upward into your active hotbar slot",
                cycleUpKey
        );

        wholeHotbarModifierKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.lock-inventory.whole_hotbar_modifier",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_LALT,
                INVENTORY_CATEGORY
        ));
        LockConfigRegistry.registerKeybind(
                "Whole Hotbar Modifier Key",
                "Hold while cycling (Alt+J / Alt+K) to preview and cycle all 9 hotbar columns at once",
                wholeHotbarModifierKey
        );

        elytraQuickswapToggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.lock-inventory.elytra_quickswap_toggle",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_N,
                INVENTORY_CATEGORY
        ));
        LockConfigRegistry.registerKeybind(
                "Elytra Quickswap Toggle Key",
                "Toggle mid-air Jump (double Space) Chestplate/Elytra quickswapping on or off",
                elytraQuickswapToggleKey
        );

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            SlotCyclerHandler.tick(mc);
            ElytraQuickswapHandler.tick(mc);
            AutoRefillHandler.tick(mc);
        });
        HudElementRegistry.replaceElement(VanillaHudElements.HOTBAR, original -> (graphics, tickCounter) -> {
            float liftY = SlotCyclerHandler.getMainHotbarLiftY();
            if (Math.abs(liftY) > 0.05f) {
                graphics.pose().pushMatrix();
                graphics.pose().translate(0.0f, liftY);
                original.extractRenderState(graphics, tickCounter);
                graphics.pose().popMatrix();
            } else {
                original.extractRenderState(graphics, tickCounter);
            }
        });

        java.util.List<Identifier> vanillaBars = new java.util.ArrayList<>(java.util.List.of(
                VanillaHudElements.HELD_ITEM_TOOLTIP
        ));
        if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("lock-hud")) {
            vanillaBars.add(VanillaHudElements.HEALTH_BAR);
            vanillaBars.add(VanillaHudElements.ARMOR_BAR);
            vanillaBars.add(VanillaHudElements.FOOD_BAR);
            vanillaBars.add(VanillaHudElements.MOUNT_HEALTH);
            vanillaBars.add(VanillaHudElements.AIR_BAR);
            vanillaBars.add(VanillaHudElements.INFO_BAR);
            vanillaBars.add(VanillaHudElements.EXPERIENCE_LEVEL);
        }
        for (Identifier hudElement : vanillaBars) {
            HudElementRegistry.replaceElement(hudElement, original -> (graphics, tickCounter) -> {
                int extraLift = SlotCyclerHandler.getWholeHotbarExtraLift();
                if (extraLift > 0) {
                    graphics.pose().pushMatrix();
                    graphics.pose().translate(0.0f, (float) -extraLift);
                    original.extractRenderState(graphics, tickCounter);
                    graphics.pose().popMatrix();
                } else {
                    original.extractRenderState(graphics, tickCounter);
                }
            });
        }

        HudElementRegistry.attachElementAfter(
                VanillaHudElements.HOTBAR,
                Identifier.fromNamespaceAndPath("lock-inventory", "slot_cycler"),
                (graphics, _) -> SlotCyclerHandler.renderHud(graphics)
        );
    }
}
