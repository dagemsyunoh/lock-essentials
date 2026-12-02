package com.lockjinns.overlays.client.mixin;

import com.lockjinns.overlays.client.render.EntityHealthRenderer;
import com.lockjinns.overlays.client.render.LivingEntityRenderStateExt;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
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
            ext.lockOverlays$setEntity(entity instanceof LivingEntity living ? living : null);
        }
    }

    @Inject(method = "submit", at = @At("RETURN"))
    private void lockOverlays$submitHealthPlate(S state, PoseStack poseStack, SubmitNodeCollector submitNodeCollector, CameraRenderState camera, CallbackInfo ci) {
        if (state instanceof LivingEntityRenderStateExt ext) {
            LivingEntity living = ext.lockOverlays$getEntity();
            if (living != null) {
                EntityHealthRenderer.submit3D(living, state, poseStack, submitNodeCollector, camera);
            }
        }
    }
}
