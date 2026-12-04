package com.lockjinns.tweaks.client.mixin;

import com.lockjinns.tweaks.client.config.TweaksConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class BoatView360Mixin {
    @Unique
    private static final StackWalker LOCK_TWEAKS_WALKER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);

    @Unique
    private boolean lockTweaks$inTurn = false;

    @Unique
    private float lockTweaks$preTurnYRot = 0.0f;

    @Unique
    private boolean lockTweaks$isClientPlayerInBoat(LocalPlayer player) {
        if (player == null || !TweaksConfig.INSTANCE.boatView360) {
            return false;
        }
        return System.identityHashCode(this) == System.identityHashCode(player)
                && player.getVehicle() instanceof AbstractBoat;
    }

    @Inject(method = "turn", at = @At("HEAD"))
    private void lockTweaks$beforeTurn(double xo, double yo, CallbackInfo ci) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (lockTweaks$isClientPlayerInBoat(player)) {
            this.lockTweaks$inTurn = true;
            this.lockTweaks$preTurnYRot = player.getYRot();
        }
    }

    @Inject(method = "turn", at = @At("TAIL"))
    private void lockTweaks$afterTurn(double xo, double yo, CallbackInfo ci) {
        if (this.lockTweaks$inTurn) {
            this.lockTweaks$inTurn = false;
            LocalPlayer player = Minecraft.getInstance().player;
            if (lockTweaks$isClientPlayerInBoat(player)) {
                float deltaY = (float) xo * 0.15F;
                float unclamped = this.lockTweaks$preTurnYRot + deltaY;
                player.setYRot(unclamped);
                player.yRotO = this.lockTweaks$preTurnYRot;
            }
        }
    }

    @Inject(method = "setYRot", at = @At("HEAD"), cancellable = true)
    private void lockTweaks$preventBoatYawClamp(float yRot, CallbackInfo ci) {
        if (this.lockTweaks$inTurn) {
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (lockTweaks$isClientPlayerInBoat(player)) {
            boolean calledFromBoat = LOCK_TWEAKS_WALKER.walk(frames ->
                    frames.limit(6).anyMatch(f -> {
                        String cls = f.getClassName();
                        return cls.contains("Boat") || cls.contains("Raft");
                    })
            );
            if (calledFromBoat) {
                ci.cancel();
            }
        }
    }
}