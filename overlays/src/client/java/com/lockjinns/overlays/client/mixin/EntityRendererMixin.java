package com.lockjinns.overlays.client.mixin;

import com.lockjinns.overlays.client.render.EntityHealthRenderer;
import com.lockjinns.overlays.client.render.LivingEntityRenderStateExt;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin<T extends Entity, S extends EntityRenderState> {

    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private void lockOverlays$captureLivingEntity(T entity, S state, float partialTicks, CallbackInfo ci) {
        if (state instanceof LivingEntityRenderStateExt ext) {
            LivingEntity living = entity instanceof LivingEntity l ? l : null;
            ext.lockOverlays$setEntity(living);
            if (living != null && EntityHealthRenderer.shouldRender(living)) {
                state.nameTag = null;
            }
        }
    }
}
