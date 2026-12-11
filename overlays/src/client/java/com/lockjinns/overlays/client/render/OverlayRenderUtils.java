package com.lockjinns.overlays.client.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

public final class OverlayRenderUtils {
    private OverlayRenderUtils() {
    }

    public static @Nullable WorldOverlayContext resolveFirstPersonContext(net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext context, boolean enabled) {
        if (!enabled) {
            return null;
        }
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        net.minecraft.client.player.LocalPlayer player = mc.player;
        net.minecraft.world.level.Level level = mc.level;
        if (player == null || level == null) {
            return null;
        }
        float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        Vec3 camPos = context.levelState().cameraRenderState.pos;
        if (shouldHideInThirdPerson(mc, player, camPos, partialTick)) {
            return null;
        }
        return new WorldOverlayContext(mc, player, level, partialTick, camPos);
    }

    public static boolean shouldHideInThirdPerson(net.minecraft.client.Minecraft mc, net.minecraft.client.player.LocalPlayer player, Vec3 camPos, float partialTick) {
        return !mc.options.getCameraType().isFirstPerson() && !isFreecam(mc, player, camPos, partialTick);
    }

    public static boolean isFreecam(net.minecraft.client.Minecraft mc, net.minecraft.client.player.LocalPlayer player, Vec3 camPos, float partialTick) {
        Vec3 eyePos = player.getEyePosition(partialTick);
        boolean cameraTypeFirstPerson = mc.options.getCameraType().isFirstPerson();
        return (mc.getCameraEntity() != null && mc.getCameraEntity() != player)
                || (cameraTypeFirstPerson && camPos.distanceToSqr(eyePos) > 0.25);
    }

    public static void emitBoxOutline(VertexConsumer buffer, Matrix4f mat, AABB b, float r, float g, float bCol, float a, float width) {
        Vec3[] bottom = {
                new Vec3(b.minX, b.minY, b.minZ),
                new Vec3(b.maxX, b.minY, b.minZ),
                new Vec3(b.maxX, b.minY, b.maxZ),
                new Vec3(b.minX, b.minY, b.maxZ)
        };
        Vec3[] top = {
                new Vec3(b.minX, b.maxY, b.minZ),
                new Vec3(b.maxX, b.maxY, b.minZ),
                new Vec3(b.maxX, b.maxY, b.maxZ),
                new Vec3(b.minX, b.maxY, b.maxZ)
        };
        for (int i = 0; i < 4; i++) {
            int next = (i + 1) & 3;
            emitLine(buffer, mat, bottom[i], bottom[next], r, g, bCol, a, width);
            emitLine(buffer, mat, top[i], top[next], r, g, bCol, a, width);
            emitLine(buffer, mat, bottom[i], top[i], r, g, bCol, a, width);
        }
    }

    public static Vec3[] getBlockFaceCorners(BlockPos pos, Direction face, Vec3 camPos, double inflate) {
        AABB b = new AABB(pos).inflate(inflate).move(-camPos.x, -camPos.y, -camPos.z);
        return switch (face) {
            case DOWN ->
                    new Vec3[]{new Vec3(b.minX, b.minY, b.minZ), new Vec3(b.maxX, b.minY, b.minZ), new Vec3(b.maxX, b.minY, b.maxZ), new Vec3(b.minX, b.minY, b.maxZ)};
            case UP ->
                    new Vec3[]{new Vec3(b.minX, b.maxY, b.maxZ), new Vec3(b.maxX, b.maxY, b.maxZ), new Vec3(b.maxX, b.maxY, b.minZ), new Vec3(b.minX, b.maxY, b.minZ)};
            case NORTH ->
                    new Vec3[]{new Vec3(b.maxX, b.minY, b.minZ), new Vec3(b.minX, b.minY, b.minZ), new Vec3(b.minX, b.maxY, b.minZ), new Vec3(b.maxX, b.maxY, b.minZ)};
            case SOUTH ->
                    new Vec3[]{new Vec3(b.minX, b.minY, b.maxZ), new Vec3(b.maxX, b.minY, b.maxZ), new Vec3(b.maxX, b.maxY, b.maxZ), new Vec3(b.minX, b.maxY, b.maxZ)};
            case WEST ->
                    new Vec3[]{new Vec3(b.minX, b.minY, b.minZ), new Vec3(b.minX, b.minY, b.maxZ), new Vec3(b.minX, b.maxY, b.maxZ), new Vec3(b.minX, b.maxY, b.minZ)};
            case EAST ->
                    new Vec3[]{new Vec3(b.maxX, b.minY, b.maxZ), new Vec3(b.maxX, b.minY, b.minZ), new Vec3(b.maxX, b.maxY, b.minZ), new Vec3(b.maxX, b.maxY, b.maxZ)};
        };
    }

    public static void emitQuad(VertexConsumer buffer, Matrix4f mat, Vec3[] corners, float r, float g, float b, float a) {
        for (Vec3 v : corners) {
            buffer.addVertex(mat, (float) v.x, (float) v.y, (float) v.z).setColor(r, g, b, a);
        }
    }

