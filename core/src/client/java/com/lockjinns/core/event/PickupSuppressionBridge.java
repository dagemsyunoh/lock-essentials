package com.lockjinns.core.event;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;

public final class PickupSuppressionBridge {
    private static final Map<Identifier, Long> SUPPRESSED_UNTIL = new HashMap<>();
    private static BiConsumer<Identifier, Integer> rollbackListener;

    private PickupSuppressionBridge() {
    }

    public static void setRollbackListener(BiConsumer<Identifier, Integer> listener) {
        rollbackListener = listener;
    }

    public static void suppressPickup(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        SUPPRESSED_UNTIL.put(id, System.currentTimeMillis() + 300L);
        if (rollbackListener != null) {
            rollbackListener.accept(id, stack.getCount());
        }
    }

    public static boolean isSuppressed(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        Long until = SUPPRESSED_UNTIL.get(id);
        if (until == null) {
            return false;
        }
        if (System.currentTimeMillis() > until) {
            SUPPRESSED_UNTIL.remove(id);
            return false;
        }
        return true;
    }
}
