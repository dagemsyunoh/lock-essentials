package com.lockjinns.tweaks.client.mixin;

import com.lockjinns.tweaks.client.handler.ZoomHandler;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerZoomMixin {
    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void locktweaks$onScrollWhileZooming(long handle, double xoffset, double yoffset, CallbackInfo ci) {
        if (ZoomHandler.onMouseScroll(yoffset) || com.lockjinns.tweaks.client.handler.FreecamHandler.onMouseScroll(yoffset)) {
            ci.cancel();
        }
    }
}
