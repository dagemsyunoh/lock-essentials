package com.lockjinns.tweaks.client.mixin;

import com.lockjinns.tweaks.client.config.TweaksConfig;
import com.lockjinns.tweaks.client.handler.FreecamHandler;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
public abstract class FreecamInteractionMixin {
    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void lockTweaks$blockAttackInFreecam(CallbackInfoReturnable<Boolean> cir) {
        if (FreecamHandler.isActive() && !TweaksConfig.INSTANCE.freecamAllowInteraction) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void lockTweaks$blockMiningInFreecam(boolean down, CallbackInfo ci) {
        if (FreecamHandler.isActive() && !TweaksConfig.INSTANCE.freecamAllowInteraction) {
            ci.cancel();
        }
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void lockTweaks$blockUseItemInFreecam(CallbackInfo ci) {
        if (FreecamHandler.isActive() && !TweaksConfig.INSTANCE.freecamAllowInteraction) {
            ci.cancel();
        }
    }
}
