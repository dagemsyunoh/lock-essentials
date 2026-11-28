package com.lockjinns.client.mixin;

import com.lockjinns.client.access.ExhaustionAccess;

import net.minecraft.world.food.FoodData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(FoodData.class)
public abstract class FoodDataMixin implements ExhaustionAccess {

    @Shadow
    private float exhaustionLevel;

    @Override
    public float lockshud$getExhaustionLevel() {
        return exhaustionLevel;
    }
}