package com.lockjinns.overlays.client.render;

import com.lockjinns.overlays.client.config.OverlaysConfig;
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
import net.minecraft.core.FrontAndTop;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class RedstoneOverlayRenderer {

    private static final int FULL_BRIGHT = LightCoordsUtil.pack(15, 15);
    private static final int MAX_SECTIONS_PER_FRAME = 6;
    private static final long SECTION_TTL_MS = 1000L;
    private static final float EPS = 0.0025f;

    private static final Map<String, Identifier> TEX_ID_CACHE = new ConcurrentHashMap<>();
    private static final Map<Identifier, Boolean> TEX_EXISTS_CACHE = new ConcurrentHashMap<>();

    private static final Set<Item> REDSTONE_ITEMS = Set.of(
            Items.REDSTONE,
            Items.REDSTONE_TORCH,
            Items.REDSTONE_BLOCK,
            Items.REPEATER,
            Items.COMPARATOR,
            Items.OBSERVER,
            Items.PISTON,
            Items.STICKY_PISTON,
            Items.HOPPER,
            Items.DROPPER,
            Items.DISPENSER,
            Items.TARGET,
            Items.LEVER,
            Items.REDSTONE_LAMP,
            Items.DAYLIGHT_DETECTOR,
            Items.SCULK_SENSOR,
            Items.CALIBRATED_SCULK_SENSOR,
            Items.STRING,
            Items.SLIME_BLOCK,
            Items.HONEY_BLOCK,
            Items.CRAFTER,
            Items.COMPOSTER,
            Items.CAULDRON,
            Items.LECTERN,
            Items.JUKEBOX,
            Items.RESPAWN_ANCHOR,
            Items.BEEHIVE,
            Items.BEE_NEST,
            Items.NOTE_BLOCK,
            Items.DETECTOR_RAIL,
            Items.HEAVY_WEIGHTED_PRESSURE_PLATE,
            Items.LIGHT_WEIGHTED_PRESSURE_PLATE
    );
    private static final Long2ObjectOpenHashMap<CachedSection> SECTION_CACHE = new Long2ObjectOpenHashMap<>();
    private static final LongArrayFIFOQueue SCAN_QUEUE = new LongArrayFIFOQueue();
    private static final LongOpenHashSet QUEUED_KEYS = new LongOpenHashSet();
    private static final Map<Identifier, net.minecraft.client.renderer.texture.TextureAtlasSprite> SPRITE_CACHE = new ConcurrentHashMap<>();
    private static ClientLevel lastLevel = null;
    private static BlockPos lastOrigin = null;

    public static void clearCache() {
        SECTION_CACHE.clear();
        SCAN_QUEUE.clear();
        QUEUED_KEYS.clear();
        SPRITE_CACHE.clear();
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

    private static Identifier tex(String relativePath) {
        return TEX_ID_CACHE.computeIfAbsent(relativePath,
                p -> Identifier.fromNamespaceAndPath("lock-overlays", "textures/block/" + p + ".png"));
    }

    private static boolean hasTex(Minecraft mc, Identifier id) {
        return TEX_EXISTS_CACHE.computeIfAbsent(id, key -> mc.getResourceManager().getResource(key).isPresent());
    }

    private static net.minecraft.client.renderer.texture.TextureAtlasSprite getAtlasSprite(Minecraft mc, Identifier texId) {
        if (texId == null) return null;
        return SPRITE_CACHE.computeIfAbsent(texId, id -> {
            String path = id.getPath();
            if (!path.startsWith("textures/") || !path.endsWith(".png")) return null;
            String spritePath = path.substring("textures/".length(), path.length() - ".png".length());
            Identifier spriteId = Identifier.fromNamespaceAndPath(id.getNamespace(), spritePath);
            var sprite = mc.getAtlasManager()
                    .getAtlasOrThrow(net.minecraft.data.AtlasIds.BLOCKS)
                    .getSprite(spriteId);
            return sprite.contents().name().getPath().equals("missingno") ? null : sprite;
        });
    }

    public static void render(LevelRenderContext context) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null) return;

        OverlaysConfig cfg = OverlaysConfig.INSTANCE;
        boolean active = cfg.redstoneOverlayEnabled
                || (cfg.redstoneOverlayAutoOnRedstoneItem && isHoldingRedstoneItem(player));

        if (!active) {
            if (!SECTION_CACHE.isEmpty()) {
                clearCache();
            }
            return;
        }

        if (level != lastLevel) {
            clearCache();
            lastLevel = level;
        }

        BlockPos origin = player.blockPosition();
        int range = Mth.clamp(cfg.redstoneOverlayRange, 8, 96);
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

        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = -1; dy <= 1; dy++) {
                    int sx = pSecX + dx;
                    int sy = pSecY + dy;
                    int sz = pSecZ + dz;
                    if (sy < minSecY || sy > maxSecY) continue;
                    long key = SectionPos.asLong(sx, sy, sz);
                    CachedSection existing = SECTION_CACHE.get(key);
                    if (existing == null || (now - existing.scannedAtMs()) > 100L) {
                        SECTION_CACHE.put(key, new CachedSection(scanSection(mc, level, sx, sy, sz), now));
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
            SECTION_CACHE.put(key, new CachedSection(scanSection(mc, level, sx, sy, sz), now));
            budget--;
        }
        Map<Identifier, List<FaceQuad>> batches = new HashMap<>();
        for (int sx = minSecX; sx <= maxSecX; sx++) {
            for (int sz = minSecZ; sz <= maxSecZ; sz++) {
                for (int sy = minSecY; sy <= maxSecY; sy++) {
                    CachedSection cached = SECTION_CACHE.get(SectionPos.asLong(sx, sy, sz));
                    if (cached == null || cached.quads().isEmpty()) continue;
                    List<FaceQuad> quads = cached.quads();
                    for (FaceQuad q : quads) {
                        int dx = q.bx() - origin.getX();
                        int dy = q.by() - origin.getY();
                        int dz = q.bz() - origin.getZ();
                        if (dx * dx + dy * dy + dz * dz > rangeSq) continue;
                        batches.computeIfAbsent(q.texture(), _ -> new ArrayList<>()).add(q);
                    }
                }
            }
        }
        if (batches.isEmpty()) return;
        Vec3 camPos = context.levelState().cameraRenderState.pos;
        PoseStack poseStack = context.poseStack();
        SubmitNodeCollector collector = context.submitNodeCollector();
        int alpha = Math.max(25, Math.round(255.0f * (Mth.clamp(cfg.redstoneOverlayOpacity, 20, 100) / 100.0f)));
        poseStack.pushPose();
        poseStack.translate(-camPos.x, -camPos.y, -camPos.z);
        for (Map.Entry<Identifier, List<FaceQuad>> entry : batches.entrySet()) {
            Identifier texture = entry.getKey();
            List<FaceQuad> list = entry.getValue();
            collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(texture), (pose, buffer) -> {
                Matrix4f mat = pose.pose();
                for (FaceQuad faceQuad : list) {
                    emitTexturedFaceQuad(mat, buffer, faceQuad, alpha, camPos);
                }
            });
        }
        poseStack.popPose();
    }

    private static List<FaceQuad> scanSection(Minecraft mc, ClientLevel level, int secX, int secY, int secZ) {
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
        List<FaceQuad> result = null;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int ly = 0; ly < 16; ly++) {
            int worldY = baseY + ly;
            if (worldY >= level.getMaxY() - 1) break;
            for (int lz = 0; lz < 16; lz++) {
                int worldZ = baseZ + lz;
                for (int lx = 0; lx < 16; lx++) {
                    BlockState state = section.getBlockState(lx, ly, lz);
                    if (state.isAir()) continue;
                    int worldX = baseX + lx;
                    pos.set(worldX, worldY, worldZ);
                    if (result == null) {
                        result = new ArrayList<>(32);
                    }
                    int before = result.size();
                    collectBlockQuads(mc, level, pos, state, result);
                    if (result.size() == before && result.isEmpty()) {
                        result = null;
                    }
                }
            }
        }
        return result != null ? result : Collections.emptyList();
    }

    private static boolean isFaceExposed(ClientLevel level, BlockPos pos, Direction face) {
        BlockPos neighbor = pos.relative(face);
        return !level.getBlockState(neighbor).isSolidRender();
    }

    private static void addQuadIfValid(Minecraft mc, List<FaceQuad> out, int x, int y, int z, Direction face, float depth, Identifier id, int rotSteps, boolean flipU) {
        float pad = (depth > 1.0f) ? EPS : 0.0f;
        addSubQuadIfValid(mc, out, x, y, z, face, depth, -pad, -pad, 1.0f + pad, 1.0f + pad, id, rotSteps, flipU);
    }

    private static void addSubQuadIfValid(
            Minecraft mc, List<FaceQuad> out,
            int x, int y, int z, Direction face, float depth,
            float u0, float v0, float u1, float v1,
            Identifier id, int rotSteps, boolean flipU
    ) {
        if (id == null) return;
        var sprite = getAtlasSprite(mc, id);
        if (sprite != null) {
            out.add(new FaceQuad(x, y, z, face, depth, u0, v0, u1, v1,
                    sprite.getU0(), sprite.getV0(), sprite.getU1(), sprite.getV1(),
                    0xFFFFFF, sprite.atlasLocation(), rotSteps & 3, flipU, null));
        } else if (hasTex(mc, id)) {
            out.add(new FaceQuad(x, y, z, face, depth, u0, v0, u1, v1,
                    0.0f, 0.0f, 1.0f, 1.0f,
                    0xFFFFFF, id, rotSteps & 3, flipU, null));
        }
    }

    private static void addCroppedSideQuad(
            Minecraft mc, List<FaceQuad> out,
            int x, int y, int z, Direction face,
            float u0, float v0, float u1, float v1,
            Identifier id
    ) {
        addCroppedFaceQuad(mc, out, x, y, z, face, (float) 1.0025, u0, v0, u1, v1, id, 0);
    }

    private static void addCroppedFaceQuad(
            Minecraft mc, List<FaceQuad> out,
            int x, int y, int z, Direction face, float depth,
            float u0, float v0, float u1, float v1,
            Identifier id, int rotSteps
    ) {
        if (id == null) return;
        float tv0 = face.getAxis().isHorizontal() ? (1.0f - v1) : v0;
        float tv1 = face.getAxis().isHorizontal() ? (1.0f - v0) : v1;
        var sprite = getAtlasSprite(mc, id);
        if (sprite != null) {
            float su0 = Mth.lerp(u0, sprite.getU0(), sprite.getU1());
            float su1 = Mth.lerp(u1, sprite.getU0(), sprite.getU1());
            float sv0 = Mth.lerp(tv0, sprite.getV0(), sprite.getV1());
            float sv1 = Mth.lerp(tv1, sprite.getV0(), sprite.getV1());
            out.add(new FaceQuad(x, y, z, face, depth, u0, v0, u1, v1,
                    su0, sv0, su1, sv1,
                    0xFFFFFF, sprite.atlasLocation(), rotSteps & 3, false, null));
        } else if (hasTex(mc, id)) {
            out.add(new FaceQuad(x, y, z, face, depth, u0, v0, u1, v1,
                    u0, tv0, u1, tv1,
                    0xFFFFFF, id, rotSteps & 3, false, null));
        }
    }

    private static void addDustTexQuads(Minecraft mc, List<FaceQuad> out, int x, int y, int z, Direction face, float depth, int power) {
        Identifier dustTex = tex("redstone_dust/" + Mth.clamp(power, 0, 15));
        if (!hasTex(mc, dustTex)) return;
        out.add(new FaceQuad(
                x, y, z, face, depth,
                0.375f, 0.375f, 0.625f, 0.625f,
                0.0f, 0.0f, 1.0f, 1.0f,
                0xFFFFFF, dustTex, 0, false, null
        ));
        if (face == Direction.UP) {
            out.add(new FaceQuad(
                    x, y, z, Direction.DOWN, 0.990f,
                    0.375f, 0.375f, 0.625f, 0.625f,
                    0.0f, 0.0f, 1.0f, 1.0f,
                    0xFFFFFF, dustTex, 0, false, null
            ));
        }
    }

    private static void addTripwireStrip(
            Minecraft mc, List<FaceQuad> out,
            int x, int y, int z, Direction face, float depth,
            float qU0, float qV0, float qU1, float qV1,
            Identifier wireTex, int rotSteps, Direction slopeDir, float slopeScale
    ) {
        var sprite = getAtlasSprite(mc, wireTex);
        // Pixels 7-8 vertically (rows 6..8 out of 16 -> 0.375f..0.50f)
        float tU0 = 0.0f, tV0 = 0.375f, tU1 = 1.0f, tV1 = 0.50f;
        Identifier texToUse = wireTex;
        if (sprite != null) {
            tU0 = sprite.getU0();
            tU1 = sprite.getU1();
            tV0 = Mth.lerp(0.375f, sprite.getV0(), sprite.getV1());
            tV1 = Mth.lerp(0.50f, sprite.getV0(), sprite.getV1());
            texToUse = sprite.atlasLocation();
        }
        out.add(new FaceQuad(x, y, z, face, depth, qU0, qV0, qU1, qV1, tU0, tV0, tU1, tV1, 0xFFFFFF, texToUse, rotSteps & 3, false, slopeDir, slopeScale));
    }

    private static void addCubeAllExposed(Minecraft mc, ClientLevel level, BlockPos pos, List<FaceQuad> out, Identifier id) {
        for (Direction face : Direction.values()) {
            if (isFaceExposed(level, pos, face)) {
                addQuadIfValid(mc, out, pos.getX(), pos.getY(), pos.getZ(), face, 1.0f + EPS, id, 0, false);
            }
        }
    }

    /**
     * sidePointsUp = false -> side.png arrow points LEFT at rot=0 (Observer, Dispenser, Dropper)
     * sidePointsUp = true  -> side.png arrow points UP   at rot=0 (Piston)
     */
    private static void addDirectionalBlock(
            Minecraft mc, ClientLevel level, BlockPos pos, List<FaceQuad> out,
            Direction face, String fullTexPath, int rot, boolean flipU
    ) {
        if (isFaceExposed(level, pos, face)) {
            addQuadIfValid(mc, out, pos.getX(), pos.getY(), pos.getZ(), face, 1.0f + EPS, tex(fullTexPath), rot & 3, flipU);
        }
    }

    private static void addPistonSide(
            Minecraft mc, ClientLevel level, BlockPos pos, List<FaceQuad> out,
            Direction face, String texPath, int rot, boolean extended, Direction facing
    ) {
        if (!isFaceExposed(level, pos, face)) return;
        Identifier texId = tex(texPath);
        if (texId == null) return;
        if (!extended) {
            addQuadIfValid(mc, out, pos.getX(), pos.getY(), pos.getZ(), face, 1.0f + EPS, texId, rot & 3, false);
            return;
        }

        // World quad bounds (0..1) keeping the 12/16 (0.75f) back half away from `facing`
        float qu0 = 0.0f, qv0 = 0.0f, qu1 = 1.0f, qv1 = 1.0f;
        switch (facing) {
            case UP -> qv1 = 0.75f;
            case DOWN -> qv0 = 0.25f;
            case NORTH -> {
                if (face == Direction.EAST) qu1 = 0.75f;
                else if (face == Direction.WEST) qu0 = 0.25f;
                else if (face == Direction.UP) qv0 = 0.25f;
                else if (face == Direction.DOWN) qv1 = 0.75f; // North is v=1 on DOWN
            }
            case SOUTH -> {
                if (face == Direction.EAST) qu0 = 0.25f;
                else if (face == Direction.WEST) qu1 = 0.75f;
                else if (face == Direction.UP) qv1 = 0.75f;
                else if (face == Direction.DOWN) qv0 = 0.25f; // South is v=0 on DOWN
            }
            case EAST -> {
                if (face == Direction.SOUTH) qu1 = 0.75f;
                else if (face == Direction.NORTH) qu0 = 0.25f;
                else qu1 = 0.75f; // UP / DOWN
            }
            case WEST -> {
                if (face == Direction.SOUTH) qu0 = 0.25f;
                else if (face == Direction.NORTH) qu1 = 0.75f;
                else qu0 = 0.25f; // UP / DOWN
            }
        }

        // Sample bottom 12 pixels (cobblestone back) of unrotated side texture (v = 0.25..1.0 in image space)
        var sprite = getAtlasSprite(mc, texId);
        float tU0 = sprite != null ? sprite.getU0() : 0.0f;
        float tU1 = sprite != null ? sprite.getU1() : 1.0f;
        float tV0 = sprite != null ? Mth.lerp(0.25f, sprite.getV0(), sprite.getV1()) : 0.25f;
        float tV1 = sprite != null ? sprite.getV1() : 1.0f;
        Identifier texToUse = sprite != null ? sprite.atlasLocation() : texId;
        if (sprite != null || hasTex(mc, texId)) {
            out.add(new FaceQuad(pos.getX(), pos.getY(), pos.getZ(), face, 1.0f + EPS,
                    qu0, qv0, qu1, qv1, tU0, tV0, tU1, tV1, 0xFFFFFF, texToUse, rot & 3, false, null));
        }
    }

    private static void addPistonHeadRim(
            Minecraft mc, List<FaceQuad> out,
            int x, int y, int z, Direction face, String texPath, int rot, Direction facing
    ) {
        Identifier texId = tex(texPath);
        if (texId == null) return;

        // World quad bounds (0..1) keeping the 4/16 (0.25f) plate at the `facing` end
        float qu0 = 0.0f, qv0 = 0.0f, qu1 = 1.0f, qv1 = 1.0f;
        switch (facing) {
            case UP -> qv0 = 0.75f;
            case DOWN -> qv1 = 0.25f;
            case NORTH -> {
                if (face == Direction.EAST) qu0 = 0.75f;
                else if (face == Direction.WEST) qu1 = 0.25f;
                else if (face == Direction.UP) qv1 = 0.25f;
                else if (face == Direction.DOWN) qv0 = 0.75f; // North is v=1 on DOWN
            }
            case SOUTH -> {
                if (face == Direction.EAST) qu1 = 0.25f;
                else if (face == Direction.WEST) qu0 = 0.75f;
                else if (face == Direction.UP) qv0 = 0.75f;
                else if (face == Direction.DOWN) qv1 = 0.25f; // South is v=0 on DOWN
            }
            case EAST -> {
                if (face == Direction.SOUTH) qu0 = 0.75f;
                else if (face == Direction.NORTH) qu1 = 0.25f;
                else qu0 = 0.75f; // UP / DOWN
            }
            case WEST -> {
                if (face == Direction.SOUTH) qu1 = 0.25f;
                else if (face == Direction.NORTH) qu0 = 0.75f;
                else qu1 = 0.25f; // UP / DOWN
            }
        }


        // Sample top 4 pixels (wood/sticky plate rim) of unrotated side texture (v = 0.0..0.25 in image space)
        var sprite = getAtlasSprite(mc, texId);
        float tU0 = sprite != null ? sprite.getU0() : 0.0f;
        float tU1 = sprite != null ? sprite.getU1() : 1.0f;
        float tV0 = sprite != null ? sprite.getV0() : 0.0f;
        float tV1 = sprite != null ? Mth.lerp(0.25f, sprite.getV0(), sprite.getV1()) : 0.25f;
        Identifier texToUse = sprite != null ? sprite.atlasLocation() : texId;
        if (sprite != null || hasTex(mc, texId)) {
            out.add(new FaceQuad(x, y, z, face, 1.0f + EPS,
                    qu0, qv0, qu1, qv1, tU0, tV0, tU1, tV1, 0xFFFFFF, texToUse, rot & 3, false, null));
        }
    }

    private static void addHopperPart(
            Minecraft mc, List<FaceQuad> out, int x, int y, int z,
            Direction face, float depth,
            float u0, float v0, float u1, float v1,
            String texPath, int rot
    ) {
        addCroppedFaceQuad(mc, out, x, y, z, face, depth, u0, v0, u1, v1, tex(texPath), rot & 3);
    }

    private static void addLecternPart(
            Minecraft mc, List<FaceQuad> out, int x, int y, int z,
            Direction face, float depth,
            float qu0, float qv0, float qu1, float qv1,
            float tu0, float tv0, float tu1, float tv1,
            String texPath, int rot
    ) {
        addLecternPart(mc, out, x, y, z, face, depth, qu0, qv0, qu1, qv1, tu0, tv0, tu1, tv1, texPath, rot, false, null, 0.0f);
    }

    private static void addLecternPart(
            Minecraft mc, List<FaceQuad> out, int x, int y, int z,
            Direction face, float depth,
            float qu0, float qv0, float qu1, float qv1,
            float tu0, float tv0, float tu1, float tv1,
            String texPath, int rot, boolean flipU,
            Direction slopeDir, float slopeScale
    ) {
        Identifier id = tex(texPath);
        if (id == null) return;
        float imgV0 = 1.0f - tv1;
        float imgV1 = 1.0f - tv0;
        var sprite = getAtlasSprite(mc, id);
        if (sprite != null) {
            float su0 = Mth.lerp(tu0, sprite.getU0(), sprite.getU1());
            float su1 = Mth.lerp(tu1, sprite.getU0(), sprite.getU1());
            float sv0 = Mth.lerp(imgV0, sprite.getV0(), sprite.getV1());
            float sv1 = Mth.lerp(imgV1, sprite.getV0(), sprite.getV1());
            out.add(new FaceQuad(x, y, z, face, depth, qu0, qv0, qu1, qv1,
                    su0, sv0, su1, sv1, 0xFFFFFF, sprite.atlasLocation(), rot & 3, flipU, slopeDir, slopeScale));
        } else if (hasTex(mc, id)) {
            out.add(new FaceQuad(x, y, z, face, depth, qu0, qv0, qu1, qv1,
                    tu0, imgV0, tu1, imgV1, 0xFFFFFF, id, rot & 3, flipU, slopeDir, slopeScale));
        }
    }

    private static void addDoorPart(
            Minecraft mc, List<FaceQuad> out, int x, int y, int z,
            Direction face, float depth,
            float qu0, float qv0, float qu1, float qv1,
            float tv0, float tu1, float tv1,
            String texPath, int rot, boolean flipU
    ) {
        Identifier id = tex(texPath);
        if (id == null) return;
        var sprite = getAtlasSprite(mc, id);
        if (sprite != null) {
            float su0 = Mth.lerp((float) 0.0, sprite.getU0(), sprite.getU1());
            float su1 = Mth.lerp(tu1, sprite.getU0(), sprite.getU1());
            float sv0 = Mth.lerp(tv0, sprite.getV0(), sprite.getV1());
            float sv1 = Mth.lerp(tv1, sprite.getV0(), sprite.getV1());
            out.add(new FaceQuad(x, y, z, face, depth, qu0, qv0, qu1, qv1,
                    su0, sv0, su1, sv1, 0xFFFFFF, sprite.atlasLocation(), rot & 3, flipU, null));
        } else if (hasTex(mc, id)) {
            out.add(new FaceQuad(x, y, z, face, depth, qu0, qv0, qu1, qv1,
                    (float) 0.0, tv0, tu1, tv1, 0xFFFFFF, id, rot & 3, flipU, null));
        }
    }

    private static int horizontalRotFromNorth(Direction dir) {
        return switch (dir) {
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
    }

    private static void addBellPart(
            Minecraft mc, List<FaceQuad> out, int x, int y, int z,
            Direction face, float depth,
            float qu0, float qv0, float qu1, float qv1,
            float tu0, float tv0, float tu1, float tv1,
            Identifier id, int rot
    ) {
        if (id == null) return;
        var sprite = getAtlasSprite(mc, id);
        if (sprite != null) {
            float su0 = Mth.lerp(tu0, sprite.getU0(), sprite.getU1());
            float su1 = Mth.lerp(tu1, sprite.getU0(), sprite.getU1());
            float sv0 = Mth.lerp(tv0, sprite.getV0(), sprite.getV1());
            float sv1 = Mth.lerp(tv1, sprite.getV0(), sprite.getV1());
            out.add(new FaceQuad(x, y, z, face, depth, qu0, qv0, qu1, qv1,
                    su0, sv0, su1, sv1, 0xFFFFFF, sprite.atlasLocation(), rot & 3, false, null));
        } else if (hasTex(mc, id)) {
            out.add(new FaceQuad(x, y, z, face, depth, qu0, qv0, qu1, qv1,
                    tu0, tv0, tu1, tv1, 0xFFFFFF, id, rot & 3, false, null));
        }
    }

    private static void collectHopperQuads(
            Minecraft mc, ClientLevel level, BlockPos pos, BlockState state,
            int x, int y, int z, List<FaceQuad> out
    ) {
        Direction outDir = state.getValue(HopperBlock.FACING);
        boolean locked = !state.getValue(HopperBlock.ENABLED);
        String f = locked ? "hopper/locked/" : "hopper/unlocked/";

        // 1. hopper/top = 2px rim border at the top + 4 inner basin walls (side_inside)
        if (isFaceExposed(level, pos, Direction.UP)) {
            addHopperPart(mc, out, x, y, z, Direction.UP, 1.0f + EPS, 0.0f, 0.0f, 1.0f, 0.125f, "hopper/top", 0); // North rim
            addHopperPart(mc, out, x, y, z, Direction.UP, 1.0f + EPS, 0.0f, 0.875f, 1.0f, 1.0f, "hopper/top", 0); // South rim
            addHopperPart(mc, out, x, y, z, Direction.UP, 1.0f + EPS, 0.0f, 0.125f, 0.125f, 0.875f, "hopper/top", 0); // West rim
            addHopperPart(mc, out, x, y, z, Direction.UP, 1.0f + EPS, 0.875f, 0.125f, 1.0f, 0.875f, "hopper/top", 0); // East rim

            addHopperPart(mc, out, x, y, z, Direction.NORTH, 0.125f + EPS, 0.125f, 0.625f, 0.875f, 1.0f, f + "side_inside", 0);
            addHopperPart(mc, out, x, y, z, Direction.SOUTH, 0.125f + EPS, 0.125f, 0.625f, 0.875f, 1.0f, f + "side_inside", 0);
            addHopperPart(mc, out, x, y, z, Direction.EAST, 0.125f + EPS, 0.125f, 0.625f, 0.875f, 1.0f, f + "side_inside", 0);
            addHopperPart(mc, out, x, y, z, Direction.WEST, 0.125f + EPS, 0.125f, 0.625f, 0.875f, 1.0f, f + "side_inside", 0);
        }

        // 2. Underside layers (100% 1:1 scale cropped via addHopperPart):
        // Layer 1 (outer 16x16 bowl base at y = 10/16 -> depth = 0.375f + EPS)
        addHopperPart(mc, out, x, y, z, Direction.DOWN, 0.375f + EPS, 0.0f, 0.0f, 1.0f, 1.0f, "hopper/bottom", 0);
        // Layer 2 (middle 8x8 funnel base at y = 4/16 -> depth = 0.75f + EPS) using f + "bottom_side"
        int botArrowRot = switch (outDir) {
            case EAST -> 3;
            case NORTH -> 2;
            case WEST -> 1;
            default -> 0;
        };
        String midBotTex = (outDir == Direction.DOWN) ? "hopper/bottom" : (f + "bottom_side");
        addHopperPart(mc, out, x, y, z, Direction.DOWN, 0.75f + EPS, 0.25f, 0.25f, 0.75f, 0.75f, midBotTex, botArrowRot);

        // 3. f + "side" = middle funnel (y = 4..10/16, depth = 0.75 + EPS) on all 4 sides
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (isFaceExposed(level, pos, side)) {
                addHopperPart(mc, out, x, y, z, side, 0.75f + EPS, 0.25f, 0.25f, 0.75f, 0.625f, f + "side", 0);
            }
        }

        // 4. Inside base + Upper outer rim + Bottom-most spout ("hopper/bottom") per direction
        switch (outDir) {
            case DOWN -> {
                // Inside base (1:1 full 0..1 quad at y = 0.630f matches the 12x12 interior floor)
                if (isFaceExposed(level, pos, Direction.UP)) {
                    addQuadIfValid(mc, out, x, y, z, Direction.UP, 0.69f, tex(f + "inside"), 0, false);
                }
                // Whole upper rim uses f + "side"
                if (isFaceExposed(level, pos, Direction.NORTH))
                    addHopperPart(mc, out, x, y, z, Direction.NORTH, 1.0f + EPS, 0.0f, 0.625f, 1.0f, 1.0f, f + "side", 0);
                if (isFaceExposed(level, pos, Direction.SOUTH))
                    addHopperPart(mc, out, x, y, z, Direction.SOUTH, 1.0f + EPS, 0.0f, 0.625f, 1.0f, 1.0f, f + "side", 0);
                if (isFaceExposed(level, pos, Direction.EAST))
                    addHopperPart(mc, out, x, y, z, Direction.EAST, 1.0f + EPS, 0.0f, 0.625f, 1.0f, 1.0f, f + "side", 0);
                if (isFaceExposed(level, pos, Direction.WEST))
                    addHopperPart(mc, out, x, y, z, Direction.WEST, 1.0f + EPS, 0.0f, 0.625f, 1.0f, 1.0f, f + "side", 0);

                // Layer 3 (bottom-most 4x4 spout face at y = 0 -> depth = 1.0f + EPS, cropped 1:1 from 0.375..0.625)
                if (isFaceExposed(level, pos, Direction.DOWN)) {
                    addHopperPart(mc, out, x, y, z, Direction.DOWN, 1.0f + EPS, 0.375f, 0.375f, 0.625f, 0.625f, "hopper/bottom", 0);
                }
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    addHopperPart(mc, out, x, y, z, side, 0.625f + EPS, 0.375f, 0.0f, 0.625f, 0.25f, "hopper/bottom", 0);
                }
            }
            case NORTH -> {
                if (isFaceExposed(level, pos, Direction.UP)) {
                    addQuadIfValid(mc, out, x, y, z, Direction.UP, 0.69f, tex(f + "inside_side"), 0, false);
                }
                if (isFaceExposed(level, pos, Direction.NORTH))
                    addHopperPart(mc, out, x, y, z, Direction.NORTH, 1.0f + EPS, 0.0f, 0.625f, 1.0f, 1.0f, f + "bottom_side", 0); // Spout side rim
                if (isFaceExposed(level, pos, Direction.SOUTH))
                    addHopperPart(mc, out, x, y, z, Direction.SOUTH, 1.0f + EPS, 0.0f, 0.625f, 1.0f, 1.0f, "hopper/back", 0); // Back rim
                if (isFaceExposed(level, pos, Direction.EAST))
                    addHopperPart(mc, out, x, y, z, Direction.EAST, 1.0f + EPS, 0.0f, 0.625f, 1.0f, 1.0f, "hopper/outside", 0); // Right rim
                if (isFaceExposed(level, pos, Direction.WEST))
                    addHopperPart(mc, out, x, y, z, Direction.WEST, 1.0f + EPS, 0.0f, 0.625f, 1.0f, 1.0f, "hopper/outside_flipped", 0); // Left rim

                // Side 4x4x4 spout (1:1 cropped from "hopper/bottom" across all 3 layers)
                if (isFaceExposed(level, pos, Direction.NORTH))
                    addHopperPart(mc, out, x, y, z, Direction.NORTH, 1.0f + EPS, 0.375f, 0.25f, 0.625f, 0.50f, "hopper/bottom", 0);
                addHopperPart(mc, out, x, y, z, Direction.UP, 0.50f + EPS, 0.375f, 0.0f, 0.625f, 0.25f, "hopper/bottom", 0);
                addHopperPart(mc, out, x, y, z, Direction.DOWN, 0.75f + EPS, 0.375f, 0.75f, 0.625f, 1.0f, "hopper/bottom", 0);
                addHopperPart(mc, out, x, y, z, Direction.EAST, 0.625f + EPS, 0.75f, 0.25f, 1.0f, 0.50f, "hopper/bottom", 0);
                addHopperPart(mc, out, x, y, z, Direction.WEST, 0.625f + EPS, 0.0f, 0.25f, 0.25f, 0.50f, "hopper/bottom", 0);
            }
            case SOUTH -> {
                if (isFaceExposed(level, pos, Direction.UP)) {
                    addQuadIfValid(mc, out, x, y, z, Direction.UP, 0.69f, tex(f + "inside_side"), 2, false);
                }
                if (isFaceExposed(level, pos, Direction.SOUTH))
                    addHopperPart(mc, out, x, y, z, Direction.SOUTH, 1.0f + EPS, 0.0f, 0.625f, 1.0f, 1.0f, f + "bottom_side", 0); // Spout side rim
                if (isFaceExposed(level, pos, Direction.NORTH))
                    addHopperPart(mc, out, x, y, z, Direction.NORTH, 1.0f + EPS, 0.0f, 0.625f, 1.0f, 1.0f, "hopper/back", 0); // Back rim
                if (isFaceExposed(level, pos, Direction.WEST))
                    addHopperPart(mc, out, x, y, z, Direction.WEST, 1.0f + EPS, 0.0f, 0.625f, 1.0f, 1.0f, "hopper/outside", 0); // Right rim
                if (isFaceExposed(level, pos, Direction.EAST))
                    addHopperPart(mc, out, x, y, z, Direction.EAST, 1.0f + EPS, 0.0f, 0.625f, 1.0f, 1.0f, "hopper/outside_flipped", 0); // Left rim

                // Side 4x4x4 spout (1:1 cropped from "hopper/bottom" across all 3 layers)
                if (isFaceExposed(level, pos, Direction.SOUTH))
                    addHopperPart(mc, out, x, y, z, Direction.SOUTH, 1.0f + EPS, 0.375f, 0.25f, 0.625f, 0.50f, "hopper/bottom", 0);
                addHopperPart(mc, out, x, y, z, Direction.UP, 0.50f + EPS, 0.375f, 0.75f, 0.625f, 1.0f, "hopper/bottom", 0);
                addHopperPart(mc, out, x, y, z, Direction.DOWN, 0.75f + EPS, 0.375f, 0.0f, 0.625f, 0.25f, "hopper/bottom", 0);
                addHopperPart(mc, out, x, y, z, Direction.EAST, 0.625f + EPS, 0.0f, 0.25f, 0.25f, 0.50f, "hopper/bottom", 0);
                addHopperPart(mc, out, x, y, z, Direction.WEST, 0.625f + EPS, 0.75f, 0.25f, 1.0f, 0.50f, "hopper/bottom", 0);
            }
            case EAST -> {
                if (isFaceExposed(level, pos, Direction.UP)) {
                    addQuadIfValid(mc, out, x, y, z, Direction.UP, 0.69f, tex(f + "inside_side"), 3, false);
                }
                if (isFaceExposed(level, pos, Direction.EAST))
                    addHopperPart(mc, out, x, y, z, Direction.EAST, 1.0f + EPS, 0.0f, 0.625f, 1.0f, 1.0f, f + "bottom_side", 0); // Spout side rim
                if (isFaceExposed(level, pos, Direction.WEST))
                    addHopperPart(mc, out, x, y, z, Direction.WEST, 1.0f + EPS, 0.0f, 0.625f, 1.0f, 1.0f, "hopper/back", 0); // Back rim
                if (isFaceExposed(level, pos, Direction.SOUTH))
                    addHopperPart(mc, out, x, y, z, Direction.SOUTH, 1.0f + EPS, 0.0f, 0.625f, 1.0f, 1.0f, "hopper/outside", 0); // Right rim
                if (isFaceExposed(level, pos, Direction.NORTH))
                    addHopperPart(mc, out, x, y, z, Direction.NORTH, 1.0f + EPS, 0.0f, 0.625f, 1.0f, 1.0f, "hopper/outside_flipped", 0); // Left rim

                // Side 4x4x4 spout (1:1 cropped from "hopper/bottom" across all 3 layers)
                if (isFaceExposed(level, pos, Direction.EAST))
                    addHopperPart(mc, out, x, y, z, Direction.EAST, 1.0f + EPS, 0.375f, 0.25f, 0.625f, 0.50f, "hopper/bottom", 0);
                addHopperPart(mc, out, x, y, z, Direction.UP, 0.50f + EPS, 0.75f, 0.375f, 1.0f, 0.625f, "hopper/bottom", 0);
                addHopperPart(mc, out, x, y, z, Direction.DOWN, 0.75f + EPS, 0.75f, 0.375f, 1.0f, 0.625f, "hopper/bottom", 0);
                addHopperPart(mc, out, x, y, z, Direction.NORTH, 0.625f + EPS, 0.0f, 0.25f, 0.25f, 0.50f, "hopper/bottom", 0);
                addHopperPart(mc, out, x, y, z, Direction.SOUTH, 0.625f + EPS, 0.75f, 0.25f, 1.0f, 0.50f, "hopper/bottom", 0);
            }
            case WEST -> {
                if (isFaceExposed(level, pos, Direction.UP)) {
                    addQuadIfValid(mc, out, x, y, z, Direction.UP, 0.69f, tex(f + "inside_side"), 1, false);
                }
                if (isFaceExposed(level, pos, Direction.WEST))
                    addHopperPart(mc, out, x, y, z, Direction.WEST, 1.0f + EPS, 0.0f, 0.625f, 1.0f, 1.0f, f + "bottom_side", 0); // Spout side rim
                if (isFaceExposed(level, pos, Direction.EAST))
                    addHopperPart(mc, out, x, y, z, Direction.EAST, 1.0f + EPS, 0.0f, 0.625f, 1.0f, 1.0f, "hopper/back", 0); // Back rim
                if (isFaceExposed(level, pos, Direction.NORTH))
                    addHopperPart(mc, out, x, y, z, Direction.NORTH, 1.0f + EPS, 0.0f, 0.625f, 1.0f, 1.0f, "hopper/outside", 0); // Right rim
                if (isFaceExposed(level, pos, Direction.SOUTH))
                    addHopperPart(mc, out, x, y, z, Direction.SOUTH, 1.0f + EPS, 0.0f, 0.625f, 1.0f, 1.0f, "hopper/outside_flipped", 0); // Left rim
                // Side 4x4x4 spout (1:1 cropped from "hopper/bottom" across all 3 layers)
                if (isFaceExposed(level, pos, Direction.WEST))
                    addHopperPart(mc, out, x, y, z, Direction.WEST, 1.0f + EPS, 0.375f, 0.25f, 0.625f, 0.50f, "hopper/bottom", 0);
                addHopperPart(mc, out, x, y, z, Direction.UP, 0.50f + EPS, 0.0f, 0.375f, 0.25f, 0.625f, "hopper/bottom", 0);
                addHopperPart(mc, out, x, y, z, Direction.DOWN, 0.75f + EPS, 0.0f, 0.375f, 0.25f, 0.625f, "hopper/bottom", 0);
                addHopperPart(mc, out, x, y, z, Direction.NORTH, 0.625f + EPS, 0.75f, 0.25f, 1.0f, 0.50f, "hopper/bottom", 0);
                addHopperPart(mc, out, x, y, z, Direction.SOUTH, 0.625f + EPS, 0.0f, 0.25f, 0.25f, 0.50f, "hopper/bottom", 0);
            }
            default -> {
            }
        }
    }

    private static void collectCrafterQuads(
            Minecraft mc, ClientLevel level, BlockPos pos, BlockState state, List<FaceQuad> out
    ) {
        FrontAndTop orientation = state.getValue(BlockStateProperties.ORIENTATION);
        boolean crafting = state.hasProperty(BlockStateProperties.CRAFTING) && state.getValue(BlockStateProperties.CRAFTING);
        boolean triggered = state.hasProperty(BlockStateProperties.TRIGGERED) && state.getValue(BlockStateProperties.TRIGGERED);
        String sfx = (crafting ? "_crafting" : "") + (triggered ? "_triggered" : "");

        // Format per world face: addDirectionalBlock(..., WORLD_FACE, "texName", rot (0..3), flipU (true/false))
        // rot: 0 = 0 deg, 1 = 90 deg CW, 2 = 180 deg, 3 = 270 deg CW | flipU: true = mirror horizontally
        switch (orientation) {
            // ================= HORIZONTAL OUTPUTS =================
            case NORTH_UP -> {
                addDirectionalBlock(mc, level, pos, out, Direction.UP, "crafter/top" + sfx, 2, false); // Top 3x3 grid
                addDirectionalBlock(mc, level, pos, out, Direction.DOWN, "crafter/bottom", 0, false); // Bottom base
                addDirectionalBlock(mc, level, pos, out, Direction.NORTH, "crafter/north" + sfx, 0, false); // Front mouth
                addDirectionalBlock(mc, level, pos, out, Direction.SOUTH, "crafter/south" + sfx, 0, false); // Back
                addDirectionalBlock(mc, level, pos, out, Direction.EAST, "crafter/east" + sfx, 0, false); // Right side
                addDirectionalBlock(mc, level, pos, out, Direction.WEST, "crafter/west" + sfx, 0, false); // Left side
            }
            case SOUTH_UP -> {
                addDirectionalBlock(mc, level, pos, out, Direction.UP, "crafter/top" + sfx, 0, false); // Top 3x3 grid
                addDirectionalBlock(mc, level, pos, out, Direction.DOWN, "crafter/bottom", 2, false); // Bottom base
                addDirectionalBlock(mc, level, pos, out, Direction.SOUTH, "crafter/north" + sfx, 0, false); // Front mouth
                addDirectionalBlock(mc, level, pos, out, Direction.NORTH, "crafter/south" + sfx, 0, false); // Back
                addDirectionalBlock(mc, level, pos, out, Direction.WEST, "crafter/east" + sfx, 0, false); // Right side
                addDirectionalBlock(mc, level, pos, out, Direction.EAST, "crafter/west" + sfx, 0, false); // Left side
            }
            case EAST_UP -> {
                addDirectionalBlock(mc, level, pos, out, Direction.UP, "crafter/top" + sfx, 1, false); // Top 3x3 grid
                addDirectionalBlock(mc, level, pos, out, Direction.DOWN, "crafter/bottom", 1, false); // Bottom base
                addDirectionalBlock(mc, level, pos, out, Direction.EAST, "crafter/north" + sfx, 0, false); // Front mouth
                addDirectionalBlock(mc, level, pos, out, Direction.WEST, "crafter/south" + sfx, 0, false); // Back
                addDirectionalBlock(mc, level, pos, out, Direction.SOUTH, "crafter/east" + sfx, 0, false); // Right side
                addDirectionalBlock(mc, level, pos, out, Direction.NORTH, "crafter/west" + sfx, 0, false); // Left side
            }
            case WEST_UP -> {
                addDirectionalBlock(mc, level, pos, out, Direction.UP, "crafter/top" + sfx, 3, false); // Top 3x3 grid
                addDirectionalBlock(mc, level, pos, out, Direction.DOWN, "crafter/bottom", 3, false); // Bottom base
                addDirectionalBlock(mc, level, pos, out, Direction.WEST, "crafter/north" + sfx, 0, false); // Front mouth
                addDirectionalBlock(mc, level, pos, out, Direction.EAST, "crafter/south" + sfx, 0, false); // Back
                addDirectionalBlock(mc, level, pos, out, Direction.NORTH, "crafter/east" + sfx, 0, false); // Right side
                addDirectionalBlock(mc, level, pos, out, Direction.SOUTH, "crafter/west" + sfx, 0, false); // Left side
            }

            // ================= FACING UP (OUTPUT ON TOP) =================
            case UP_NORTH -> {
                addDirectionalBlock(mc, level, pos, out, Direction.UP, "crafter/north" + sfx, 0, false); // Front mouth (top)
                addDirectionalBlock(mc, level, pos, out, Direction.DOWN, "crafter/south" + sfx, 2, false); // Back (bottom)
                addDirectionalBlock(mc, level, pos, out, Direction.NORTH, "crafter/top" + sfx, 2, false); // Top 3x3 grid
                addDirectionalBlock(mc, level, pos, out, Direction.SOUTH, "crafter/bottom", 2, false); // Bottom base
                addDirectionalBlock(mc, level, pos, out, Direction.EAST, "crafter/west" + sfx, 1, false); // Left side
                addDirectionalBlock(mc, level, pos, out, Direction.WEST, "crafter/east" + sfx, 3, false); // Right side
            }
            case UP_SOUTH -> {
                addDirectionalBlock(mc, level, pos, out, Direction.UP, "crafter/north" + sfx, 2, false); // Front mouth (top)
                addDirectionalBlock(mc, level, pos, out, Direction.DOWN, "crafter/south" + sfx, 0, false); // Back (bottom)
                addDirectionalBlock(mc, level, pos, out, Direction.SOUTH, "crafter/top" + sfx, 2, false); // Top 3x3 grid
                addDirectionalBlock(mc, level, pos, out, Direction.NORTH, "crafter/bottom", 2, false); // Bottom base
                addDirectionalBlock(mc, level, pos, out, Direction.WEST, "crafter/west" + sfx, 1, false); // Left side
                addDirectionalBlock(mc, level, pos, out, Direction.EAST, "crafter/east" + sfx, 3, false); // Right side
            }
            case UP_EAST -> {
                addDirectionalBlock(mc, level, pos, out, Direction.UP, "crafter/north" + sfx, 3, false); // Front mouth (top)
                addDirectionalBlock(mc, level, pos, out, Direction.DOWN, "crafter/south" + sfx, 3, false); // Back (bottom)
                addDirectionalBlock(mc, level, pos, out, Direction.EAST, "crafter/top" + sfx, 2, false); // Top 3x3 grid
                addDirectionalBlock(mc, level, pos, out, Direction.WEST, "crafter/bottom", 2, false); // Bottom base
                addDirectionalBlock(mc, level, pos, out, Direction.SOUTH, "crafter/west" + sfx, 1, false); // Left side
                addDirectionalBlock(mc, level, pos, out, Direction.NORTH, "crafter/east" + sfx, 3, false); // Right side
            }
            case UP_WEST -> {
                addDirectionalBlock(mc, level, pos, out, Direction.UP, "crafter/north" + sfx, 1, false); // Front mouth (top)
                addDirectionalBlock(mc, level, pos, out, Direction.DOWN, "crafter/south" + sfx, 1, false); // Back (bottom)
                addDirectionalBlock(mc, level, pos, out, Direction.WEST, "crafter/top" + sfx, 2, false); // Top 3x3 grid
                addDirectionalBlock(mc, level, pos, out, Direction.EAST, "crafter/bottom", 2, false); // Bottom base
                addDirectionalBlock(mc, level, pos, out, Direction.NORTH, "crafter/west" + sfx, 1, false); // Left side
                addDirectionalBlock(mc, level, pos, out, Direction.SOUTH, "crafter/east" + sfx, 3, false); // Right side
            }

            // ================= FACING DOWN (OUTPUT ON BOTTOM) =================
            case DOWN_NORTH -> {
                addDirectionalBlock(mc, level, pos, out, Direction.DOWN, "crafter/north" + sfx, 2, false); // Front mouth (bottom)
                addDirectionalBlock(mc, level, pos, out, Direction.UP, "crafter/south" + sfx, 0, false); // Back (top)
                addDirectionalBlock(mc, level, pos, out, Direction.NORTH, "crafter/top" + sfx, 0, false); // Top 3x3 grid
                addDirectionalBlock(mc, level, pos, out, Direction.SOUTH, "crafter/bottom", 0, false); // Bottom base
                addDirectionalBlock(mc, level, pos, out, Direction.WEST, "crafter/west" + sfx, 3, false); // Left side
                addDirectionalBlock(mc, level, pos, out, Direction.EAST, "crafter/east" + sfx, 1, false); // Right side
            }
            case DOWN_SOUTH -> {
                addDirectionalBlock(mc, level, pos, out, Direction.DOWN, "crafter/north" + sfx, 0, false); // Front mouth (bottom)
                addDirectionalBlock(mc, level, pos, out, Direction.UP, "crafter/south" + sfx, 2, false); // Back (top)
                addDirectionalBlock(mc, level, pos, out, Direction.SOUTH, "crafter/top" + sfx, 0, false); // Top 3x3 grid
                addDirectionalBlock(mc, level, pos, out, Direction.NORTH, "crafter/bottom", 0, false); // Bottom base
                addDirectionalBlock(mc, level, pos, out, Direction.EAST, "crafter/west" + sfx, 3, false); // Left side
                addDirectionalBlock(mc, level, pos, out, Direction.WEST, "crafter/east" + sfx, 1, false); // Right side
            }
            case DOWN_EAST -> {
                addDirectionalBlock(mc, level, pos, out, Direction.DOWN, "crafter/north" + sfx, 3, false); // Front mouth (bottom)
                addDirectionalBlock(mc, level, pos, out, Direction.UP, "crafter/south" + sfx, 3, false); // Back (top)
                addDirectionalBlock(mc, level, pos, out, Direction.EAST, "crafter/top" + sfx, 0, false); // Top 3x3 grid
                addDirectionalBlock(mc, level, pos, out, Direction.WEST, "crafter/bottom", 0, false); // Bottom base
                addDirectionalBlock(mc, level, pos, out, Direction.NORTH, "crafter/west" + sfx, 3, false); // Left side
                addDirectionalBlock(mc, level, pos, out, Direction.SOUTH, "crafter/east" + sfx, 1, false); // Right side
            }
            case DOWN_WEST -> {
                addDirectionalBlock(mc, level, pos, out, Direction.DOWN, "crafter/north" + sfx, 1, false); // Front mouth (bottom)
                addDirectionalBlock(mc, level, pos, out, Direction.UP, "crafter/south" + sfx, 1, false); // Back (top)
                addDirectionalBlock(mc, level, pos, out, Direction.WEST, "crafter/top" + sfx, 0, false); // Top 3x3 grid
                addDirectionalBlock(mc, level, pos, out, Direction.EAST, "crafter/bottom", 0, false); // Bottom base
                addDirectionalBlock(mc, level, pos, out, Direction.SOUTH, "crafter/west" + sfx, 3, false); // Left side
                addDirectionalBlock(mc, level, pos, out, Direction.NORTH, "crafter/east" + sfx, 1, false); // Right side
            }
        }
    }

    private static void collectLecternQuads(
            Minecraft mc, ClientLevel level, BlockPos pos, BlockState state,
            int x, int y, int z, List<FaceQuad> out
    ) {
        boolean powered = state.getValue(LecternBlock.POWERED);
        Direction facing = state.getValue(LecternBlock.FACING);
        String sideState = powered ? "lectern/sides_on" : "lectern/sides_off";
        String topName = (powered && hasTex(mc, tex("lectern/top_on"))) ? "lectern/top_on" : "lectern/top";
        float tanNeg225 = (float) Math.tan(Math.toRadians(-22.5));
        Direction slopeUp = facing.getOpposite();

        // 1. Bottom base (shared across all 4 directions)
        if (isFaceExposed(level, pos, Direction.DOWN)) {
            addQuadIfValid(mc, out, x, y, z, Direction.DOWN, 1.0f + EPS, tex("lectern/bottom"), 0, false);
        }

        // 2. Base 2px outer rim (y = 0..0.125, shared across all 4 directions)
        addLecternPart(mc, out, x, y, z, Direction.SOUTH, 1.0f + EPS, 0.0f, 0.0f, 1.0f, 0.125f, 0.0f, 0.875f, 1.0f, 1.0f, "lectern/base", 0);
        addLecternPart(mc, out, x, y, z, Direction.NORTH, 1.0f + EPS, 0.0f, 0.0f, 1.0f, 0.125f, 0.0f, 0.0f, 1.0f, 0.125f, "lectern/base", 0);
        addLecternPart(mc, out, x, y, z, Direction.WEST, 1.0f + EPS, 0.0f, 0.0f, 1.0f, 0.125f, 0.875f, 0.0f, 1.0f, 1.0f, "lectern/base", 1);
        addLecternPart(mc, out, x, y, z, Direction.EAST, 1.0f + EPS, 0.0f, 0.0f, 1.0f, 0.125f, 0.0f, 0.0f, 0.125f, 1.0f, "lectern/base", 3);

        switch (facing) {
            case NORTH -> {
                // Base top & Center 8x8 pedestal
                addQuadIfValid(mc, out, x, y, z, Direction.UP, 0.125f + EPS, tex("lectern/base"), 2, false);
                addLecternPart(mc, out, x, y, z, Direction.NORTH, 0.75f + EPS, 0.25f, 0.125f, 0.75f, 0.875f, 0.25f, 0.125f, 0.75f, 0.875f, "lectern/front", 0);
                addLecternPart(mc, out, x, y, z, Direction.SOUTH, 0.75f + EPS, 0.25f, 0.125f, 0.75f, 0.875f, 0.0f, 0.0f, 1.0f, 0.50f, sideState, 1);
                addLecternPart(mc, out, x, y, z, Direction.EAST, 0.75f + EPS, 0.25f, 0.125f, 0.75f, 0.875f, 0.0f, 0.0f, 1.0f, 0.50f, sideState, 1);
                addLecternPart(mc, out, x, y, z, Direction.WEST, 0.75f + EPS, 0.25f, 0.125f, 0.75f, 0.875f, 0.0f, 0.0f, 1.0f, 0.50f, sideState, 1);

                // Book holder front, back, and sloped sides
                addLecternPart(mc, out, x, y, z, Direction.NORTH, 0.885f + EPS, 0.0f - EPS, 0.615f, 1.0f + EPS, 0.845f, 0.0f, 0.75f, 1.0f, 1.0f, sideState, 0, false, slopeUp, tanNeg225);
                addLecternPart(mc, out, x, y, z, Direction.SOUTH, 0.863f + EPS, 0.0f - EPS, 0.925f, 1.0f + EPS, 1.150f, 0.0f, 0.75f, 1.0f, 1.0f, sideState, 0, false, slopeUp, tanNeg225);
                addLecternPart(mc, out, x, y, z, Direction.EAST, 1.000f + EPS, 0.135f, 0.565f, 0.885f, 0.795f, 0.0625f, 0.75f, 0.9375f, 1.0f, sideState, 0, true, slopeUp, 0.410f);
                addLecternPart(mc, out, x, y, z, Direction.WEST, 1.000f + EPS, 0.115f, 0.565f, 0.865f, 0.795f, 0.0625f, 0.75f, 0.9375f, 1.0f, sideState, 0, false, slopeUp, 0.410f);

                // Book holder sloped top & underside
                out.add(new FaceQuad(x, y, z, Direction.UP, 0.835f + EPS, 0.0f - EPS, 0.020f, 1.0f + EPS, 0.770f, 0.0f, 0.0f, 1.0f, 1.0f, 0xFFFFFF, tex(topName), 2, false, slopeUp, 0.410f));
                out.add(new FaceQuad(x, y, z, Direction.DOWN, 0.025f + EPS, 0.0f - EPS, 0.135f, 1.0f + EPS, 0.875f, 0.0f, 0.0f, 1.0f, 1.0f, 0xFFFFFF, tex("lectern/bottom"), 2, false, slopeUp, -0.410f));
            }
            case SOUTH -> {
                // Base top & Center 8x8 pedestal
                addQuadIfValid(mc, out, x, y, z, Direction.UP, 0.125f + EPS, tex("lectern/base"), 0, false);
                addLecternPart(mc, out, x, y, z, Direction.SOUTH, 0.75f + EPS, 0.25f, 0.125f, 0.75f, 0.875f, 0.25f, 0.125f, 0.75f, 0.875f, "lectern/front", 0);
                addLecternPart(mc, out, x, y, z, Direction.NORTH, 0.75f + EPS, 0.25f, 0.125f, 0.75f, 0.875f, 0.0f, 0.0f, 1.0f, 0.50f, sideState, 1);
                addLecternPart(mc, out, x, y, z, Direction.WEST, 0.75f + EPS, 0.25f, 0.125f, 0.75f, 0.875f, 0.0f, 0.0f, 1.0f, 0.50f, sideState, 1);
                addLecternPart(mc, out, x, y, z, Direction.EAST, 0.75f + EPS, 0.25f, 0.125f, 0.75f, 0.875f, 0.0f, 0.0f, 1.0f, 0.50f, sideState, 1);

                // Book holder front, back, and sloped sides
                addLecternPart(mc, out, x, y, z, Direction.SOUTH, 0.885f + EPS, 0.0f - EPS, 0.615f, 1.0f + EPS, 0.845f, 0.0f, 0.75f, 1.0f, 1.0f, sideState, 0, false, slopeUp, tanNeg225);
                addLecternPart(mc, out, x, y, z, Direction.NORTH, 0.863f + EPS, 0.0f - EPS, 0.925f, 1.0f + EPS, 1.150f, 0.0f, 0.75f, 1.0f, 1.0f, sideState, 0, false, slopeUp, tanNeg225);
                addLecternPart(mc, out, x, y, z, Direction.WEST, 1.000f + EPS, 0.135f, 0.565f, 0.885f, 0.795f, 0.0625f, 0.75f, 0.9375f, 1.0f, sideState, 0, true, slopeUp, 0.410f);
                addLecternPart(mc, out, x, y, z, Direction.EAST, 1.000f + EPS, 0.115f, 0.565f, 0.865f, 0.795f, 0.0625f, 0.75f, 0.9375f, 1.0f, sideState, 0, false, slopeUp, 0.410f);

                // Book holder sloped top & underside
                out.add(new FaceQuad(x, y, z, Direction.UP, 0.835f + EPS, 0.0f - EPS, 0.230f, 1.0f + EPS, 0.980f, 0.0f, 0.0f, 1.0f, 1.0f, 0xFFFFFF, tex(topName), 0, false, slopeUp, 0.410f));
                out.add(new FaceQuad(x, y, z, Direction.DOWN, 0.025f + EPS, 0.0f - EPS, 0.125f, 1.0f + EPS, 0.865f, 0.0f, 0.0f, 1.0f, 1.0f, 0xFFFFFF, tex("lectern/bottom"), 0, false, slopeUp, -0.410f));
            }
            case EAST -> {
                // Base top & Center 8x8 pedestal
                addQuadIfValid(mc, out, x, y, z, Direction.UP, 0.125f + EPS, tex("lectern/base"), 3, false);
                addLecternPart(mc, out, x, y, z, Direction.EAST, 0.75f + EPS, 0.25f, 0.125f, 0.75f, 0.875f, 0.25f, 0.125f, 0.75f, 0.875f, "lectern/front", 0);
                addLecternPart(mc, out, x, y, z, Direction.WEST, 0.75f + EPS, 0.25f, 0.125f, 0.75f, 0.875f, 0.0f, 0.0f, 1.0f, 0.50f, sideState, 1);
                addLecternPart(mc, out, x, y, z, Direction.SOUTH, 0.75f + EPS, 0.25f, 0.125f, 0.75f, 0.875f, 0.0f, 0.0f, 1.0f, 0.50f, sideState, 1);
                addLecternPart(mc, out, x, y, z, Direction.NORTH, 0.75f + EPS, 0.25f, 0.125f, 0.75f, 0.875f, 0.0f, 0.0f, 1.0f, 0.50f, sideState, 1);

                // Book holder front, back, and sloped sides
                addLecternPart(mc, out, x, y, z, Direction.EAST, 0.885f + EPS, 0.0f - EPS, 0.615f, 1.0f + EPS, 0.845f, 0.0f, 0.75f, 1.0f, 1.0f, sideState, 0, false, slopeUp, tanNeg225);
                addLecternPart(mc, out, x, y, z, Direction.WEST, 0.863f + EPS, 0.0f - EPS, 0.925f, 1.0f + EPS, 1.150f, 0.0f, 0.75f, 1.0f, 1.0f, sideState, 0, false, slopeUp, tanNeg225);
                addLecternPart(mc, out, x, y, z, Direction.SOUTH, 1.000f + EPS, 0.135f, 0.565f, 0.885f, 0.795f, 0.0625f, 0.75f, 0.9375f, 1.0f, sideState, 0, true, slopeUp, 0.410f);
                addLecternPart(mc, out, x, y, z, Direction.NORTH, 1.000f + EPS, 0.115f, 0.565f, 0.865f, 0.795f, 0.0625f, 0.75f, 0.9375f, 1.0f, sideState, 0, false, slopeUp, 0.410f);

                // Book holder sloped top & underside
                out.add(new FaceQuad(x, y, z, Direction.UP, 0.835f + EPS, 0.230f, 0.0f - EPS, 0.980f, 1.0f + EPS, 0.0f, 0.0f, 1.0f, 1.0f, 0xFFFFFF, tex(topName), 3, false, slopeUp, 0.410f));
                out.add(new FaceQuad(x, y, z, Direction.DOWN, 0.025f + EPS, 0.230f, 0.0f - EPS, 0.970f, 1.0f + EPS, 0.0f, 0.0f, 1.0f, 1.0f, 0xFFFFFF, tex("lectern/bottom"), 3, false, slopeUp, -0.410f));
            }
            case WEST -> {
                // Base top & Center 8x8 pedestal
                addQuadIfValid(mc, out, x, y, z, Direction.UP, 0.125f + EPS, tex("lectern/base"), 1, false);
                addLecternPart(mc, out, x, y, z, Direction.WEST, 0.75f + EPS, 0.25f, 0.125f, 0.75f, 0.875f, 0.25f, 0.125f, 0.75f, 0.875f, "lectern/front", 0);
                addLecternPart(mc, out, x, y, z, Direction.EAST, 0.75f + EPS, 0.25f, 0.125f, 0.75f, 0.875f, 0.0f, 0.0f, 1.0f, 0.50f, sideState, 1);
                addLecternPart(mc, out, x, y, z, Direction.NORTH, 0.75f + EPS, 0.25f, 0.125f, 0.75f, 0.875f, 0.0f, 0.0f, 1.0f, 0.50f, sideState, 1);
                addLecternPart(mc, out, x, y, z, Direction.SOUTH, 0.75f + EPS, 0.25f, 0.125f, 0.75f, 0.875f, 0.0f, 0.0f, 1.0f, 0.50f, sideState, 1);

                // Book holder front, back, and sloped sides
                addLecternPart(mc, out, x, y, z, Direction.WEST, 0.885f + EPS, 0.0f - EPS, 0.615f, 1.0f + EPS, 0.845f, 0.0f, 0.75f, 1.0f, 1.0f, sideState, 0, false, slopeUp, tanNeg225);
                addLecternPart(mc, out, x, y, z, Direction.EAST, 0.863f + EPS, 0.0f - EPS, 0.925f, 1.0f + EPS, 1.150f, 0.0f, 0.75f, 1.0f, 1.0f, sideState, 0, false, slopeUp, tanNeg225);
                addLecternPart(mc, out, x, y, z, Direction.NORTH, 1.000f + EPS, 0.135f, 0.565f, 0.885f, 0.795f, 0.0625f, 0.75f, 0.9375f, 1.0f, sideState, 0, true, slopeUp, 0.410f);
                addLecternPart(mc, out, x, y, z, Direction.SOUTH, 1.000f + EPS, 0.115f, 0.565f, 0.865f, 0.795f, 0.0625f, 0.75f, 0.9375f, 1.0f, sideState, 0, false, slopeUp, 0.410f);

                // Book holder sloped top & underside
                out.add(new FaceQuad(x, y, z, Direction.UP, 0.835f + EPS, 0.020f, 0.0f - EPS, 0.770f, 1.0f + EPS, 0.0f, 0.0f, 1.0f, 1.0f, 0xFFFFFF, tex(topName), 1, false, slopeUp, 0.410f));
                out.add(new FaceQuad(x, y, z, Direction.DOWN, 0.025f + EPS, 0.030f, 0.0f - EPS, 0.770f, 1.0f + EPS, 0.0f, 0.0f, 1.0f, 1.0f, 0xFFFFFF, tex("lectern/bottom"), 1, false, slopeUp, -0.410f));
            }
            default -> {
            }
        }
    }

    private static void collectIronDoorQuads(
            Minecraft mc, ClientLevel level, BlockPos pos, BlockState state,
            int x, int y, int z, List<FaceQuad> out
    ) {
        boolean upper = state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER;
        boolean open = state.getValue(DoorBlock.OPEN);
        boolean powered = state.getValue(DoorBlock.POWERED);
        Direction facing = state.getValue(DoorBlock.FACING);
        boolean rightHinge = state.getValue(DoorBlock.HINGE) == DoorHingeSide.RIGHT;

        String f = powered ? "iron_door/powered/" : "iron_door/unpowered/";
        String half = (upper ? "top" : "bottom") + (open ? "_open" : "");
        String mainTex = hasTex(mc, tex(f + half)) ? (f + half) : ("iron_door/" + half);

        Direction doorLeafDir = !open
                ? facing
                : (rightHinge ? facing.getCounterClockWise() : facing.getClockWise());
        boolean flip = open != rightHinge;
        int openCapShift = open ? 2 : 0;
        boolean capFlip = open == flip;

        String sideTex = "iron_door/" + (upper ? "top" : "bottom");
        if (hasTex(mc, tex(f + (upper ? "top" : "bottom")))) {
            sideTex = f + (upper ? "top" : "bottom");
        }

        switch (doorLeafDir) {
            case NORTH -> {
                addDoorPart(mc, out, x, y, z, Direction.NORTH, 0.1875f + EPS, 0.0f, 0.0f, 1.0f, 1.0f, 0.0f, 1.0f, 1.0f, mainTex, 0, !flip);
                addDoorPart(mc, out, x, y, z, Direction.SOUTH, 1.0f + EPS, 0.0f, 0.0f, 1.0f, 1.0f, 0.0f, 1.0f, 1.0f, mainTex, 0, flip);
                addDoorPart(mc, out, x, y, z, Direction.WEST, 1.0f + EPS, 0.8125f, 0.0f, 1.0f, 1.0f, 0.0f, 0.1875f, 1.0f, sideTex, 0, !open || rightHinge);
                addDoorPart(mc, out, x, y, z, Direction.EAST, 1.0f + EPS, 0.0f, 0.0f, 0.1875f, 1.0f, 0.0f, 0.1875f, 1.0f, sideTex, 0, open && rightHinge);
                if (upper) {
                    addDoorPart(mc, out, x, y, z, Direction.UP, 1.0f + EPS, 0.0f, 0.8125f, 1.0f, 1.0f, 0.0f, 1.0f, 0.1875f, mainTex, 2 + openCapShift, capFlip);
                } else if (isFaceExposed(level, pos, Direction.DOWN)) {
                    addDoorPart(mc, out, x, y, z, Direction.DOWN, 1.0f + EPS, 0.0f, 0.0f, 1.0f, 0.1875f, 0.8125f, 1.0f, 1.0f, mainTex, 2 + openCapShift, capFlip);
                }
            }
            case SOUTH -> {
                addDoorPart(mc, out, x, y, z, Direction.SOUTH, 0.1875f + EPS, 0.0f, 0.0f, 1.0f, 1.0f, 0.0f, 1.0f, 1.0f, mainTex, 0, !flip);
                addDoorPart(mc, out, x, y, z, Direction.NORTH, 1.0f + EPS, 0.0f, 0.0f, 1.0f, 1.0f, 0.0f, 1.0f, 1.0f, mainTex, 0, flip);
                addDoorPart(mc, out, x, y, z, Direction.EAST, 1.0f + EPS, 0.8125f, 0.0f, 1.0f, 1.0f, 0.0f, 0.1875f, 1.0f, sideTex, 0, !open || rightHinge);
                addDoorPart(mc, out, x, y, z, Direction.WEST, 1.0f + EPS, 0.0f, 0.0f, 0.1875f, 1.0f, 0.0f, 0.1875f, 1.0f, sideTex, 0, open && rightHinge);
                if (upper) {
                    addDoorPart(mc, out, x, y, z, Direction.UP, 1.0f + EPS, 0.0f, 0.0f, 1.0f, 0.1875f, 0.0f, 1.0f, 0.1875f, mainTex, openCapShift, capFlip);
                } else if (isFaceExposed(level, pos, Direction.DOWN)) {
                    addDoorPart(mc, out, x, y, z, Direction.DOWN, 1.0f + EPS, 0.0f, 0.8125f, 1.0f, 1.0f, 0.8125f, 1.0f, 1.0f, mainTex, openCapShift, capFlip);
                }
            }
            case EAST -> {
                addDoorPart(mc, out, x, y, z, Direction.EAST, 0.1875f + EPS, 0.0f, 0.0f, 1.0f, 1.0f, 0.0f, 1.0f, 1.0f, mainTex, 0, !flip);
                addDoorPart(mc, out, x, y, z, Direction.WEST, 1.0f + EPS, 0.0f, 0.0f, 1.0f, 1.0f, 0.0f, 1.0f, 1.0f, mainTex, 0, flip);
                addDoorPart(mc, out, x, y, z, Direction.NORTH, 1.0f + EPS, 0.8125f, 0.0f, 1.0f, 1.0f, 0.0f, 0.1875f, 1.0f, sideTex, 0, !open || rightHinge);
                addDoorPart(mc, out, x, y, z, Direction.SOUTH, 1.0f + EPS, 0.0f, 0.0f, 0.1875f, 1.0f, 0.0f, 0.1875f, 1.0f, sideTex, 0, open && rightHinge);
                if (upper) {
                    addDoorPart(mc, out, x, y, z, Direction.UP, 1.0f + EPS, 0.0f, 0.0f, 0.1875f, 1.0f, 0.0f, 1.0f, 0.1875f, mainTex, 1 + openCapShift, capFlip);
                } else if (isFaceExposed(level, pos, Direction.DOWN)) {
                    addDoorPart(mc, out, x, y, z, Direction.DOWN, 1.0f + EPS, 0.0f, 0.0f, 0.1875f, 1.0f, 0.8125f, 1.0f, 1.0f, mainTex, 3 + openCapShift, capFlip);
                }
            }
            case WEST -> {
                addDoorPart(mc, out, x, y, z, Direction.WEST, 0.1875f + EPS, 0.0f, 0.0f, 1.0f, 1.0f, 0.0f, 1.0f, 1.0f, mainTex, 0, !flip);
                addDoorPart(mc, out, x, y, z, Direction.EAST, 1.0f + EPS, 0.0f, 0.0f, 1.0f, 1.0f, 0.0f, 1.0f, 1.0f, mainTex, 0, flip);
                addDoorPart(mc, out, x, y, z, Direction.SOUTH, 1.0f + EPS, 0.8125f, 0.0f, 1.0f, 1.0f, 0.0f, 0.1875f, 1.0f, sideTex, 0, !open || rightHinge);
                addDoorPart(mc, out, x, y, z, Direction.NORTH, 1.0f + EPS, 0.0f, 0.0f, 0.1875f, 1.0f, 0.0f, 0.1875f, 1.0f, sideTex, 0, open && rightHinge);
                if (upper) {
                    addDoorPart(mc, out, x, y, z, Direction.UP, 1.0f + EPS, 0.8125f, 0.0f, 1.0f, 1.0f, 0.0f, 1.0f, 0.1875f, mainTex, 3 + openCapShift, capFlip);
                } else if (isFaceExposed(level, pos, Direction.DOWN)) {
                    addDoorPart(mc, out, x, y, z, Direction.DOWN, 1.0f + EPS, 0.8125f, 0.0f, 1.0f, 1.0f, 0.8125f, 1.0f, 1.0f, mainTex, 1 + openCapShift, capFlip);
                }
            }
            default -> {
            }
        }
    }

    private static void collectPistonBaseQuads(
            Minecraft mc, ClientLevel level, BlockPos pos, BlockState state,
            int x, int y, int z, List<FaceQuad> out
    ) {
        Direction facing = state.getValue(PistonBaseBlock.FACING);
        boolean extended = state.getValue(PistonBaseBlock.EXTENDED);
        boolean sticky = state.is(Blocks.STICKY_PISTON);
        String st = sticky ? "_sticky" : "";
        String ex = extended ? "_extended" : "";
        String frontName = extended ? "piston/inner" : ("piston/top" + st);
        float frontDepth = extended ? (0.75f + EPS) : (1.0f + EPS);

        switch (facing) {
            case NORTH -> {
                addPistonSide(mc, level, pos, out, Direction.UP, "piston/side" + st, 0, extended, facing);
                addPistonSide(mc, level, pos, out, Direction.DOWN, "piston/side" + st, 2, extended, facing);
                addQuadIfValid(mc, out, x, y, z, Direction.NORTH, frontDepth, tex(frontName), 0, false);
                addDirectionalBlock(mc, level, pos, out, Direction.SOUTH, "piston/alt1/bottom" + ex + st, 0, false);
                addPistonSide(mc, level, pos, out, Direction.EAST, "piston/side" + st, 1, extended, facing);
                addPistonSide(mc, level, pos, out, Direction.WEST, "piston/side" + st, 3, extended, facing);
            }
            case SOUTH -> {
                addPistonSide(mc, level, pos, out, Direction.UP, "piston/side" + st, 2, extended, facing);
                addPistonSide(mc, level, pos, out, Direction.DOWN, "piston/side" + st, 0, extended, facing);
                addQuadIfValid(mc, out, x, y, z, Direction.SOUTH, frontDepth, tex(frontName), 0, false);
                addDirectionalBlock(mc, level, pos, out, Direction.NORTH, "piston/alt1/bottom" + ex + st, 0, false);
                addPistonSide(mc, level, pos, out, Direction.WEST, "piston/side" + st, 1, extended, facing);
                addPistonSide(mc, level, pos, out, Direction.EAST, "piston/side" + st, 3, extended, facing);
            }
            case EAST -> {
                addPistonSide(mc, level, pos, out, Direction.UP, "piston/side" + st, 3, extended, facing);
                addPistonSide(mc, level, pos, out, Direction.DOWN, "piston/side" + st, 3, extended, facing);
                addQuadIfValid(mc, out, x, y, z, Direction.EAST, frontDepth, tex(frontName), 0, false);
                addDirectionalBlock(mc, level, pos, out, Direction.WEST, "piston/alt1/bottom" + ex + st, 0, false);
                addPistonSide(mc, level, pos, out, Direction.SOUTH, "piston/side" + st, 1, extended, facing);
                addPistonSide(mc, level, pos, out, Direction.NORTH, "piston/side" + st, 3, extended, facing);
            }
            case WEST -> {
                addPistonSide(mc, level, pos, out, Direction.UP, "piston/side" + st, 1, extended, facing);
                addPistonSide(mc, level, pos, out, Direction.DOWN, "piston/side" + st, 1, extended, facing);
                addQuadIfValid(mc, out, x, y, z, Direction.WEST, frontDepth, tex(frontName), 0, false);
                addDirectionalBlock(mc, level, pos, out, Direction.EAST, "piston/alt1/bottom" + ex + st, 0, false);
                addPistonSide(mc, level, pos, out, Direction.NORTH, "piston/side" + st, 1, extended, facing);
                addPistonSide(mc, level, pos, out, Direction.SOUTH, "piston/side" + st, 3, extended, facing);
            }
            case UP -> {
                addQuadIfValid(mc, out, x, y, z, Direction.UP, frontDepth, tex(frontName), 0, false);
                addDirectionalBlock(mc, level, pos, out, Direction.DOWN, "piston/alt1/bottom" + ex + st, 0, false);
                addPistonSide(mc, level, pos, out, Direction.NORTH, "piston/side" + st, 0, extended, facing);
                addPistonSide(mc, level, pos, out, Direction.SOUTH, "piston/side" + st, 0, extended, facing);
                addPistonSide(mc, level, pos, out, Direction.EAST, "piston/side" + st, 0, extended, facing);
                addPistonSide(mc, level, pos, out, Direction.WEST, "piston/side" + st, 0, extended, facing);
            }
            case DOWN -> {
                addQuadIfValid(mc, out, x, y, z, Direction.DOWN, frontDepth, tex(frontName), 0, false);
                addDirectionalBlock(mc, level, pos, out, Direction.UP, "piston/alt1/bottom" + ex + st, 2, false);
                addPistonSide(mc, level, pos, out, Direction.NORTH, "piston/side" + st, 2, extended, facing);
                addPistonSide(mc, level, pos, out, Direction.SOUTH, "piston/side" + st, 2, extended, facing);
                addPistonSide(mc, level, pos, out, Direction.EAST, "piston/side" + st, 2, extended, facing);
                addPistonSide(mc, level, pos, out, Direction.WEST, "piston/side" + st, 2, extended, facing);
            }
        }
    }

    private static void collectPistonHeadQuads(
            Minecraft mc, BlockState state,
            int x, int y, int z, List<FaceQuad> out
    ) {
        Direction facing = state.getValue(PistonHeadBlock.FACING);
        boolean sticky = state.getValue(PistonHeadBlock.TYPE)
                == net.minecraft.world.level.block.state.properties.PistonType.STICKY;
        String st = sticky ? "_sticky" : "";
        String topFront = "piston/top" + st;
        String topBack = "piston/top";
        String sideTex = "piston/side" + st;

        switch (facing) {
            case NORTH -> {
                addQuadIfValid(mc, out, x, y, z, Direction.NORTH, 1.0f + EPS, tex(topFront), 0, false);
                addQuadIfValid(mc, out, x, y, z, Direction.SOUTH, 0.25f + EPS, tex(topBack), 0, false);
                addPistonHeadRim(mc, out, x, y, z, Direction.UP, sideTex, 0, facing);
                addPistonHeadRim(mc, out, x, y, z, Direction.DOWN, sideTex, 2, facing);
                addPistonHeadRim(mc, out, x, y, z, Direction.EAST, sideTex, 1, facing);
                addPistonHeadRim(mc, out, x, y, z, Direction.WEST, sideTex, 3, facing);
            }
            case SOUTH -> {
                addQuadIfValid(mc, out, x, y, z, Direction.SOUTH, 1.0f + EPS, tex(topFront), 0, false);
                addQuadIfValid(mc, out, x, y, z, Direction.NORTH, 0.25f + EPS, tex(topBack), 0, false);
                addPistonHeadRim(mc, out, x, y, z, Direction.UP, sideTex, 2, facing);
                addPistonHeadRim(mc, out, x, y, z, Direction.DOWN, sideTex, 0, facing);
                addPistonHeadRim(mc, out, x, y, z, Direction.WEST, sideTex, 1, facing);
                addPistonHeadRim(mc, out, x, y, z, Direction.EAST, sideTex, 3, facing);
            }
            case EAST -> {
                addQuadIfValid(mc, out, x, y, z, Direction.EAST, 1.0f + EPS, tex(topFront), 0, false);
                addQuadIfValid(mc, out, x, y, z, Direction.WEST, 0.25f + EPS, tex(topBack), 0, false);
                addPistonHeadRim(mc, out, x, y, z, Direction.UP, sideTex, 3, facing);
                addPistonHeadRim(mc, out, x, y, z, Direction.DOWN, sideTex, 3, facing);
                addPistonHeadRim(mc, out, x, y, z, Direction.SOUTH, sideTex, 1, facing);
                addPistonHeadRim(mc, out, x, y, z, Direction.NORTH, sideTex, 3, facing);
            }
            case WEST -> {
                addQuadIfValid(mc, out, x, y, z, Direction.WEST, 1.0f + EPS, tex(topFront), 0, false);
                addQuadIfValid(mc, out, x, y, z, Direction.EAST, 0.25f + EPS, tex(topBack), 0, false);
                addPistonHeadRim(mc, out, x, y, z, Direction.UP, sideTex, 1, facing);
                addPistonHeadRim(mc, out, x, y, z, Direction.DOWN, sideTex, 1, facing);
                addPistonHeadRim(mc, out, x, y, z, Direction.NORTH, sideTex, 1, facing);
                addPistonHeadRim(mc, out, x, y, z, Direction.SOUTH, sideTex, 3, facing);
            }
            case UP -> {
                addQuadIfValid(mc, out, x, y, z, Direction.UP, 1.0f + EPS, tex(topFront), 0, false);
                addQuadIfValid(mc, out, x, y, z, Direction.DOWN, 0.25f + EPS, tex(topBack), 2, false);
                addPistonHeadRim(mc, out, x, y, z, Direction.NORTH, sideTex, 0, facing);
                addPistonHeadRim(mc, out, x, y, z, Direction.SOUTH, sideTex, 0, facing);
                addPistonHeadRim(mc, out, x, y, z, Direction.EAST, sideTex, 0, facing);
                addPistonHeadRim(mc, out, x, y, z, Direction.WEST, sideTex, 0, facing);
            }
            case DOWN -> {
                addQuadIfValid(mc, out, x, y, z, Direction.DOWN, 1.0f + EPS, tex(topFront), 0, false);
                addQuadIfValid(mc, out, x, y, z, Direction.UP, 0.25f + EPS, tex(topBack), 0, false);
                addPistonHeadRim(mc, out, x, y, z, Direction.NORTH, sideTex, 2, facing);
                addPistonHeadRim(mc, out, x, y, z, Direction.SOUTH, sideTex, 2, facing);
                addPistonHeadRim(mc, out, x, y, z, Direction.EAST, sideTex, 2, facing);
                addPistonHeadRim(mc, out, x, y, z, Direction.WEST, sideTex, 2, facing);
            }
        }
    }

    private static void collectObserverQuads(
            Minecraft mc, ClientLevel level, BlockPos pos, BlockState state, List<FaceQuad> out
    ) {
        Direction outputDir = state.getValue(ObserverBlock.FACING).getOpposite();
        boolean on = state.getValue(ObserverBlock.POWERED);
        String sfx = on ? "_on" : "";

        // Format: addDirectionalBlock(..., WORLD_FACE, "texture", rot (0..3), flipU (true/false))
        switch (outputDir) {
            case NORTH -> {
                addDirectionalBlock(mc, level, pos, out, Direction.UP, "observer/top" + sfx, 0, true);
                addDirectionalBlock(mc, level, pos, out, Direction.DOWN, "observer/top" + sfx, 2, false);
                addDirectionalBlock(mc, level, pos, out, Direction.NORTH, "observer/back" + sfx, 0, false); // Redstone output
                addDirectionalBlock(mc, level, pos, out, Direction.SOUTH, "observer/front" + sfx, 0, false); // Face sensor
                addDirectionalBlock(mc, level, pos, out, Direction.EAST, "observer/side" + sfx, 2, false);
                addDirectionalBlock(mc, level, pos, out, Direction.WEST, "observer/side" + sfx, 0, false);
            }
            case SOUTH -> {
                addDirectionalBlock(mc, level, pos, out, Direction.UP, "observer/top" + sfx, 2, true);
                addDirectionalBlock(mc, level, pos, out, Direction.DOWN, "observer/top" + sfx, 0, false);
                addDirectionalBlock(mc, level, pos, out, Direction.SOUTH, "observer/back" + sfx, 0, false); // Redstone output
                addDirectionalBlock(mc, level, pos, out, Direction.NORTH, "observer/front" + sfx, 0, false); // Face sensor
                addDirectionalBlock(mc, level, pos, out, Direction.WEST, "observer/side" + sfx, 2, false);
                addDirectionalBlock(mc, level, pos, out, Direction.EAST, "observer/side" + sfx, 0, false);
            }
            case EAST -> {
                addDirectionalBlock(mc, level, pos, out, Direction.UP, "observer/top" + sfx, 3, true);
                addDirectionalBlock(mc, level, pos, out, Direction.DOWN, "observer/top" + sfx, 3, false);
                addDirectionalBlock(mc, level, pos, out, Direction.EAST, "observer/back" + sfx, 0, false); // Redstone output
                addDirectionalBlock(mc, level, pos, out, Direction.WEST, "observer/front" + sfx, 0, false); // Face sensor
                addDirectionalBlock(mc, level, pos, out, Direction.SOUTH, "observer/side" + sfx, 2, false);
                addDirectionalBlock(mc, level, pos, out, Direction.NORTH, "observer/side" + sfx, 0, false);
            }
            case WEST -> {
                addDirectionalBlock(mc, level, pos, out, Direction.UP, "observer/top" + sfx, 1, true);
                addDirectionalBlock(mc, level, pos, out, Direction.DOWN, "observer/top" + sfx, 1, false);
                addDirectionalBlock(mc, level, pos, out, Direction.WEST, "observer/back" + sfx, 0, false); // Redstone output
                addDirectionalBlock(mc, level, pos, out, Direction.EAST, "observer/front" + sfx, 0, false); // Face sensor
                addDirectionalBlock(mc, level, pos, out, Direction.NORTH, "observer/side" + sfx, 0, false);
                addDirectionalBlock(mc, level, pos, out, Direction.SOUTH, "observer/side" + sfx, 2, false);
            }
            case UP -> {
                addDirectionalBlock(mc, level, pos, out, Direction.UP, "observer/back" + sfx, 0, false); // Redstone output (top)
                addDirectionalBlock(mc, level, pos, out, Direction.DOWN, "observer/front" + sfx, 2, false); // Face sensor (bottom)
                addDirectionalBlock(mc, level, pos, out, Direction.NORTH, "observer/top" + sfx, 0, true);
                addDirectionalBlock(mc, level, pos, out, Direction.SOUTH, "observer/top" + sfx, 0, false);
                addDirectionalBlock(mc, level, pos, out, Direction.EAST, "observer/side" + sfx, 1, false);
                addDirectionalBlock(mc, level, pos, out, Direction.WEST, "observer/side" + sfx, 1, false);
            }
            case DOWN -> {
                addDirectionalBlock(mc, level, pos, out, Direction.DOWN, "observer/back" + sfx, 2, false); // Redstone output (bottom)
                addDirectionalBlock(mc, level, pos, out, Direction.UP, "observer/front" + sfx, 2, false); // Face sensor (top)
                addDirectionalBlock(mc, level, pos, out, Direction.NORTH, "observer/top" + sfx, 2, false);
                addDirectionalBlock(mc, level, pos, out, Direction.SOUTH, "observer/top" + sfx, 2, true);
                addDirectionalBlock(mc, level, pos, out, Direction.EAST, "observer/side" + sfx, 3, false);
                addDirectionalBlock(mc, level, pos, out, Direction.WEST, "observer/side" + sfx, 3, false);
            }
        }
    }

    private static void collectDispenserQuads(
            Minecraft mc, ClientLevel level, BlockPos pos, BlockState state, Block block, List<FaceQuad> out
    ) {
        String baseFolder = (block instanceof DropperBlock) ? "dropper/" : "dispenser/";
        Direction facing = state.getValue(DispenserBlock.FACING);
        boolean triggered = state.getValue(DispenserBlock.TRIGGERED);
        String f = baseFolder + (triggered ? "triggered/" : "untriggered/");

        // Format: addDirectionalBlock(..., WORLD_FACE, "texture", rot (0..3), flipU (true/false))
        switch (facing) {
            case NORTH -> {
                addDirectionalBlock(mc, level, pos, out, Direction.UP, f + "top_arrow", 0, false);
                addDirectionalBlock(mc, level, pos, out, Direction.DOWN, f + "top_arrow", 2, false);
                addDirectionalBlock(mc, level, pos, out, Direction.NORTH, f + "front", 0, false); // Output mouth
                addDirectionalBlock(mc, level, pos, out, Direction.SOUTH, f + "back_indicator", 0, false); // Back
                addDirectionalBlock(mc, level, pos, out, Direction.EAST, f + "side", 0, true);
                addDirectionalBlock(mc, level, pos, out, Direction.WEST, f + "side", 0, false);
            }
            case SOUTH -> {
                addDirectionalBlock(mc, level, pos, out, Direction.UP, f + "top_arrow", 2, false);
                addDirectionalBlock(mc, level, pos, out, Direction.DOWN, f + "top_arrow", 0, false);
                addDirectionalBlock(mc, level, pos, out, Direction.SOUTH, f + "front", 0, false); // Output mouth
                addDirectionalBlock(mc, level, pos, out, Direction.NORTH, f + "back_indicator", 0, false); // Back
                addDirectionalBlock(mc, level, pos, out, Direction.WEST, f + "side", 0, true);
                addDirectionalBlock(mc, level, pos, out, Direction.EAST, f + "side", 0, false);
            }
            case EAST -> {
                addDirectionalBlock(mc, level, pos, out, Direction.UP, f + "top_arrow", 3, false);
                addDirectionalBlock(mc, level, pos, out, Direction.DOWN, f + "top_arrow", 3, false);
                addDirectionalBlock(mc, level, pos, out, Direction.EAST, f + "front", 0, false); // Output mouth
                addDirectionalBlock(mc, level, pos, out, Direction.WEST, f + "back_indicator", 0, false); // Back
                addDirectionalBlock(mc, level, pos, out, Direction.SOUTH, f + "side", 0, true);
                addDirectionalBlock(mc, level, pos, out, Direction.NORTH, f + "side", 0, false);
            }
            case WEST -> {
                addDirectionalBlock(mc, level, pos, out, Direction.UP, f + "top_arrow", 1, false);
                addDirectionalBlock(mc, level, pos, out, Direction.DOWN, f + "top_arrow", 1, false);
                addDirectionalBlock(mc, level, pos, out, Direction.WEST, f + "front", 0, false); // Output mouth
                addDirectionalBlock(mc, level, pos, out, Direction.EAST, f + "back_indicator", 0, false); // Back
                addDirectionalBlock(mc, level, pos, out, Direction.NORTH, f + "side", 0, true);
                addDirectionalBlock(mc, level, pos, out, Direction.SOUTH, f + "side", 0, false);
            }
            case UP -> {
                addDirectionalBlock(mc, level, pos, out, Direction.UP, f + "front_vertical", 0, false); // Output mouth (top)
                addDirectionalBlock(mc, level, pos, out, Direction.DOWN, f + "top_indicator", 0, false); // Back (bottom)
                addDirectionalBlock(mc, level, pos, out, Direction.NORTH, f + "top_arrow", 0, false);
                addDirectionalBlock(mc, level, pos, out, Direction.SOUTH, f + "top_arrow", 0, false);
                addDirectionalBlock(mc, level, pos, out, Direction.EAST, f + "top_arrow", 0, false);
                addDirectionalBlock(mc, level, pos, out, Direction.WEST, f + "top_arrow", 0, false);
            }
            case DOWN -> {
                addDirectionalBlock(mc, level, pos, out, Direction.DOWN, f + "front_vertical", 0, false); // Output mouth (bottom)
                addDirectionalBlock(mc, level, pos, out, Direction.UP, f + "top_indicator", 0, false); // Back (top)
                addDirectionalBlock(mc, level, pos, out, Direction.NORTH, f + "top_arrow", 2, false);
                addDirectionalBlock(mc, level, pos, out, Direction.SOUTH, f + "top_arrow", 2, false);
                addDirectionalBlock(mc, level, pos, out, Direction.EAST, f + "top_arrow", 2, false);
                addDirectionalBlock(mc, level, pos, out, Direction.WEST, f + "top_arrow", 2, false);
            }
        }
    }

    private static void collectFurnaceQuads(
            Minecraft mc, ClientLevel level, BlockPos pos, BlockState state, Block block, List<FaceQuad> out
    ) {
        String folder = (block instanceof BlastFurnaceBlock) ? "blast_furnace/" : (block instanceof SmokerBlock ? "smoker/" : "furnace/");
        boolean lit = state.getValue(AbstractFurnaceBlock.LIT);
        String sfx = lit ? "_on" : "";
        String bottomTex = (block instanceof SmokerBlock) ? "smoker/bottom" : (folder + "top" + sfx);
        int bRot = (block instanceof SmokerBlock) ? 2 : 0; // Rotates only Smoker's bottom 180 deg across all 4 directions
        Direction facing = state.getValue(AbstractFurnaceBlock.FACING);

        // Format: addDirectionalBlock(..., WORLD_FACE, "texture", rot (0..3), flipU (true/false))
        switch (facing) {
            case NORTH -> {
                addDirectionalBlock(mc, level, pos, out, Direction.UP, folder + "top" + sfx, 2, false);
                addDirectionalBlock(mc, level, pos, out, Direction.DOWN, bottomTex, bRot, false);
                addDirectionalBlock(mc, level, pos, out, Direction.NORTH, folder + "front" + sfx, 0, false); // Front
                addDirectionalBlock(mc, level, pos, out, Direction.SOUTH, folder + "side" + sfx, 0, false); // Back
                addDirectionalBlock(mc, level, pos, out, Direction.EAST, folder + "side" + sfx, 0, false); // Right side
                addDirectionalBlock(mc, level, pos, out, Direction.WEST, folder + "side" + sfx, 0, false); // Left side
            }
            case SOUTH -> {
                addDirectionalBlock(mc, level, pos, out, Direction.UP, folder + "top" + sfx, 0, false);
                addDirectionalBlock(mc, level, pos, out, Direction.DOWN, bottomTex, 2 + bRot, false);
                addDirectionalBlock(mc, level, pos, out, Direction.SOUTH, folder + "front" + sfx, 0, false); // Front
                addDirectionalBlock(mc, level, pos, out, Direction.NORTH, folder + "side" + sfx, 0, false); // Back
                addDirectionalBlock(mc, level, pos, out, Direction.WEST, folder + "side" + sfx, 0, false); // Right side
                addDirectionalBlock(mc, level, pos, out, Direction.EAST, folder + "side" + sfx, 0, false); // Left side
            }
            case EAST -> {
                addDirectionalBlock(mc, level, pos, out, Direction.UP, folder + "top" + sfx, 1, false);
                addDirectionalBlock(mc, level, pos, out, Direction.DOWN, bottomTex, 1 + bRot, false);
                addDirectionalBlock(mc, level, pos, out, Direction.EAST, folder + "front" + sfx, 0, false); // Front
                addDirectionalBlock(mc, level, pos, out, Direction.WEST, folder + "side" + sfx, 0, false); // Back
                addDirectionalBlock(mc, level, pos, out, Direction.SOUTH, folder + "side" + sfx, 0, false); // Right side
                addDirectionalBlock(mc, level, pos, out, Direction.NORTH, folder + "side" + sfx, 0, false); // Left side
            }
            case WEST -> {
                addDirectionalBlock(mc, level, pos, out, Direction.UP, folder + "top" + sfx, 3, false);
                addDirectionalBlock(mc, level, pos, out, Direction.DOWN, bottomTex, 3 + bRot, false);
                addDirectionalBlock(mc, level, pos, out, Direction.WEST, folder + "front" + sfx, 0, false); // Front
                addDirectionalBlock(mc, level, pos, out, Direction.EAST, folder + "side" + sfx, 0, false); // Back
                addDirectionalBlock(mc, level, pos, out, Direction.NORTH, folder + "side" + sfx, 0, false); // Right side
                addDirectionalBlock(mc, level, pos, out, Direction.SOUTH, folder + "side" + sfx, 0, false); // Left side
            }
            default -> {
            }
        }
    }

    private static void collectBellQuads(
            Minecraft mc, BlockState state, int x, int y, int z, List<FaceQuad> out
    ) {
        boolean powered = state.getValue(BellBlock.POWERED);
        Identifier barTex = tex(powered ? "bell/bar_powered" : "bell/bar");
        BellAttachType attach = state.getValue(BellBlock.ATTACHMENT);
        Direction facing = state.getValue(BellBlock.FACING);
        float barEps = 0.004f;

        // Pixel columns H-I (cols 8-9 out of 16 -> 0.4375f .. 0.5625f)
        float redU0 = 0.4375f, redU1 = 0.5625f;
        // Pixel lines 3-4 (0.125f .. 0.250f) & lines 4-5 (0.1875f .. 0.3125f)
        float line34V0 = 0.125f, line34V1 = 0.250f;
        float line45V0 = 0.1875f, line45V1 = 0.3125f;

        switch (attach) {
            case CEILING -> {
                // 2px red band centered across the 4x4x4 ceiling mount post (x,z = 7..9 -> 0.4375..0.5625)
                boolean bandAlongX = facing.getAxis() == Direction.Axis.Z;
                float u0 = bandAlongX ? 0.375f : redU0;
                float v0 = bandAlongX ? redU0 : 0.375f;
                float u1 = bandAlongX ? 0.625f : redU1;
                float v1 = bandAlongX ? redU1 : 0.625f;
                addBellPart(mc, out, x, y, z, Direction.DOWN, 0.25f + barEps, u0, v0, u1, v1, redU0, line34V0, redU1, line34V1, barTex, 0);
                Direction sideA = bandAlongX ? Direction.NORTH : Direction.WEST;
                Direction sideB = sideA.getOpposite();
                addBellPart(mc, out, x, y, z, sideA, 0.625f + barEps, redU0, 0.75f, redU1, 1.0f, redU0, line34V0, redU1, line45V1, barTex, 0);
                addBellPart(mc, out, x, y, z, sideB, 0.625f + barEps, redU0, 0.75f, redU1, 1.0f, redU0, line34V0, redU1, line45V1, barTex, 0);
            }
            case FLOOR, DOUBLE_WALL, SINGLE_WALL -> {
                // FLOOR: bar is perpendicular to facing (Z axis -> barAlongX)
                // DOUBLE_WALL & SINGLE_WALL: bar spans along facing's axis (X axis -> barAlongX)
                boolean barAlongX = (attach == BellAttachType.FLOOR)
                        ? (facing.getAxis() == Direction.Axis.Z)
                        : (facing.getAxis() == Direction.Axis.X);
                int topRot = barAlongX ? 0 : 1;

                // Top (lines 3-4) & Bottom (lines 4-5)
                addBellPart(mc, out, x, y, z, Direction.UP, 0.9375f + barEps, redU0, redU0, redU1, redU1, redU0, line34V0, redU1, line34V1, barTex, topRot);
                addBellPart(mc, out, x, y, z, Direction.DOWN, 0.1875f + barEps, redU0, redU0, redU1, redU1, redU0, line45V0, redU1, line45V1, barTex, topRot);

                // Sides (lines 3-4 on sideA, lines 4-5 on sideB)
                Direction sideA = barAlongX ? Direction.NORTH : Direction.WEST;
                Direction sideB = sideA.getOpposite();
                addBellPart(mc, out, x, y, z, sideA, 0.5625f + barEps, redU0, 0.8125f, redU1, 0.9375f, redU0, line34V0, redU1, line34V1, barTex, 0);
                addBellPart(mc, out, x, y, z, sideB, 0.5625f + barEps, redU0, 0.8125f, redU1, 0.9375f, redU0, line45V0, redU1, line45V1, barTex, 0);
            }
        }
    }

    private static void collectLeverQuads(
            Minecraft mc, BlockState state, int x, int y, int z, List<FaceQuad> out
    ) {
        boolean on = state.getValue(LeverBlock.POWERED);
        Identifier baseTex = tex(on ? "lever/base_on" : "lever/base");
        AttachFace attach = state.getValue(LeverBlock.FACE);
        Direction facing = state.getValue(LeverBlock.FACING);
        if (attach == AttachFace.WALL) {
            addSubQuadIfValid(mc, out, x, y, z, facing, 0.1875f + EPS, 0.3125f, 0.25f, 0.6875f, 0.75f, baseTex, 0, false);
        } else {
            Direction outFace = (attach == AttachFace.FLOOR) ? Direction.UP : Direction.DOWN;
            float u0, v0, u1, v1;
            int rot;
            switch (facing) {
                case NORTH -> {
                    u0 = 0.31f;
                    v0 = 0.25f;
                    u1 = 0.8125f;
                    v1 = 0.75f;
                    rot = horizontalRotFromNorth(Direction.NORTH);
                }
                case SOUTH -> {
                    u0 = 0.1875f;
                    v0 = 0.25f;
                    u1 = 0.69f;
                    v1 = 0.75f;
                    rot = horizontalRotFromNorth(Direction.SOUTH);
                }
                case EAST -> {
                    u0 = 0.25f;
                    v0 = 0.31f;
                    u1 = 0.75f;
                    v1 = 0.8125f;
                    rot = horizontalRotFromNorth(Direction.WEST);
                }
                case WEST -> {
                    u0 = 0.25f;
                    v0 = 0.1875f;
                    u1 = 0.75f;
                    v1 = 0.69f;
                    rot = horizontalRotFromNorth(Direction.EAST);
                }
                default -> {
                    u0 = 0.3125f;
                    v0 = 0.25f;
                    u1 = 0.6875f;
                    v1 = 0.75f;
                    rot = 0;
                }
            }
            addSubQuadIfValid(mc, out, x, y, z, outFace, 0.1875f + EPS, u0, v0, u1, v1, baseTex, rot, false);
        }
    }

    private static void collectTripWireQuads(
            Minecraft mc, BlockState state, int x, int y, int z, List<FaceQuad> out
    ) {
        boolean powered = state.getValue(TripWireBlock.POWERED);
        boolean attached = state.getValue(TripWireBlock.ATTACHED);
        float centerY = attached ? 0.09375f : 0.03125f;
        float wireY = centerY + EPS;
        float downDepth = 1.0f - (centerY - EPS);
        Identifier wireTex = tex(powered ? "tripwire/powered" : "tripwire/unpowered");
        if (wireTex == null || !hasTex(mc, wireTex)) return;

        boolean north = state.getValue(TripWireBlock.NORTH);
        boolean south = state.getValue(TripWireBlock.SOUTH);
        boolean east = state.getValue(TripWireBlock.EAST);
        boolean west = state.getValue(TripWireBlock.WEST);

        float min = 0.484375f; // thin 0.5px string
        float max = 0.515625f;

        if (north || south || (!east && !west)) {
            float v0 = north ? 0.0f : min;
            float v1 = south ? 1.0f : max;
            addTripwireStrip(mc, out, x, y, z, Direction.UP, wireY, min, v0, max, v1, wireTex, 1, null, 1.0f);
            addTripwireStrip(mc, out, x, y, z, Direction.DOWN, downDepth, min, 1.0f - v1, max, 1.0f - v0, wireTex, 1, null, 1.0f);
        }
        if (east) {
            float u0 = (north || south) ? max : min;
            addTripwireStrip(mc, out, x, y, z, Direction.UP, wireY, u0, min, 1.0f, max, wireTex, 0, null, 1.0f);
            addTripwireStrip(mc, out, x, y, z, Direction.DOWN, downDepth, u0, min, 1.0f, max, wireTex, 0, null, 1.0f);
        }
        if (west) {
            float u1 = (north || south) ? min : max;
            addTripwireStrip(mc, out, x, y, z, Direction.UP, wireY, 0.0f, min, u1, max, wireTex, 0, null, 1.0f);
            addTripwireStrip(mc, out, x, y, z, Direction.DOWN, downDepth, 0.0f, min, u1, max, wireTex, 0, null, 1.0f);
        }
    }

    private static void collectTripWireHookQuads(
            Minecraft mc, BlockState state, int x, int y, int z, List<FaceQuad> out
    ) {
        if (!state.getValue(TripWireHookBlock.ATTACHED)) return;
        boolean powered = state.getValue(TripWireHookBlock.POWERED);
        Direction facing = state.getValue(TripWireHookBlock.FACING);
        Identifier wireTex = tex(powered ? "tripwire/powered" : "tripwire/unpowered");
        if (wireTex == null || !hasTex(mc, wireTex)) return;

        // 1. LOWER END HEIGHT (DEPTH): tune powered vs unpowered independently
        float wireY = (powered ? 0.035f : 0.113f) + EPS;

        // 2. LENGTH FROM BLOCK EDGE TOWARD HOOK (0.50 = 8 pixels)
        float len = powered ? 0.45f : 0.4f;

        // 3. UPWARD ANGLE (SLOPE): bigger = steeper upward angle
        float angle = powered ? 0.42f : 0.4f;

        float min = 0.484375f;
        float max = 0.515625f;
        Direction slopeUp = facing.getOpposite();
        switch (facing) {
            case NORTH ->
                    addTripwireStrip(mc, out, x, y, z, Direction.UP, wireY, min, 0.0f, max, len, wireTex, 1, slopeUp, angle);
            case SOUTH ->
                    addTripwireStrip(mc, out, x, y, z, Direction.UP, wireY, min, 1.0f - len, max, 1.0f, wireTex, 1, slopeUp, angle);
            case EAST ->
                    addTripwireStrip(mc, out, x, y, z, Direction.UP, wireY, 1.0f - len, min, 1.0f, max, wireTex, 0, slopeUp, angle);
            case WEST ->
                    addTripwireStrip(mc, out, x, y, z, Direction.UP, wireY, 0.0f, min, len, max, wireTex, 0, slopeUp, angle);
            default -> {
            }
        }
    }

    private static void collectCalibratedSculkSensorQuads(
            Minecraft mc, ClientLevel level, BlockPos pos, BlockState state,
            int x, int y, int z, List<FaceQuad> out
    ) {
        int power = state.getValue(SculkSensorBlock.POWER);
        Direction inputDir = state.getValue(CalibratedSculkSensorBlock.FACING).getOpposite();
        Identifier calTop = tex("sculk_sensor/calibrated/top/" + power);
        if (!hasTex(mc, calTop)) {
            calTop = tex("sculk_sensor/calibrated/top");
        }
        if (!hasTex(mc, calTop)) {
            calTop = tex("sculk_sensor/top/" + power);
        }
        Direction topDir = inputDir.getAxis() == Direction.Axis.Z ? inputDir.getOpposite() : inputDir;
        addQuadIfValid(mc, out, x, y, z, Direction.UP, 0.503f, calTop, horizontalRotFromNorth(topDir), false);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (!isFaceExposed(level, pos, side)) continue;
            String sub = (side == inputDir) ? "sculk_sensor/calibrated/input_side/" : "sculk_sensor/side/";
            Identifier sideTex = tex(sub + power);
            if (!hasTex(mc, sideTex) && side == inputDir) {
                sideTex = tex("sculk_sensor/calibrated/input_side");
            }
            addCroppedSideQuad(mc, out, x, y, z, side, 0.0f, 0.0f, 1.0f, 0.50f, sideTex);
        }
    }

    private static void collectBeehiveQuads(
            Minecraft mc, ClientLevel level, BlockPos pos, BlockState state,
            int x, int y, int z, List<FaceQuad> out
    ) {
        int honey = state.getValue(BlockStateProperties.LEVEL_HONEY);
        String lvlName = (honey == 0) ? "0_alt" : String.valueOf(honey);
        Direction facing = state.getValue(BeehiveBlock.FACING);
        String base = state.is(Blocks.BEE_NEST) ? "bee_nest/" : "beehive/";
        String bottomName = state.is(Blocks.BEE_NEST) ? "bee_nest/bottom" : "beehive/end";
        for (Direction face : Direction.values()) {
            if (!isFaceExposed(level, pos, face)) continue;
            if (face == Direction.UP) {
                addQuadIfValid(mc, out, x, y, z, face, 1.0f + EPS, tex(base + "top/" + lvlName), horizontalRotFromNorth(facing), false);
            } else if (face == Direction.DOWN) {
                addQuadIfValid(mc, out, x, y, z, face, 1.0f + EPS, tex(bottomName), 0, false);
            } else if (face == facing) {
                addQuadIfValid(mc, out, x, y, z, face, 1.0f + EPS, tex(base + "front/" + lvlName), 0, false);
            } else {
                addQuadIfValid(mc, out, x, y, z, face, 1.0f + EPS, tex(base + "side"), 0, false);
            }
        }
    }

    private static void collectCauldronQuads(
            Minecraft mc, ClientLevel level, BlockPos pos, BlockState state,
            int x, int y, int z, List<FaceQuad> out
    ) {
        Identifier sideTex;
        if (state.is(Blocks.LAVA_CAULDRON)) {
            sideTex = tex("cauldron/lava/3");
        } else if (state.is(Blocks.WATER_CAULDRON)) {
            int lvl = state.getValue(LayeredCauldronBlock.LEVEL);
            sideTex = tex("cauldron/water/" + lvl);
        } else if (state.is(Blocks.POWDER_SNOW_CAULDRON)) {
            int lvl = state.getValue(LayeredCauldronBlock.LEVEL);
            sideTex = tex("cauldron/powder_snow/" + lvl);
        } else {
            sideTex = tex("cauldron/0");
        }

        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (!isFaceExposed(level, pos, side)) continue;
            // Upper strip (rows 1..13)
            addCroppedSideQuad(mc, out, x, y, z, side, 0.0f, 0.1875f, 1.0f, 1.0f, sideTex);
            // Bottom-left leg (A14..D16)
            addCroppedSideQuad(mc, out, x, y, z, side, 0.0f, 0.0f, 0.25f, 0.1875f, sideTex);
            // Bottom-right leg (M14..P16)
            addCroppedSideQuad(mc, out, x, y, z, side, 0.75f, 0.0f, 1.0f, 0.1875f, sideTex);
        }
    }

    private static void collectNoteBlockQuads(
            Minecraft mc, ClientLevel level, BlockPos pos, BlockState state,
            int x, int y, int z, List<FaceQuad> out
    ) {
        boolean powered = state.getValue(NoteBlock.POWERED);
        int note = state.getValue(NoteBlock.NOTE);
        var instrument = state.getValue(NoteBlock.INSTRUMENT);
        int borderRgb = noteInstrumentBorderRgb(instrument);
        Identifier noteTex = tex("note_block/" + (powered ? "powered/" : "unpowered/") + note);
        Identifier borderTex = tex("note_block/instrument/" + instrument.getSerializedName());
        boolean hasDedicatedBorder = hasTex(mc, borderTex);
        for (Direction face : Direction.values()) {
            if (!isFaceExposed(level, pos, face)) continue;
            if (hasDedicatedBorder) {
                addQuadIfValid(mc, out, x, y, z, face, 1.0f + EPS, borderTex, 0, false);
                addCroppedFaceQuad(mc, out, x, y, z, face, 1.0f + EPS + 0.0005f, 0.0625f, 0.0625f, 0.9375f, 0.9375f, noteTex, 0);
            } else {
                addCroppedFaceQuad(mc, out, x, y, z, face, 1.0f + EPS, 0.0625f, 0.0625f, 0.9375f, 0.9375f, noteTex, 0);
                addColoredBorderFrame(mc, out, x, y, z, face, borderRgb, noteTex);
            }
        }
    }

    private static void collectComposterQuads(
            Minecraft mc, ClientLevel level, BlockPos pos, BlockState state,
            int x, int y, int z, List<FaceQuad> out
    ) {
        int lvl = state.getValue(ComposterBlock.LEVEL);
        Identifier levelTex = tex(lvl == 0 ? "composter/0_alt" : "composter/" + lvl);
        if (isFaceExposed(level, pos, Direction.UP)) {
            addQuadIfValid(mc, out, x, y, z, Direction.UP, 1.0f + EPS, tex("composter/top"), 0, false);
        }
        if (isFaceExposed(level, pos, Direction.DOWN)) {
            addQuadIfValid(mc, out, x, y, z, Direction.DOWN, 1.0f + EPS, tex("composter/bottom"), 0, false);
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (isFaceExposed(level, pos, side)) {
                addQuadIfValid(mc, out, x, y, z, side, 1.0f + EPS, levelTex, 0, false);
            }
        }
    }

    private static void collectRedstoneWireQuads(
            Minecraft mc, BlockState state, int x, int y, int z, List<FaceQuad> out
    ) {
        int power = state.getValue(BlockStateProperties.POWER);
        addDustTexQuads(mc, out, x, y, z, Direction.UP, 0.022f, power);
        if (state.getValue(RedstoneWireBlock.NORTH) == RedstoneSide.UP) {
            addDustTexQuads(mc, out, x, y, z, Direction.NORTH, -0.022f, power);
        }
        if (state.getValue(RedstoneWireBlock.SOUTH) == RedstoneSide.UP) {
            addDustTexQuads(mc, out, x, y, z, Direction.SOUTH, -0.022f, power);
        }
        if (state.getValue(RedstoneWireBlock.EAST) == RedstoneSide.UP) {
            addDustTexQuads(mc, out, x, y, z, Direction.EAST, -0.022f, power);
        }
        if (state.getValue(RedstoneWireBlock.WEST) == RedstoneSide.UP) {
            addDustTexQuads(mc, out, x, y, z, Direction.WEST, -0.022f, power);
        }
    }

    private static void collectRepeaterQuads(
            Minecraft mc, ClientLevel level, BlockPos pos, BlockState state,
            int x, int y, int z, List<FaceQuad> out
    ) {
        int delay = state.getValue(RepeaterBlock.DELAY);
        boolean powered = state.getValue(DiodeBlock.POWERED);
        boolean locked = state.getValue(RepeaterBlock.LOCKED);
        Direction outDir = state.getValue(DiodeBlock.FACING).getOpposite();
        Direction topDir = (outDir.getAxis() == Direction.Axis.X) ? outDir.getOpposite() : outDir;
        int rot = horizontalRotFromNorth(topDir);
        String topName = "repeater/" + delay + (powered ? "_on" : "");
        addQuadIfValid(mc, out, x, y, z, Direction.UP, 0.128f, tex(topName), rot, false);

        if (isFaceExposed(level, pos, Direction.DOWN)) {
            String botName = "repeater/" + delay + (powered ? "_on" : "") + (locked ? "_locked_bottom" : "_bottom");
            addQuadIfValid(mc, out, x, y, z, Direction.DOWN, 1.0f + EPS, tex(botName), horizontalRotFromNorth(outDir.getOpposite()), false);
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (isFaceExposed(level, pos, side)) {
                addCroppedSideQuad(mc, out, x, y, z, side, 0.0f, 0.0f, 1.0f, 0.125f, tex("repeater/side"));
            }
        }
    }

    private static void collectComparatorQuads(
            Minecraft mc, ClientLevel level, BlockPos pos, BlockState state,
            int x, int y, int z, List<FaceQuad> out
    ) {
        boolean subtract = state.getValue(ComparatorBlock.MODE) == ComparatorMode.SUBTRACT;
        boolean powered = state.getValue(DiodeBlock.POWERED);
        Direction outDir = state.getValue(DiodeBlock.FACING).getOpposite();
        Direction topDir = (outDir.getAxis() == Direction.Axis.X) ? outDir.getOpposite() : outDir;
        int rot = horizontalRotFromNorth(topDir);
        String topName = "comparator/" + (powered ? "on" : "off") + (subtract ? "_subtract" : "");
        Identifier topTex = tex(topName);
        if (!hasTex(mc, topTex) && subtract) {
            topTex = tex("comparator/subtract_" + (powered ? "on" : "off"));
        }
        addQuadIfValid(mc, out, x, y, z, Direction.UP, 0.128f, topTex, rot, false);
        if (isFaceExposed(level, pos, Direction.DOWN)) {
            String botName = topName + "_bottom";
            Identifier botTex = tex(botName);
            if (!hasTex(mc, botTex) && subtract) {
                botTex = tex("comparator/subtract_" + (powered ? "on" : "off") + "_bottom");
            }
            addQuadIfValid(mc, out, x, y, z, Direction.DOWN, 1.0f + EPS, botTex, horizontalRotFromNorth(outDir), false);
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (isFaceExposed(level, pos, side)) {
                addCroppedSideQuad(mc, out, x, y, z, side, 0.0f, 0.0f, 1.0f, 0.125f, tex("comparator/side"));
            }
        }
    }

    private static void collectTargetQuads(
            Minecraft mc, ClientLevel level, BlockPos pos, BlockState state,
            int x, int y, int z, List<FaceQuad> out
    ) {
        int power = state.getValue(BlockStateProperties.POWER);
        for (Direction face : Direction.values()) {
            if (!isFaceExposed(level, pos, face)) continue;
            String sub = face.getAxis().isVertical() ? "target/top/" : "target/side/";
            addQuadIfValid(mc, out, x, y, z, face, 1.0f + EPS, tex(sub + power), 0, false);
        }
    }

    private static void collectDaylightDetectorQuads(
            Minecraft mc, ClientLevel level, BlockPos pos, BlockState state,
            int x, int y, int z, List<FaceQuad> out
    ) {
        int power = state.getValue(DaylightDetectorBlock.POWER);
        boolean inv = state.getValue(DaylightDetectorBlock.INVERTED);
        String topSub = inv ? "daylight_detector/inverted_top/" : "daylight_detector/top/";
        String sideSub = inv ? "daylight_detector/inverted_side/" : "daylight_detector/side/";
        addQuadIfValid(mc, out, x, y, z, Direction.UP, 0.377f, tex(topSub + power), 0, false);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (isFaceExposed(level, pos, side)) {
                addCroppedSideQuad(mc, out, x, y, z, side, 0.0f, 0.0f, 1.0f, 0.375f, tex(sideSub + power));
            }
        }
    }

    private static void collectSculkSensorQuads(
            Minecraft mc, ClientLevel level, BlockPos pos, BlockState state,
            int x, int y, int z, List<FaceQuad> out
    ) {
        int power = state.getValue(SculkSensorBlock.POWER);
        addQuadIfValid(mc, out, x, y, z, Direction.UP, 0.503f, tex("sculk_sensor/top/" + power), 0, false);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (isFaceExposed(level, pos, side)) {
                addCroppedSideQuad(mc, out, x, y, z, side, 0.0f, 0.0f, 1.0f, 0.50f, tex("sculk_sensor/side/" + power));
            }
        }
    }

    private static void collectRespawnAnchorQuads(
            Minecraft mc, ClientLevel level, BlockPos pos, BlockState state,
            int x, int y, int z, List<FaceQuad> out
    ) {
        int charges = state.getValue(RespawnAnchorBlock.CHARGE);
        if (isFaceExposed(level, pos, Direction.UP)) {
            addCroppedFaceQuad(mc, out, x, y, z, Direction.UP, 1.0f + EPS, 0.0f, 0.0f, 1.0f, 1.0f, tex("respawn_anchor/top/" + charges), 0);
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (isFaceExposed(level, pos, side)) {
                addQuadIfValid(mc, out, x, y, z, side, 1.0f + EPS, tex("respawn_anchor/side/" + charges), 0, false);
            }
        }
    }

    private static void collectCakeQuads(
            Minecraft mc, ClientLevel level, BlockPos pos, BlockState state,
            int x, int y, int z, List<FaceQuad> out
    ) {
        int bites = state.getValue(CakeBlock.BITES);
        int comparatorVal = (7 - bites) * 2;
        float minX = (1 + bites * 2) / 16.0f; // West edge moves East by 2px per bite
        float maxX = 0.9375f;                  // 15/16
        float minZ = 0.0625f;                  // 1/16
        float maxZ = 0.9375f;                  // 15/16
        float topY = 0.50f + EPS;              // 8/16 + EPS
        String westTex = (bites == 0) ? "cake/14_alt" : ("cake/" + comparatorVal);

        // Format: addCroppedFaceQuad(..., WORLD_FACE, depth, u0, v0, u1, v1, tex(...), rot (0..3))
        addCroppedFaceQuad(mc, out, x, y, z, Direction.UP, topY, minX, minZ, maxX, maxZ, tex("cake/top"), 0); // Top frosting
        if (isFaceExposed(level, pos, Direction.DOWN)) {
            addCroppedFaceQuad(mc, out, x, y, z, Direction.DOWN, 1.0f + EPS, minX, 1.0f - maxZ, maxX, 1.0f - minZ, tex("cake/bottom"), 0); // Bottom base
        }
        addCroppedFaceQuad(mc, out, x, y, z, Direction.NORTH, 0.9375f + EPS, 1.0f - maxX, 0.0f, 1.0f - minX, 0.50f, tex("cake/side"), 0); // North side
        addCroppedFaceQuad(mc, out, x, y, z, Direction.SOUTH, 0.9375f + EPS, minX, 0.0f, maxX, 0.50f, tex("cake/side"), 0); // South side
        addCroppedFaceQuad(mc, out, x, y, z, Direction.EAST, 0.9375f + EPS, minZ, 0.0f, maxZ, 0.50f, tex("cake/side"), 0); // East side
        addCroppedFaceQuad(mc, out, x, y, z, Direction.WEST, (1.0f - minX) + EPS, minZ, 0.0f, maxZ, 0.50f, tex(westTex), 0); // West side (14_alt or inner 12..2)
    }

    private static void collectJukeboxQuads(
            Minecraft mc, ClientLevel level, BlockPos pos, BlockState state,
            int x, int y, int z, List<FaceQuad> out
    ) {
        boolean hasRecord = state.getValue(JukeboxBlock.HAS_RECORD);
        if (isFaceExposed(level, pos, Direction.UP)) {
            addQuadIfValid(mc, out, x, y, z, Direction.UP, 1.0f + EPS, tex(hasRecord ? "jukebox/top_has_record" : "jukebox/top"), 0, false);
        }
        if (isFaceExposed(level, pos, Direction.DOWN)) {
            addQuadIfValid(mc, out, x, y, z, Direction.DOWN, 1.0f + EPS, tex(hasRecord ? "jukebox/side_has_record" : "jukebox/side"), 0, false);
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (isFaceExposed(level, pos, side)) {
                addQuadIfValid(mc, out, x, y, z, side, 1.0f + EPS, tex(hasRecord ? "jukebox/side_has_record" : "jukebox/side"), 0, false);
            }
        }
    }

    private static void collectRedstoneLampQuads(
            Minecraft mc, ClientLevel level, BlockPos pos, BlockState state, List<FaceQuad> out
    ) {
        boolean lit = state.getValue(RedstoneLampBlock.LIT);
        addCubeAllExposed(mc, level, pos, out, tex(lit ? "redstone_lamp/on" : "redstone_lamp/off"));
    }

    private static void collectRedstoneOreQuads(
            Minecraft mc, ClientLevel level, BlockPos pos, BlockState state, List<FaceQuad> out
    ) {
        boolean lit = state.getValue(RedStoneOreBlock.LIT);
        boolean deep = state.is(Blocks.DEEPSLATE_REDSTONE_ORE);
        String name = "redstone_ore/" + (deep ? "deepslate_" : "") + (lit ? "on" : "off");
        addCubeAllExposed(mc, level, pos, out, tex(name));
    }

    private static void collectDetectorRailQuads(
            Minecraft mc, BlockState state, int x, int y, int z, List<FaceQuad> out
    ) {
        boolean on = state.getValue(DetectorRailBlock.POWERED);
        Identifier railTex = tex(on ? "detector_rail/on" : "detector_rail/off");
        var shape = state.getValue(DetectorRailBlock.SHAPE);
        Direction slopeDir = switch (shape) {
            case ASCENDING_NORTH -> Direction.NORTH;
            case ASCENDING_SOUTH -> Direction.SOUTH;
            case ASCENDING_EAST -> Direction.EAST;
            case ASCENDING_WEST -> Direction.WEST;
            default -> null;
        };
        int rot = (shape == net.minecraft.world.level.block.state.properties.RailShape.EAST_WEST
                || shape == net.minecraft.world.level.block.state.properties.RailShape.ASCENDING_EAST
                || shape == net.minecraft.world.level.block.state.properties.RailShape.ASCENDING_WEST) ? 3 : 0;
        if (railTex != null && hasTex(mc, railTex)) {
            out.add(new FaceQuad(x, y, z, Direction.UP, 0.063f, 0.0f, 0.0f, 1.0f, 1.0f, 0.0f, 0.0f, 1.0f, 1.0f, 0xFFFFFF, railTex, rot, false, slopeDir));
        }
    }

    private static void collectWeightedPressurePlateQuads(
            Minecraft mc, BlockState state, int x, int y, int z, List<FaceQuad> out
    ) {
        int power = state.getValue(WeightedPressurePlateBlock.POWER);
        float topY = (power > 0 ? 0.03125f : 0.0625f) + EPS;
        String folder = state.is(Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE)
                ? "heavy_weighted_pressure_plate/"
                : "light_weighted_pressure_plate/";
        addCroppedFaceQuad(mc, out, x, y, z, Direction.UP, topY, 0.0625f, 0.0625f, 0.9375f, 0.9375f, tex(folder + power), 0);
    }

    private static void collectScaffoldingQuads(
            Minecraft mc, BlockState state, int x, int y, int z, List<FaceQuad> out
    ) {
        int dist = state.getValue(ScaffoldingBlock.DISTANCE);
        addQuadIfValid(mc, out, x, y, z, Direction.UP, 1.0f + EPS, tex("scaffolding/top/" + dist), 0, false);
    }

    private static void collectLeavesQuads(
            Minecraft mc, ClientLevel level, BlockPos pos, BlockState state,
            int x, int y, int z, List<FaceQuad> out
    ) {
        int dist = state.getValue(LeavesBlock.DISTANCE);
        boolean persistent = state.getValue(LeavesBlock.PERSISTENT);
        String leafType = resolveLeafFolder(state);
        if (leafType != null) {
            Identifier distTex = tex("leaves/" + leafType + "/" + dist);
            addCubeAllExposed(mc, level, pos, out, distTex);
            if (!persistent) {
                Identifier nonPers = tex("leaves/" + leafType + "/not_persistent");
                for (Direction face : Direction.values()) {
                    if (isFaceExposed(level, pos, face)) {
                        addQuadIfValid(mc, out, x, y, z, face, 1.0f + EPS + 0.001f, nonPers, 0, false);
                    }
                }
            }
        }
    }

    private static void collectBlockQuads(Minecraft mc, ClientLevel level, BlockPos pos, BlockState state, List<FaceQuad> out) {
        Block block = state.getBlock();
        int x = pos.getX();
        int y = pos.getY();
        int z = pos.getZ();

        switch (block) {
            case RedstoneWireBlock _ -> collectRedstoneWireQuads(mc, state, x, y, z, out);
            case RepeaterBlock _ -> collectRepeaterQuads(mc, level, pos, state, x, y, z, out);
            case ComparatorBlock _ -> collectComparatorQuads(mc, level, pos, state, x, y, z, out);
            case ObserverBlock _ -> collectObserverQuads(mc, level, pos, state, out);
            case PistonBaseBlock _ -> collectPistonBaseQuads(mc, level, pos, state, x, y, z, out);
            case PistonHeadBlock _ -> collectPistonHeadQuads(mc, state, x, y, z, out);
            case HopperBlock _ -> collectHopperQuads(mc, level, pos, state, x, y, z, out);
            case DispenserBlock _ -> collectDispenserQuads(mc, level, pos, state, block, out);
            case CrafterBlock _ -> collectCrafterQuads(mc, level, pos, state, out);
            case TargetBlock _ -> collectTargetQuads(mc, level, pos, state, x, y, z, out);
            case DaylightDetectorBlock _ -> collectDaylightDetectorQuads(mc, level, pos, state, x, y, z, out);
            case CalibratedSculkSensorBlock _ -> collectCalibratedSculkSensorQuads(mc, level, pos, state, x, y, z, out);
            case SculkSensorBlock _ -> collectSculkSensorQuads(mc, level, pos, state, x, y, z, out);
            case BeehiveBlock _ -> collectBeehiveQuads(mc, level, pos, state, x, y, z, out);
            case ComposterBlock _ -> collectComposterQuads(mc, level, pos, state, x, y, z, out);
            case AbstractCauldronBlock _ -> collectCauldronQuads(mc, level, pos, state, x, y, z, out);
            case RespawnAnchorBlock _ -> collectRespawnAnchorQuads(mc, level, pos, state, x, y, z, out);
            case CakeBlock _ -> collectCakeQuads(mc, level, pos, state, x, y, z, out);
            case LecternBlock _ -> collectLecternQuads(mc, level, pos, state, x, y, z, out);
            case JukeboxBlock _ -> collectJukeboxQuads(mc, level, pos, state, x, y, z, out);
            case AbstractFurnaceBlock _ -> collectFurnaceQuads(mc, level, pos, state, block, out);
            case RedstoneLampBlock _ -> collectRedstoneLampQuads(mc, level, pos, state, out);
            case RedStoneOreBlock _ -> collectRedstoneOreQuads(mc, level, pos, state, out);
            case DetectorRailBlock _ -> collectDetectorRailQuads(mc, state, x, y, z, out);
            case WeightedPressurePlateBlock _ -> collectWeightedPressurePlateQuads(mc, state, x, y, z, out);
            case BellBlock _ -> collectBellQuads(mc, state, x, y, z, out);
            case LeverBlock _ -> collectLeverQuads(mc, state, x, y, z, out);
            case TripWireBlock _ -> collectTripWireQuads(mc, state, x, y, z, out);
            case TripWireHookBlock _ -> collectTripWireHookQuads(mc, state, x, y, z, out);
            case NoteBlock _ -> collectNoteBlockQuads(mc, level, pos, state, x, y, z, out);
            case ScaffoldingBlock _ -> collectScaffoldingQuads(mc, state, x, y, z, out);
            case LeavesBlock _ -> collectLeavesQuads(mc, level, pos, state, x, y, z, out);
            default -> {
                if (state.is(Blocks.IRON_DOOR) && block instanceof DoorBlock) {
                    collectIronDoorQuads(mc, level, pos, state, x, y, z, out);
                }
            }
        }
    }

    private static String resolveLeafFolder(BlockState state) {
        if (state.is(Blocks.OAK_LEAVES)) return "oak";
        if (state.is(Blocks.SPRUCE_LEAVES)) return "spruce";
        if (state.is(Blocks.BIRCH_LEAVES)) return "birch";
        if (state.is(Blocks.JUNGLE_LEAVES)) return "jungle";
        if (state.is(Blocks.ACACIA_LEAVES)) return "acacia";
        if (state.is(Blocks.DARK_OAK_LEAVES)) return "dark_oak";
        if (state.is(Blocks.MANGROVE_LEAVES)) return "mangrove";
        if (state.is(Blocks.CHERRY_LEAVES)) return "cherry";
        if (state.is(Blocks.PALE_OAK_LEAVES)) return "pale_oak";
        if (state.is(Blocks.AZALEA_LEAVES)) return "azalea";
        if (state.is(Blocks.FLOWERING_AZALEA_LEAVES)) return "flowering_azalea";
        return null;
    }

    private static int noteInstrumentBorderRgb(net.minecraft.world.level.block.state.properties.NoteBlockInstrument instrument) {
        return switch (instrument) {
            case HARP -> 0x3A2E25;            // Dirt / Air / Default (dark brown)
            case BASEDRUM -> 0x5A5A5A;        // Stone (gray)
            case SNARE -> 0xE6DC8A;           // Sand / Gravel (pale yellow)
            case HAT -> 0xA8E6F0;             // Glass (light cyan)
            case BASS -> 0x7A5230;            // Wood (warm brown)
            case FLUTE -> 0xD9A7B0;           // Clay (soft rose)
            case BELL -> 0xFCEE4B;            // Gold Block (bright gold)
            case GUITAR -> 0xF0F0F0;          // Wool (white)
            case CHIME -> 0x99D9EA;           // Packed Ice (ice blue)
            case XYLOPHONE -> 0xE8E4D0;       // Bone Block (ivory)
            case IRON_XYLOPHONE -> 0xD8D8D8;  // Iron Block (silver)
            case COW_BELL -> 0x5E4634;        // Soul Sand (umber)
            case DIDGERIDOO -> 0xE38A27;      // Pumpkin (orange)
            case BIT -> 0x41D968;             // Emerald Block (emerald)
            case BANJO -> 0xD4B844;           // Hay Bale (straw yellow)
            case PLING -> 0xFFF275;           // Glowstone (light gold)
            default -> 0x8C64B8;              // Mob Heads / Custom Sound (purple)
        };
    }

    private static void addColoredBorderFrame(
            Minecraft mc, List<FaceQuad> out,
            int x, int y, int z, Direction face,
            int rgb, Identifier maskTex
    ) {
        if (maskTex == null || !hasTex(mc, maskTex)) return;
        float b = 0.0625f; // 1 pixel border
        // Top strip
        out.add(new FaceQuad(x, y, z, face, (float) 1.0025, 0.0f, 0.0f, 1.0f, b, 0.0f, 0.0f, 0.0625f, 0.0625f, rgb, maskTex, 0, false, null));
        // Bottom strip
        out.add(new FaceQuad(x, y, z, face, (float) 1.0025, 0.0f, 1.0f - b, 1.0f, 1.0f, 0.0f, 0.0f, 0.0625f, 0.0625f, rgb, maskTex, 0, false, null));
        // Left strip
        out.add(new FaceQuad(x, y, z, face, (float) 1.0025, 0.0f, b, b, 1.0f - b, 0.0f, 0.0f, 0.0625f, 0.0625f, rgb, maskTex, 0, false, null));
        // Right strip
        out.add(new FaceQuad(x, y, z, face, (float) 1.0025, 1.0f - b, b, 1.0f, 1.0f - b, 0.0f, 0.0f, 0.0625f, 0.0625f, rgb, maskTex, 0, false, null));
    }

    private static float faceX(int bx, Direction face, float depth, float u) {
        return switch (face) {
            case UP, DOWN, SOUTH -> bx + u;
            case NORTH -> bx + (1.0f - u);
            case WEST -> bx + (1.0f - depth);
            case EAST -> bx + depth;
        };
    }

    private static float faceY(int by, Direction face, float depth, float v) {
        return switch (face) {
            case UP -> by + depth;
            case DOWN -> by + (1.0f - depth);
            case NORTH, SOUTH, WEST, EAST -> by + v;
        };
    }

    private static float faceZ(int bz, Direction face, float depth, float u, float v) {
        return switch (face) {
            case UP -> bz + v;
            case DOWN -> bz + (1.0f - v);
            case NORTH -> bz + (1.0f - depth);
            case SOUTH -> bz + depth;
            case WEST -> bz + u;
            case EAST -> bz + (1.0f - u);
        };
    }

    private static float slopeOffset(Direction face, Direction slopeDir, float slopeScale, float u, float v) {
        if (slopeDir == null) return 0.0f;
        if (face.getAxis().isVertical()) {
            return slopeScale * switch (slopeDir) {
                case NORTH -> 1.0f - v;
                case SOUTH -> v;
                case WEST -> 1.0f - u;
                case EAST -> u;
                default -> 0.0f;
            };
        }
        // Horizontal side face shearing along slopeDir (e.g., EAST/WEST sides sloping up toward SOUTH)
        return slopeScale * switch (face) {
            case EAST -> (slopeDir == Direction.NORTH) ? u : (slopeDir == Direction.SOUTH ? (1.0f - u) : 0.0f);
            case WEST -> (slopeDir == Direction.SOUTH) ? u : (slopeDir == Direction.NORTH ? (1.0f - u) : 0.0f);
            case SOUTH -> (slopeDir == Direction.EAST) ? u : (slopeDir == Direction.WEST ? (1.0f - u) : 0.0f);
            case NORTH -> (slopeDir == Direction.WEST) ? u : (slopeDir == Direction.EAST ? (1.0f - u) : 0.0f);
            default -> 0.0f;
        };
    }

    private static void emitTexturedFaceQuad(Matrix4f mat, VertexConsumer buffer, FaceQuad q, int alpha, Vec3 camPos) {
        Direction face = q.face();
        int bx = q.bx();
        int by = q.by();
        int bz = q.bz();
        float depth = q.depth();
        float qu0 = q.qU0();
        float qv0 = q.qV0();
        float qu1 = q.qU1();
        float qv1 = q.qV1();
        float rawU0 = q.tU0();
        float rawU1 = q.tU1();
        float rawV0 = q.tV0();
        float rawV1 = q.tV1();
        boolean flipV = face.getAxis().isHorizontal();
        float u0 = q.flipU() ? rawU1 : rawU0;
        float u1 = q.flipU() ? rawU0 : rawU1;
        float v0 = flipV ? rawV1 : rawV0;
        float v1 = flipV ? rawV0 : rawV1;
        float tu00 = u0, tv00 = v0;
        float tu01 = u0, tv01 = v1;
        float tu11 = u1, tv11 = v1;
        float tu10 = u1, tv10 = v0;
        for (int r = 0; r < q.rotSteps(); r++) {
            float tmpU = tu00, tmpV = tv00;
            tu00 = tu10;
            tv00 = tv10;
            tu10 = tu11;
            tv10 = tv11;
            tu11 = tu01;
            tv11 = tv01;
            tu01 = tmpU;
            tv01 = tmpV;
        }
        int rgb = q.rgb();
        int rCol = (rgb >>> 16) & 0xFF;
        int gCol = (rgb >>> 8) & 0xFF;
        int bCol = rgb & 0xFF;
        int nX = face.getStepX();
        int nY = face.getStepY();
        int nZ = face.getStepZ();
        float y00 = faceY(by, face, depth, qv0) + slopeOffset(face, q.slopeDir(), q.slopeScale(), qu0, qv0);
        float y01 = faceY(by, face, depth, qv1) + slopeOffset(face, q.slopeDir(), q.slopeScale(), qu0, qv1);
        float y11 = faceY(by, face, depth, qv1) + slopeOffset(face, q.slopeDir(), q.slopeScale(), qu1, qv1);
        float y10 = faceY(by, face, depth, qv0) + slopeOffset(face, q.slopeDir(), q.slopeScale(), qu1, qv0);

        float x00 = faceX(bx, face, depth, qu0), z00 = faceZ(bz, face, depth, qu0, qv0);
        float x01 = faceX(bx, face, depth, qu0), z01 = faceZ(bz, face, depth, qu0, qv1);
        float x11 = faceX(bx, face, depth, qu1), z11 = faceZ(bz, face, depth, qu1, qv1);
        float x10 = faceX(bx, face, depth, qu1), z10 = faceZ(bz, face, depth, qu1, qv0);

        if (q.slopeDir() != null && face.getAxis().isHorizontal()) {
            if (q.slopeDir().getAxis() == face.getAxis()) {
                // Front/Back faces: lean top edge inward/outward along face normal
                float sign = (q.slopeDir() == face.getOpposite()) ? -1.0f : 1.0f;
                float shift = sign * q.slopeScale() * (qv1 - qv0);
                x01 += nX * shift;
                z01 += nZ * shift;
                x11 += nX * shift;
                z11 += nZ * shift;
            } else if (q.slopeDir().getAxis().isHorizontal()) {
                // Left/Right side faces: shear top edge horizontally along slopeDir (e.g., 22.5 deg)
                float edgeLean = (float) Math.tan(Math.toRadians(-22.5)) * (qv1 - qv0);
                x01 += q.slopeDir().getStepX() * edgeLean;
                z01 += q.slopeDir().getStepZ() * edgeLean;
                x11 += q.slopeDir().getStepX() * edgeLean;
                z11 += q.slopeDir().getStepZ() * edgeLean;
            }
        }

        if (face == Direction.UP && q.slopeDir() == null && camPos.y < y00) return;
        if (face == Direction.DOWN && q.slopeDir() == null && camPos.y > y00) return;
        if (q.slopeDir() == null) {
            if (face == Direction.NORTH && camPos.z > z00) return;
            if (face == Direction.SOUTH && camPos.z < z00) return;
            if (face == Direction.WEST && camPos.x > x00) return;
            if (face == Direction.EAST && camPos.x < x00) return;
        }

        buffer.addVertex(mat, x00, y00, z00)
                .setColor(rCol, gCol, bCol, alpha)
                .setUv(tu00, tv00)
                .setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY)
                .setLight(FULL_BRIGHT)
                .setNormal(nX, nY, nZ);
        buffer.addVertex(mat, x01, y01, z01)
                .setColor(rCol, gCol, bCol, alpha)
                .setUv(tu01, tv01)
                .setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY)
                .setLight(FULL_BRIGHT)
                .setNormal(nX, nY, nZ);
        buffer.addVertex(mat, x11, y11, z11)
                .setColor(rCol, gCol, bCol, alpha)
                .setUv(tu11, tv11)
                .setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY)
                .setLight(FULL_BRIGHT)
                .setNormal(nX, nY, nZ);
        buffer.addVertex(mat, x10, y10, z10)
                .setColor(rCol, gCol, bCol, alpha)
                .setUv(tu10, tv10)
                .setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY)
                .setLight(FULL_BRIGHT)
                .setNormal(nX, nY, nZ);
    }

    private static boolean isHoldingRedstoneItem(LocalPlayer player) {
        return isRedstoneStack(player.getMainHandItem()) || isRedstoneStack(player.getOffhandItem());
    }

    private static boolean isRedstoneStack(ItemStack stack) {
        return !stack.isEmpty() && REDSTONE_ITEMS.contains(stack.getItem());
    }

    private record FaceQuad(
            int bx,
            int by,
            int bz,
            Direction face,
            float depth,
            float qU0,
            float qV0,
            float qU1,
            float qV1,
            float tU0,
            float tV0,
            float tU1,
            float tV1,
            int rgb,
            Identifier texture,
            int rotSteps,
            boolean flipU,
            Direction slopeDir,
            float slopeScale
    ) {
        private FaceQuad(
                int bx, int by, int bz, Direction face, float depth,
                float qU0, float qV0, float qU1, float qV1,
                float tU0, float tV0, float tU1, float tV1,
                int rgb, Identifier texture, int rotSteps, boolean flipU, Direction slopeDir
        ) {
            this(bx, by, bz, face, depth, qU0, qV0, qU1, qV1, tU0, tV0, tU1, tV1, rgb, texture, rotSteps, flipU, slopeDir, 1.0f);
        }
    }

    private record CachedSection(List<FaceQuad> quads, long scannedAtMs) {
    }
}