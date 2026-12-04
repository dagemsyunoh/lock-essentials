package com.lockjinns.hud.client.hud;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Method;
import java.util.*;

public final class ExtraEquipmentCompat {
    private static boolean initialized = false;

    // Trinkets API
    private static Method trinketsGetComponentMethod;
    private static Method trinketComponentGetAllEquippedMethod;
    private static Method tupleGetRightMethod;

    // Accessories API
    private static Method accessoriesGetCapabilityMethod;
    private static Method accessoriesGetContainersMethod;
    private static Method accessoryContainerGetAccessoriesMethod;
    private static Method accessoryContainerGetCosmeticAccessoriesMethod;

    // Curios API (Fabric / NeoForge ports)
    private static Method curiosGetInventoryMethod;
    private static Method curiosGetCuriosMethod;
    private static Method curiosStacksHandlerGetStacksMethod;
    private static Method curiosStacksHandlerGetCosmeticStacksMethod;
    private static Method curiosItemHandlerGetSlotsMethod;
    private static Method curiosItemHandlerGetStackInSlotMethod;

    private ExtraEquipmentCompat() {
    }

    public static List<ExtraSlotItem> collectDamageableItems(LocalPlayer player) {
        if (player == null) {
            return List.of();
        }
        ensureInitialized();

        Set<ItemStack> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack equipped = player.getItemBySlot(slot);
            if (!equipped.isEmpty()) {
                seen.add(equipped);
            }
        }
        Inventory inv = player.getInventory();
        int standardInvLimit = Math.min(41, inv.getContainerSize()); // 0..35 main, 36..39 armor, 40 offhand
        for (int i = 0; i < standardInvLimit; i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty()) {
                seen.add(s);
            }
        }

        List<ExtraSlotItem> result = new ArrayList<>();

        // 1. Dedicated mod APIs (Trinkets, Accessories, Curios)
        collectFromTrinkets(player, seen, result);
        collectFromAccessories(player, seen, result);
        collectFromCurios(player, seen, result);

        // 2. Universal fallback: any extra slots appended to player.getInventory() (> 40)
        for (int i = 41; i < inv.getContainerSize(); i++) {
            tryAddDamageable("inv_extra:" + i, inv.getItem(i), seen, result);
        }

        // 3. Universal fallback: any extra equipment slots registered on player.inventoryMenu (outside vanilla slots 0..45)
        List<Slot> menuSlots = player.inventoryMenu.slots;
        for (int i = 46; i < menuSlots.size(); i++) {
            Slot slot = menuSlots.get(i);
            if (slot.hasItem()) {
                tryAddDamageable("menu_slot:" + i, slot.getItem(), seen, result);
            }
        }

        return result;
    }

    private static void tryAddDamageable(String key, ItemStack stack, Set<ItemStack> seen, List<ExtraSlotItem> out) {
        if (stack == null || stack.isEmpty() || !stack.isDamageableItem()) {
            return;
        }
        if (seen.add(stack)) {
            out.add(new ExtraSlotItem(key, stack));
        }
    }

    private static void ensureInitialized() {
        if (initialized) {
            return;
        }
        initialized = true;
        FabricLoader loader = FabricLoader.getInstance();

        if (loader.isModLoaded("trinkets")) {
            try {
                Class<?> apiClass = Class.forName("dev.emi.trinkets.api.TrinketsApi");
                trinketsGetComponentMethod = apiClass.getMethod("getTrinketComponent", LivingEntity.class);
                Class<?> compClass = Class.forName("dev.emi.trinkets.api.TrinketComponent");
                trinketComponentGetAllEquippedMethod = compClass.getMethod("getAllEquipped");
                Class<?> tupleClass = Class.forName("net.minecraft.util.Tuple");
                tupleGetRightMethod = tupleClass.getMethod("getB");
            } catch (Throwable ignored) {
                trinketsGetComponentMethod = null;
            }
        }

        if (loader.isModLoaded("accessories")) {
            try {
                Class<?> capClass = Class.forName("io.wispforest.accessories.api.AccessoriesCapability");
                accessoriesGetCapabilityMethod = capClass.getMethod("get", LivingEntity.class);
                accessoriesGetContainersMethod = capClass.getMethod("getContainers");
                Class<?> containerClass = Class.forName("io.wispforest.accessories.api.AccessoriesContainer");
                accessoryContainerGetAccessoriesMethod = containerClass.getMethod("getAccessories");
                try {
                    accessoryContainerGetCosmeticAccessoriesMethod = containerClass.getMethod("getCosmeticAccessories");
                } catch (Throwable ignored) {
                    accessoryContainerGetCosmeticAccessoriesMethod = null;
                }
            } catch (Throwable ignored) {
                accessoriesGetCapabilityMethod = null;
            }
        }

        if (loader.isModLoaded("curios")) {
            try {
                Class<?> curiosApi = Class.forName("top.theillusivec4.curios.api.CuriosApi");
                curiosGetInventoryMethod = curiosApi.getMethod("getCuriosInventory", LivingEntity.class);
                Class<?> itemHandlerClass = Class.forName("top.theillusivec4.curios.api.type.capability.ICuriosItemHandler");
                curiosGetCuriosMethod = itemHandlerClass.getMethod("getCurios");
                Class<?> stacksHandlerClass = Class.forName("top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler");
                curiosStacksHandlerGetStacksMethod = stacksHandlerClass.getMethod("getStacks");
                try {
                    curiosStacksHandlerGetCosmeticStacksMethod = stacksHandlerClass.getMethod("getCosmeticStacks");
                } catch (Throwable ignored) {
                    curiosStacksHandlerGetCosmeticStacksMethod = null;
                }
                Class<?> dynamicHandlerClass = Class.forName("top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler");
                curiosItemHandlerGetSlotsMethod = dynamicHandlerClass.getMethod("getSlots");
                curiosItemHandlerGetStackInSlotMethod = dynamicHandlerClass.getMethod("getStackInSlot", int.class);
            } catch (Throwable ignored) {
                curiosGetInventoryMethod = null;
            }
        }
    }

    private static void collectFromTrinkets(LocalPlayer player, Set<ItemStack> seen, List<ExtraSlotItem> out) {
        if (trinketsGetComponentMethod == null || trinketComponentGetAllEquippedMethod == null || tupleGetRightMethod == null) {
            return;
        }
        try {
            Object optObj = trinketsGetComponentMethod.invoke(null, player);
            if (!(optObj instanceof Optional<?> opt) || opt.isEmpty()) {
                return;
            }
            Object equippedObj = trinketComponentGetAllEquippedMethod.invoke(opt.get());
            if (!(equippedObj instanceof Iterable<?> iterable)) {
                return;
            }
            int idx = 0;
            for (Object entry : iterable) {
                if (entry == null) continue;
                Object right = tupleGetRightMethod.invoke(entry);
                if (right instanceof ItemStack stack) {
                    tryAddDamageable("trinkets:" + idx, stack, seen, out);
                }
                idx++;
            }
        } catch (Throwable ignored) {
        }
    }

    private static void collectFromAccessories(LocalPlayer player, Set<ItemStack> seen, List<ExtraSlotItem> out) {
        if (accessoriesGetCapabilityMethod == null || accessoriesGetContainersMethod == null || accessoryContainerGetAccessoriesMethod == null) {
            return;
        }
        try {
            Object capObj = accessoriesGetCapabilityMethod.invoke(null, player);
            if (capObj == null) {
                return;
            }
            Object containersObj = accessoriesGetContainersMethod.invoke(capObj);
            if (!(containersObj instanceof Map<?, ?> map)) {
                return;
            }
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String slotName = String.valueOf(entry.getKey());
                Object containerWrapper = entry.getValue();
                if (containerWrapper == null) continue;

                Object accInv = accessoryContainerGetAccessoriesMethod.invoke(containerWrapper);
                if (accInv instanceof Container inv) {
                    for (int i = 0; i < inv.getContainerSize(); i++) {
                        tryAddDamageable("accessories:" + slotName + ":" + i, inv.getItem(i), seen, out);
                    }
                }
                if (accessoryContainerGetCosmeticAccessoriesMethod != null) {
                    Object cosInv = accessoryContainerGetCosmeticAccessoriesMethod.invoke(containerWrapper);
                    if (cosInv instanceof Container inv) {
                        for (int i = 0; i < inv.getContainerSize(); i++) {
                            tryAddDamageable("accessories_cosmetic:" + slotName + ":" + i, inv.getItem(i), seen, out);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void collectFromCurios(LocalPlayer player, Set<ItemStack> seen, List<ExtraSlotItem> out) {
        if (curiosGetInventoryMethod == null || curiosGetCuriosMethod == null
                || curiosStacksHandlerGetStacksMethod == null
                || curiosItemHandlerGetSlotsMethod == null || curiosItemHandlerGetStackInSlotMethod == null) {
            return;
        }
        try {
            Object optObj = curiosGetInventoryMethod.invoke(null, player);
            Object handlerObj = (optObj instanceof Optional<?> opt) ? opt.orElse(null) : optObj;
            if (handlerObj == null) {
                return;
            }
            Object curiosMapObj = curiosGetCuriosMethod.invoke(handlerObj);
            if (!(curiosMapObj instanceof Map<?, ?> map)) {
                return;
            }
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String slotName = String.valueOf(entry.getKey());
                Object stacksHandler = entry.getValue();
                if (stacksHandler == null) continue;
                extractCuriosStackHandler(curiosStacksHandlerGetStacksMethod.invoke(stacksHandler), "curios:" + slotName, seen, out);
                if (curiosStacksHandlerGetCosmeticStacksMethod != null) {
                    extractCuriosStackHandler(curiosStacksHandlerGetCosmeticStacksMethod.invoke(stacksHandler), "curios_cosmetic:" + slotName, seen, out);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void extractCuriosStackHandler(Object dynamicHandler, String prefix, Set<ItemStack> seen, List<ExtraSlotItem> out) throws Throwable {
        if (dynamicHandler == null) return;
        int slots = (int) curiosItemHandlerGetSlotsMethod.invoke(dynamicHandler);
        for (int i = 0; i < slots; i++) {
            Object stackObj = curiosItemHandlerGetStackInSlotMethod.invoke(dynamicHandler, i);
            if (stackObj instanceof ItemStack stack) {
                tryAddDamageable(prefix + ":" + i, stack, seen, out);
            }
        }
    }

    public record ExtraSlotItem(String key, ItemStack stack) {
    }
}
