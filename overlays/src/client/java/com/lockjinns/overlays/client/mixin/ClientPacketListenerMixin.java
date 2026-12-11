package com.lockjinns.overlays.client.mixin;

import com.lockjinns.overlays.client.render.MeleeDiveAimRenderer;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
    @Inject(method = "handleAnimate", at = @At("TAIL"))
    private void overlays$onEntityAnimate(ClientboundAnimatePacket packet, CallbackInfo ci) {
        if (packet.getAction() == ClientboundAnimatePacket.CRITICAL_HIT) {
            MeleeDiveAimRenderer.onServerConfirmedCrit(packet.getId());
        }
    }
}
