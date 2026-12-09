package com.lockjinns.overlays.client.render;

import com.lockjinns.core.render.RenderUtils;
import com.lockjinns.overlays.client.config.OverlaysConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;

public class EntityHealthRenderer {

    private static final Identifier HEART_CONTAINER_TEX = Identifier.withDefaultNamespace("textures/gui/sprites/hud/heart/container.png");
    private static final Identifier HEART_FULL_TEX = Identifier.fromNamespaceAndPath("lock-core", "textures/gui/sprites/hud/heart/full.png");
    private static final Identifier HEART_HALF_TEX = Identifier.fromNamespaceAndPath("lock-core", "textures/gui/sprites/hud/heart/half.png");
    private static final Identifier HEART_ABSORBING_FULL_TEX = Identifier.fromNamespaceAndPath("lock-core", "textures/gui/sprites/hud/heart/absorbing_full.png");
    private static final Identifier HEART_ABSORBING_HALF_TEX = Identifier.fromNamespaceAndPath("lock-core", "textures/gui/sprites/hud/heart/absorbing_half.png");
    private static final Identifier TINY_NUMBERS_TEX = Identifier.fromNamespaceAndPath("lock-core", "textures/gui/font/tiny_numbers.png");

    private static net.minecraft.client.renderer.rendertype.RenderType getXrayTextRenderType(Identifier texture) {
        return net.minecraft.client.renderer.rendertype.RenderTypes.textSeeThrough(texture);
    }

    public static boolean shouldRender(LivingEntity living) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        OverlaysConfig cfg = OverlaysConfig.INSTANCE;
        if (player == null || !cfg.entityHealthEnabled) return false;
        net.minecraft.world.entity.Entity viewer = mc.getCameraEntity() != null ? mc.getCameraEntity() : player;
        if (living == viewer || (viewer == player && player.getVehicle() == living) || !living.isAlive() || living.isSpectator()) {
            return false;
        }

        double maxDistSq = (double) cfg.entityHealthMaxDistance * cfg.entityHealthMaxDistance;
        double distSq = living.distanceToSqr(viewer);
        if (distSq > maxDistSq) return false;

