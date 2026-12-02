package com.lockjinns.overlays.client.render;

import com.lockjinns.overlays.client.config.LightOverlayMode;
import com.lockjinns.overlays.client.config.OverlaysConfig;
import com.lockjinns.overlays.client.config.SafeBlocksMode;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class LightLevelRenderer {

    private static final Identifier TINY_NUMBERS_TEX = Identifier.fromNamespaceAndPath("lock-core", "textures/gui/font/tiny_numbers.png");
    private static final int FULL_BRIGHT = LightCoordsUtil.pack(15, 15);
    private static final int MAX_SECTIONS_PER_FRAME = 6;
    private static final long SECTION_TTL_MS = 2000L;
    private static final Long2ObjectOpenHashMap<CachedSection> SECTION_CACHE = new Long2ObjectOpenHashMap<>();
    private static final LongArrayFIFOQueue SCAN_QUEUE = new LongArrayFIFOQueue();
    private static final LongOpenHashSet QUEUED_KEYS = new LongOpenHashSet();
    private static ClientLevel lastLevel = null;
    private static SafeBlocksMode lastSafeMode = null;
    private static BlockPos lastOrigin = null;

    public static void clearCache() {
        SECTION_CACHE.clear();
        SCAN_QUEUE.clear();
        QUEUED_KEYS.clear();
        lastOrigin = null;
    }

    public static void invalidateAt(BlockPos pos) {
        if (pos == null || SECTION_CACHE.isEmpty()) return;
        int baseSx = SectionPos.blockToSectionCoord(pos.getX());
        int baseSy = SectionPos.blockToSectionCoord(pos.getY());
        int baseSz = SectionPos.blockToSectionCoord(pos.getZ());
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    long key = SectionPos.asLong(baseSx + dx, baseSy + dy, baseSz + dz);
                    SECTION_CACHE.remove(key);
                    if (QUEUED_KEYS.add(key)) {
                        SCAN_QUEUE.enqueueFirst(key);
                    }
                }
            }
        }
        lastOrigin = null;
    }

    public static void render(LevelRenderContext context) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null) return;

        OverlaysConfig cfg = OverlaysConfig.INSTANCE;
        boolean active = cfg.lightOverlayEnabled
                || (cfg.lightOverlayAutoOnLightSource && isHoldingLightSource(player));

        if (!active) {
            if (!SECTION_CACHE.isEmpty()) {
                clearCache();
            }
            return;
        }

        SafeBlocksMode safeMode = cfg.lightOverlaySafeMode != null ? cfg.lightOverlaySafeMode : SafeBlocksMode.OFF;
        if (level != lastLevel || lastSafeMode != safeMode) {
            clearCache();
            lastLevel = level;
            lastSafeMode = safeMode;
        }

        BlockPos origin = player.blockPosition();
        int maxRenderBlocks = (mc.options != null) ? Math.max(24, mc.options.getEffectiveRenderDistance() * 16) : 192;
        int range = Mth.clamp(cfg.lightOverlayRange, 24, maxRenderBlocks);
        int rangeSq = range * range;
        long now = System.currentTimeMillis();

        int minSecX = SectionPos.blockToSectionCoord(origin.getX() - range);
        int maxSecX = SectionPos.blockToSectionCoord(origin.getX() + range);
        int minSecZ = SectionPos.blockToSectionCoord(origin.getZ() - range);
        int maxSecZ = SectionPos.blockToSectionCoord(origin.getZ() + range);
        int minSecY = Math.max(level.getMinSectionY(), SectionPos.blockToSectionCoord(origin.getY() - range));
        int maxSecY = Math.min(level.getMaxSectionY(), SectionPos.blockToSectionCoord(origin.getY() + range));

        int pSecX = SectionPos.blockToSectionCoord(origin.getX());
        int pSecY = SectionPos.blockToSectionCoord(origin.getY());
        int pSecZ = SectionPos.blockToSectionCoord(origin.getZ());

        // Always keep the 3x3x3 sections around the player fresh even when standing still
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = -1; dy <= 1; dy++) {
                    int sx = pSecX + dx;
                    int sy = pSecY + dy;
                    int sz = pSecZ + dz;
                    if (sy < minSecY || sy > maxSecY) continue;
                    long key = SectionPos.asLong(sx, sy, sz);
                    CachedSection existing = SECTION_CACHE.get(key);
                    if (existing == null || (now - existing.scannedAtMs()) > 120L) {
                        SECTION_CACHE.put(key, new CachedSection(scanSection(level, sx, sy, sz, safeMode), now));
                    }
                }
            }
        }

        if (lastOrigin == null || !lastOrigin.equals(origin) || SCAN_QUEUE.isEmpty()) {
            lastOrigin = origin;

            for (int sx = minSecX; sx <= maxSecX; sx++) {
                for (int sz = minSecZ; sz <= maxSecZ; sz++) {
                    for (int sy = minSecY; sy <= maxSecY; sy++) {
                        long key = SectionPos.asLong(sx, sy, sz);
                        CachedSection existing = SECTION_CACHE.get(key);
                        if (existing == null || (now - existing.scannedAtMs()) > SECTION_TTL_MS) {
                            if (QUEUED_KEYS.add(key)) {
                                SCAN_QUEUE.enqueue(key);
                            }
                        }
                    }
                }
            }
        }

        int budget = MAX_SECTIONS_PER_FRAME;
        while (budget > 0 && !SCAN_QUEUE.isEmpty()) {
            long key = SCAN_QUEUE.dequeueLong();
            QUEUED_KEYS.remove(key);
            int sx = SectionPos.x(key);
            int sy = SectionPos.y(key);
            int sz = SectionPos.z(key);
            if (sx < minSecX || sx > maxSecX || sz < minSecZ || sz > maxSecZ || sy < minSecY || sy > maxSecY) {
                continue;
            }
            SECTION_CACHE.put(key, new CachedSection(scanSection(level, sx, sy, sz, safeMode), now));
            budget--;
        }

        Vec3 camPos = context.levelState().cameraRenderState.pos;
        Vec3 lookVec = player.getViewVector(1.0f);
        PoseStack poseStack = context.poseStack();
        SubmitNodeCollector collector = context.submitNodeCollector();
        LightOverlayMode mode = cfg.lightOverlayMode != null ? cfg.lightOverlayMode : LightOverlayMode.NUMBERS;
        float opacityRatio = Mth.clamp(cfg.lightOverlayOpacity, 20, 100) / 100.0f;
        float numberScale = Mth.clamp(cfg.lightOverlayNumberScale, 50, 200) / 100.0f;

        poseStack.pushPose();
        poseStack.translate(-camPos.x, -camPos.y, -camPos.z);

        collector.submitCustomGeometry(poseStack, RenderTypes.text(TINY_NUMBERS_TEX), (pose, buffer) -> {
            Matrix4f mat = pose.pose();
            for (int sx = minSecX; sx <= maxSecX; sx++) {
                double secCenterX = (sx << 4) + 8.0;
                double dcx = secCenterX - camPos.x;
                for (int sz = minSecZ; sz <= maxSecZ; sz++) {
                    double secCenterZ = (sz << 4) + 8.0;
                    double dcz = secCenterZ - camPos.z;
                    double horizDistSq = dcx * dcx + dcz * dcz;
                    if (horizDistSq > (range + 16.0) * (range + 16.0)) continue;

                    if (horizDistSq > 576.0) {
                        double dot = dcx * lookVec.x + dcz * lookVec.z;
                        if (dot < -14.0 * Math.sqrt(horizDistSq) * 0.05) {
                            continue;
                        }
                    }

                    for (int sy = minSecY; sy <= maxSecY; sy++) {
                        CachedSection cached = SECTION_CACHE.get(SectionPos.asLong(sx, sy, sz));
                        if (cached == null || cached.spots().isEmpty()) continue;

                        List<LightSpot> spots = cached.spots();
                        for (int i = 0; i < spots.size(); i++) {
                            LightSpot spot = spots.get(i);
                            int dx = spot.x() - origin.getX();
                            int dy = (int) spot.y() - origin.getY();
                            int dz = spot.z() - origin.getZ();
                            if (dx * dx + dy * dy + dz * dz > rangeSq) continue;

                            int rgb = resolveSpotRgb(spot.blockLight(), spot.skyLight(), spot.spawnable());
                            if (mode == LightOverlayMode.NUMBERS) {
                                drawGroundTinyNumber(mat, buffer, spot.x(), spot.y(), spot.z(), spot.blockLight(), rgb, opacityRatio, numberScale);
                            } else if (mode == LightOverlayMode.CROSSES) {
                                drawGroundCross(mat, buffer, spot.x(), spot.y(), spot.z(), rgb, opacityRatio);
                            } else {
                                drawGroundCarpet(mat, buffer, spot.x(), spot.y(), spot.z(), rgb, opacityRatio);
                            }
                        }
                    }
                }
            }
        });

        poseStack.popPose();
    }

    private static List scanSection(ClientLevel level, int secX, int secY, int secZ, SafeBlocksMode safeMode) {
        LevelChunk chunk = (LevelChunk) level.getChunk(secX, secZ, ChunkStatus.FULL, false);
        if (chunk == null) return Collections.emptyList();
        int sectionIndex = level.getSectionIndexFromSectionY(secY);
        LevelChunkSection[] sections = chunk.getSections();
        if (sectionIndex < 0 || sectionIndex >= sections.length) return Collections.emptyList();
        LevelChunkSection section = sections[sectionIndex];
        if (section == null || section.hasOnlyAir()) {
            return Collections.emptyList();
        }
        int baseX = secX << 4;
        int baseY = secY << 4;
        int baseZ = secZ << 4;
        List result = null;
        BlockPos.MutableBlockPos floorPos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos spawnPos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos abovePos = new BlockPos.MutableBlockPos();
        for (int ly = 0; ly < 16; ly++) {
            int worldY = baseY + ly;
            if (worldY >= level.getMaxY() - 2) break;
            for (int lz = 0; lz < 16; lz++) {
                int worldZ = baseZ + lz;
                for (int lx = 0; lx < 16; lx++) {
                    BlockState floorState = section.getBlockState(lx, ly, lz);
                    if (floorState.isAir() || !floorState.getFluidState().isEmpty()) {
                        continue;
                    }
                    int worldX = baseX + lx;
                    floorPos.set(worldX, worldY, worldZ);
                    spawnPos.set(worldX, worldY + 1, worldZ);
                    abovePos.set(worldX, worldY + 2, worldZ);
                    BlockState spawnState = (ly + 1 < 16)
                            ? section.getBlockState(lx, ly + 1, lz)
                            : level.getBlockState(spawnPos);
                    BlockState aboveState = (ly + 2 < 16)
                            ? section.getBlockState(lx, ly + 2, lz)
                            : level.getBlockState(abovePos);
                    boolean spawnable = canMobSpawnAt(level, floorPos, floorState, spawnPos, spawnState, abovePos, aboveState);
                    if (!spawnable) {
                        if (safeMode != SafeBlocksMode.ALL_SAFE) {
                            continue;
                        }
                        if (floorState.is(Blocks.BARRIER) || !isExposedSurface(level, floorPos, floorState, spawnPos, spawnState)) {
                            continue;
                        }
                    }
                    int blockLight = level.getBrightness(LightLayer.BLOCK, spawnPos);
                    if (spawnable && blockLight > 0 && safeMode == SafeBlocksMode.OFF) {
                        continue;
                    }
                    int skyLight = level.getBrightness(LightLayer.SKY, spawnPos);
                    float renderY = computeSurfaceY(level, floorPos, floorState, spawnPos, spawnState);
                    if (result == null) {
                        result = new ArrayList<>(32);
                    }
                    result.add(new LightSpot(worldX, renderY, worldZ, (byte) blockLight, (byte) skyLight, spawnable));
                }
            }
        }
        return result != null ? result : Collections.emptyList();
    }

    private static boolean canMobSpawnAt(
            ClientLevel level,
            BlockPos floorPos, BlockState floorState,
            BlockPos spawnPos, BlockState spawnState,
            BlockPos abovePos, BlockState aboveState
    ) {
        if (floorState.is(Blocks.BEDROCK)
                || floorState.is(Blocks.BARRIER)
                || floorState.is(Blocks.SPAWNER)
                || floorState.is(Blocks.TRIAL_SPAWNER)
                || floorState.is(BlockTags.ICE)
                || floorState.is(BlockTags.LEAVES)
                || floorState.is(BlockTags.IMPERMEABLE)) {
            return false;
        }
        if (!floorState.isFaceSturdy(level, floorPos, Direction.UP)) {
            return false;
        }
        if (!isPassableSpawnSpace(level, spawnPos, spawnState, true)) {
            return false;
        }
        return isPassableSpawnSpace(level, abovePos, aboveState, false);
    }

    private static boolean isExposedSurface(
            ClientLevel level,
            BlockPos floorPos, BlockState floorState,
            BlockPos spawnPos, BlockState spawnState
    ) {
        return !spawnState.isFaceSturdy(level, spawnPos, Direction.DOWN);
    }

    private static float computeSurfaceY(
            ClientLevel level,
            BlockPos floorPos, BlockState floorState,
            BlockPos spawnPos, BlockState spawnState
    ) {
        double maxFloorY = floorState.getCollisionShape(level, floorPos).max(Direction.Axis.Y);
        float y = floorPos.getY() + (float) (maxFloorY > 0.0 ? maxFloorY : 1.0) + 0.008f;
        if (!spawnState.isAir()) {
            double maxSpawnY = spawnState.getCollisionShape(level, spawnPos).max(Direction.Axis.Y);
            if (maxSpawnY > 0.0 && maxSpawnY < 0.5) {
                y = spawnPos.getY() + (float) maxSpawnY + 0.008f;
            }
        }
        return y;
    }

    private static boolean isPassableSpawnSpace(ClientLevel level, BlockPos pos, BlockState state, boolean feetSpace) {
        if (state.isAir()) return true;
        if (!state.getFluidState().isEmpty()) return false;
        if (feetSpace) {
            if (state.is(Blocks.COBWEB)
                    || state.is(Blocks.POWDER_SNOW)
                    || state.is(Blocks.SWEET_BERRY_BUSH)
                    || state.is(Blocks.WITHER_ROSE)
                    || state.is(Blocks.SCAFFOLDING)
                    || state.is(BlockTags.RAILS)
                    || state.is(BlockTags.BUTTONS)
                    || state.is(BlockTags.PRESSURE_PLATES)
                    || state.is(BlockTags.WOOL_CARPETS)
                    || state.getBlock() instanceof CarpetBlock) {
                return false;
            }
            if (state.getBlock() instanceof SnowLayerBlock && state.getValue(SnowLayerBlock.LAYERS) > 1) {
                return false;
            }
        }
        return state.getCollisionShape(level, pos).isEmpty();
    }

    private static boolean isHoldingLightSource(LocalPlayer player) {
        return isLightSourceStack(player.getMainHandItem()) || isLightSourceStack(player.getOffhandItem());
    }

    private static boolean isLightSourceStack(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (stack.getItem() instanceof BlockItem blockItem) {
            return blockItem.getBlock().defaultBlockState().getLightEmission() > 0;
        }
        return false;
    }

    private static int resolveSpotRgb(int blockLight, int skyLight, boolean spawnable) {
        if (!spawnable || blockLight > 0) {
            return 0x38E54D; // Green: Safe from hostile spawns
        }
        if (skyLight > 0) {
            return 0xFF8C1A; // Orange: Spawns at night or during thunderstorms
        }
        return 0xFF3838; // Red: Spawns anytime (total darkness)
    }

    private static void drawGroundTinyNumber(Matrix4f mat, VertexConsumer buffer, int bx, float yf, int bz, int lightLevel, int rgb, float opacityRatio, float scale) {
        int clamped = Mth.clamp(lightLevel, 0, 15);
        int fgAlpha = Math.max(20, Math.round(255.0f * opacityRatio));
        int argb = (fgAlpha << 24) | (rgb & 0x00FFFFFF);

        // 150% larger base size (0.15 * 1.5 = 0.225, 0.25 * 1.5 = 0.375) as the default 100% scale
        float digitW = 0.225f * scale;
        float digitH = 0.375f * scale;

        if (clamped < 10) {
            float x0 = bx + 0.5f - (digitW / 2.0f);
            float z0 = bz + 0.5f - (digitH / 2.0f);
            drawTinyDigit(mat, buffer, x0, yf, z0, digitW, digitH, clamped, argb);
        } else {
            int tens = clamped / 10;
            int ones = clamped % 10;
            float gap = 0.0675f * scale;
            float totalW = digitW * 2.0f + gap;
            float x0 = bx + 0.5f - (totalW / 2.0f);
            float x1 = x0 + digitW + gap;
            float z0 = bz + 0.5f - (digitH / 2.0f);

            drawTinyDigit(mat, buffer, x0, yf, z0, digitW, digitH, tens, argb);
            drawTinyDigit(mat, buffer, x1, yf, z0, digitW, digitH, ones, argb);
        }
    }

    private static void drawTinyDigit(Matrix4f mat, VertexConsumer buffer, float x, float y, float z, float w, float h, int digit, int argb) {
        int texX = 5 * digit;
        float u0 = texX / 256.0f;
        float v0 = 0.0f;
        float u1 = (texX + 3.0f) / 256.0f;
        float v1 = 5.0f / 256.0f;
        emitFlatQuad(mat, buffer, x, y, z, x + w, z + h, u0, v0, u1, v1, argb);
    }

    private static void drawGroundCross(Matrix4f mat, VertexConsumer buffer, int bx, float yf, int bz, int rgb, float opacityRatio) {
        float min = 0.16f;
        float max = 0.84f;
        float halfThick = 0.022f;
        float u0 = 1.2f / 256.0f;
        float v0 = 0.2f / 256.0f;
        float u1 = 1.8f / 256.0f;
        float v1 = 0.8f / 256.0f;
        int a = Math.max(20, Math.round(255.0f * opacityRatio));
        int r = (rgb >>> 16) & 0xFF;
        int g = (rgb >>> 8) & 0xFF;
        int b = rgb & 0xFF;
        emitDiagonalStrip(mat, buffer, bx + min, bz + min, bx + max, bz + max, yf, halfThick, u0, v0, u1, v1, r, g, b, a);
        emitDiagonalStrip(mat, buffer, bx + max, bz + min, bx + min, bz + max, yf, halfThick, u0, v0, u1, v1, r, g, b, a);
    }

    private static void emitDiagonalStrip(
            Matrix4f mat, VertexConsumer buffer,
            float x1, float z1, float x2, float z2,
            float y, float halfThick,
            float u0, float v0, float u1, float v1,
            int r, int g, int b, int a
    ) {
        float dx = x2 - x1;
        float dz = z2 - z1;
        float len = Mth.sqrt(dx * dx + dz * dz);
        if (len < 0.0001f) return;
        float px = (-dz / len) * halfThick;
        float pz = (dx / len) * halfThick;
        buffer.addVertex(mat, x1 - px, y, z1 - pz).setColor(r, g, b, a).setUv(u0, v0).setLight(FULL_BRIGHT);
        buffer.addVertex(mat, x1 + px, y, z1 + pz).setColor(r, g, b, a).setUv(u1, v0).setLight(FULL_BRIGHT);
        buffer.addVertex(mat, x2 + px, y, z2 + pz).setColor(r, g, b, a).setUv(u1, v1).setLight(FULL_BRIGHT);
        buffer.addVertex(mat, x2 - px, y, z2 - pz).setColor(r, g, b, a).setUv(u0, v1).setLight(FULL_BRIGHT);
    }

    private static void drawGroundCarpet(Matrix4f mat, VertexConsumer buffer, int bx, float yf, int bz, int rgb, float opacityRatio) {
        float u0 = 1.2f / 256.0f;
        float v0 = 0.2f / 256.0f;
        float u1 = 1.8f / 256.0f;
        float v1 = 0.8f / 256.0f;
        int fillAlpha = Math.max(12, Math.round(115.0f * opacityRatio));
        int fillColor = (fillAlpha << 24) | (rgb & 0x00FFFFFF);
        float inset = 0.06f;
        emitFlatQuad(mat, buffer, bx + inset, yf, bz + inset, bx + 1.0f - inset, bz + 1.0f - inset, u0, v0, u1, v1, fillColor);
    }

    private static void emitFlatQuad(
            Matrix4f mat, VertexConsumer buffer,
            float x0, float y, float z0, float x1, float z1,
            float u0, float v0, float u1, float v1,
            int argb
    ) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        buffer.addVertex(mat, x0, y, z0).setColor(r, g, b, a).setUv(u0, v0).setLight(FULL_BRIGHT);
        buffer.addVertex(mat, x0, y, z1).setColor(r, g, b, a).setUv(u0, v1).setLight(FULL_BRIGHT);
        buffer.addVertex(mat, x1, y, z1).setColor(r, g, b, a).setUv(u1, v1).setLight(FULL_BRIGHT);
        buffer.addVertex(mat, x1, y, z0).setColor(r, g, b, a).setUv(u1, v0).setLight(FULL_BRIGHT);
    }

    private record LightSpot(int x, float y, int z, byte blockLight, byte skyLight, boolean spawnable) {
    }

    private record CachedSection(List<LightSpot> spots, long scannedAtMs) {
    }
}