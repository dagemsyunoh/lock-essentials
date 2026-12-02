package com.lockjinns.hud.client.mixin;

import com.lockjinns.hud.client.access.ExhaustionAccess;
import net.minecraft.world.food.FoodData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@SuppressWarnings("unused")
@Mixin(FoodData.class)
public abstract class FoodDataMixin implements ExhaustionAccess {

    @Shadow
    private float exhaustionLevel;

    @Override
    public float lockshud$getExhaustionLevel() {
        return exhaustionLevel;
    }
}
