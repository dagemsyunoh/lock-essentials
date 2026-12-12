package com.lockjinns.inventory.client.mixin;

import com.lockjinns.inventory.client.handler.SlotLockingHandler;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
    @Inject(method = "handleContainerSetSlot", at = @At("HEAD"), cancellable = true)
    private void lockInventory$interceptLockedSlotPickup(ClientboundContainerSetSlotPacket packet, CallbackInfo ci) {
        if (SlotLockingHandler.interceptEmptyLockedSlotPacket(packet.getContainerId(), packet.getSlot(), packet.getItem())) {
            ci.cancel();
        }
    }
}
