package com.lockjinns.inventory.client.mixin;

import com.lockjinns.inventory.client.handler.SlotCyclerHandler;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void lockinventory$onScrollWholeHotbar(long window, double horizontal, double vertical, CallbackInfo ci) {
        if (SlotCyclerHandler.handleWholeHotbarScroll(vertical)) {
            ci.cancel();
        }
    }
}
