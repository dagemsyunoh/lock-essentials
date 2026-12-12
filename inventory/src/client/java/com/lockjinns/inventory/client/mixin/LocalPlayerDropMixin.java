package com.lockjinns.inventory.client.mixin;

import com.lockjinns.inventory.client.handler.SlotLockingHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class LocalPlayerDropMixin {
    @Inject(method = "handleKeybinds", at = @At("HEAD"))
    private void lockInventory$preventDroppingLockedHotbarSlot(CallbackInfo ci) {
        Minecraft self = (Minecraft) (Object) this;
        LocalPlayer player = self.player;
        if (player != null && SlotLockingHandler.isPlayerInventorySlotLocked(player.getInventory().getSelectedSlot())) {
            boolean drained;
            do {
                drained = self.options.keyDrop.consumeClick();
            } while (drained);
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void lockInventory$enforceEmptyLockedSlots(CallbackInfo ci) {
        Minecraft self = (Minecraft) (Object) this;
        SlotLockingHandler.enforceEmptyLockedSlots(self.player);
    }
}
