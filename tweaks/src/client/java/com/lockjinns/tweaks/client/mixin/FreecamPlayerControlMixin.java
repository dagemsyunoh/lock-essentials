package com.lockjinns.tweaks.client.mixin;

import com.lockjinns.tweaks.client.handler.FreecamHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class FreecamPlayerControlMixin {
    @Inject(method = "turn", at = @At("HEAD"), cancellable = true)
    private void lockTweaks$redirectTurnToFreecam(double xo, double yo, CallbackInfo ci) {
        if (!FreecamHandler.isActive()) {
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && System.identityHashCode(this) == System.identityHashCode(player)) {
            FreecamHandler.turnCamera(xo, yo);
            ci.cancel();
        }
    }
}
