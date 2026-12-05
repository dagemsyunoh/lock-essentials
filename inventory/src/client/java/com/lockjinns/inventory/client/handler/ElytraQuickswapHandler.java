package com.lockjinns.inventory.client.handler;

import com.lockjinns.inventory.client.LockInventoryClient;
import com.lockjinns.inventory.client.config.InventoryConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.equipment.Equippable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

public final class ElytraQuickswapHandler {
    private static boolean jumpWasDown = false;
    private static boolean wasAirbornePrevTick = false;
    private static boolean shouldWearChestplatePrevTick = true;

    private ElytraQuickswapHandler() {
    }

    public static void tick(Minecraft mc) {
        InventoryConfig cfg = InventoryConfig.INSTANCE;
        while (LockInventoryClient.elytraQuickswapToggleKey != null && LockInventoryClient.elytraQuickswapToggleKey.consumeClick()) {
            cfg.elytraQuickswapEnabled = !cfg.elytraQuickswapEnabled;
            InventoryConfig.save();
            if (mc.player != null) {
                Component status = cfg.elytraQuickswapEnabled
                        ? Component.literal("ON").withStyle(ChatFormatting.GREEN)
                        : Component.literal("OFF").withStyle(ChatFormatting.RED);
                mc.player.sendOverlayMessage(
                        Component.literal("Armor / Elytra Quickswap: ").withStyle(ChatFormatting.GRAY).append(status)
                );
            }
        }

        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null || mc.gameMode == null || !cfg.elytraQuickswapEnabled) {
            jumpWasDown = mc.options.keyJump.isDown();
            wasAirbornePrevTick = false;
            shouldWearChestplatePrevTick = true;
            return;
        }

        boolean jumpDown = mc.options.keyJump.isDown();
        boolean jumpJustPressed = jumpDown && !jumpWasDown;
        jumpWasDown = jumpDown;

        boolean isInAir = !player.onGround() && !player.isInLiquid();
        boolean shouldWearChestplate = player.onGround() || player.isInLiquid();

        // 1. Touching ground or entering liquid while wearing an Elytra -> swap back to best Chestplate
        if (shouldWearChestplate && !shouldWearChestplatePrevTick) {
            ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
            if (!chest.isEmpty() && chest.has(DataComponents.GLIDER)) {
                tryWearChestplate(mc, player, level);
            }
        }
        shouldWearChestplatePrevTick = shouldWearChestplate;

