package com.lockjinns.client.hud;

import com.lockjinns.client.access.ExhaustionAccess;
import com.lockjinns.client.config.HudConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.consume_effects.ConsumeEffect;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;

public class CustomHungerHud {

    // Vanilla hunger sprites.
    private static final Identifier FOOD_EMPTY =
            Identifier.withDefaultNamespace("hud/food_empty");
    private static final Identifier FOOD_HALF =
            Identifier.withDefaultNamespace("hud/food_half");
    private static final Identifier FOOD_FULL =
            Identifier.withDefaultNamespace("hud/food_full");

    private static final Identifier FOOD_EMPTY_HUNGER =
            Identifier.withDefaultNamespace("hud/food_empty_hunger");
    private static final Identifier FOOD_HALF_HUNGER =
            Identifier.withDefaultNamespace("hud/food_half_hunger");
    private static final Identifier FOOD_FULL_HUNGER =
            Identifier.withDefaultNamespace("hud/food_full_hunger");

    // Four-stage golden saturation atlas.
    // Resource file:
    // assets/lock-hud/textures/gui/sprites/hud/food_icons.png
    // The four 9x9 saturation sprites occupy U=0, 9, 18 and 27
    // on the first row of the 256x256 atlas.
    private static final Identifier SATURATION_ATLAS =
            Identifier.fromNamespaceAndPath(
                    "lock-hud",
                    "textures/gui/sprites/hud/food_icons.png"
            );

    private static final Identifier HEART_FULL =
            Identifier.withDefaultNamespace("hud/heart/full");
    private static final Identifier HEART_HALF =
            Identifier.withDefaultNamespace("hud/heart/half");

    private static final RandomSource RANDOM = RandomSource.create();
    private static int tickCount;

    private static final float MAX_EXHAUSTION = 4.0F;
    private static final float REGEN_EXHAUSTION_INCREMENT = 6.0F;

    public static void tick() {
        tickCount++;
    }

    public static void render(GuiGraphicsExtractor graphics) {
        HudConfig cfg = HudConfig.INSTANCE;
        if (!cfg.hungerEnabled) return;

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || player.isCreative() || player.isSpectator()) return;

        FoodData foodData = player.getFoodData();
        int foodLevel = Mth.clamp(foodData.getFoodLevel(), 0, 20);
        float saturationLevel = Mth.clamp(foodData.getSaturationLevel(), 0.0F, foodLevel);
        float exhaustionLevel =
                ((ExhaustionAccess) foodData).lockshud$getExhaustionLevel();

        boolean hasHungerEffect = player.hasEffect(MobEffects.HUNGER);

        HeldFood heldFood = cfg.hungerFoodPreview ? getHeldFood(player) : null;
        int previewFoodLevel = foodLevel;
        float previewSaturationLevel = saturationLevel;

        if (heldFood != null && player.canEat(heldFood.food().canAlwaysEat())) {
            previewFoodLevel = Mth.clamp(
                    foodLevel + heldFood.food().nutrition(), 0, 20
            );
            // AppleSkin 3.0.10 uses FoodProperties.saturation() directly.
            previewSaturationLevel = Math.min(
                    (float) previewFoodLevel,
                    saturationLevel + heldFood.food().saturation()
            );
        } else {
            heldFood = null;
        }

        float pulse = 0.55F + 0.30F * Mth.sin(tickCount * 0.22F);
        int pulseAlpha = Mth.clamp(Math.round(pulse * 255.0F), 40, 230);
        int whitePulse = ARGB.color(pulseAlpha, 255, 255, 255);
        int saturationPulse = ARGB.color(pulseAlpha, 255, 255, 255);

        Identifier emptySprite = hasHungerEffect ? FOOD_EMPTY_HUNGER : FOOD_EMPTY;
        Identifier halfSprite = hasHungerEffect ? FOOD_HALF_HUNGER : FOOD_HALF;
        Identifier fullSprite = hasHungerEffect ? FOOD_FULL_HUNGER : FOOD_FULL;

        int rightEdgeX = graphics.guiWidth() / 2 + 91;
        int baseY = graphics.guiHeight() - 39 - HudBarState.getExtraBarLift();
        RANDOM.setSeed((long) tickCount * 312871L);

