package com.lockjinns.overlays.client.render;

import com.lockjinns.overlays.client.config.OverlaysConfig;
import com.lockjinns.overlays.client.config.TrajectoryStyle;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public final class ProjectileTrajectoryRenderer {
    private static final List<PinnedBlast> PINNED_BLASTS = new ArrayList<>();
    private static final java.util.Set<Integer> SEEN_PROJECTILE_IDS = new java.util.HashSet<>();
    private static List<PinnedBlast> lastFrameAoePredictions = List.of();
    private ProjectileTrajectoryRenderer() {
    }

    public static void render(LevelRenderContext context) {
        OverlaysConfig cfg = OverlaysConfig.INSTANCE;
        OverlayRenderUtils.WorldOverlayContext ctx = OverlayRenderUtils.resolveFirstPersonContext(context, cfg.projectileTrajectoryEnabled);
        if (ctx == null) {
            return;
        }
        Minecraft mc = ctx.mc();
        LocalPlayer player = ctx.player();
        Level level = ctx.level();
        float partialTick = ctx.partialTick();
        Vec3 camPos = ctx.camPos();
        PoseStack poseStack = context.poseStack();
        SubmitNodeCollector collector = context.submitNodeCollector();

        long gameTime = level.getGameTime();
        PINNED_BLASTS.removeIf(p -> gameTime >= p.expireTick());

        // Detect newly spawned AoE projectiles owned by the player (Wind Charge, Splash/Lingering Potion, Firework)
        boolean spawnedNewNonFireworkAoe = false;
        if (level instanceof net.minecraft.client.multiplayer.ClientLevel clientLevel) {
            java.util.Set<Integer> activeIds = new java.util.HashSet<>();
            for (Entity entity : clientLevel.entitiesForRendering()) {
                if (entity instanceof net.minecraft.world.entity.projectile.Projectile proj
                        && proj.getOwner() == player
                        && isTrackedAoeProjectile(proj)) {
                    int id = entity.getId();
                    activeIds.add(id);
                    if (SEEN_PROJECTILE_IDS.add(id) && entity.tickCount <= 3) {
                        spawnedNewNonFireworkAoe = true;
                    }
                }
            }
            SEEN_PROJECTILE_IDS.retainAll(activeIds);
        }

        // Pin spheres strictly at the expected blast point when any AoE projectile is fired/thrown
        if (spawnedNewNonFireworkAoe && cfg.projectileTrajectoryShowBlastRadius && !lastFrameAoePredictions.isEmpty()) {
            for (PinnedBlast pred : lastFrameAoePredictions) {
                PINNED_BLASTS.add(new PinnedBlast(-1, pred.center(), pred.radius(), pred.colorRgb(), gameTime + 45L));
            }
            while (PINNED_BLASTS.size() > 16) {
                PINNED_BLASTS.removeFirst();
            }
            lastFrameAoePredictions = List.of();
        }

        List<TrajectorySpec> specs = resolveActiveSpecs(player, cfg);

        List<PinnedBlast> currentFrameAoePredictions = new ArrayList<>();

        if (!specs.isEmpty()) {
            Vec3 eyePos = player.getEyePosition(partialTick);
            boolean isFreecam = OverlayRenderUtils.isFreecam(mc, player, camPos, partialTick);
            double minVisibleDist = isFreecam ? 0.35 : 0.65;

            float yaw = Mth.lerp(partialTick, player.yRotO, player.getYRot());
            float pitch = Mth.lerp(partialTick, player.xRotO, player.getXRot());

            // Exact vanilla Projectile spawn position: (x, eyeY - 0.1F, z), except WindCharge which spawns at exact eyeY
            Vec3 defaultPhysicsStartPos = eyePos.add(0.0, -0.10000000149011612, 0.0);

            Vec3 rawVel = player.getDeltaMovement();
            Vec3 playerVel = new Vec3(rawVel.x, player.onGround() ? 0.0 : rawVel.y, rawVel.z);

            for (TrajectorySpec spec : specs) {
                Vec3 effectivePlayerVel = spec.ignorePlayerVel ? Vec3.ZERO : playerVel;
                Vec3 handVisualStart = computeHandStartPos(player, eyePos, yaw, pitch, spec.isMainHand);

                Vec3 physicsStartPos = defaultPhysicsStartPos;
                if (spec.isFishingBobber) {
                    float yawRad = (yaw + spec.yawOffsetDeg) * ((float) Math.PI / 180.0f);
                    physicsStartPos = new Vec3(
                            eyePos.x - Mth.cos(yawRad) * 0.3,
                            eyePos.y,
                            eyePos.z - Mth.sin(yawRad) * 0.3
                    );
                } else if (spec.isWindCharge) {
                    physicsStartPos = eyePos;
                }

                SimulationResult sim = simulateTrajectory(
                        level, player, physicsStartPos, handVisualStart,
                        yaw, pitch, effectivePlayerVel, spec
                );
                if (sim.points().size() < 2) {
                    continue;
                }

                // Record live AoE prediction so spamming throws pins every shot's exact impact point
                if (cfg.projectileTrajectoryShowBlastRadius && sim.aoeRadius() > 0.0 && sim.hitLocation() != null) {
                    int colorRgb = sim.hitEntity() != null
                            ? (cfg.projectileTrajectoryEntityColor & 0xFFFFFF)
                            : (cfg.projectileTrajectoryColor & 0xFFFFFF);
                    currentFrameAoePredictions.add(new PinnedBlast(-1, sim.hitLocation(), sim.aoeRadius(), colorRgb, 0L));
                }

                submitTrajectoryGeometry(level, player, poseStack, collector, camPos, sim, cfg, minVisibleDist);
            }
        }

        lastFrameAoePredictions = currentFrameAoePredictions;

        // Render all pinned AoE blast spheres (and affected entity hitboxes) for in-flight Wind Charges, Potions, and Fireworks
        if (cfg.projectileTrajectoryShowBlastRadius && !PINNED_BLASTS.isEmpty()) {
            float opacityFactor = Mth.clamp(cfg.projectileTrajectoryOpacity, 10, 100) / 100.0f;
            float blastOpacityFactor = Mth.clamp(cfg.projectileTrajectoryBlastOpacity, 5, 100) / 100.0f;
            int entRgb = cfg.projectileTrajectoryEntityColor & 0xFFFFFF;
            float er = ((entRgb >>> 16) & 0xFF) / 255.0f;
            float eg = ((entRgb >>> 8) & 0xFF) / 255.0f;
            float eb = (entRgb & 0xFF) / 255.0f;

            record PreparedBlast(Vec3 relCenter, double radius, float r, float g, float b, float fade,
                                 List<AABB> targetBoxes) {
            }
            List<PreparedBlast> preparedBlasts = new ArrayList<>(PINNED_BLASTS.size());
            for (PinnedBlast pinned : PINNED_BLASTS) {
                float fade = Mth.clamp((float) (pinned.expireTick() - gameTime) / 12.0f, 0.25f, 1.0f);
                int rgb = pinned.colorRgb();
                float r = ((rgb >>> 16) & 0xFF) / 255.0f;
                float g = ((rgb >>> 8) & 0xFF) / 255.0f;
                float b = (rgb & 0xFF) / 255.0f;
                List<AABB> boxes = List.of();
                if (cfg.projectileTrajectoryShowImpactBox) {
                    List<LivingEntity> targets = findPinnedBlastTargets(level, player, pinned);
                    if (!targets.isEmpty()) {
                        boxes = new ArrayList<>(targets.size());
                        for (LivingEntity target : targets) {
                            boxes.add(target.getBoundingBox().inflate(0.02).move(-camPos.x, -camPos.y, -camPos.z));
                        }
                    }
                }
                preparedBlasts.add(new PreparedBlast(pinned.center().subtract(camPos), pinned.radius(), r, g, b, fade, boxes));
            }

            collector.submitCustomGeometry(poseStack, RenderTypes.debugQuads(), (pose, buffer) -> {
                Matrix4f mat = pose.pose();
                for (PreparedBlast blast : preparedBlasts) {
                    emitFilledBlastSphere(buffer, mat, blast.relCenter(), blast.radius(), blast.r(), blast.g(), blast.b(), 0.40f * blastOpacityFactor * blast.fade());
                    for (AABB box : blast.targetBoxes()) {
                        OverlayRenderUtils.emitFilledBox(buffer, mat, box, er, eg, eb, 0.24f * opacityFactor * blast.fade());
                    }
                }
            });

            collector.submitCustomGeometry(poseStack, RenderTypes.lines(), (pose, buffer) -> {
                Matrix4f mat = pose.pose();
                for (PreparedBlast blast : preparedBlasts) {
                    emitBlastSphereRim(buffer, mat, blast.relCenter(), blast.radius(), blast.r(), blast.g(), blast.b(), 0.95f * blastOpacityFactor * blast.fade());
                    for (AABB box : blast.targetBoxes()) {
                        OverlayRenderUtils.emitBoxOutline(buffer, mat, box, er, eg, eb, 0.90f * opacityFactor * blast.fade(), 2.0f);
                    }
                }
            });
        }
    }

    private static Vec3 computeHandStartPos(LocalPlayer player, Vec3 eyePos, float yawDeg, float pitchDeg, boolean isMainHand) {
        HumanoidArm arm = isMainHand ? player.getMainArm() : player.getMainArm().getOpposite();
        float sideSign = (arm == HumanoidArm.RIGHT) ? -1.0f : 1.0f;

        float yawRad = (float) Math.toRadians(yawDeg);
        float pitchRad = (float) Math.toRadians(pitchDeg);

        double rightX = Math.cos(yawRad) * sideSign;
        double rightZ = Math.sin(yawRad) * sideSign;

        double fwdX = -Math.sin(yawRad) * Math.cos(pitchRad);
        double fwdY = -Math.sin(pitchRad);
        double fwdZ = Math.cos(yawRad) * Math.cos(pitchRad);

        return eyePos.add(
                rightX * 0.18 + fwdX * 0.25,
                -0.12 + fwdY * 0.25,
                rightZ * 0.18 + fwdZ * 0.25
        );
    }

    private static List<TrajectorySpec> resolveActiveSpecs(LocalPlayer player, OverlaysConfig cfg) {
        ItemStack activeStack = player.isUsingItem() ? player.getUseItem() : ItemStack.EMPTY;
        ItemStack mainStack = player.getMainHandItem();
        ItemStack offStack = player.getOffhandItem();

        if (!activeStack.isEmpty()) {
            boolean isMain = activeStack == mainStack;
            List<TrajectorySpec> charging = buildSpecsForStack(player, activeStack, true, isMain, cfg);
            if (!charging.isEmpty()) {
                return charging;
            }
        }

        // Loaded Crossbow ready to fire
        if (mainStack.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(mainStack)) {
            return buildSpecsForStack(player, mainStack, false, true, cfg);
        }
        if (offStack.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(offStack)) {
            return buildSpecsForStack(player, offStack, false, false, cfg);
        }

        if (cfg.projectileTrajectoryOnlyWhenAiming) {
            if (isInstantThrowable(mainStack)) {
                return buildSpecsForStack(player, mainStack, false, true, cfg);
            }
            if (isInstantThrowable(offStack)) {
                return buildSpecsForStack(player, offStack, false, false, cfg);
            }
            return List.of();
        }

        List<TrajectorySpec> mainSpecs = buildSpecsForStack(player, mainStack, false, true, cfg);
        if (!mainSpecs.isEmpty()) {
            return mainSpecs;
        }
        return buildSpecsForStack(player, offStack, false, false, cfg);
    }

    private static boolean isInstantThrowable(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        return stack.getItem() instanceof EnderpearlItem
                || stack.getItem() instanceof SnowballItem
                || stack.getItem() instanceof EggItem
                || stack.getItem() instanceof SplashPotionItem
                || stack.getItem() instanceof LingeringPotionItem
                || stack.getItem() instanceof ExperienceBottleItem
                || stack.getItem() instanceof WindChargeItem;
    }

    private static boolean isTrackedAoeProjectile(net.minecraft.world.entity.projectile.Projectile proj) {
        String path = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(proj.getType()).getPath();
        return path.contains("wind_charge")
                || path.contains("potion")
                || path.contains("firework_rocket");
    }

    private static boolean hasTriShotEnchantment(ItemStack stack) {
        var enchantments = stack.getEnchantments();
        for (var entry : enchantments.entrySet()) {
            if (entry.getIntValue() <= 0) continue;
            var keyOpt = entry.getKey().unwrapKey();
            if (keyOpt.isPresent()) {
                String path = keyOpt.get().identifier().getPath();
                if (path.contains("trishot") || path.contains("tri_shot") || path.contains("multishot")) {
                    return true;
                }
            }
        }
        return false;
    }

    private static int getRiptideLevel(ItemStack stack) {
        var enchantments = stack.getOrDefault(DataComponents.ENCHANTMENTS, net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
        for (var entry : enchantments.entrySet()) {
            if (entry.getIntValue() <= 0) continue;
            var keyOpt = entry.getKey().unwrapKey();
            if (keyOpt.isPresent() && "riptide".equals(keyOpt.get().identifier().getPath())) {
                return entry.getIntValue();
            }
        }
        return 0;
    }

    private static List<TrajectorySpec> buildSpecsForStack(LocalPlayer player, ItemStack stack, boolean isUsing, boolean isMainHand, OverlaysConfig cfg) {
        if (stack.isEmpty()) {
            return List.of();
        }
        return switch (stack.getItem()) {
            case BowItem _ -> {
                float power = 1.0f;
                if (isUsing) {
                    int useTicks = stack.getUseDuration(player) - player.getUseItemRemainingTicks();
                    power = BowItem.getPowerForTime(useTicks);
                    if (power < 0.1f) yield List.of();
                }
                float speed = power * 3.0f;
                TrajectorySpec centerSpec = new TrajectorySpec(0.05, 0.99, 0.60, speed, 0.0f, 0.0f, false, false, false, false, false, 240, 0.0, 0.25, isMainHand);
                if (cfg.projectileTrajectoryMultishot && hasTriShotEnchantment(stack)) {
                    yield List.of(
                            new TrajectorySpec(0.05, 0.99, 0.60, speed, 0.0f, -10.0f, false, false, false, false, false, 240, 0.0, 0.25, isMainHand),
                            centerSpec,
                            new TrajectorySpec(0.05, 0.99, 0.60, speed, 0.0f, 10.0f, false, false, false, false, false, 240, 0.0, 0.25, isMainHand)
                    );
                }
                yield List.of(centerSpec);
            }
            case CrossbowItem _ when CrossbowItem.isCharged(stack) -> {
                ChargedProjectiles charged = stack.getOrDefault(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY);
                boolean hasFirework = charged.contains(Items.FIREWORK_ROCKET);
                double fireworkAoe = 0.0;
                int maxTicks = 240;
                if (hasFirework) {
                    int flightDuration = 1;
                    for (ItemStack proj : charged.itemCopies().toList()) {
                        var fw = proj.get(DataComponents.FIREWORKS);
                        if (fw != null) {
                            flightDuration = fw.flightDuration();
                            if (!fw.explosions().isEmpty()) {
                                fireworkAoe = 3.2;
                            }
                            break;
                        }
                    }
                    // Vanilla FireworkRocketEntity base fuse is 10 * (flightDuration + 1) + rand(0..5) + rand(0..6)
                    // Average detonation tick is 10 * flightDuration + 15 (25 ticks / ~40 blocks for Flight 1)
                    maxTicks = 10 * flightDuration + 15;
                }
                float speed = hasFirework ? 1.6f : 3.15f;
                double gravity = hasFirework ? 0.0 : 0.05;
                double drag = hasFirework ? 1.0 : 0.99;
                double waterDrag = hasFirework ? 1.0 : 0.60;
                TrajectorySpec centerSpec = new TrajectorySpec(gravity, drag, waterDrag, speed, 0.0f, 0.0f, false, hasFirework, false, hasFirework, false, maxTicks, fireworkAoe, 0.25, isMainHand);

                boolean isMultishot = charged.itemCopies().count() >= 3L || hasTriShotEnchantment(stack);
                if (cfg.projectileTrajectoryMultishot && isMultishot) {
                    yield List.of(
                            new TrajectorySpec(gravity, drag, waterDrag, speed, 0.0f, -10.0f, false, hasFirework, false, hasFirework, false, maxTicks, fireworkAoe, 0.25, isMainHand),
                            centerSpec,
                            new TrajectorySpec(gravity, drag, waterDrag, speed, 0.0f, 10.0f, false, hasFirework, false, hasFirework, false, maxTicks, fireworkAoe, 0.25, isMainHand)
                    );
                }
                yield List.of(centerSpec);
            }
            case TridentItem _ -> {
                if (getRiptideLevel(stack) > 0) yield List.of();
                if (isUsing) {
                    int useTicks = stack.getUseDuration(player) - player.getUseItemRemainingTicks();
                    if (useTicks < 10) yield List.of();
                }
                yield List.of(new TrajectorySpec(0.05, 0.99, 0.99, 2.5f, 0.0f, 0.0f, false, false, false, false, false, 240, 0.0, 0.25, isMainHand));
            }
            case SplashPotionItem _, LingeringPotionItem _ ->
                    List.of(new TrajectorySpec(0.05, 0.99, 0.80, 0.5f, -20.0f, 0.0f, false, false, false, false, false, 240, 4.0, 0.125, isMainHand));
            case ExperienceBottleItem _ ->
                    List.of(new TrajectorySpec(0.07, 0.99, 0.80, 0.7f, -20.0f, 0.0f, false, false, false, false, false, 240, 0.0, 0.125, isMainHand));
            case EnderpearlItem _ ->
                    List.of(new TrajectorySpec(0.03, 0.99, 0.80, 1.5f, 0.0f, 0.0f, false, false, false, false, true, 240, 0.0, 0.125, isMainHand));
            case SnowballItem _, EggItem _ ->
                    List.of(new TrajectorySpec(0.03, 0.99, 0.80, 1.5f, 0.0f, 0.0f, false, false, false, false, false, 240, 0.0, 0.125, isMainHand));
            case WindChargeItem _ ->
                    List.of(new TrajectorySpec(0.0, 0.95, 0.80, 1.5f, 0.0f, 0.0f, false, false, true, true, false, 240, 1.2, 0.15625, isMainHand));
            case FishingRodItem _ when player.fishing == null ->
                    List.of(new TrajectorySpec(0.03, 0.92, 0.92, 1.5f, 0.0f, 0.0f, true, false, false, false, false, 240, 0.0, 0.125, isMainHand));
            default -> List.of();
        };
    }

    private static Vec3 computeLaunchDirection(float yawDeg, float pitchDeg, float pitchOffset, float yawOffsetDeg) {
        float yawRad = yawDeg * 0.017453292F;
        float pitchRad = pitchDeg * 0.017453292F;
        float offsetPitchRad = (pitchDeg + pitchOffset) * 0.017453292F;

        // Exact vanilla Projectile.shootFromRotation + Projectile.shoot().normalize()
        double vx = -Mth.sin(yawRad) * Mth.cos(pitchRad);
        double vy = -Mth.sin(offsetPitchRad);
        double vz = Mth.cos(yawRad) * Mth.cos(pitchRad);
        Vec3 dir = new Vec3(vx, vy, vz).normalize();

        if (yawOffsetDeg != 0.0f) {
            // Vanilla ProjectileWeaponItem.shoot rotates around the player's local up vector
            float upPitchRad = (pitchDeg - 90.0f) * ((float) Math.PI / 180.0f);
            org.joml.Vector3f upVec = new org.joml.Vector3f(
                    -Mth.sin(yawRad) * Mth.cos(upPitchRad),
                    -Mth.sin(upPitchRad),
                    Mth.cos(yawRad) * Mth.cos(upPitchRad)
            );
            org.joml.Quaternionf rot = new org.joml.Quaternionf().setAngleAxis(
                    yawOffsetDeg * ((float) Math.PI / 180.0f),
                    upVec.x, upVec.y, upVec.z
            );
            org.joml.Vector3f rotated = rot.transform(new org.joml.Vector3f((float) dir.x, (float) dir.y, (float) dir.z));
            return new Vec3(rotated.x, rotated.y, rotated.z);
        }

        return dir;
    }

    private static SimulationResult simulateTrajectory(
            Level level,
            LocalPlayer player,
            Vec3 physicsStartPos,
            Vec3 visualStartPos,
            float yawDeg,
            float pitchDeg,
            Vec3 playerVel,
            TrajectorySpec spec
    ) {
        Vec3 unitDir = computeLaunchDirection(yawDeg, pitchDeg, spec.pitchOffset, spec.yawOffsetDeg);
        Vec3 vel = unitDir.scale(spec.speed).add(playerVel);
        Vec3 pos = physicsStartPos;
        Vec3 visualOffset = visualStartPos.subtract(physicsStartPos);
        List<Vec3> points = new ArrayList<>(128);
        points.add(visualStartPos);
        // Vanilla 1.21+ ThrowableProjectile.tick() runs applyGravity() BEFORE moving, then scales by drag after moving
        boolean isThrowable = !spec.isFishingBobber && spec.hitboxRadius == 0.125;
        int maxTicks = spec.maxFlightTicks;
        for (int tick = 0; tick < maxTicks; tick++) {
            if (isThrowable) {
                vel = vel.add(0.0, -spec.gravity, 0.0);
            }
            Vec3 nextPos = pos.add(vel);
            // Exact vanilla ProjectileUtil.getHitResultOnMoveVector block clip: pos -> pos + vel
            BlockHitResult blockHit = level.clip(new ClipContext(
                    pos,
                    nextPos,
                    ClipContext.Block.COLLIDER,
                    spec.isFishingBobber ? ClipContext.Fluid.ANY : ClipContext.Fluid.NONE,
                    player
            ));
            Vec3 segmentEnd = nextPos;
            if (blockHit.getType() != HitResult.Type.MISS) {
                segmentEnd = blockHit.getLocation();
            }
            // Check entity collision along the segment (not applicable to fishing bobber landing on water)
            Entity hitEntity = null;
            Vec3 entityHitPos = null;
            if (!spec.isFishingBobber) {
                float margin = 0.3f;
                AABB searchBox = new AABB(pos, segmentEnd).inflate(margin + 0.5);
                EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(
                        level,
                        player,
                        pos,
                        segmentEnd,
                        searchBox,
                        e -> !e.isSpectator() && e.isPickable() && e != player && !(e instanceof net.minecraft.world.entity.projectile.Projectile),
                        margin
                );
                if (entityHit != null) {
                    hitEntity = entityHit.getEntity();
                    entityHitPos = entityHit.getLocation();
                    segmentEnd = entityHitPos;
                }
            }
            // Converge to true physics path within 2 ticks (~3–6 blocks) so mid/long range is 100% true
            double blend = Math.max(0.0, 1.0 - ((tick + 1) / 2.0));
            Vec3 renderedEnd = segmentEnd.add(visualOffset.scale(blend));
            points.add(renderedEnd);
            if (hitEntity != null) {
                return new SimulationResult(points, null, null, hitEntity, entityHitPos, false, 0.0, spec.aoeRadius);
            }
            if (blockHit.getType() != HitResult.Type.MISS) {
                BlockPos hitPos = blockHit.getBlockPos();
                Direction hitFace = blockHit.getDirection();
                Vec3 finalHitLoc = blockHit.getLocation();

                // Half-tick midpoint centers the marker 50/50 between start-of-tick teleport and surface impact
                if (spec.isEnderPearl && hitFace == Direction.UP) {
                    Vec3 midTickPos = pos.lerp(finalHitLoc, 0.5);
                    BlockHitResult dropHit = level.clip(new ClipContext(
                            midTickPos.add(0.0, 0.5, 0.0),
                            new Vec3(midTickPos.x, finalHitLoc.y - 1.0, midTickPos.z),
                            ClipContext.Block.COLLIDER,
                            ClipContext.Fluid.NONE,
                            player
                    ));
                    if (dropHit.getType() != HitResult.Type.MISS) {
                        hitPos = dropHit.getBlockPos();
                        hitFace = dropHit.getDirection();
                        finalHitLoc = dropHit.getLocation();
                        points.set(points.size() - 1, finalHitLoc);
                    }
                }

                // Vanilla triangular spread radius: 0.0172275 * inaccuracy * speed * ticks (0.5f inaccuracy for potions/XP, 0.0 for fireworks/bobber)
                float inaccuracy = (spec.isFirework || spec.isFishingBobber) ? 0.0f : (spec.pitchOffset != 0.0f ? 0.5f : 1.0f);
                double spreadRadius = inaccuracy > 0.0f ? (0.0172275 * inaccuracy * spec.speed * (tick + 1) * 0.85) : 0.0;

                boolean hitWater = spec.isFishingBobber && !level.getFluidState(hitPos).isEmpty();
                return new SimulationResult(points, hitPos, hitFace, null, finalHitLoc, hitWater, spreadRadius, spec.aoeRadius);
            }
            pos = nextPos;
            if (pos.y < level.getMinY() - 16) {
                break;
            }
            AABB projBox = AABB.ofSize(pos, spec.hitboxRadius * 2.0, spec.hitboxRadius * 2.0, spec.hitboxRadius * 2.0);
            boolean inWater = level.containsAnyLiquid(projBox);
            double drag = inWater ? spec.waterDrag : spec.airDrag;
            if (spec.isWindCharge) {
                // AbstractHurtingProjectile.tick(): adds accelerationPower (0.1) along launch direction, then scales by inertia (0.95)
                vel = vel.add(unitDir.scale(0.1)).scale(drag);
            } else if (isThrowable) {
                vel = vel.scale(drag);
            } else {
                // AbstractArrow / FishingHook: apply drag FIRST, then subtract gravity after move
                vel = vel.scale(drag).add(0.0, -spec.gravity, 0.0);
            }
        }
        // If a firework expires mid-air at maxTicks, show its mid-air blast sphere at the final point
        if (spec.isFirework && spec.aoeRadius > 0.0 && !points.isEmpty()) {
            return new SimulationResult(points, null, null, null, points.getLast(), false, 0.0, spec.aoeRadius);
        }
        return new SimulationResult(points, null, null, null, null, false, 0.0, 0.0);
    }

    private static void submitTrajectoryGeometry(
            Level level,
            LocalPlayer player,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            Vec3 camPos,
            SimulationResult sim,
            OverlaysConfig cfg,
            double minVisibleDist
    ) {
        int baseRgb = sim.hitEntity() != null
                ? (cfg.projectileTrajectoryEntityColor & 0xFFFFFF)
                : (sim.hitWater() ? 0x38BDF8 : (cfg.projectileTrajectoryColor & 0xFFFFFF));
        float r = ((baseRgb >>> 16) & 0xFF) / 255.0f;
        float g = ((baseRgb >>> 8) & 0xFF) / 255.0f;
        float b = (baseRgb & 0xFF) / 255.0f;
        float opacityFactor = Mth.clamp(cfg.projectileTrajectoryOpacity, 10, 100) / 100.0f;
        float blastOpacityFactor = Mth.clamp(cfg.projectileTrajectoryBlastOpacity, 5, 100) / 100.0f;
        TrajectoryStyle style = cfg.projectileTrajectoryStyle != null ? cfg.projectileTrajectoryStyle : TrajectoryStyle.DASHED;
        // Collect all damageable entities within vanilla's exact AoE blast radius (Firework = 5.0, Potion = 4.0, Wind Charge = 2.4)
        List<LivingEntity> aoeEntities = List.of();
        if (cfg.projectileTrajectoryShowImpactBox && cfg.projectileTrajectoryShowBlastRadius && sim.aoeRadius() > 0.0 && sim.hitLocation() != null) {
            boolean isPotion = sim.aoeRadius() == 4.0;
            double damageRadius = (sim.aoeRadius() == 3.2) ? 5.0 : (isPotion ? 4.0 : 2.4);
            aoeEntities = findDamageableEntitiesInBlast(level, player, sim.hitLocation(), damageRadius, sim.hitEntity(), isPotion);
        }
        List<LivingEntity> finalAoeEntities = aoeEntities;

        boolean showLiveBlast = cfg.projectileTrajectoryShowBlastRadius && sim.aoeRadius() > 0.0 && sim.hitLocation() != null;

        // 1. Translucent filled highlight on target block face, entity hitbox(es), and 3D AoE blast sphere
        if (showLiveBlast || (cfg.projectileTrajectoryShowImpactBox && (sim.hitEntity() != null || !finalAoeEntities.isEmpty() || (sim.hitBlockPos() != null && sim.hitFace() != null)))) {
            collector.submitCustomGeometry(poseStack, RenderTypes.debugQuads(), (pose, buffer) -> {
                Matrix4f mat = pose.pose();
                if (cfg.projectileTrajectoryShowImpactBox) {
                    if (sim.hitEntity() != null) {
                        AABB box = sim.hitEntity().getBoundingBox().inflate(0.02).move(-camPos.x, -camPos.y, -camPos.z);
                        OverlayRenderUtils.emitFilledBox(buffer, mat, box, r, g, b, 0.24f * opacityFactor);
                    } else if (sim.hitBlockPos() != null && sim.hitFace() != null) {
                        OverlayRenderUtils.emitFilledBlockFace(buffer, mat, sim.hitBlockPos(), sim.hitFace(), camPos, r, g, b, 0.28f * opacityFactor);
                    }

                    if (!finalAoeEntities.isEmpty()) {
                        int entRgb = cfg.projectileTrajectoryEntityColor & 0xFFFFFF;
                        float er = ((entRgb >>> 16) & 0xFF) / 255.0f;
                        float eg = ((entRgb >>> 8) & 0xFF) / 255.0f;
                        float eb = (entRgb & 0xFF) / 255.0f;
                        for (var target : finalAoeEntities) {
                            AABB box = target.getBoundingBox().inflate(0.02).move(-camPos.x, -camPos.y, -camPos.z);
                            OverlayRenderUtils.emitFilledBox(buffer, mat, box, er, eg, eb, 0.24f * opacityFactor);
                        }
                    }
                }

                if (showLiveBlast) {
                    emitFilledBlastSphere(buffer, mat, sim.hitLocation().subtract(camPos), sim.aoeRadius(), r, g, b, 0.40f * blastOpacityFactor);
                }
            });
        }
        // 2. Uniform arc-length trajectory curve (Solid / Dotted / Dashed) + target outline + flush impact square
        collector.submitCustomGeometry(poseStack, RenderTypes.lines(), (pose, buffer) -> {
            Matrix4f mat = pose.pose();
            List<Vec3> pts = sim.points();
            int count = pts.size();
            double dashLen = style == TrajectoryStyle.DOTTED ? 0.08 : 0.35;
            double gapLen = style == TrajectoryStyle.DOTTED ? 0.22 : 0.20;
            float lineWidth = style == TrajectoryStyle.DOTTED ? 3.2f : 2.5f;
            double totalArcLen = 0.0;
            for (int i = 0; i < count - 1; i++) {
                totalArcLen += pts.get(i).distanceTo(pts.get(i + 1));
            }
            if (totalArcLen < 1.0E-4) {
                return;
            }
            double walked = 0.0;
            double patternPos = 0.0;
            boolean drawingDash = true;
            for (int i = 0; i < count - 1; i++) {
                Vec3 raw0 = pts.get(i);
                Vec3 raw1 = pts.get(i + 1);
                double segLen = raw0.distanceTo(raw1);
                if (segLen < 1.0E-5) {
                    continue;
                }
                if (style == TrajectoryStyle.SOLID) {
                    double midArc = walked + segLen * 0.5;
                    walked += segLen;
                    double distFromCam = raw0.lerp(raw1, 0.5).distanceTo(camPos);
                    if (distFromCam < minVisibleDist) {
                        continue;
                    }
                    float fadeIn = Mth.clamp((float) ((distFromCam - minVisibleDist) / 0.9), 0.0f, 1.0f);
                    float progress = (float) (midArc / totalArcLen);
                    float alpha = Mth.lerp(progress, 0.95f, 0.55f) * fadeIn * opacityFactor;
                    if (alpha > 0.02f) {
                        OverlayRenderUtils.emitLine(buffer, mat, raw0.subtract(camPos), raw1.subtract(camPos), r, g, b, alpha, lineWidth);
                    }
                    continue;
                }
                double segCursor = 0.0;
                while (segCursor < segLen - 1.0E-6) {
                    double targetStep = drawingDash ? dashLen : gapLen;
                    double remainingInPhase = targetStep - patternPos;
                    double advance = Math.min(segLen - segCursor, remainingInPhase);
                    if (drawingDash && advance > 1.0E-4) {
                        double t0 = segCursor / segLen;
                        double t1 = (segCursor + advance) / segLen;
                        Vec3 sub0 = raw0.lerp(raw1, t0);
                        Vec3 sub1 = raw0.lerp(raw1, t1);
                        double distFromCam = sub0.lerp(sub1, 0.5).distanceTo(camPos);
                        if (distFromCam >= minVisibleDist) {
                            float fadeIn = Mth.clamp((float) ((distFromCam - minVisibleDist) / 0.9), 0.0f, 1.0f);
                            float progress = (float) ((walked + segCursor + advance * 0.5) / totalArcLen);
                            float alpha = Mth.lerp(progress, 0.95f, 0.55f) * fadeIn * opacityFactor;
                            if (alpha > 0.02f) {
                                OverlayRenderUtils.emitLine(buffer, mat, sub0.subtract(camPos), sub1.subtract(camPos), r, g, b, alpha, lineWidth);
                            }
                        }
                    }
                    segCursor += advance;
                    patternPos += advance;
                    if (patternPos >= targetStep - 1.0E-6) {
                        patternPos = 0.0;
                        drawingDash = !drawingDash;
                    }
                }
                walked += segLen;
            }
            // Flush surface-aligned square marker at the exact impact point
            if (sim.hitLocation() != null) {
                OverlayRenderUtils.emitImpactSurfaceSquare(buffer, mat, sim.hitLocation().subtract(camPos), sim.hitFace(), r, g, b, 0.95f * opacityFactor, 2.5f);
            }
            // Clean outline on the impacted block face or entity bounding box(es)
            if (cfg.projectileTrajectoryShowImpactBox) {
                if (sim.hitEntity() != null) {
                    AABB box = sim.hitEntity().getBoundingBox().inflate(0.02).move(-camPos.x, -camPos.y, -camPos.z);
                    OverlayRenderUtils.emitBoxOutline(buffer, mat, box, r, g, b, 0.90f * opacityFactor, 2.0f);
                } else if (sim.hitBlockPos() != null && sim.hitFace() != null) {
                    OverlayRenderUtils.emitBlockFaceOutline(buffer, mat, sim.hitBlockPos(), sim.hitFace(), camPos, r, g, b, 0.95f * opacityFactor, 2.2f);
                }

                if (!finalAoeEntities.isEmpty()) {
                    int entRgb = cfg.projectileTrajectoryEntityColor & 0xFFFFFF;
                    float er = ((entRgb >>> 16) & 0xFF) / 255.0f;
                    float eg = ((entRgb >>> 8) & 0xFF) / 255.0f;
                    float eb = (entRgb & 0xFF) / 255.0f;
                    for (var target : finalAoeEntities) {
                        AABB box = target.getBoundingBox().inflate(0.02).move(-camPos.x, -camPos.y, -camPos.z);
                        OverlayRenderUtils.emitBoxOutline(buffer, mat, box, er, eg, eb, 0.90f * opacityFactor, 2.0f);
                    }
                }
            }

            // 1. Grid-snapping outer-perimeter dispersion ring (for projectiles without AoE blast)
            if (sim.aoeRadius() <= 0.0 && sim.hitBlockPos() != null && sim.hitFace() == Direction.UP && sim.spreadRadius() > 0.55 && sim.hitLocation() != null) {
                int blockRadius = Mth.ceil(sim.spreadRadius());
                BlockPos centerPos = sim.hitBlockPos();
                Vec3 hitLoc = sim.hitLocation();
                double maxDistSq = Mth.square(sim.spreadRadius() + 0.25);
                float ringAlpha = 0.65f * opacityFactor;

                for (int ox = -blockRadius; ox <= blockRadius; ox++) {
                    for (int oz = -blockRadius; oz <= blockRadius; oz++) {
                        int bx = centerPos.getX() + ox;
                        int bz = centerPos.getZ() + oz;
                        double distSq = Mth.square((bx + 0.5) - hitLoc.x) + Mth.square((bz + 0.5) - hitLoc.z);
                        if (distSq > maxDistSq) {
                            continue;
                        }

                        // Snap vertically (±1 block) so stairs/slopes hug the terrain cleanly
                        double topY = Double.NaN;
                        for (int dy = 1; dy >= -1; dy--) {
                            BlockPos checkPos = new BlockPos(bx, centerPos.getY() + dy, bz);
                            var shape = level.getBlockState(checkPos).getCollisionShape(level, checkPos);
                            if (!shape.isEmpty() && level.getBlockState(checkPos.above()).getCollisionShape(level, checkPos.above()).isEmpty()) {
                                topY = checkPos.getY() + shape.max(Direction.Axis.Y) + 0.005;
                                break;
                            }
                        }
                        if (Double.isNaN(topY)) {
                            continue;
                        }

                        // Emit ONLY outer perimeter edges (skip shared interior grid lines)
                        double x0 = bx - camPos.x;
                        double x1 = (bx + 1) - camPos.x;
                        double z0 = bz - camPos.z;
                        double z1 = (bz + 1) - camPos.z;
                        double y = topY - camPos.y;

                        if (isOutsideDispersion(bx, bz - 1, hitLoc, maxDistSq)) {
                            OverlayRenderUtils.emitLine(buffer, mat, new Vec3(x0, y, z0), new Vec3(x1, y, z0), r, g, b, ringAlpha, 1.8f);
                        }
                        if (isOutsideDispersion(bx, bz + 1, hitLoc, maxDistSq)) {
                            OverlayRenderUtils.emitLine(buffer, mat, new Vec3(x0, y, z1), new Vec3(x1, y, z1), r, g, b, ringAlpha, 1.8f);
                        }
                        if (isOutsideDispersion(bx - 1, bz, hitLoc, maxDistSq)) {
                            OverlayRenderUtils.emitLine(buffer, mat, new Vec3(x0, y, z0), new Vec3(x0, y, z1), r, g, b, ringAlpha, 1.8f);
                        }
                        if (isOutsideDispersion(bx + 1, bz, hitLoc, maxDistSq)) {
                            OverlayRenderUtils.emitLine(buffer, mat, new Vec3(x1, y, z0), new Vec3(x1, y, z1), r, g, b, ringAlpha, 1.8f);
                        }
                    }
                }
            }

            // 2. Subtle equatorial rim line on live AoE blast sphere so ground contact is crisp
            if (showLiveBlast && sim.hitLocation() != null) {
                emitBlastSphereRim(buffer, mat, sim.hitLocation().subtract(camPos), sim.aoeRadius(), r, g, b, 0.95f * blastOpacityFactor);
            }
        });
    }

    private static void emitFilledBlastSphere(
            com.mojang.blaze3d.vertex.VertexConsumer buffer,
            Matrix4f mat,
            Vec3 center,
            double rad,
            float r,
            float g,
            float b,
            float alpha
    ) {
        int stacks = 16;
        int slices = 24;
        float cx = (float) center.x;
        float cy = (float) center.y;
        float cz = (float) center.z;
        float radius = (float) rad;

        for (int i = 0; i < stacks; i++) {
            double phi0 = -Math.PI * 0.5 + (Math.PI * i) / stacks;
            double phi1 = -Math.PI * 0.5 + (Math.PI * (i + 1)) / stacks;
            float y0 = cy + radius * (float) Math.sin(phi0);
            float y1 = cy + radius * (float) Math.sin(phi1);
            float r0 = radius * (float) Math.cos(phi0);
            float r1 = radius * (float) Math.cos(phi1);

            for (int j = 0; j < slices; j++) {
                double theta0 = (2.0 * Math.PI * j) / slices;
                double theta1 = (2.0 * Math.PI * (j + 1)) / slices;
                float cos0 = (float) Math.cos(theta0);
                float sin0 = (float) Math.sin(theta0);
                float cos1 = (float) Math.cos(theta1);
                float sin1 = (float) Math.sin(theta1);

                float x00 = cx + r0 * cos0;
                float z00 = cz + r0 * sin0;
                float x01 = cx + r0 * cos1;
                float z01 = cz + r0 * sin1;
                float x11 = cx + r1 * cos1;
                float z11 = cz + r1 * sin1;
                float x10 = cx + r1 * cos0;
                float z10 = cz + r1 * sin0;

                // Emit double-sided quad so the translucent sphere is visible from both outside and inside
                emitDoubleSidedQuad(buffer, mat, x00, y0, z00, x01, y0, z01, x11, y1, z11, x10, y1, z10, r, g, b, alpha);
            }
        }
    }

    private static void emitDoubleSidedQuad(
            com.mojang.blaze3d.vertex.VertexConsumer buffer,
            Matrix4f mat,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            float r, float g, float b, float alpha
    ) {
        emitSingleQuad(buffer, mat, x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3, r, g, b, alpha);
        emitSingleQuad(buffer, mat, x3, y3, z3, x2, y2, z2, x1, y1, z1, x0, y0, z0, r, g, b, alpha);
    }

    private static void emitSingleQuad(
            com.mojang.blaze3d.vertex.VertexConsumer buffer,
            Matrix4f mat,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            float r, float g, float b, float alpha
    ) {
        buffer.addVertex(mat, x0, y0, z0).setColor(r, g, b, alpha);
        buffer.addVertex(mat, x1, y1, z1).setColor(r, g, b, alpha);
        buffer.addVertex(mat, x2, y2, z2).setColor(r, g, b, alpha);
        buffer.addVertex(mat, x3, y3, z3).setColor(r, g, b, alpha);
    }

    private static List<LivingEntity> findPinnedBlastTargets(Level level, LocalPlayer player, PinnedBlast pinned) {
        boolean isPotion = pinned.radius() == 4.0;
        double damageRadius = (pinned.radius() == 3.2) ? 5.0 : (isPotion ? 4.0 : 2.4);
        return findDamageableEntitiesInBlast(level, player, pinned.center(), damageRadius, null, isPotion);
    }

    private static void emitBlastSphereRim(
            com.mojang.blaze3d.vertex.VertexConsumer buffer,
            Matrix4f mat,
            Vec3 center,
            double rad,
            float r,
            float g,
            float b,
            float alpha
    ) {
        int segments = 32;
        for (int s = 0; s < segments; s++) {
            double a0 = (s * Math.PI * 2.0) / segments;
            double a1 = ((s + 1) * Math.PI * 2.0) / segments;
            Vec3 p0 = center.add(Math.cos(a0) * rad, 0.0, Math.sin(a0) * rad);
            Vec3 p1 = center.add(Math.cos(a1) * rad, 0.0, Math.sin(a1) * rad);
            OverlayRenderUtils.emitLine(buffer, mat, p0, p1, r, g, b, alpha, 1.6f);
        }
    }

    private static List<LivingEntity> findDamageableEntitiesInBlast(
            Level level,
            LocalPlayer player,
            Vec3 blastCenter,
            double radius,
            @Nullable Entity directHitEntity,
            boolean isPotion
    ) {
        AABB searchBox = AABB.ofSize(blastCenter, radius * 2.0, radius * 2.0, radius * 2.0);
        List<LivingEntity> candidates = level.getEntitiesOfClass(
                LivingEntity.class,
                searchBox,
                e -> {
                    if (e == player || e == directHitEntity || !e.isAlive() || e.isSpectator() || !e.isPickable() || e.isInvulnerable()) {
                        return false;
                    }
                    return !isPotion || !net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath().equals("enderman");
                }
        );
        if (candidates.isEmpty()) {
            return List.of();
        }

        double radSq = radius * radius;
        List<LivingEntity> result = new ArrayList<>();
        for (LivingEntity entity : candidates) {
            AABB box = entity.getBoundingBox();
            double cx = Mth.clamp(blastCenter.x, box.minX, box.maxX);
            double cy = Mth.clamp(blastCenter.y, box.minY, box.maxY);
            double cz = Mth.clamp(blastCenter.z, box.minZ, box.maxZ);
            double distSq = Mth.square(cx - blastCenter.x) + Mth.square(cy - blastCenter.y) + Mth.square(cz - blastCenter.z);
            if (distSq > radSq) {
                continue;
            }
            if (isPotion && Math.abs(entity.getY() - blastCenter.y) > 2.0) {
                continue;
            }

            // Vanilla FireworkRocketEntity checks 4 evenly spaced vertical points along the entity's center X/Z column
            double height = box.getYsize();
            boolean hasClearRay = false;
            for (int step = 0; step <= 3; step++) {
                double sampleY = box.minY + (height * step) / 3.0;
                Vec3 samplePoint = new Vec3(entity.getX(), sampleY, entity.getZ());
                if (level.clip(new ClipContext(blastCenter, samplePoint, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS) {
                    hasClearRay = true;
                    break;
                }
            }
            if (hasClearRay) {
                result.add(entity);
            }
        }
        return result;
    }

    private static boolean isOutsideDispersion(int blockX, int blockZ, Vec3 hitLoc, double maxDistSq) {
        return Mth.square((blockX + 0.5) - hitLoc.x) + Mth.square((blockZ + 0.5) - hitLoc.z) > maxDistSq;
    }

    private record PinnedBlast(int entityId, Vec3 center, double radius, int colorRgb, long expireTick) {
    }

    private record TrajectorySpec(
            double gravity,
            double airDrag,
            double waterDrag,
            float speed,
            float pitchOffset,
            float yawOffsetDeg,
            boolean isFishingBobber,
            boolean isFirework,
            boolean isWindCharge,
            boolean ignorePlayerVel,
            boolean isEnderPearl,
            int maxFlightTicks,
            double aoeRadius,
            double hitboxRadius,
            boolean isMainHand
    ) {
    }

    private record SimulationResult(
            List<Vec3> points,
            @Nullable BlockPos hitBlockPos,
            @Nullable Direction hitFace,
            @Nullable Entity hitEntity,
            @Nullable Vec3 hitLocation,
            boolean hitWater,
            double spreadRadius,
            double aoeRadius
    ) {
    }
}