        // 2. Pressing Jump while already airborne on the previous tick (double-Space or falling off a ledge)
        if (isInAir
                && wasAirbornePrevTick
                && jumpJustPressed
                && !player.hasContainerOpen()
                && !player.getAbilities().flying
                && !player.isFallFlying()
                && !player.onClimbable()
                && !player.isPassenger()) {
            tryWearElytra(mc, player, level);
        }
        wasAirbornePrevTick = isInAir;
    }

    private static void tryWearElytra(Minecraft mc, LocalPlayer player, ClientLevel level) {
        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
        if (!chest.isEmpty() && chest.has(DataComponents.GLIDER)) {
            return;
        }
        List<Integer> elytraSlots = getElytraSlots(player);
        if (elytraSlots.isEmpty()) {
            return;
        }
        elytraSlots.sort(Comparator.comparingInt(slot -> getElytraStat(player.getInventory().getItem(slot), level)));
        int bestSlot = elytraSlots.getLast();

        swapWithChest(mc, player, bestSlot);
        player.startFallFlying();
        if (mc.getConnection() != null) {
            mc.getConnection().send(new ServerboundPlayerCommandPacket(player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
        }
    }

    private static void tryWearChestplate(Minecraft mc, LocalPlayer player, ClientLevel level) {
        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
        if (!chest.isEmpty() && !chest.has(DataComponents.GLIDER)) {
            return;
        }
        List<Integer> chestplateSlots = getChestplateSlots(player);
        if (chestplateSlots.isEmpty()) {
            return;
        }
        chestplateSlots.sort(Comparator.comparingInt(slot -> getChestplateStat(player.getInventory().getItem(slot), level)));
        int bestSlot = chestplateSlots.getLast();

        swapWithChest(mc, player, bestSlot);
    }

    private static void swapWithChest(Minecraft mc, LocalPlayer player, int invSlot) {
        if (mc.gameMode == null) {
            return;
        }
        // Convert PlayerInventory index (0..8 hotbar, 9..35 main, 40 offhand) to InventoryMenu slot ID
        int menuSlot;
        if (invSlot < 9) {
            menuSlot = invSlot + 36;
        } else if (invSlot == 40) {
            menuSlot = 45;
        } else {
            menuSlot = invSlot;
        }

        int containerId = player.inventoryMenu.containerId;
        int chestSlot = 6;
        mc.gameMode.handleContainerInput(containerId, menuSlot, 0, ContainerInput.PICKUP, player);
        mc.gameMode.handleContainerInput(containerId, chestSlot, 0, ContainerInput.PICKUP, player);
        mc.gameMode.handleContainerInput(containerId, menuSlot, 0, ContainerInput.PICKUP, player);
    }

    private static int[] getSearchSlotOrder() {
        int[] order = new int[37];
        int idx = 0;
        for (int i = 0; i < 9; i++) {
            order[idx++] = i;
        }
        for (int i = 35; i >= 9; i--) {
            order[idx++] = i;
        }
        order[idx] = 40;
        return order;
    }

    private static List<Integer> getElytraSlots(LocalPlayer player) {
        List<Integer> result = new ArrayList<>();
        for (int slot : getSearchSlotOrder()) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (!stack.isEmpty()
                    && stack.has(DataComponents.GLIDER)
                    && (!stack.isDamageableItem() || stack.getDamageValue() < stack.getMaxDamage() - 1)) {
                result.add(slot);
            }
        }
        return result;
    }

    private static List<Integer> getChestplateSlots(LocalPlayer player) {
        List<Integer> result = new ArrayList<>();
        for (int slot : getSearchSlotOrder()) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.isEmpty() || stack.has(DataComponents.GLIDER)) {
                continue;
            }
            Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
            if (equippable != null && equippable.slot() == EquipmentSlot.CHEST) {
                result.add(slot);
            }
        }
        return result;
    }

    private static int getEnchantmentLevel(ResourceKey<Enchantment> key, ItemStack stack, ClientLevel level) {
        Registry<Enchantment> registry = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        Optional<Holder.Reference<Enchantment>> holder = registry.get(key);
        return holder.map(ref -> EnchantmentHelper.getItemEnchantmentLevel(ref, stack)).orElse(0);
    }

    private static int getElytraStat(ItemStack stack, ClientLevel level) {
        int score = 0;
        score += getEnchantmentLevel(Enchantments.MENDING, stack, level) * 5;
        score += getEnchantmentLevel(Enchantments.UNBREAKING, stack, level) * 2;
        if (stack.has(DataComponents.CUSTOM_NAME)) {
            score += 1;
        }
        score -= getEnchantmentLevel(Enchantments.BINDING_CURSE, stack, level) * 1000;
        if (stack.isDamageableItem()) {
            score += Math.max(0, (stack.getMaxDamage() - stack.getDamageValue()) / 50);
        }
        return score;
    }

    private static int getChestplateStat(ItemStack stack, ClientLevel level) {
        float score = 0.0f;
        ItemAttributeModifiers modifiers = stack.get(DataComponents.ATTRIBUTE_MODIFIERS);
        if (modifiers != null) {
            for (ItemAttributeModifiers.Entry entry : modifiers.modifiers()) {
                if (entry.attribute().equals(Attributes.ARMOR)) {
                    score += (float) entry.modifier().amount() * 2.0f;
                } else if (entry.attribute().equals(Attributes.ARMOR_TOUGHNESS)) {
                    score += (float) entry.modifier().amount();
                }
            }
        }
        score += getEnchantmentLevel(Enchantments.PROTECTION, stack, level) * 1.5f;
        score += getEnchantmentLevel(Enchantments.MENDING, stack, level) * 0.5f;
        score += getEnchantmentLevel(Enchantments.UNBREAKING, stack, level) * 0.25f;
        if (stack.has(DataComponents.CUSTOM_NAME)) {
            score += 0.2f;
        }
        score -= getEnchantmentLevel(Enchantments.BINDING_CURSE, stack, level) * 1000.0f;
        return Math.round(score * 100.0f);
    }
}
