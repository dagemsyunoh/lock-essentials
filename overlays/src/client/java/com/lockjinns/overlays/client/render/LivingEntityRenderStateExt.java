package com.lockjinns.overlays.client.render;

import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

public interface LivingEntityRenderStateExt {
    void lockOverlays$setEntity(@Nullable LivingEntity entity);

    @Nullable LivingEntity lockOverlays$getEntity();
}