        // Draw empty backgrounds, preview hunger, then current hunger.
        for (int i = 0; i < 10; i++) {
            int x = rightEdgeX - (i + 1) * 8 - 1;
            int y = baseY;
            int pointStart = i * 2;

            if (saturationLevel <= 0.0F
                    && tickCount % (foodLevel * 3 + 1) == 0) {
                y += RANDOM.nextInt(3) - 1;
            }

            drawIconSlot(graphics, emptySprite, fullSprite, halfSprite, x, y, pointStart, foodLevel, 0xFFFFFFFF);

            // 3. Potential hunger restored by the held consumable.
            // Draw after current hunger so the translucent preview remains visible.
            if (heldFood != null && previewFoodLevel > foodLevel
                    && pointStart < previewFoodLevel) {
                Identifier previewSprite =
                        (pointStart + 1 < previewFoodLevel) ? fullSprite : halfSprite;
                graphics.blitSprite(
                        RenderPipelines.GUI_TEXTURED,
                        previewSprite,
                        x, y, 9, 9,
                        whitePulse
                );
            }
        }

        // Saturation outline: use the golden stages from food_icons.png.
        if (Minecraft.getInstance().getResourceManager()
                .getResource(SATURATION_ATLAS).isPresent()) {
            drawSaturationOverlay(
                    graphics, rightEdgeX, baseY,
                    0.0F, saturationLevel, 0xFFFFFFFF, tickCount,
                    saturationLevel <= 0.0F, foodLevel
            );

            // Preview the saturation gained by the held food. Draw this after
            // current saturation so the additional portion visibly pulses.
            if (heldFood != null && previewSaturationLevel > saturationLevel) {
                float saturationGain = previewSaturationLevel - saturationLevel;
                drawSaturationOverlay(
                        graphics, rightEdgeX, baseY,
                        saturationLevel, saturationGain,
                        saturationPulse, tickCount, false, previewFoodLevel
                );
            }
        }

        // AppleSkin-style potential health restoration preview.
        if (heldFood != null && cfg.healthEnabled && player.isHurt()) {
            float estimatedHeal = estimateHealthGain(
                    player,
                    previewFoodLevel,
                    previewSaturationLevel,
                    exhaustionLevel,
                    heldFood.consumable()
            );

            if (estimatedHeal > 0.0F) {
                renderHealthGainPreview(graphics, player, estimatedHeal, whitePulse);
            }
        }