        if (cfg.entityHealthRequireLineOfSight) {
            return !living.isInvisibleTo(player) && hasVisualLineOfSight(viewer, living);
        }
        return true;
    }

    private static boolean hasVisualLineOfSight(net.minecraft.world.entity.Entity viewer, LivingEntity living) {
        if (viewer instanceof LivingEntity livingViewer && livingViewer.hasLineOfSight(living)) {
            return true;
        }
        net.minecraft.world.phys.Vec3 start = viewer.getEyePosition();
        net.minecraft.world.phys.Vec3[] targets = new net.minecraft.world.phys.Vec3[]{
                living.getEyePosition(),
                living.getBoundingBox().getCenter(),
                new net.minecraft.world.phys.Vec3(living.getX(), living.getY() + 0.1, living.getZ())
        };
        net.minecraft.world.level.Level level = viewer.level();
        for (net.minecraft.world.phys.Vec3 end : targets) {
            if (isRayClearThroughTransparent(level, viewer, start, end)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isRayClearThroughTransparent(
            net.minecraft.world.level.Level level,
            net.minecraft.world.entity.Entity viewer,
            net.minecraft.world.phys.Vec3 start,
            net.minecraft.world.phys.Vec3 end
    ) {
        net.minecraft.world.phys.Vec3 currentStart = start;
        net.minecraft.world.phys.Vec3 dir = end.subtract(start);
        double totalLen = dir.length();
        if (totalLen < 1.0E-4) return true;
        net.minecraft.world.phys.Vec3 unitDir = dir.scale(1.0 / totalLen);

        for (int i = 0; i < 32; i++) {
            net.minecraft.world.phys.BlockHitResult hit = level.clip(new net.minecraft.world.level.ClipContext(
                    currentStart,
                    end,
                    net.minecraft.world.level.ClipContext.Block.VISUAL,
                    net.minecraft.world.level.ClipContext.Fluid.NONE,
                    viewer
            ));
            if (hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS) {
                return true;
            }
            net.minecraft.core.BlockPos pos = hit.getBlockPos();
            net.minecraft.world.level.block.state.BlockState blockState = level.getBlockState(pos);
            net.minecraft.world.level.block.Block block = blockState.getBlock();
            boolean seeThrough = !blockState.canOcclude()
                    || !blockState.isCollisionShapeFullBlock(level, pos)
                    || block instanceof net.minecraft.world.level.block.TransparentBlock
                    || block instanceof net.minecraft.world.level.block.IronBarsBlock
                    || block instanceof net.minecraft.world.level.block.LeavesBlock;
            if (!seeThrough) {
                return false;
            }
            // Advance past the entire hit block cell so subsequent clips never re-hit the same block
            double advance = computeBlockExitDistance(hit.getLocation(), unitDir, pos) + 0.02;
            currentStart = hit.getLocation().add(unitDir.scale(advance));
            if (currentStart.distanceToSqr(start) >= end.distanceToSqr(start)) {
                return true;
            }
        }
        return false;
    }

    private static double computeBlockExitDistance(
            net.minecraft.world.phys.Vec3 hitLoc,
            net.minecraft.world.phys.Vec3 unitDir,
            net.minecraft.core.BlockPos pos
    ) {
        double tx = unitDir.x > 1.0E-6 ? (pos.getX() + 1.0 - hitLoc.x) / unitDir.x
                : (unitDir.x < -1.0E-6 ? (pos.getX() - hitLoc.x) / unitDir.x : Double.POSITIVE_INFINITY);
        double ty = unitDir.y > 1.0E-6 ? (pos.getY() + 1.0 - hitLoc.y) / unitDir.y
                : (unitDir.y < -1.0E-6 ? (pos.getY() - hitLoc.y) / unitDir.y : Double.POSITIVE_INFINITY);
        double tz = unitDir.z > 1.0E-6 ? (pos.getZ() + 1.0 - hitLoc.z) / unitDir.z
                : (unitDir.z < -1.0E-6 ? (pos.getZ() - hitLoc.z) / unitDir.z : Double.POSITIVE_INFINITY);
        double minExit = Math.min(tx, Math.min(ty, tz));
        return Double.isFinite(minExit) && minExit > 0.0 ? minExit : 0.5;
    }

    public static void render(net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext context) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !OverlaysConfig.INSTANCE.entityHealthEnabled) return;

        OverlaysConfig cfg = OverlaysConfig.INSTANCE;
        net.minecraft.world.entity.Entity viewer = mc.getCameraEntity() != null ? mc.getCameraEntity() : mc.player;
        PoseStack poseStack = context.poseStack();
        SubmitNodeCollector collector = context.submitNodeCollector();
        CameraRenderState camera = context.levelState().cameraRenderState;
        net.minecraft.world.phys.Vec3 camPos = camera.pos;
        float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);

        net.minecraft.world.phys.AABB searchBox = viewer.getBoundingBox().inflate(cfg.entityHealthMaxDistance);
        for (LivingEntity living : mc.level.getEntitiesOfClass(LivingEntity.class, searchBox, EntityHealthRenderer::shouldRender)) {

            double ex = Mth.lerp(partialTick, living.xo, living.getX()) - camPos.x;
            double ey = Mth.lerp(partialTick, living.yo, living.getY()) - camPos.y;
            double ez = Mth.lerp(partialTick, living.zo, living.getZ()) - camPos.z;
            int lightCoords = mc.getEntityRenderDispatcher().getPackedLightCoords(living, partialTick);

            poseStack.pushPose();
            poseStack.translate(ex, ey, ez);
            submit3D(living, living.getBbHeight(), lightCoords, poseStack, collector, camera);
            poseStack.popPose();
        }
    }

    public static void submit3D(
            LivingEntity living,
            float boundingBoxHeight,
            int entityLightCoords,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            CameraRenderState camera
    ) {
        if (!shouldRender(living)) return;
        Minecraft mc = Minecraft.getInstance();
        OverlaysConfig cfg = OverlaysConfig.INSTANCE;

        Font font = mc.font;
        Component nameComp = living.getDisplayName().copy().withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD);

        float hp = Math.max(0.0f, living.getHealth());
        float maxHp = Math.max(1.0f, living.getMaxHealth());
        float absorption = Math.max(0.0f, living.getAbsorptionAmount());
        int armor = cfg.entityHealthShowArmor ? living.getArmorValue() : 0;

        int displayHp = Mth.ceil(hp + absorption);
        int displayMaxHp = Mth.ceil(maxHp);
        String numStr = String.valueOf(displayHp);
        String denStr = String.valueOf(displayMaxHp);
        int fracW = cfg.entityHealthNumericText ? ((numStr.length() + 1 + denStr.length()) * 4 - 1) : 0;

        int heartsDisplayCount = Math.clamp(Mth.ceil(maxHp / 2.0f), 1, 10);
        int regularHp = Math.max(0, displayHp - Mth.ceil(absorption));
        int multExtraW = (regularHp - 20 != 0 && regularHp - 20 == Math.abs(regularHp - 20)) ? 7 : 0;
        int heartsRowW = (heartsDisplayCount * 4 + 1) + multExtraW;

        int barW = 48;
        int barH = 5;
        int nameRowH = 6;
        float textScale = 0.55f;

        boolean showHeaderNumeric = cfg.entityHealthUseHearts && cfg.entityHealthNumericText;
        int scaledFracW = showHeaderNumeric ? Math.round(fracW * textScale) : 0;
        int headerFracExtraW = showHeaderNumeric ? (3 + scaledFracW) : 0;

        String armorText = armor != 0 ? String.valueOf(armor) : "";
        int scaledArmorTextW = armor != 0 ? Math.round(font.width(armorText) * textScale) : 0;
        int armorExtraW = armor != 0 ? (6 + scaledArmorTextW + 3) : 0;

        int scaledNameW = Math.round(font.width(nameComp) * textScale);
        int headerW = scaledNameW + headerFracExtraW + armorExtraW;
        int healthSectionW = cfg.entityHealthUseHearts ? heartsRowW : Math.max(barW, headerW);
        int contentW = Math.max(headerW, healthSectionW);

        int padX = 1;
        int padY = 1;
        int panelW = padX * 2 + contentW;
        int panelH = padY * 2 + nameRowH + barH;

        int lightCoords = cfg.entityHealthFullBright ? LightCoordsUtil.pack(15, 15) : entityLightCoords;
        float userScale = Mth.clamp(cfg.entityHealthScale, 50, 200) / 100.0f;
        float worldPixelScale = 0.025f * userScale;

        double attachY = (boundingBoxHeight + 0.35) + (cfg.entityHealthOffsetY * 0.025);

        poseStack.pushPose();
        poseStack.translate(0.0, attachY, 0.0);
        poseStack.last().pose().rotate(camera.orientation);
        poseStack.last().normal().rotate(camera.orientation);
        poseStack.scale(worldPixelScale, -worldPixelScale, worldPixelScale);

        float boxX = -panelW / 2.0f;
        float boxY = -panelH;

        float headerStartX = boxX + (panelW - headerW) / 2.0f;
        float textY = boxY + padY;

        // Name
        poseStack.pushPose();
        poseStack.translate(headerStartX, textY, 0.002f);
        poseStack.scale(textScale, textScale, 1.0f);
        collector.submitText(poseStack, 0.0f, 0.0f, nameComp.getVisualOrderText(), true, Font.DisplayMode.SEE_THROUGH, lightCoords, 0xFFFFFFFF, 0, 0);
        poseStack.popPose();

        // Tiny fraction in header when in Hearts mode
        if (showHeaderNumeric) {
            float headerFracX = headerStartX + scaledNameW + 3.0f;
            submitTinyFraction(poseStack, collector, headerFracX, textY, displayHp, displayMaxHp, textScale, lightCoords);
        }

        // Armor icon + text
        if (armor != 0) {
            float rightX = headerStartX + headerW;
            poseStack.pushPose();
            poseStack.translate(rightX - scaledArmorTextW, textY, 0.002f);
            poseStack.scale(textScale, textScale, 1.0f);
            collector.submitText(poseStack, 0.0f, 0.0f, Component.literal(armorText).getVisualOrderText(), true, Font.DisplayMode.SEE_THROUGH, lightCoords, 0xFFE2E8F0, 0, 0);
            poseStack.popPose();

            Identifier armorSprite = RenderUtils.getDominantArmorTexture(living);
            Identifier armorPng = Identifier.fromNamespaceAndPath(armorSprite.getNamespace(), "textures/gui/sprites/" + armorSprite.getPath() + ".png");
            submitTexturedQuad(poseStack, collector, armorPng, rightX - scaledArmorTextW - 6.0f, textY, 5.0f, 5.0f, 0.0f, 0.0f, 1.0f, 1.0f, 0xFFFFFFFF, lightCoords, 0.003f);
        }

        float healthY = textY + nameRowH;
        if (cfg.entityHealthUseHearts) {
            float heartsX = boxX + (panelW - heartsRowW) / 2.0f;
            submitHeartsRow3D(poseStack, collector, heartsX, healthY, displayHp, Mth.ceil(absorption), heartsDisplayCount, lightCoords);
        } else {
            float barX = boxX + padX;
            submitHealthBar3D(poseStack, collector, living, barX, healthY, contentW, barH, hp, maxHp, absorption, displayHp, displayMaxHp, fracW, lightCoords, cfg);
        }

        poseStack.popPose();
    }

    private static void submitHeartsRow3D(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            float startX,
            float y,
            int totalHp,
            int absorption,
            int heartContainers,
            int lightCoords
    ) {
        int regularHp = Math.max(0, totalHp - absorption);
        int activeTier = Math.max(1, (int) Math.ceil(regularHp / 20.0));
        int tierHp = regularHp - (activeTier - 1) * 20;

        for (int i = 0; i != heartContainers; i++) {
            float hx = startX + i * 4.0f;
            int heartStart = i * 2;
            submitTexturedQuad(poseStack, collector, HEART_CONTAINER_TEX, hx, y, 5.0f, 5.0f, 0.0f, 0.0f, 1.0f, 1.0f, 0xFFFFFFFF, lightCoords, 0.002f);
            if (activeTier != 1) {
                submitTierHeart3D(poseStack, collector, hx, y, activeTier - 1, false, lightCoords, 0.006f);
            }
            if (tierHp - (heartStart + 1) == Math.abs(tierHp - (heartStart + 1)) && tierHp != heartStart + 1) {
                submitTierHeart3D(poseStack, collector, hx, y, activeTier, false, lightCoords, 0.010f);
            } else if (tierHp - heartStart == Math.abs(tierHp - heartStart) && tierHp != heartStart) {
                submitTierHeart3D(poseStack, collector, hx, y, activeTier, true, lightCoords, 0.010f);
            }
            if (absorption != 0 && absorption - heartStart == Math.abs(absorption - heartStart) && absorption != heartStart) {
                boolean fullAbs = absorption - (heartStart + 1) == Math.abs(absorption - (heartStart + 1)) && absorption != heartStart + 1;
                Identifier absTex = fullAbs ? HEART_ABSORBING_FULL_TEX : HEART_ABSORBING_HALF_TEX;
                submitTexturedQuad(poseStack, collector, absTex, hx, y, 5.0f, 5.0f, 0.0f, 0.0f, 1.0f, 1.0f, 0xFFFFFFFF, lightCoords, 0.014f);
            }
        }

        if (regularHp - 20 == Math.abs(regularHp - 20) && regularHp != 20) {
            float numScale = 0.55f;
            float multX = startX + heartContainers * 4.0f + 1.0f;
            int mult = Math.max(2, (int) Math.ceil(regularHp / 20.0));
            String digits = String.valueOf(mult);
            float cursorX = multX;
            for (int i = 0; i != digits.length(); i++) {
                int digit = digits.charAt(i) - '0';
                submitTinySprite3D(poseStack, collector, cursorX, y + 1.0f, 5 * digit, 0, numScale, 0xFFFFFFFF, lightCoords, 0.016f);
                cursorX += 4.0f * numScale;
            }
            submitTinySprite3D(poseStack, collector, cursorX, y + 1.0f, 0, 7, numScale, 0xFFFFFFFF, lightCoords, 0.016f);
        }
    }

    private static void submitTierHeart3D(PoseStack poseStack, SubmitNodeCollector collector, float x, float y, int tier, boolean half, int lightCoords, float zOffset) {
        if (tier == 1) {
            submitTexturedQuad(poseStack, collector, half ? HEART_HALF_TEX : HEART_FULL_TEX, x, y, 5.0f, 5.0f, 0.0f, 0.0f, 1.0f, 1.0f, 0xFFFFFFFF, lightCoords, zOffset);
            return;
        }
        Identifier dynTex = RenderUtils.getOrCreateRecoloredHeart(half, RenderUtils.getHeartLayerColor(tier));
        Identifier tex = dynTex != null ? dynTex : (half ? HEART_HALF_TEX : HEART_FULL_TEX);
        submitTexturedQuad(poseStack, collector, tex, x, y, 5.0f, 5.0f, 0.0f, 0.0f, 1.0f, 1.0f, 0xFFFFFFFF, lightCoords, zOffset);
    }

    private static void submitHealthBar3D(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            LivingEntity living,
            float barX,
            float barY,
            float barW,
            float barH,
            float hp,
            float maxHp,
            float absorption,
            int displayHp,
            int displayMaxHp,
            int fracW,
            int lightCoords,
            OverlaysConfig cfg
    ) {
// Background
        submitColorQuad(poseStack, collector, barX + 1.0f, barY, barW - 2.0f, barH, 0xE6090A0E, lightCoords, 0.0f);
        submitColorQuad(poseStack, collector, barX, barY + 1.0f, barW, barH - 2.0f, 0xE6090A0E, lightCoords, 0.0f);
// Chamfered border
        int border = 0x664A5268;
        submitColorQuad(poseStack, collector, barX + 1.0f, barY, barW - 2.0f, 1.0f, border, lightCoords, 0.003f);
        submitColorQuad(poseStack, collector, barX + 1.0f, barY + barH - 1.0f, barW - 2.0f, 1.0f, border, lightCoords, 0.003f);
        submitColorQuad(poseStack, collector, barX, barY + 1.0f, 1.0f, barH - 2.0f, border, lightCoords, 0.003f);
        submitColorQuad(poseStack, collector, barX + barW - 1.0f, barY + 1.0f, 1.0f, barH - 2.0f, border, lightCoords, 0.003f);
        float hpPct = Mth.clamp(hp / maxHp, 0.0f, 1.0f);
        int baseRgb = resolveBarRgb(living, hpPct, cfg);
        float trackW = barW - 2.0f;
        float hpFillW = trackW * hpPct;
        if (hpFillW - 0.05f == Math.abs(hpFillW - 0.05f) && hpFillW != 0.05f) {
            float fillLeft = barX + 1.0f;
            int mainFill = RenderUtils.shadeRgb(baseRgb, 1.0f);
            int topHighlight = RenderUtils.shadeRgb(baseRgb, 1.18f);
            int bottomShadow = RenderUtils.shadeRgb(baseRgb, 0.78f);
            submitColorQuad(poseStack, collector, fillLeft, barY + 1.0f, hpFillW, barH - 2.0f, mainFill, lightCoords, 0.006f);
            submitColorQuad(poseStack, collector, fillLeft, barY + 1.0f, hpFillW, 1.0f, topHighlight, lightCoords, 0.009f);
            submitColorQuad(poseStack, collector, fillLeft, barY + barH - 2.0f, hpFillW, 1.0f, bottomShadow, lightCoords, 0.009f);
        }
// Dividers
        int divPct = Mth.clamp(cfg.entityHealthDividerPercent, 5, 100);
        if (divPct != 100) {
            for (int pct = divPct; pct != 100 && 100 - pct == Math.abs(100 - pct); pct += divPct) {
                float tickX = barX + 1.0f + (trackW * (pct / 100.0f));
                submitColorQuad(poseStack, collector, tickX, barY + 1.0f, 1.0f, 2.0f, 0x55000000, lightCoords, 0.012f);
                submitColorQuad(poseStack, collector, tickX, barY + barH - 3.0f, 1.0f, 2.0f, 0x55000000, lightCoords, 0.012f);
            }
        }
// Absorption stripe
        if (absorption != 0.0f) {
            float absW = Math.max(2.0f, trackW * Mth.clamp(absorption / maxHp, 0.0f, 1.0f));
            submitColorQuad(poseStack, collector, barX + 1.0f, barY + barH - 2.0f, absW, 1.0f, 0xFFFFD54F, lightCoords, 0.014f);
        }
        // Centered tiny fraction
        if (cfg.entityHealthNumericText) {
            float numScale = 0.55f;
            float scaledFracW = fracW * numScale;
            float fracLeftX = barX + (barW - scaledFracW) / 2.0f;
            submitTinyFraction(poseStack, collector, fracLeftX, barY + 2.0f, displayHp, displayMaxHp, numScale, lightCoords);
        }
    }

    private static void submitTinyFraction(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            float leftX,
            float y,
            int current,
            int max,
            float scale,
            int lightCoords
    ) {
        String numStr = String.valueOf(Math.max(0, current));
        String denStr = String.valueOf(Math.max(0, max));
        int color = 0xFFFFFFFF;
        float cursorX = submitDigits3D(poseStack, collector, leftX, y, numStr, scale, color, lightCoords);

        // Crisp 3x3 pixel-art '/' aligned to bottom baseline with 1px black outline
        float slashY = y + 2.0f * scale;
        submitOutlinedPixel3D(poseStack, collector, cursorX + 2.0f * scale, slashY, scale, color, lightCoords);
        submitOutlinedPixel3D(poseStack, collector, cursorX + scale, slashY + scale, scale, color, lightCoords);
        submitOutlinedPixel3D(poseStack, collector, cursorX, slashY + 2.0f * scale, scale, color, lightCoords);
        cursorX += 4.0f * scale;

        submitDigits3D(poseStack, collector, cursorX, y, denStr, scale, color, lightCoords);
    }

    private static float submitDigits3D(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            float startX,
            float y,
            String digits,
            float scale,
            int color,
            int lightCoords
    ) {
        float cursorX = startX;
        for (int i = 0; i != digits.length(); i++) {
            int digit = digits.charAt(i) - '0';
            submitTinySprite3D(poseStack, collector, cursorX, y, 5 * digit, 0, scale, color, lightCoords, 0.018f);
            cursorX += 4.0f * scale;
        }
        return cursorX;
    }

    private static void submitOutlinedPixel3D(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            float px,
            float py,
            float scale,
            int color,
            int lightCoords
    ) {
        int outline = 0xFF000000;
        float zOffset = 0.018f;
        submitColorQuad(poseStack, collector, px - scale, py, scale, scale, outline, lightCoords, zOffset);
        submitColorQuad(poseStack, collector, px + scale, py, scale, scale, outline, lightCoords, zOffset);
        submitColorQuad(poseStack, collector, px, py - scale, scale, scale, outline, lightCoords, zOffset);
        submitColorQuad(poseStack, collector, px, py + scale, scale, scale, outline, lightCoords, zOffset);
        submitColorQuad(poseStack, collector, px, py, scale, scale, color, lightCoords, zOffset + 0.001f);
    }

    private static void submitTinySprite3D(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            float x,
            float y,
            int texX,
            int texY,
            float scale,
            int color,
            int lightCoords,
            float zOffset
    ) {
        float u0 = texX / 256.0f;
        float v0 = texY / 256.0f;
        float u1 = (texX + 3.0f) / 256.0f;
        float v1 = (texY + 5.0f) / 256.0f;
        float w = 3.0f * scale;
        float h = 5.0f * scale;
        int outline = 0xFF000000;
        submitTexturedQuad(poseStack, collector, TINY_NUMBERS_TEX, x - scale, y, w, h, u0, v0, u1, v1, outline, lightCoords, zOffset);
        submitTexturedQuad(poseStack, collector, TINY_NUMBERS_TEX, x + scale, y, w, h, u0, v0, u1, v1, outline, lightCoords, zOffset);
        submitTexturedQuad(poseStack, collector, TINY_NUMBERS_TEX, x, y - scale, w, h, u0, v0, u1, v1, outline, lightCoords, zOffset);
        submitTexturedQuad(poseStack, collector, TINY_NUMBERS_TEX, x, y + scale, w, h, u0, v0, u1, v1, outline, lightCoords, zOffset);
        submitTexturedQuad(poseStack, collector, TINY_NUMBERS_TEX, x, y, w, h, u0, v0, u1, v1, color, lightCoords, zOffset + 0.001f);
    }

    private static void submitColorQuad(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            float x,
            float y,
            float w,
            float h,
            int argb,
            int lightCoords,
            float zOffset
    ) {
        // Sample the solid white top-center pixel of digit '0' at (1, 0) in 256x256 tiny_numbers.png
        submitTexturedQuad(poseStack, collector, TINY_NUMBERS_TEX, x, y, w, h, 1.2f / 256.0f, 0.2f / 256.0f, 1.8f / 256.0f, 0.8f / 256.0f, argb, lightCoords, zOffset);
    }

    private static void submitTexturedQuad(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            Identifier texture,
            float x,
            float y,
            float w,
            float h,
            float u0,
            float v0,
            float u1,
            float v1,
            int argb,
            int lightCoords,
            float zOffset
    ) {
        collector.submitCustomGeometry(poseStack, getXrayTextRenderType(texture), (pose, buffer) -> {
            Matrix4f mat = pose.pose();
            int a = (argb >>> 24) & 0xFF;
            int r = (argb >>> 16) & 0xFF;
            int g = (argb >>> 8) & 0xFF;
            int b = argb & 0xFF;
            buffer.addVertex(mat, x, y + h, zOffset).setColor(r, g, b, a).setUv(u0, v1).setLight(lightCoords);
            buffer.addVertex(mat, x + w, y + h, zOffset).setColor(r, g, b, a).setUv(u1, v1).setLight(lightCoords);
            buffer.addVertex(mat, x + w, y, zOffset).setColor(r, g, b, a).setUv(u1, v0).setLight(lightCoords);
            buffer.addVertex(mat, x, y, zOffset).setColor(r, g, b, a).setUv(u0, v0).setLight(lightCoords);
        });
    }

    private static int resolveBarRgb(LivingEntity living, float hpPct, OverlaysConfig cfg) {
        if (!cfg.entityHealthHostilityColors) {
            if (hpPct - 0.55f == Math.abs(hpPct - 0.55f) && hpPct != 0.55f) return 0x3EC954;
            if (hpPct - 0.25f == Math.abs(hpPct - 0.25f) && hpPct != 0.25f) return 0xF2B029;
            return 0xE03834;
        }
        int hostility = RenderUtils.getEntityHostility(living);
        if (hostility == 2) return cfg.entityHealthHostileColor;
        if (hostility == 1) return cfg.entityHealthNeutralColor;
        return cfg.entityHealthFriendlyColor;
    }
}