package com.lockjinns.hud.client.mixin;

import com.lockjinns.hud.client.config.HudConfig;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.contextualbar.ContextualBar;
import net.minecraft.client.gui.contextualbar.LocatorBar;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.WaypointStyle;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.TickRateManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.waypoints.PartialTickSupplier;
import net.minecraft.world.waypoints.TrackedWaypoint;
import net.minecraft.world.waypoints.Waypoint;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

@SuppressWarnings("unused")
@Mixin(LocatorBar.class)
public abstract class LocatorBarMixin implements ContextualBar {

    @Shadow
    @Final
    private static Identifier LOCATOR_BAR_ARROW_UP;

    @Shadow
    @Final
    private static Identifier LOCATOR_BAR_ARROW_DOWN;

    @Shadow
    @Final
    private Minecraft minecraft;

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    protected void lockhud$renderPlayerHeadsOnLocator(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        var player = this.minecraft.player;
        if (player == null || player.isCreative() || player.isSpectator()) {
            ci.cancel();
            return;
        }
        if (!HudConfig.INSTANCE.expLocatorEnabled || !HudConfig.INSTANCE.locatorPlayerHeads) return;

        int top = this.top(this.minecraft.getWindow()) - com.lockjinns.hud.client.hud.HudBarState.getExtraBarLift();
        Entity cameraEntity = this.minecraft.getCameraEntity();
        var level = this.minecraft.level;
        if (cameraEntity != null && level != null) {
            var connection = player.connection;
            TickRateManager tickRateManager = level.tickRateManager();
            PartialTickSupplier partialTickSupplier = (entity) -> deltaTracker.getGameTimeDeltaPartialTick(!tickRateManager.isEntityFrozen(entity));

            connection.getWaypointManager().forEachWaypoint(cameraEntity, (waypoint) -> {
                UUID waypointUuid = waypoint.id().left().orElse(null);
                if (waypointUuid != null && waypointUuid.equals(cameraEntity.getUUID())) {
                    return;
                }

                double angle = waypoint.yawAngleToCamera(level, this.minecraft.gameRenderer.mainCamera(), partialTickSupplier);
                if (angle <= -60.0 || angle > 60.0) {
                    return;
                }

                int screenMiddle = Mth.ceil((float) (graphics.guiWidth() - 9) / 2.0f);
                int dotPosition = Mth.floor(angle * 173.0 / 2.0 / 60.0);
                int drawX = screenMiddle + dotPosition;
                int drawY = top - 2;

                PlayerInfo playerInfo = (waypointUuid != null)
                        ? connection.getPlayerInfo(waypointUuid)
                        : null;

                if (playerInfo != null) {
                    float distance = Mth.sqrt((float) waypoint.distanceSquared(cameraEntity));
                    int headSize;
                    if (distance < 100.0f) {
                        headSize = 8;
                    } else if (distance < 332.0f) {
                        headSize = 6;
                    } else if (distance < 1000.0f) {
                        headSize = 5;
                    } else {
                        headSize = 4;
                    }
                    int headX = drawX + (8 - headSize) / 2;
                    int headY = drawY + (8 - headSize) / 2;
                    graphics.fill(headX - 1, headY - 1, headX + headSize + 1, headY + headSize + 1, 0xCC000000);
                    PlayerFaceExtractor.extractRenderState(graphics, playerInfo.getSkin(), headX, headY, headSize);
                } else {
                    // Fallback to standard waypoint sprite for non-player waypoints
                    Waypoint.Icon icon = waypoint.icon();
                    WaypointStyle style = this.minecraft.gui.hud.getWaypointStyles().get(icon.style);
                    float distance = Mth.sqrt((float) waypoint.distanceSquared(cameraEntity));
                    Identifier sprite = style.sprite(distance);
                    int color = icon.color.orElseGet(() -> waypoint.id().map(
                            (uuid) -> ARGB.setBrightness(ARGB.color(255, uuid.hashCode()), 0.9f),
                            (name) -> ARGB.setBrightness(ARGB.color(255, name.hashCode()), 0.9f)
                    ));
                    graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, drawX, drawY, 9, 9, color);
                }

                TrackedWaypoint.PitchDirection pitchDirection = waypoint.pitchDirectionToCamera(level, this.minecraft.gameRenderer, partialTickSupplier);
                if (pitchDirection != TrackedWaypoint.PitchDirection.NONE) {
                    int arrowTop;
                    Identifier arrowSprite;
                    if (pitchDirection == TrackedWaypoint.PitchDirection.DOWN) {
                        arrowTop = 6;
                        arrowSprite = LOCATOR_BAR_ARROW_DOWN;
                    } else {
                        arrowTop = -6;
                        arrowSprite = LOCATOR_BAR_ARROW_UP;
                    }
                    graphics.blitSprite(RenderPipelines.GUI_TEXTURED, arrowSprite, drawX + 1, top + arrowTop, 7, 5);
                }
            });
        }

        ci.cancel();
    }
}
