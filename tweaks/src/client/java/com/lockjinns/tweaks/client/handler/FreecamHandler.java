package com.lockjinns.tweaks.client.handler;

import com.lockjinns.tweaks.client.LockTweaksClient;
import com.lockjinns.tweaks.client.config.TweaksConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class FreecamHandler {
    private static boolean active = false;
    private static Level activeLevel = null;

    private static double camX = 0.0;
    private static double camY = 0.0;
    private static double camZ = 0.0;
    private static double prevCamX = 0.0;
    private static double prevCamY = 0.0;
    private static double prevCamZ = 0.0;

    private static float camYaw = 0.0f;
    private static float camPitch = 0.0f;
    private static float prevCamYaw = 0.0f;
    private static float prevCamPitch = 0.0f;

    private static double velX = 0.0;
    private static double velY = 0.0;
    private static double velZ = 0.0;

    private static float runtimeSpeedMultiplier = 1.0f;
    private static boolean savedBobView = true;

    private FreecamHandler() {
    }

    public static boolean isActive() {
        return active && TweaksConfig.INSTANCE.freecamEnabled;
    }

    public static void toggle(Minecraft mc) {
        if (!TweaksConfig.INSTANCE.freecamEnabled) {
            if (active) disable(mc, true);
            return;
        }
        if (active) {
            disable(mc, true);
        } else {
            enable(mc);
        }
    }

    public static void enable(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;

        Vec3 eye = player.getEyePosition(1.0f);
        camX = prevCamX = eye.x;
        camY = prevCamY = eye.y;
        camZ = prevCamZ = eye.z;

        camYaw = prevCamYaw = player.getYRot();
        camPitch = prevCamPitch = player.getXRot();

        velX = velY = velZ = 0.0;
        runtimeSpeedMultiplier = 1.0f;
        activeLevel = mc.level;
        active = true;

        player.setDeltaMovement(0.0, player.getDeltaMovement().y, 0.0);
        savedBobView = mc.options.bobView().get();
        mc.options.bobView().set(false);
        mc.smartCull = false;

        player.sendOverlayMessage(
                Component.literal("Freecam: ").withStyle(ChatFormatting.GRAY)
                        .append(Component.literal("Enabled").withStyle(ChatFormatting.GREEN))
        );
    }

    public static void disable(Minecraft mc) {
        disable(mc, false);
    }

    public static void disable(Minecraft mc, boolean showMessage) {
        if (!active) return;
        active = false;
        activeLevel = null;
        velX = velY = velZ = 0.0;
        if (mc != null) {
            mc.options.bobView().set(savedBobView);
            mc.smartCull = true;
            if (showMessage && mc.player != null) {
                mc.player.sendOverlayMessage(
                        Component.literal("Freecam: ").withStyle(ChatFormatting.GRAY)
                                .append(Component.literal("Disabled").withStyle(ChatFormatting.RED))
                );
            }
        }
    }

    public static void tick(Minecraft mc) {
        if (!TweaksConfig.INSTANCE.freecamEnabled) {
            if (active) disable(mc, true);
            return;
        }
        if (LockTweaksClient.freecamKey != null) {
            while (LockTweaksClient.freecamKey.consumeClick()) {
                toggle(mc);
            }
        }
        if (!active) {
            return;
        }

        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.level != activeLevel || !player.isAlive()) {
            disable(mc, false);
            return;
        }
        if (player.hurtTime > 0) {
            disable(mc, true);
            return;
        }

        prevCamX = camX;
        prevCamY = camY;
        prevCamZ = camZ;
        prevCamYaw = camYaw;
        prevCamPitch = camPitch;

        if (!mc.mouseHandler.isMouseGrabbed() || player.hasContainerOpen()) {
            velX *= 0.65;
            velY *= 0.65;
            velZ *= 0.65;
            camX += velX;
            camY += velY;
            camZ += velZ;
            return;
        }

        float forward = 0.0f;
        if (mc.options.keyUp.isDown()) forward += 1.0f;
        if (mc.options.keyDown.isDown()) forward -= 1.0f;

        float strafe = 0.0f;
        if (mc.options.keyLeft.isDown()) strafe += 1.0f;
        if (mc.options.keyRight.isDown()) strafe -= 1.0f;

        float vertical = 0.0f;
        if (mc.options.keyJump.isDown()) vertical += 1.0f;
        if (mc.options.keyShift.isDown()) vertical -= 1.0f;

        TweaksConfig cfg = TweaksConfig.INSTANCE;
        double baseSpeed = 0.45 * (Mth.clamp(cfg.freecamSpeedPercent, 10, 500) / 100.0) * runtimeSpeedMultiplier;
        if (mc.options.keySprint.isDown()) {
            baseSpeed *= (Mth.clamp(cfg.freecamSprintMultiplierPercent, 100, 400) / 100.0);
        }

        Vec3 lookDir;
        if (cfg.freecamHorizontalFlight) {
            float yawRad = camYaw * Mth.DEG_TO_RAD;
            lookDir = new Vec3(-Mth.sin(yawRad), 0.0, Mth.cos(yawRad));
        } else {
            lookDir = Vec3.directionFromRotation(camPitch, camYaw);
        }
        float rightYawRad = (camYaw + 90.0f) * Mth.DEG_TO_RAD;
        Vec3 leftDir = new Vec3(Mth.sin(rightYawRad), 0.0, -Mth.cos(rightYawRad));

        Vec3 wish = lookDir.scale(forward).add(leftDir.scale(strafe)).add(0.0, vertical, 0.0);
        if (wish.lengthSqr() > 1.0) {
            wish = wish.normalize();
        }
        Vec3 targetVel = wish.scale(baseSpeed);

        double accel = wish.lengthSqr() > 0.0001 ? 0.35 : 0.25;
        velX = Mth.lerp(accel, velX, targetVel.x);
        velY = Mth.lerp(accel, velY, targetVel.y);
        velZ = Mth.lerp(accel, velZ, targetVel.z);

        camX += velX;
        camY += velY;
        camZ += velZ;
    }

    public static void turnCamera(double xo, double yo) {
        float dYaw = (float) xo * 0.15f;
        float dPitch = (float) yo * 0.15f;
        camYaw += dYaw;
        prevCamYaw += dYaw;
        camPitch = Mth.clamp(camPitch + dPitch, -90.0f, 90.0f);
        prevCamPitch = Mth.clamp(prevCamPitch + dPitch, -90.0f, 90.0f);
    }

    public static boolean onMouseScroll(double scrollY) {
        if (!isActive() || !TweaksConfig.INSTANCE.freecamScrollSpeed) {
            return false;
        }
        if (LockTweaksClient.zoomKey != null && LockTweaksClient.zoomKey.isDown()) {
            return false;
        }
        if (scrollY != 0.0) {
            if (scrollY > 0.0) {
                runtimeSpeedMultiplier = Mth.clamp(runtimeSpeedMultiplier * 1.15f, 0.2f, 5.0f);
            } else {
                runtimeSpeedMultiplier = Mth.clamp(runtimeSpeedMultiplier / 1.15f, 0.2f, 5.0f);
            }
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                int effectivePct = Math.round(TweaksConfig.INSTANCE.freecamSpeedPercent * runtimeSpeedMultiplier);
                mc.player.sendOverlayMessage(
                        Component.literal("Freecam Speed: ").withStyle(ChatFormatting.GRAY)
                                .append(Component.literal(effectivePct + "%").withStyle(ChatFormatting.AQUA))
                );
            }
            return true;
        }
        return false;
    }

    public static double getInterpolatedX(float partialTick) {
        return Mth.lerp(partialTick, prevCamX, camX);
    }

    public static double getInterpolatedY(float partialTick) {
        return Mth.lerp(partialTick, prevCamY, camY);
    }

    public static double getInterpolatedZ(float partialTick) {
        return Mth.lerp(partialTick, prevCamZ, camZ);
    }

    public static float getInterpolatedYaw(float partialTick) {
        return Mth.lerp(partialTick, prevCamYaw, camYaw);
    }

    public static float getInterpolatedPitch(float partialTick) {
        return Mth.lerp(partialTick, prevCamPitch, camPitch);
    }
}