        // Numeric hunger+saturation / max hunger readout above drumsticks (e.g., "36/20", in line with HP text at baseY - 8)
        if (cfg.hungerNumericText) {
            int totalHungerAndSat = foodLevel + Mth.ceil(saturationLevel);
            NumberRenderer.drawTinyFraction(
                    graphics,
                    rightEdgeX - 1,
                    baseY - 8,
                    totalHungerAndSat,
                    20,
                    0xFFFFFFFF
            );
        }
    }

    private static void drawSaturationOverlay(
            GuiGraphicsExtractor graphics,
            int rightEdgeX,
            int baseY,
            float startSaturation,
            float saturationAmount,
            int color,
            int tick,
            boolean jitter,
            int maxFoodLevel
    ) {
        float endSaturation = Mth.clamp(
                startSaturation + saturationAmount,
                0.0F,
                Math.min(20.0F, (float) maxFoodLevel)
        );

        int firstIcon = Math.max(0, (int) (startSaturation / 2.0F));
        int lastIcon = Mth.clamp((int) Math.ceil(endSaturation / 2.0F), 0, 10);

        RANDOM.setSeed((long) tick * 312871L);

        for (int icon = firstIcon; icon < lastIcon; icon++) {
            float coverage = endSaturation / 2.0F - icon;
            int atlasU = 0;

            if (coverage >= 1.0F) {
                atlasU = 27;
            } else if (coverage > 0.5F) {
                atlasU = 18;
            } else if (coverage > 0.25F) {
                atlasU = 9;
            }

            if (atlasU == 0) continue;

            int x = rightEdgeX - (icon + 1) * 8 - 1;
            int y = baseY;

            if (jitter) {
                y += RANDOM.nextInt(3) - 1;
            }

            graphics.blit(
                    RenderPipelines.GUI_TEXTURED,
                    SATURATION_ATLAS,
                    x, y,
                    (float) atlasU, 0.0F,
                    9, 9,
                    256, 256,
                    color
            );
        }
    }

    private static HeldFood getHeldFood(LocalPlayer player) {
        ItemStack main = player.getMainHandItem();
        HeldFood result = getConsumableFood(main);
        if (result != null) return result;

        return getConsumableFood(player.getOffhandItem());
    }

    private static HeldFood getConsumableFood(ItemStack stack) {
        if (stack.isEmpty()
                || !stack.has(DataComponents.FOOD)
                || !stack.has(DataComponents.CONSUMABLE)) {
            return null;
        }

        FoodProperties food = stack.get(DataComponents.FOOD);
        Consumable consumable = stack.get(DataComponents.CONSUMABLE);

        if (food == null || consumable == null) return null;
        return new HeldFood(food, consumable);
    }

    /**
     * Mirrors AppleSkin's exhaustion-aware natural-regeneration estimate.
     * The preview assumes natural regeneration is enabled by the world/server.
     */
    private static float estimateHealthGain(
            LocalPlayer player,
            int foodAfterEating,
            float saturationAfterEating,
            float exhaustionAfterEating,
            Consumable consumable
    ) {
        float healthGain = 0.0F;

        if (player.isHurt() && foodAfterEating >= 18) {
            healthGain = estimateNaturalRegeneration(
                    foodAfterEating,
                    saturationAfterEating,
                    exhaustionAfterEating
            );
        }

        // Include Regeneration effects granted by the food's consume effects,
        // following AppleSkin's duration / effect interval estimate.
        for (ConsumeEffect effect : consumable.onConsumeEffects()) {
            if (!(effect instanceof ApplyStatusEffectsConsumeEffect applyEffects)) {
                continue;
            }

            for (MobEffectInstance instance : applyEffects.effects()) {
                if (instance.getEffect() == MobEffects.REGENERATION) {
                    int amplifier = instance.getAmplifier();
                    int interval = Math.max(1, 50 >> amplifier);
                    healthGain += (float) Math.floor(
                            instance.getDuration() / (double) interval
                    );
                }
            }
        }

        return Math.clamp(player.getMaxHealth() - player.getHealth(), 0.0F,
                healthGain);
    }

    private static float estimateNaturalRegeneration(
            int foodLevel,
            float saturation,
            float exhaustion
    ) {
        float estimatedHealth = 0.0F;

        if (!Float.isFinite(saturation) || !Float.isFinite(exhaustion)) {
            return 0.0F;
        }

        while (foodLevel >= 18) {
            // Exhaustion above four is processed before the next regeneration.
            if (exhaustion > MAX_EXHAUSTION) {
                exhaustion -= MAX_EXHAUSTION;

                if (saturation > 0.0F) {
                    saturation = Math.max(saturation - 1.0F, 0.0F);
                } else {
                    foodLevel--;
                }
                continue;
            }

            // At full food and with saturation available, regeneration can
            // spend up to six exhaustion per health point.
            if (foodLevel >= 20 && saturation > Float.MIN_VALUE) {
                float saturationSpent = Math.min(
                        saturation,
                        REGEN_EXHAUSTION_INCREMENT
                );

                float exhaustionUntilNextTick =
                        Math.nextUp(MAX_EXHAUSTION) - exhaustion;

                int iterations = Math.max(
                        1,
                        (int) Math.ceil(exhaustionUntilNextTick / saturationSpent)
                );

                estimatedHealth +=
                        (saturationSpent / REGEN_EXHAUSTION_INCREMENT) * iterations;

                exhaustion += saturationSpent * iterations;
                continue;
            }

            estimatedHealth += 1.0F;
            exhaustion += REGEN_EXHAUSTION_INCREMENT;
        }

        return estimatedHealth;
    }

    private static void renderHealthGainPreview(
            GuiGraphicsExtractor graphics,
            LocalPlayer player,
            float estimatedHeal,
            int pulseTint
    ) {
        int currentHealth = Mth.ceil(player.getHealth());
        int targetHealth = Math.min(
                Mth.ceil(player.getMaxHealth()),
                Mth.ceil(player.getHealth() + estimatedHeal)
        );

        if (targetHealth <= currentHealth) return;

        int leftX = graphics.guiWidth() / 2 - 91;
        int baseY = graphics.guiHeight() - 39;

        int currentTier = Math.max(
                1,
                (int) Math.ceil(currentHealth / 20.0)
        );
        int tierStartHp = (currentTier - 1) * 20;
        int shownStart = Math.max(tierStartHp, currentHealth);
        int shownEnd = Math.min(currentTier * 20, targetHealth);

        for (int i = 0; i < 10; i++) {
            int heartStart = tierStartHp + i * 2;
            int heartEnd = heartStart + 2;

            if (heartEnd <= shownStart || heartStart >= shownEnd) continue;

            int x = leftX + i * 8;
            Identifier sprite = heartStart + 1 < shownEnd
                    ? HEART_FULL
                    : HEART_HALF;

            graphics.blitSprite(
                    RenderPipelines.GUI_TEXTURED,
                    sprite,
                    x, baseY, 9, 9,
                    pulseTint
            );
        }
    }

    public static void drawIconSlot(
            GuiGraphicsExtractor graphics,
            Identifier emptySprite,
            Identifier fullSprite,
            Identifier halfSprite,
            int x,
            int y,
            int pointStart,
            int value,
            int tint
    ) {
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, emptySprite, x, y, 9, 9, tint);
        if (pointStart + 1 < value) {
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, fullSprite, x, y, 9, 9, tint);
        } else if (pointStart < value) {
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, halfSprite, x, y, 9, 9, tint);
        }
    }

    private record HeldFood(FoodProperties food, Consumable consumable) {
    }
}
