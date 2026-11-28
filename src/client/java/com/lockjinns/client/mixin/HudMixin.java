package com.lockjinns.client.mixin;

import com.lockjinns.client.config.HudConfig;
import com.lockjinns.client.hud.CustomHungerHud;
import com.lockjinns.client.hud.HudBarState;
import com.lockjinns.client.hud.NumberRenderer;
import com.mojang.datafixers.util.Pair;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.contextualbar.ContextualBar;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

@Mixin(Hud.class)
@SuppressWarnings({"rawtypes"})
public abstract class HudMixin {

    @Unique
    private static final Identifier EXPERIENCE_BAR_PROGRESS =
            Identifier.withDefaultNamespace("hud/experience_bar_progress");

    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    private Pair contextualInfoBar;

    @Shadow
    @Final
    private Map contextualInfoBars;

    @Unique
    private long lockhud$burnStartMs = 0L;

    @Unique
    private long lockhud$burnDurationMs = 8000L;

    @Unique
    private boolean lockhud$wasOnFire = false;

    @Unique
    private long lockhud$lastHazardFrameMs = 0L;

    @Unique
    private float lockhud$displayedFirePct = 0.0f;

    @Unique
    private float lockhud$fireAlpha = 0.0f;

    @Unique
    private float lockhud$displayedFreezePct = 0.0f;

    @Inject(method = "extractHotbarAndDecorations", at = @At("HEAD"))
    private void lockhud$updateBarLiftState(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        HudConfig cfg = HudConfig.INSTANCE;
        boolean canExp = this.minecraft.player != null
                && this.minecraft.gameMode != null
                && this.minecraft.gameMode.hasExperience();

        Object activeKey = (this.contextualInfoBar != null) ? this.contextualInfoBar.getFirst() : null;
        String activeName = (activeKey instanceof Enum e) ? e.name() : "";

        HudBarState.locatorWithExtraExpActive = cfg.alwaysShowExpAndLevel && canExp && "LOCATOR".equals(activeName);
    }

    /**
     * Shifts yLineAir (parameter index 4 in extractAirBubbles) above hunger bar, hunger text,
     * and custom mount health + mount health text so underwater bubbles never overlap.
     */
    @ModifyVariable(
            method = "extractAirBubbles",
            at = @At("HEAD"),
            argsOnly = true,
            index = 4
    )
    private int lockhud$liftAirBubblesAboveHungerAndMount(int yLineAir) {
        HudConfig cfg = HudConfig.INSTANCE;
        if (this.minecraft.player == null) return yLineAir;

        int lift = 0;
        if (cfg.hungerEnabled && cfg.hungerNumericText) {
            lift += 7;
        }

        if (this.minecraft.player.getVehicle() instanceof LivingEntity mount && mount.showVehicleHealth()) {
            if (cfg.hungerEnabled) {
                lift += 10;
            }
            if (cfg.mountHealthEnabled) {
                if (cfg.mountHealthSingleRowStack) {
                    int vanillaRows = Math.min(3, Math.max(1, Mth.ceil(mount.getMaxHealth() / 20.0f)));
                    lift += (1 - vanillaRows) * 10;
                }
                if (cfg.mountHealthNumericText) {
                    lift += 7;
                }
            }
        }

        return yLineAir - lift;
    }

