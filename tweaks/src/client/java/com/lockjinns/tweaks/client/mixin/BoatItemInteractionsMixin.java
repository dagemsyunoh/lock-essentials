package com.lockjinns.tweaks.client.mixin;

import com.lockjinns.tweaks.client.config.TweaksConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LocalPlayer.class)
public abstract class BoatItemInteractionsMixin {
    @Unique
    private static final StackWalker LOCK_TWEAKS_WALKER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);

    @Unique
    private static final String MINECRAFT_CLASS_NAME = Minecraft.class.getName();

    @Inject(method = "isHandsBusy", at = @At("HEAD"), cancellable = true)
    private void lockTweaks$boatItemInteractions(CallbackInfoReturnable<Boolean> cir) {
        TweaksConfig cfg = TweaksConfig.INSTANCE;
        if (!cfg.boatHandsFree && !cfg.boatItemView) {
            return;
        }
        LocalPlayer self = (LocalPlayer) (Object) this;
        if (!(self.getVehicle() instanceof AbstractBoat)) {
            return;
        }
        if (cfg.boatHandsFree && cfg.boatItemView) {
            cir.setReturnValue(false);
            return;
        }

        boolean calledFromMinecraftInput = LOCK_TWEAKS_WALKER.walk(frames ->
                frames.limit(5).anyMatch(f -> MINECRAFT_CLASS_NAME.equals(f.getClassName()))
        );
        if (calledFromMinecraftInput) {
            if (cfg.boatHandsFree) {
                cir.setReturnValue(false);
            }
        } else if (cfg.boatItemView) {
            cir.setReturnValue(false);
        }
    }
}