    public static void emitFilledBlockFace(VertexConsumer buffer, Matrix4f mat, BlockPos pos, Direction face, Vec3 camPos, float r, float g, float b, float a) {
        emitQuad(buffer, mat, getBlockFaceCorners(pos, face, camPos, 0.004), r, g, b, a);
    }

    public static void emitBlockFaceOutline(VertexConsumer buffer, Matrix4f mat, BlockPos pos, Direction face, Vec3 camPos, float r, float g, float b, float a, float width) {
        Vec3[] c = getBlockFaceCorners(pos, face, camPos, 0.005);
        for (int i = 0; i < 4; i++) {
            emitLine(buffer, mat, c[i], c[(i + 1) & 3], r, g, b, a, width);
        }
    }

    public static void emitFilledBox(VertexConsumer buffer, Matrix4f mat, AABB b, float r, float g, float bCol, float a) {
        Vec3 p000 = new Vec3(b.minX, b.minY, b.minZ);
        Vec3 p100 = new Vec3(b.maxX, b.minY, b.minZ);
        Vec3 p101 = new Vec3(b.maxX, b.minY, b.maxZ);
        Vec3 p001 = new Vec3(b.minX, b.minY, b.maxZ);
        Vec3 p010 = new Vec3(b.minX, b.maxY, b.minZ);
        Vec3 p110 = new Vec3(b.maxX, b.maxY, b.minZ);
        Vec3 p111 = new Vec3(b.maxX, b.maxY, b.maxZ);
        Vec3 p011 = new Vec3(b.minX, b.maxY, b.maxZ);

        Vec3[][] quads = {
                {p000, p100, p101, p001},
                {p011, p111, p110, p010},
                {p100, p000, p010, p110},
                {p001, p101, p111, p011},
                {p000, p001, p011, p010},
                {p101, p100, p110, p111}
        };
        for (Vec3[] q : quads) {
            emitQuad(buffer, mat, q, r, g, bCol, a);
        }
    }

    public static void emitImpactSurfaceSquare(VertexConsumer buffer, Matrix4f mat, Vec3 hit, @Nullable Direction face, float r, float g, float b, float a, float width) {
        double s = 0.08;
        Vec3[] c;
        if (face == null || face.getAxis() == Direction.Axis.Y) {
            double y = hit.y + (face == Direction.DOWN ? -0.006 : 0.006);
            c = new Vec3[]{
                    new Vec3(hit.x - s, y, hit.z - s),
                    new Vec3(hit.x + s, y, hit.z - s),
                    new Vec3(hit.x + s, y, hit.z + s),
                    new Vec3(hit.x - s, y, hit.z + s)
            };
        } else if (face.getAxis() == Direction.Axis.Z) {
            double z = hit.z + (face == Direction.NORTH ? -0.006 : 0.006);
            c = new Vec3[]{
                    new Vec3(hit.x - s, hit.y - s, z),
                    new Vec3(hit.x + s, hit.y - s, z),
                    new Vec3(hit.x + s, hit.y + s, z),
                    new Vec3(hit.x - s, hit.y + s, z)
            };
        } else {
            double x = hit.x + (face == Direction.WEST ? -0.006 : 0.006);
            c = new Vec3[]{
                    new Vec3(x, hit.y - s, hit.z - s),
                    new Vec3(x, hit.y - s, hit.z + s),
                    new Vec3(x, hit.y + s, hit.z + s),
                    new Vec3(x, hit.y + s, hit.z - s)
            };
        }
        for (int i = 0; i < 4; i++) {
            emitLine(buffer, mat, c[i], c[(i + 1) & 3], r, g, b, a, width);
        }
    }

    public static void emitLine(VertexConsumer buffer, Matrix4f mat, Vec3 p0, Vec3 p1, float r, float g, float b, float a, float width) {
        float dx = (float) (p1.x - p0.x);
        float dy = (float) (p1.y - p0.y);
        float dz = (float) (p1.z - p0.z);
        float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
        float nx = len > 1.0E-5f ? dx / len : 0.0f;
        float ny = len > 1.0E-5f ? dy / len : 0.0f;
        float nz = len > 1.0E-5f ? dz / len : 0.0f;
        buffer.addVertex(mat, (float) p0.x, (float) p0.y, (float) p0.z)
                .setColor(r, g, b, a)
                .setNormal(nx, ny, nz)
                .setLineWidth(width);
        buffer.addVertex(mat, (float) p1.x, (float) p1.y, (float) p1.z)
                .setColor(r, g, b, a)
                .setNormal(nx, ny, nz)
                .setLineWidth(width);
    }

    public record WorldOverlayContext(
            net.minecraft.client.Minecraft mc,
            net.minecraft.client.player.LocalPlayer player,
            net.minecraft.world.level.Level level,
            float partialTick,
            Vec3 camPos
    ) {
    }
}