    /**
     * Replaces vanilla's large experience level text with our crisp tiny_numbers.png sprite level text.
     */
    @Redirect(
            method = "extractHotbarAndDecorations",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/contextualbar/ContextualBar;extractExperienceLevel(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;I)V"
            )
    )
    private void lockhud$renderTinyExperienceLevel(GuiGraphicsExtractor graphics, Font font, int level) {
        if (!HudConfig.INSTANCE.alwaysShowExpAndLevel) {
            ContextualBar.extractExperienceLevel(graphics, font, level);
            return;
        }
        int centerX = graphics.guiWidth() / 2;
        int levelY = graphics.guiHeight() - 35;
        NumberRenderer.drawTinyNumberCentered(graphics, centerX, levelY, level, 0xFF80FF20);
    }

    @Inject(method = "extractHotbarAndDecorations", at = @At("TAIL"))
    private void lockhud$alwaysRenderExpAndMountedHunger(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        HudConfig cfg = HudConfig.INSTANCE;
        if (this.minecraft.player == null) return;

        // 1. Render CustomHungerHud while riding a living mount (since Fabric skips FOOD_BAR when mounted)
        if (cfg.hungerEnabled && this.minecraft.player.getVehicle() instanceof LivingEntity) {
            CustomHungerHud.render(graphics, deltaTracker);
        }

        int barLeftX = (graphics.guiWidth() - 182) / 2;
        int barTopY = graphics.guiHeight() - 29;

        Object activeKey = (this.contextualInfoBar != null) ? this.contextualInfoBar.getFirst() : null;
        String activeName = (activeKey instanceof Enum e) ? e.name() : "";
        boolean isVanillaExpBarActive = "EXPERIENCE".equals(activeName);

        // 2. Render green XP progress fill first so the hazard border draws cleanly ON TOP of it
        if (cfg.alwaysShowExpAndLevel && this.minecraft.gameMode != null && this.minecraft.gameMode.hasExperience() && !isVanillaExpBarActive) {
            int filledWidth = Mth.clamp(Math.round(this.minecraft.player.experienceProgress * 183.0f), 0, 182);
            if (filledWidth > 0) {
                graphics.blitSprite(
                        RenderPipelines.GUI_TEXTURED,
                        EXPERIENCE_BAR_PROGRESS,
                        182, 5,
                        0, 0,
                        barLeftX, barTopY,
                        filledWidth, 5
                );
            }
        }

        // 3. Render seamless frost / burning outline ON TOP of the green XP bar (following exact 182x5 shape)
        long now = System.currentTimeMillis();
        float dt = (this.lockhud$lastHazardFrameMs == 0L)
                ? 0.016f
                : Mth.clamp((now - this.lockhud$lastHazardFrameMs) / 1000.0f, 0.001f, 0.1f);
        this.lockhud$lastHazardFrameMs = now;

        if (cfg.expHazardOverlay && !this.minecraft.player.isCreative() && !this.minecraft.player.isSpectator()) {
            float targetFreezePct = Mth.clamp(this.minecraft.player.getPercentFrozen(), 0.0f, 1.0f);
            boolean onFire = this.minecraft.player.isOnFire() && !this.minecraft.player.fireImmune();
            boolean inSource = false;
            float targetFirePct = 0.0f;

            if (onFire) {
                inSource = this.minecraft.player.isInLava()
                        || (this.minecraft.level != null && this.minecraft.level
                        .getBlockStatesIfLoaded(this.minecraft.player.getBoundingBox().deflate(0.001))
                        .anyMatch(s -> s.is(net.minecraft.tags.BlockTags.FIRE)));

                if (!this.lockhud$wasOnFire || inSource) {
                    this.lockhud$burnStartMs = now;
                    double burnTimeScale = Mth.clamp(
                            this.minecraft.player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.BURNING_TIME),
                            0.1,
                            2.0
                    );
                    long baseMs = this.minecraft.player.isInLava() ? 15000L : 8000L;
                    long scaledMs = Math.round(baseMs * burnTimeScale);
                    this.lockhud$burnDurationMs = Mth.clamp(scaledMs, 1000L, 15000L);
                }
                this.lockhud$wasOnFire = true;

                float elapsed = (float) (now - this.lockhud$burnStartMs) / (float) this.lockhud$burnDurationMs;
                targetFirePct = inSource ? 1.0f : Mth.clamp(1.0f - elapsed, 0.0f, 1.0f);
                this.lockhud$fireAlpha = Mth.clamp(this.lockhud$fireAlpha + dt * 6.5f, 0.0f, 1.0f);
            } else {
                boolean extinguishedByWater = this.lockhud$wasOnFire && this.minecraft.player.isInWaterOrRain();
                this.lockhud$wasOnFire = false;
                targetFirePct = 0.0f;
                float fadeSpeed = extinguishedByWater ? 4.2f : 3.0f;
                this.lockhud$fireAlpha = Mth.clamp(this.lockhud$fireAlpha - dt * fadeSpeed, 0.0f, 1.0f);
            }

            float fireLerp = Mth.clamp(dt * (onFire ? 10.0f : 8.5f), 0.0f, 1.0f);
            this.lockhud$displayedFirePct = Mth.lerp(fireLerp, this.lockhud$displayedFirePct, targetFirePct);

            float freezeLerp = Mth.clamp(dt * 18.0f, 0.0f, 1.0f);
            this.lockhud$displayedFreezePct = Mth.lerp(freezeLerp, this.lockhud$displayedFreezePct, targetFreezePct);

            if (this.lockhud$displayedFreezePct > 0.002f) {
                renderFreezeBarOutline(graphics, barLeftX, barTopY, this.lockhud$displayedFreezePct);
            }
            if (this.lockhud$fireAlpha > 0.01f && this.lockhud$displayedFirePct > 0.002f) {
                renderFireBarOutline(graphics, barLeftX, barTopY, this.lockhud$displayedFirePct, this.lockhud$fireAlpha, inSource);
            }
        } else {
            this.lockhud$wasOnFire = false;
            this.lockhud$fireAlpha = 0.0f;
            this.lockhud$displayedFirePct = 0.0f;
            this.lockhud$displayedFreezePct = 0.0f;
        }

        // 4. Re-render Locator Bar player heads ON TOP of both the XP fill and hazard border
        if (!cfg.alwaysShowExpAndLevel) return;
        if (this.minecraft.gameMode == null || !this.minecraft.gameMode.hasExperience()) return;

        if (!isVanillaExpBarActive && "LOCATOR".equals(activeName) && this.contextualInfoBar.getSecond() instanceof ContextualBar locatorBar) {
            locatorBar.extractRenderState(graphics, deltaTracker);
        }

        int xpNeeded = this.minecraft.player.getXpNeededForNextLevel();
        if (xpNeeded > 0) {
            int currentXp = Mth.clamp(Math.round(this.minecraft.player.experienceProgress * xpNeeded), 0, xpNeeded);
            int totalOverallXp = calculateTotalExperience(this.minecraft.player.experienceLevel, currentXp);

            NumberRenderer.drawTinyNumberRightAligned(
                    graphics,
                    barLeftX - 3,
                    barTopY,
                    totalOverallXp,
                    0xFF80FF20
            );

            int barRightX = barLeftX + 182;
            String numStr = String.valueOf(currentXp);
            String denStr = String.valueOf(xpNeeded);
            int totalWidth = (numStr.length() + 1 + denStr.length()) * 4 - 1;

            NumberRenderer.drawTinyFraction(
                    graphics,
                    barRightX + 3 + totalWidth,
                    barTopY - 2,
                    currentXp,
                    xpNeeded,
                    0xFF80FF20
            );
        }
    }

    /**
     * Draws a 1px outline directly along the chamfered 182x5 perimeter of the XP/Locator bar
     * (leaving the 4 corner pixels cut out to match the exact shape of the vanilla bar).
     */
    @Unique
    private static void drawChamferedBarBorder(GuiGraphicsExtractor graphics, int barLeftX, int barTopY, float fillPct, int topColor, int bottomColor) {
        int barWidth = 182;
        int barHeight = 5;
        int filledWidth = Mth.clamp(Math.round(fillPct * barWidth), 0, barWidth);
        if (filledWidth <= 0) return;

        // Left vertical cap (x = barLeftX, y = barTopY + 1 .. barTopY + 3, leaving top-left & bottom-left corners cut)
        graphics.fill(barLeftX, barTopY + 1, barLeftX + 1, barTopY + barHeight - 1, topColor);

        // Top and bottom 1px chamfered edges (inset by 1px on both ends: x = barLeftX + 1 .. barLeftX + 181)
        int edgeStart = barLeftX + 1;
        int edgeEnd = Math.min(barLeftX + filledWidth, barLeftX + barWidth - 1);
        if (edgeEnd > edgeStart) {
            graphics.fill(edgeStart, barTopY, edgeEnd, barTopY + 1, topColor);
            graphics.fill(edgeStart, barTopY + barHeight - 1, edgeEnd, barTopY + barHeight, bottomColor);
        }

        // Right vertical cap when fill reaches the right end (x = barLeftX + 181, y = barTopY + 1 .. barTopY + 3)
        if (filledWidth >= barWidth) {
            graphics.fill(barLeftX + barWidth - 1, barTopY + 1, barLeftX + barWidth, barTopY + barHeight - 1, bottomColor);
        }
    }

    @Unique
    private static void renderFreezeBarOutline(GuiGraphicsExtractor graphics, int barLeftX, int barTopY, float frozenPct) {
        int alpha = Mth.clamp(Math.round(Math.min(1.0f, frozenPct * 25.0f) * 255.0f), 0, 255);
        if (alpha <= 0) return;

        boolean fullyFrozen = frozenPct >= 0.995f;

        // 1px dark-navy shadow ring around the filled portion so bright frost stands out sharply against white snow
        int darkShadowAlpha = Mth.clamp(Math.round(alpha * 0.85f), 0, 255);
        int darkShadow = (darkShadowAlpha << 24) | 0x00071B2E;
        drawChamferedBarBorder(graphics, barLeftX - 1, barTopY - 1, frozenPct, darkShadow, darkShadow);
        drawChamferedBarBorder(graphics, barLeftX + 1, barTopY + 1, frozenPct, darkShadow, darkShadow);

        // High-contrast glacier cyan-blue top & deep cobalt-blue bottom edge
        int topRgb = fullyFrozen ? 0x00BFF4FF : 0x0038C8FF;
        int bottomRgb = fullyFrozen ? 0x0047B8FF : 0x000D74D6;

        int topColor = (alpha << 24) | topRgb;
        int bottomColor = (alpha << 24) | bottomRgb;

        drawChamferedBarBorder(graphics, barLeftX, barTopY, frozenPct, topColor, bottomColor);
    }

    @Unique
    private static void renderFireBarOutline(GuiGraphicsExtractor graphics, int barLeftX, int barTopY, float firePct, float fadeAlpha, boolean activelyInFire) {
        int alpha = Mth.clamp(Math.round(fadeAlpha * 255.0f), 0, 255);
        if (alpha <= 0) return;

        // 1px dark-ember shadow ring around the filled portion for high contrast against bright terrain
        int darkShadowAlpha = Mth.clamp(Math.round(alpha * 0.85f), 0, 255);
        int darkShadow = (darkShadowAlpha << 24) | 0x002B0902;
        drawChamferedBarBorder(graphics, barLeftX - 1, barTopY - 1, firePct, darkShadow, darkShadow);
        drawChamferedBarBorder(graphics, barLeftX + 1, barTopY + 1, firePct, darkShadow, darkShadow);

        float flicker = 0.5f + 0.5f * Mth.sin((System.currentTimeMillis() / 90.0f));
        int topRgb = activelyInFire
                ? (flicker > 0.5f ? 0x00FFE066 : 0x00FF9E22)
                : 0x00FFA62B;
        int bottomRgb = activelyInFire
                ? (flicker > 0.5f ? 0x00FF6A1A : 0x00E63900)
                : 0x00E64A19;

        int topColor = (alpha << 24) | topRgb;
        int bottomColor = (alpha << 24) | bottomRgb;

        drawChamferedBarBorder(graphics, barLeftX, barTopY, firePct, topColor, bottomColor);
    }

    @Unique
    private static int calculateTotalExperience(int level, int currentXp) {
        int baseXp;
        if (level <= 16) {
            baseXp = level * level + 6 * level;
        } else if (level <= 31) {
            baseXp = (int) Math.round(2.5 * level * level - 40.5 * level + 360.0);
        } else {
            baseXp = (int) Math.round(4.5 * level * level - 162.5 * level + 2220.0);
        }
        return Math.max(0, baseXp + currentXp);
    }
}
