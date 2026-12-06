package com.lockjinns.tweaks.client.mixin;

import com.lockjinns.tweaks.client.handler.FreecamHandler;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardInput.class)
public abstract class FreecamInputFreezeMixin extends ClientInput {
    @Inject(method = "tick", at = @At("TAIL"))
    private void lockTweaks$freezePlayerMovementInFreecam(CallbackInfo ci) {
        if (!FreecamHandler.isActive()) {
            return;
        }
        this.moveVector = Vec2.ZERO;
        this.keyPresses = Input.EMPTY;
    }
}
