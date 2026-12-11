package com.lockjinns.overlays.client.render;

import com.lockjinns.core.render.NumberRenderer;
import com.lockjinns.overlays.client.config.OverlaysConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

public final class MeleeDiveAimRenderer {
    private static final Identifier HEART_FULL_SPRITE =
            Identifier.fromNamespaceAndPath("lock-core", "hud/heart/full");
    private static final int GOLD_RECORD_RGB = 0x00FFAA00;

    private static float lastAttackNormalDamage = 0.0f;
    private static final java.util.Map<Integer, Integer> TRACKED_HURT_TIMES = new java.util.HashMap<>();
    private static final java.util.Map<Integer, Float> TRACKED_ENTITY_HP = new java.util.HashMap<>();
    public static boolean breachSwordMode = false;
    private static int lastComputedArgb = 0xFFFFFFFF;
    private static long lastValidSpearTimeMs = 0L;
    private static float lastValidSpearDamage = 0.0f;
    private static int lastValidSpearArgb = 0xFFFFFFFF;
    private static float lingeringDamage = 0.0f;
    private static int lingeringArgb = 0xFFFFFFFF;
    private static boolean lingeringIsNewRecord = false;
    private static boolean lingeringDidCrit = false;
    private static boolean serverConfirmedCritPacket = false;
    private static long lingerUntilMs = 0L;
    private static int lastAttackedEntityId = -1;
    private static float lastAttackPreHitHealth = -1.0f;

    private static long getLingerDurationMs(boolean isNewRecord) {
        long base = Mth.clamp(OverlaysConfig.INSTANCE.meleeDiveDamageLingerMs, 250, 5000);
        return isNewRecord ? (base + 700L) : base;
    }
    private static float lastAttackCritDamage = 0.0f;
    private static boolean lastAttackWasPvpOrBreach = false;
    private static boolean lastAttackWasSpear = false;
    private static boolean pendingRecordConfirmation = false;
    private static long lastAttackTimeMs = 0L;
    private static long recordChimeStartMs = 0L;
    private static int recordChimeNotesPlayed = 3;
    private static int recordChimeTargetRings = 3;
    private static int previewChimeGeneration = 0;

    private MeleeDiveAimRenderer() {
    }

    private static void syncServerConfirmedDamage(Level level, long now) {
        if (lastAttackedEntityId < 0 || lastAttackPreHitHealth <= 0.0f) {
            return;
        }
        if ((now - lastAttackTimeMs) > 400L) {
            // Fallback if server didn't sync health change (e.g. invulnerable target)
            if (pendingRecordConfirmation && lingeringDamage > 0.0f) {
                OverlaysConfig.MeleeRecordCategory fallbackCat = lastAttackWasPvpOrBreach
                        ? (lingeringDidCrit ? OverlaysConfig.MeleeRecordCategory.PVP_BREACH_CRIT : OverlaysConfig.MeleeRecordCategory.PVP_BREACH_NON_CRIT)
                        : (lingeringDidCrit ? OverlaysConfig.MeleeRecordCategory.MACE_CRIT : OverlaysConfig.MeleeRecordCategory.MACE_NON_CRIT);
                if (OverlaysConfig.recordMeleeDamage(fallbackCat, lingeringDamage)
                        && OverlaysConfig.INSTANCE.meleeDiveDisplayRecords) {
                    lingeringIsNewRecord = true;
                    lingeringArgb = 0xFF000000 | GOLD_RECORD_RGB;
                    lingerUntilMs = now + getLingerDurationMs(true);
                    triggerRecordChime(now);
                }
            }
            pendingRecordConfirmation = false;
            lastAttackPreHitHealth = -1.0f;
            return;
        }
        Entity entity = level.getEntity(lastAttackedEntityId);
        if (entity == null && pendingRecordConfirmation && lingeringDamage > 0.0f) {
            commitServerConfirmedHit(now, true, 0);
            return;
        }
        if (entity instanceof LivingEntity living) {
            float currentHp = living.getHealth();
            if (Math.abs(lastAttackPreHitHealth - currentHp) > 0.05f) {
                int preHpInt = Mth.ceil(lastAttackPreHitHealth);
                int postHpInt = Mth.ceil(currentHp);
                commitServerConfirmedHit(now, currentHp <= 0.0f, preHpInt - postHpInt);
            }
        }
    }

    private static void commitServerConfirmedHit(long now, boolean isLethal, int hpDelta) {
        boolean serverConfirmedCrit = !lastAttackWasSpear && (lingeringDidCrit || serverConfirmedCritPacket);
        float predictedUncapped = serverConfirmedCrit && lastAttackCritDamage > 0.0f
                ? lastAttackCritDamage
                : (lastAttackNormalDamage > 0.0f ? lastAttackNormalDamage : lingeringDamage);
        float actualDealt = (isLethal && predictedUncapped > hpDelta)
                ? (float) Math.max(1, Math.round(predictedUncapped - 0.001f))
                : Math.max(1.0f, (float) hpDelta);
        lingeringDamage = actualDealt;
        lingeringDidCrit = serverConfirmedCrit;
        OverlaysConfig.MeleeRecordCategory cat = lastAttackWasSpear
                ? OverlaysConfig.MeleeRecordCategory.SPEAR_CHARGE
                : (lastAttackWasPvpOrBreach
                ? (serverConfirmedCrit ? OverlaysConfig.MeleeRecordCategory.PVP_BREACH_CRIT : OverlaysConfig.MeleeRecordCategory.PVP_BREACH_NON_CRIT)
                : (serverConfirmedCrit ? OverlaysConfig.MeleeRecordCategory.MACE_CRIT : OverlaysConfig.MeleeRecordCategory.MACE_NON_CRIT));
        boolean isNewRecord = OverlaysConfig.recordMeleeDamage(cat, actualDealt)
                && OverlaysConfig.INSTANCE.meleeDiveDisplayRecords;
        if (isNewRecord) {
            lingeringIsNewRecord = true;
            lingeringArgb = 0xFF000000 | GOLD_RECORD_RGB;
            lingerUntilMs = now + getLingerDurationMs(true);
            triggerRecordChime(now);
        } else {
            lingeringIsNewRecord = false;
            lingeringArgb = serverConfirmedCrit ? 0xFFFFD54F : 0xFFFFFFFF;
            lingerUntilMs = now + getLingerDurationMs(false);
        }
        pendingRecordConfirmation = false;
        lastAttackPreHitHealth = -1.0f;
    }

    public static void onServerConfirmedCrit(int targetEntityId) {
        long now = System.currentTimeMillis();
        if (targetEntityId == lastAttackedEntityId && (now - lastAttackTimeMs) <= 300L) {
            serverConfirmedCritPacket = true;
            lingeringDidCrit = true;
            if (lastAttackCritDamage > lingeringDamage) {
                lingeringDamage = (float) Math.max(1, Math.round(lastAttackCritDamage - 0.001f));
            }
            if (!pendingRecordConfirmation && lingeringDamage > 0.0f) {
                OverlaysConfig.MeleeRecordCategory critCat = lastAttackWasPvpOrBreach
                        ? OverlaysConfig.MeleeRecordCategory.PVP_BREACH_CRIT
                        : OverlaysConfig.MeleeRecordCategory.MACE_CRIT;
                boolean isNewRecord = OverlaysConfig.recordMeleeDamage(critCat, lingeringDamage)
                        && OverlaysConfig.INSTANCE.meleeDiveDisplayRecords;
                if (isNewRecord) {
                    lingeringIsNewRecord = true;
                    lingeringArgb = 0xFF000000 | GOLD_RECORD_RGB;
                    lingerUntilMs = now + getLingerDurationMs(true);
                    triggerRecordChime(now);
                } else if (!lingeringIsNewRecord) {
                    lingeringArgb = 0xFFFFD54F;
                }
            }
        }
    }

    public static void onPlayerAttackEntity(LocalPlayer player, @Nullable Entity target) {
        if (!OverlaysConfig.INSTANCE.meleeDiveAimEnabled || !OverlaysConfig.INSTANCE.meleeDiveDamageIndicator) {
            return;
        }
        ItemStack weapon = resolveActiveDiveWeapon(player);
        WeaponKind kind = classifyWeapon(weapon);
        if (kind == WeaponKind.NONE || kind == WeaponKind.RIPTIDE_TRIDENT) {
            return;
        }

        long now = System.currentTimeMillis();
        DamageBreakdown breakdown = computeDamageBreakdown(player, weapon, kind, target, false);
        boolean didCrit = breakdown.canCrit() && breakdown.isCritActive();
        float hitDamage = didCrit ? breakdown.critDamage() : breakdown.normalDamage();
        boolean isPvpOrBreach = (target instanceof net.minecraft.world.entity.player.Player)
                || kind == WeaponKind.BREACH_SWORD
                || getEnchantLevel(weapon, "breach") > 0;

        serverConfirmedCritPacket = false;
        lastAttackedEntityId = target != null ? target.getId() : -1;
        lastAttackPreHitHealth = (target instanceof LivingEntity living) ? living.getHealth() : -1.0f;
        lastAttackNormalDamage = breakdown.normalDamage();
        lastAttackCritDamage = (kind != WeaponKind.SPEAR && breakdown.canCrit()) ? breakdown.critDamage() : 0.0f;
        lastAttackWasPvpOrBreach = isPvpOrBreach;
        lastAttackWasSpear = (kind == WeaponKind.SPEAR);
        lastAttackTimeMs = now;

        if (hitDamage > 0.0f) {
            lingeringDidCrit = didCrit;
            lingeringIsNewRecord = false;
            lingeringArgb = didCrit ? 0xFFFFD54F : lastComputedArgb;
            if (kind != WeaponKind.SPEAR && lastAttackPreHitHealth > 0.0f) {
                // Wait for the server's exact HP packet (1 tick) so we never show or record 224 when actual damage is 223
                lingeringDamage = hitDamage;
                lingerUntilMs = 0L;
                pendingRecordConfirmation = true;
            } else {
                lingeringDamage = hitDamage;
                lingerUntilMs = now + getLingerDurationMs(false);
                pendingRecordConfirmation = false;
            }
        }
    }

    public static void toggleBreachSwordMode(Minecraft mc) {
        breachSwordMode = !breachSwordMode;
        if (mc.player != null) {
            mc.player.sendOverlayMessage(
                    Component.literal("Mace Aim Sword Mode (Breach Swap): ")
                            .withStyle(ChatFormatting.WHITE)
                            .append(Component.literal(breachSwordMode ? "ON" : "OFF")
                                    .withStyle(breachSwordMode ? ChatFormatting.AQUA : ChatFormatting.RED, ChatFormatting.BOLD))
            );
        }
    }

    public static void renderWorld(LevelRenderContext context) {
        OverlaysConfig cfg = OverlaysConfig.INSTANCE;
        if (!cfg.meleeDiveAimEnabled || !cfg.meleeDiveShowTargetHighlight) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        Level level = mc.level;
        if (player == null || level == null) {
            return;
        }

        float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        Vec3 camPos = context.levelState().cameraRenderState.pos;
        if (OverlayRenderUtils.shouldHideInThirdPerson(mc, player, camPos, partialTick)) {
            return;
        }

        ItemStack weapon = resolveActiveDiveWeapon(player);
        WeaponKind kind = classifyWeapon(weapon);
        if (kind == WeaponKind.NONE) {
            return;
        }

        float yaw = Mth.lerp(partialTick, player.yRotO, player.getYRot());
        float pitch = Mth.lerp(partialTick, player.xRotO, player.getXRot());
        Entity directHitEntity = resolveDirectHitEntity(mc, player, kind);
        ImpactTarget target = directHitEntity != null
                ? new ImpactTarget(null, null, directHitEntity, directHitEntity.getBoundingBox().getCenter())
                : predictImpactTarget(level, player, weapon, kind, yaw, pitch);
        if (target == null) {
            return;
        }

        int baseRgb = resolveAimColor(mc, player, kind, target.hitEntity() != null);
        float r = ((baseRgb >>> 16) & 0xFF) / 255.0f;
        float g = ((baseRgb >>> 8) & 0xFF) / 255.0f;
        float b = (baseRgb & 0xFF) / 255.0f;
        PoseStack poseStack = context.poseStack();
        SubmitNodeCollector collector = context.submitNodeCollector();

        // 1. Translucent filled highlight on the expected target entity hitbox or landing block face
        if (target.hitEntity() != null || (target.hitBlockPos() != null && target.hitFace() != null)) {
            collector.submitCustomGeometry(poseStack, RenderTypes.debugQuads(), (pose, buffer) -> {
                Matrix4f mat = pose.pose();
                if (target.hitEntity() != null) {
                    AABB box = target.hitEntity().getBoundingBox().inflate(0.02).move(-camPos.x, -camPos.y, -camPos.z);
                    OverlayRenderUtils.emitFilledBox(buffer, mat, box, r, g, b, 0.25f);
                } else {
                    OverlayRenderUtils.emitFilledBlockFace(buffer, mat, target.hitBlockPos(), target.hitFace(), camPos, r, g, b, 0.28f);
                }
            });
        }

        // 2. Crisp outline on the target entity/block face + flush impact marker (no trajectory line)
        collector.submitCustomGeometry(poseStack, RenderTypes.lines(), (pose, buffer) -> {
            Matrix4f mat = pose.pose();
            if (target.hitLocation() != null) {
                OverlayRenderUtils.emitImpactSurfaceSquare(buffer, mat, target.hitLocation().subtract(camPos), target.hitFace(), r, g, b, 0.95f, 2.5f);
            }
            if (target.hitEntity() != null) {
                AABB box = target.hitEntity().getBoundingBox().inflate(0.02).move(-camPos.x, -camPos.y, -camPos.z);
                OverlayRenderUtils.emitBoxOutline(buffer, mat, box, r, g, b, 0.90f, 2.0f);
            } else if (target.hitBlockPos() != null && target.hitFace() != null) {
                OverlayRenderUtils.emitBlockFaceOutline(buffer, mat, target.hitBlockPos(), target.hitFace(), camPos, r, g, b, 0.95f, 2.2f);
            }
        });
    }

    public static void renderHud(GuiGraphicsExtractor graphics) {
        OverlaysConfig cfg = OverlaysConfig.INSTANCE;
        if (!cfg.meleeDiveAimEnabled) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }

        int cx = graphics.guiWidth() / 2;
        int cy = graphics.guiHeight() / 2;

        long now = System.currentTimeMillis();
        tickRecordChime(player, now);
        syncServerConfirmedDamage(mc.level, now);
        ItemStack weapon = resolveActiveDiveWeapon(player);
        WeaponKind kind = classifyWeapon(weapon);

        boolean activeState = kind != WeaponKind.NONE && isDiveOrChargeActive(player, kind);
        int argb = 0xFFFFFFFF;

        if (kind != WeaponKind.NONE) {
            boolean canHitNow = resolveDirectHitEntity(mc, player, kind) != null;
            boolean trajectoryHitsEntity = false;
            if (!canHitNow && activeState && cfg.meleeDiveCrosshairBrackets) {
                ImpactTarget predicted = predictCurrentImpactTarget(mc, player, weapon, kind);
                trajectoryHitsEntity = predicted != null && predicted.hitEntity() != null;
            }
            int aimRgb = resolveAimColor(mc, player, kind, trajectoryHitsEntity);
            argb = 0xFF000000 | aimRgb;

            // 1. Crosshair Aim Brackets (Red -> Yellow -> Green -> Flashing Cyan)
            if (cfg.meleeDiveCrosshairBrackets && (activeState || canHitNow || breachSwordMode)) {
                int r = 7;
                graphics.fill(cx - r, cy - r, cx - r + 3, cy - r + 1, argb);
                graphics.fill(cx - r, cy - r, cx - r + 1, cy - r + 3, argb);

                graphics.fill(cx + r - 2, cy - r, cx + r + 1, cy - r + 1, argb);
                graphics.fill(cx + r, cy - r, cx + r + 1, cy - r + 3, argb);

                graphics.fill(cx - r, cy + r, cx - r + 3, cy + r + 1, argb);
                graphics.fill(cx - r, cy + r - 2, cx - r + 1, cy + r + 1, argb);

                graphics.fill(cx + r - 2, cy + r, cx + r + 1, cy + r + 1, argb);
                graphics.fill(cx + r, cy + r - 2, cx + r + 1, cy + r + 1, argb);
            }
        }

        // 2. Live or Lingering Smash / Spear Charge Damage Indicator directly under the crosshair (excluded for Trident)
        if (cfg.meleeDiveDamageIndicator) {
            DamageBreakdown liveBreakdown = DamageBreakdown.ZERO;
            boolean showBreachPreview = breachSwordMode && kind == WeaponKind.BREACH_SWORD;
            if ((activeState || showBreachPreview) && kind != WeaponKind.RIPTIDE_TRIDENT) {
                Entity aimedTarget = resolveDirectHitEntity(mc, player, kind);
                if (aimedTarget == null) {
                    ImpactTarget predicted = predictCurrentImpactTarget(mc, player, weapon, kind);
                    if (predicted != null) {
                        aimedTarget = predicted.hitEntity();
                    }
                }
                liveBreakdown = computeDamageBreakdown(player, weapon, kind, aimedTarget, true);
                float actualLive = liveBreakdown.actualDamage();
                if (actualLive > 0.0f) {
                    lastComputedArgb = argb;
                    if (kind == WeaponKind.SPEAR) {
                        lastValidSpearDamage = actualLive;
                        lastValidSpearArgb = argb;
                        lastValidSpearTimeMs = now;
                    }
                }
            }
            // Continuously track nearby entity HP & hurtTime while holding a Spear so pre-hit HP is always cached before Elytra/sprint impact
            if (kind == WeaponKind.SPEAR) {
                long chargeWindowMs = player.isFallFlying() ? 1500L : 650L;
                double scanRadius = player.isFallFlying() ? 14.0 : 7.0;
                boolean withinChargeWindow = player.isFallFlying()
                        || player.isUsingItem()
                        || ((now - lastValidSpearTimeMs) <= chargeWindowMs && lastValidSpearDamage > 0.0f);
                boolean landedSpearHit = false;
                float confirmedSpearDamage = lastValidSpearDamage;
                java.util.Set<Integer> seenIds = new java.util.HashSet<>();
                for (Entity e : mc.level.getEntities(player, player.getBoundingBox().inflate(scanRadius),
                        ent -> ent instanceof LivingEntity && !ent.isSpectator())) {
                    LivingEntity living = (LivingEntity) e;
                    int id = e.getId();
                    seenIds.add(id);
                    int ht = living.hurtTime;
                    float curHp = Math.max(0.0f, living.getHealth());
                    int prevHt = TRACKED_HURT_TIMES.getOrDefault(id, 0);
                    float prevHp = TRACKED_ENTITY_HP.getOrDefault(id, curHp);
                    boolean tookDamage = (ht > prevHt && ht >= 6) || (prevHp > 0.0f && (prevHp - curHp) > 0.5f);
                    if (withinChargeWindow && tookDamage) {
                        int hpDrop = Mth.ceil(prevHp) - Mth.ceil(curHp);
                        if (curHp > 0.0f && hpDrop > 0) {
                            landedSpearHit = true;
                            confirmedSpearDamage = (float) hpDrop;
                        } else if (curHp <= 0.0f && (lastValidSpearDamage > 0.0f || hpDrop > 0)) {
                            landedSpearHit = true;
                            float rawUncapped = Math.max(lastValidSpearDamage, (float) hpDrop);
                            confirmedSpearDamage = (float) Math.max(1, Math.round(rawUncapped - 0.001f));
                        }
                    }
                    TRACKED_HURT_TIMES.put(id, ht);
                    TRACKED_ENTITY_HP.put(id, curHp);
                }
                TRACKED_HURT_TIMES.keySet().retainAll(seenIds);
                TRACKED_ENTITY_HP.keySet().retainAll(seenIds);
                if (landedSpearHit && confirmedSpearDamage > 0.0f) {
                    boolean isNewRecord = OverlaysConfig.recordMeleeDamage(OverlaysConfig.MeleeRecordCategory.SPEAR_CHARGE, confirmedSpearDamage)
                            && OverlaysConfig.INSTANCE.meleeDiveDisplayRecords;
                    lingeringDamage = confirmedSpearDamage;
                    lingeringDidCrit = false;
                    lingeringIsNewRecord = isNewRecord;
                    lingeringArgb = isNewRecord ? (0xFF000000 | GOLD_RECORD_RGB) : lastValidSpearArgb;
                    lingerUntilMs = now + getLingerDurationMs(isNewRecord);
                    lastValidSpearTimeMs = 0L;
                    lastValidSpearDamage = 0.0f;
                    if (isNewRecord) {
                        triggerRecordChime(now);
                    }
                }
            } else if (!TRACKED_HURT_TIMES.isEmpty()) {
                TRACKED_HURT_TIMES.clear();
                TRACKED_ENTITY_HP.clear();
            }
            if (now < lingerUntilMs && lingeringDamage > 0.0f) {
                renderLingeringReadout(graphics, cx, cy + 12, now);
            } else if (liveBreakdown.normalDamage() > 0.0f) {
                renderDamageReadout(graphics, cx, cy + 12, liveBreakdown.normalDamage(), argb, false);
                float additionalCritDamage = Math.max(0.0f, liveBreakdown.critDamage() - liveBreakdown.normalDamage());
                if (liveBreakdown.canCrit() && additionalCritDamage > 0.05f) {
                    int critArgb = liveBreakdown.isCritActive() ? 0xFFFFD54F : 0xFF94A3B8;
                    renderDamageReadout(graphics, cx, cy + 21, additionalCritDamage, critArgb, true);
                }
            }
        }
    }

    private static ItemStack resolveActiveDiveWeapon(LocalPlayer player) {
        if (player.isUsingItem()) {
            ItemStack active = player.getUseItem();
            if (classifyWeapon(active) != WeaponKind.NONE) {
                return active;
            }
        }
        ItemStack main = player.getMainHandItem();
        if (classifyWeapon(main) != WeaponKind.NONE) {
            return main;
        }
        ItemStack off = player.getOffhandItem();
        if (classifyWeapon(off) != WeaponKind.NONE) {
            return off;
        }
        return ItemStack.EMPTY;
    }

    private static WeaponKind classifyWeapon(ItemStack stack) {
        if (stack.isEmpty()) {
            return WeaponKind.NONE;
        }
        if (stack.getItem() instanceof MaceItem || stack.is(Items.MACE)) {
            return WeaponKind.MACE;
        }
        if (breachSwordMode && (stack.is(ItemTags.SWORDS) || getEnchantLevel(stack, "breach") > 0)) {
            return WeaponKind.BREACH_SWORD;
        }
        if (stack.getItem() instanceof TridentItem) {
            return getEnchantLevel(stack, "riptide") > 0 ? WeaponKind.RIPTIDE_TRIDENT : WeaponKind.NONE;
        }
        if (stack.is(ItemTags.SPEARS) || stack.getUseAnimation() == ItemUseAnimation.SPEAR) {
            return WeaponKind.SPEAR;
        }
        String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        if (path.endsWith("_spear") || "spear".equals(path)) {
            return WeaponKind.SPEAR;
        }
        return WeaponKind.NONE;
    }

    private static boolean isDiveOrChargeActive(LocalPlayer player, WeaponKind kind) {
        if (kind == WeaponKind.RIPTIDE_TRIDENT) {
            if (player.isAutoSpinAttack()) {
                return true;
            }
            if (!player.isInWaterOrRain()) {
                return false;
            }
            if (player.isUsingItem() && classifyWeapon(player.getUseItem()) == WeaponKind.RIPTIDE_TRIDENT) {
                ItemStack useStack = player.getUseItem();
                int useTicks = useStack.getUseDuration(player) - player.getUseItemRemainingTicks();
                return useTicks >= 10;
            }
            return false;
        }
        if (kind == WeaponKind.SPEAR && player.isUsingItem() && classifyWeapon(player.getUseItem()) == WeaponKind.SPEAR) {
            ItemStack useStack = player.getUseItem();
            int useTicks = useStack.getUseDuration(player) - player.getUseItemRemainingTicks();
            if (useTicks >= 5) {
                return true;
            }
        }
        if (!player.onGround() && !player.isInWater()) {
            return player.fallDistance > 1.5 || player.isFallFlying();
        }
        return false;
    }

    private static @Nullable ImpactTarget predictCurrentImpactTarget(
            Minecraft mc,
            LocalPlayer player,
            ItemStack weapon,
            WeaponKind kind
    ) {
        if (mc.level == null) {
            return null;
        }
        float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        float yaw = Mth.lerp(partialTick, player.yRotO, player.getYRot());
        float pitch = Mth.lerp(partialTick, player.xRotO, player.getXRot());
        return predictImpactTarget(mc.level, player, weapon, kind, yaw, pitch);
    }

    private static @Nullable ImpactTarget predictImpactTarget(
            Level level,
            LocalPlayer player,
            ItemStack weapon,
            WeaponKind kind,
            float yawDeg,
            float pitchDeg
    ) {
        Vec3 rawVel = getActualEntityVelocity(player);
        boolean gliding = player.isFallFlying();
        ItemStack activeUseStack = player.isUsingItem() ? player.getUseItem() : ItemStack.EMPTY;
        boolean isUsingWeapon = !activeUseStack.isEmpty() && classifyWeapon(activeUseStack) == kind;
        int useTicks = isUsingWeapon ? (activeUseStack.getUseDuration(player) - player.getUseItemRemainingTicks()) : 0;
        boolean isChargingRiptide = kind == WeaponKind.RIPTIDE_TRIDENT
                && player.isInWaterOrRain()
                && isUsingWeapon
                && useTicks >= 10;
        boolean isRiptideSpinning = kind == WeaponKind.RIPTIDE_TRIDENT && player.isAutoSpinAttack();
        boolean isChargingSpearLunge = kind == WeaponKind.SPEAR
                && isUsingWeapon
                && useTicks >= 5;
        boolean isAirborne = !player.onGround() && !player.isInWater();
// For Riptide Trident, show target highlight when charging in water/rain OR actively spin-gliding
        if (kind == WeaponKind.RIPTIDE_TRIDENT && !isChargingRiptide && !isRiptideSpinning) {
            return null;
        }
        if (!isAirborne && !isChargingRiptide && !isChargingSpearLunge) {
            return null;
        }
        float launchSpeed = 0.0f;
        if (isChargingRiptide) {
            int riptideLevel = getEnchantLevel(weapon, "riptide");
            launchSpeed = 3.0f * ((1.0f + riptideLevel) / 4.0f);
        } else if (isChargingSpearLunge) {
            launchSpeed = player.onGround() ? 0.95f : (gliding ? 0.85f : 0.65f);
        }
        Vec3 look = Vec3.directionFromRotation(pitchDeg, yawDeg);
        Vec3 vel = rawVel.add(look.scale(launchSpeed));
        Vec3 pos = player.position().add(0.0, 0.05, 0.0);
        for (int tick = 0; tick < 120; tick++) {
            Vec3 nextPos = pos.add(vel);
            BlockHitResult blockHit = level.clip(new ClipContext(
                    pos,
                    nextPos,
                    ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE,
                    player
            ));
            Vec3 segmentEnd = blockHit.getType() != HitResult.Type.MISS ? blockHit.getLocation() : nextPos;
            AABB searchBox = new AABB(pos, segmentEnd).inflate(0.95);
            EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(
                    level,
                    player,
                    pos,
                    segmentEnd,
                    searchBox,
                    e -> !e.isSpectator() && e.isPickable() && e != player,
                    0.45f
            );
            if (entityHit != null) {
                return new ImpactTarget(null, null, entityHit.getEntity(), entityHit.getLocation());
            }
            if (blockHit.getType() != HitResult.Type.MISS) {
                return new ImpactTarget(blockHit.getBlockPos(), blockHit.getDirection(), null, blockHit.getLocation());
            }
            pos = nextPos;
            if (pos.y < level.getMinY() - 16) {
                break;
            }
            boolean inWater = !level.getFluidState(BlockPos.containing(pos)).isEmpty();
            if (gliding && !inWater) {
                double horizDist = Math.sqrt(look.x * look.x + look.z * look.z);
                double horizSpeed = Math.sqrt(vel.x * vel.x + vel.z * vel.z);
                double cosPitch = Math.cos(Math.toRadians(pitchDeg));
                cosPitch = cosPitch * cosPitch * Math.min(1.0, look.length() / 0.4);
                double nextVy = vel.y + 0.08 * (-1.0 + cosPitch * 0.75);
                double nextVx = vel.x;
                double nextVz = vel.z;
                if (nextVy < 0.0 && horizDist > 0.0) {
                    double lift = nextVy * -0.1 * cosPitch;
                    nextVy += lift;
                    nextVx += look.x * lift / horizDist;
                    nextVz += look.z * lift / horizDist;
                }
                if (pitchDeg < 0.0f && horizDist > 0.0) {
                    double upward = horizSpeed * -Math.sin(Math.toRadians(pitchDeg)) * 0.04;
                    nextVy += upward * 3.2;
                    nextVx -= look.x * upward / horizDist;
                    nextVz -= look.z * upward / horizDist;
                }
                if (horizDist > 0.0) {
                    nextVx += (look.x / horizDist * horizSpeed - nextVx) * 0.1;
                    nextVz += (look.z / horizDist * horizSpeed - nextVz) * 0.1;
                }
                vel = new Vec3(nextVx * 0.99, nextVy * 0.98, nextVz * 0.99);
            } else {
                double horizDrag = inWater ? 0.80 : 0.91;
                double vertDrag = inWater ? 0.80 : 0.98;
                vel = new Vec3(vel.x * horizDrag, (vel.y - 0.08) * vertDrag, vel.z * horizDrag);
            }
        }
        return null;
    }

    private static @Nullable Entity resolveDirectHitEntity(Minecraft mc, LocalPlayer player, WeaponKind kind) {
        if (kind == WeaponKind.SPEAR) {
            return resolveSpearOrCrosshairTarget(mc, player, kind);
        }
        if (kind == WeaponKind.RIPTIDE_TRIDENT) {
            if (player.isAutoSpinAttack() && mc.level != null) {
                for (Entity e : mc.level.getEntities(player, player.getBoundingBox().inflate(1.0),
                        ent -> ent instanceof LivingEntity le && le.isAlive() && ent.isAttackable() && !ent.isSpectator())) {
                    return e;
                }
            }
            if (mc.hitResult instanceof EntityHitResult ehr) {
                Entity target = ehr.getEntity();
                if (target.isAlive() && target.isAttackable() && !target.isSpectator() && target != player) {
                    return target;
                }
            }
            return null;
        }
        if (mc.hitResult instanceof EntityHitResult ehr) {
            Entity target = ehr.getEntity();
            if (target.isAlive() && target.isAttackable() && !target.isSpectator() && target != player) {
                return target;
            }
        }
        return null;
    }

    private static @Nullable Entity resolveSpearOrCrosshairTarget(Minecraft mc, LocalPlayer player, WeaponKind kind) {
        if (kind == WeaponKind.SPEAR && mc.level != null) {
            Vec3 eye = player.getEyePosition();
            Vec3 look = player.getLookAngle();
            Vec3 end = eye.add(look.scale(4.5));
            AABB box = new AABB(eye, end).inflate(0.35);
            EntityHitResult hit = ProjectileUtil.getEntityHitResult(
                    mc.level,
                    player,
                    eye,
                    end,
                    box,
                    e -> !e.isSpectator() && e.isAttackable() && e != player,
                    0.125f
            );
            if (hit != null) {
                double dist = hit.getEntity().distanceTo(player);
                if (dist >= 2.0 && dist <= 4.5) {
                    return hit.getEntity();
                }
            }
            return null;
        }
        if (mc.hitResult instanceof EntityHitResult ehr) {
            return ehr.getEntity();
        }
        return null;
    }

    private static Vec3 getActualEntityVelocity(Entity entity) {
        Entity root = entity.getRootVehicle();
        Vec3 delta = new Vec3(root.getX() - root.xo, root.getY() - root.yo, root.getZ() - root.zo);
        Vec3 known = root.getKnownMovement();
        Vec3 best = delta.lengthSqr() > known.lengthSqr() ? delta : known;
        if (root instanceof LocalPlayer lp && lp.isFallFlying()) {
            Vec3 dm = lp.getDeltaMovement();
            if (dm.lengthSqr() > best.lengthSqr()) {
                best = dm;
            }
        }
        return best;
    }

    private static DamageBreakdown computeDamageBreakdown(LocalPlayer player, ItemStack weapon, WeaponKind kind, @Nullable Entity target, boolean forPreview) {
        boolean isAirborne = !player.onGround() && !player.isFallFlying() && !player.isInWater();
        double fallDist = (isAirborne && !player.hasEffect(MobEffects.SLOW_FALLING)) ? Math.max(0.0, player.fallDistance) : 0.0;
        return computeDamageBreakdown(player, weapon, kind, target, fallDist, isAirborne, forPreview);
    }

    private static DamageBreakdown computeDamageBreakdown(
            LocalPlayer player,
            ItemStack weapon,
            WeaponKind kind,
            @Nullable Entity target,
            double fallDist,
            boolean isAirborne,
            boolean forPreview
    ) {
        if (kind == WeaponKind.NONE || kind == WeaponKind.RIPTIDE_TRIDENT) {
            return DamageBreakdown.ZERO;
        }
        Vec3 playerVel = getActualEntityVelocity(player);
        Vec3 look = player.getLookAngle();
        float partialTick = forPreview
                ? Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false)
                : 0.5f;
        float cooldownScale = player.getAttackStrengthScale(partialTick);
        double cooldownFactor = 0.2 + cooldownScale * cooldownScale * 0.8;
        double enchantBonus = getMeleeEnchantBonus(weapon, target) * cooldownScale;

        // Vanilla critical hit prerequisites (Player.attack): cooldown > 0.9f, falling, no Blindness/Slow Falling, not sprinting/riding/climbing/in water
        boolean isCritActive = fallDist > 0.0
                && isAirborne
                && !player.onClimbable()
                && !player.isInWater()
                && !player.hasEffect(MobEffects.BLINDNESS)
                && !player.hasEffect(MobEffects.SLOW_FALLING)
                && !player.isPassenger()
                && !player.isSprinting()
                && cooldownScale > 0.9f;

        if (kind == WeaponKind.MACE || kind == WeaponKind.BREACH_SWORD) {
            double baseDamage = getWeaponBaseAttackDamage(player, weapon, kind == WeaponKind.MACE ? 6.0 : 4.0);
            double scaledBase = baseDamage * cooldownFactor;

            // Vanilla Mace smash attack (fallDistance > 1.5m && !isFallFlying): multiplies (base + smashBonus) by 1.5x when crit conditions are met
            if (kind == WeaponKind.MACE && fallDist > 1.5 && !player.isFallFlying()) {
                double smashBonus;
                if (fallDist <= 3.0) {
                    smashBonus = 4.0 * fallDist;
                } else if (fallDist <= 8.0) {
                    smashBonus = 12.0 + 2.0 * (fallDist - 3.0);
                } else {
                    smashBonus = 22.0 + (fallDist - 8.0);
                }
                int density = getDensityLevel(weapon);
                if (density > 0) {
                    smashBonus += 0.5 * density * fallDist;
                }
                double smashBaseTotal = scaledBase + smashBonus * cooldownScale;
                float normalSmash = applyTargetMitigation((float) (smashBaseTotal + enchantBonus), weapon, target);
                float critSmash = applyTargetMitigation((float) (smashBaseTotal * 1.5 + enchantBonus), weapon, target);
                return new DamageBreakdown(normalSmash, critSmash, isCritActive, true);
            }

            // Crit-capable hit (Mace jump/ground hit <= 1.5m or Breach Sword): vanilla multiplies ONLY scaledBase by 1.5x before adding enchantBonus
            float normalMitigated = applyTargetMitigation((float) (scaledBase + enchantBonus), weapon, target);
            float critMitigated = applyTargetMitigation((float) (scaledBase * 1.5 + enchantBonus), weapon, target);
            return new DamageBreakdown(normalMitigated, critMitigated, isCritActive, true);
        }

        // SPEAR: Spears cannot crit in Java Edition
        float rawSpear;
        boolean chargingSpear = player.isUsingItem() && classifyWeapon(player.getUseItem()) == WeaponKind.SPEAR;
        if (chargingSpear || player.isFallFlying()) {
            if (chargingSpear && !player.isFallFlying()) {
                ItemStack useStack = player.getUseItem();
                int useTicks = useStack.getUseDuration(player) - player.getUseItemRemainingTicks();
                int windupTicks = getSpearWindupTicks(useStack);
                if (useTicks < windupTicks) {
                    return DamageBreakdown.ZERO;
                }
            }
            double playerProjBps = Math.max(playerVel.dot(look) * 20.0, player.isFallFlying() ? playerVel.length() * 20.0 : 0.0);
            double targetProjBps = target != null ? getActualEntityVelocity(target).dot(look) * 20.0 : 0.0;
            double closingSpeedBps = playerProjBps - targetProjBps;
            if (playerProjBps <= 0.0 || closingSpeedBps < 4.6) {
                return DamageBreakdown.ZERO;
            }
            // Vanilla KineticWeapon adds kinetic charge bonus on top of base attack damage (1.0 HP + Strength/Weakness)
            double fistBase = Math.max(1.0, player.getAttributeBaseValue(Attributes.ATTACK_DAMAGE));
            double rawCharge = Math.floor(getSpearChargeMultiplier(weapon) * closingSpeedBps);
            rawSpear = (float) (fistBase + rawCharge + getMeleeEnchantBonus(weapon, target));
        } else {
            double jabBase = getWeaponBaseAttackDamage(player, weapon, 4.0) * cooldownFactor;
            rawSpear = (float) (jabBase + enchantBonus);
        }
        float mitigatedSpear = applyTargetMitigation(rawSpear, weapon, target);
        return new DamageBreakdown(mitigatedSpear, mitigatedSpear, false, false);
    }

    private static float applyTargetMitigation(float rawDamage, ItemStack weapon, @Nullable Entity target) {
        if (rawDamage <= 0.0f || !(target instanceof LivingEntity living)) {
            return rawDamage;
        }
        double armor = living.getArmorValue();
        double toughness = living.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
        int breachLevel = getEnchantLevel(weapon, "breach");
        double f = 2.0 + toughness / 4.0;
        double g = Mth.clamp(armor - rawDamage / f, armor * 0.2, 20.0);
        double reductionFactor = g / 25.0;
        if (breachLevel > 0) {
            reductionFactor = Math.max(0.0, reductionFactor - 0.15 * breachLevel);
        }
        double postArmor = rawDamage * (1.0 - reductionFactor);
// Resistance status effect (-20% per level)
        var resistance = living.getEffect(MobEffects.RESISTANCE);
        if (resistance != null) {
            int amp = resistance.getAmplifier() + 1;
            postArmor *= Math.max(0.0, 1.0 - 0.2 * amp);
        }
// Armor Protection enchantments (capped at 20 EPF = 80% reduction)
        int epf = 0;
        for (EquipmentSlot slot : new EquipmentSlot[]{
                EquipmentSlot.HEAD,
                EquipmentSlot.CHEST,
                EquipmentSlot.LEGS,
                EquipmentSlot.FEET
        }) {
            ItemStack piece = living.getItemBySlot(slot);
            epf += getEnchantLevel(piece, "protection");
        }
        if (epf > 0) {
            int cappedEpf = Math.min(20, epf);
            postArmor *= (1.0 - cappedEpf / 25.0);
        }
        return (float) Math.max(0.0, postArmor);
    }

    private static double getMeleeEnchantBonus(ItemStack weapon, @Nullable Entity target) {
        double bonus = 0.0;
        int sharpness = getEnchantLevel(weapon, "sharpness");
        if (sharpness > 0) {
            bonus += 0.5 * sharpness + 0.5;
        }
        if (target != null) {
            var entityHolder = BuiltInRegistries.ENTITY_TYPE.wrapAsHolder(target.getType());
            int smite = getEnchantLevel(weapon, "smite");
            if (smite > 0 && entityHolder.is(EntityTypeTags.SENSITIVE_TO_SMITE)) {
                bonus += 2.5 * smite;
            }
            int bane = getEnchantLevel(weapon, "bane_of_arthropods");
            if (bane > 0 && entityHolder.is(EntityTypeTags.SENSITIVE_TO_BANE_OF_ARTHROPODS)) {
                bonus += 2.5 * bane;
            }
        }
        return bonus;
    }

    private static double getWeaponBaseAttackDamage(LocalPlayer player, ItemStack weapon, double fallback) {
        double base = player.getAttributeBaseValue(Attributes.ATTACK_DAMAGE);
        com.google.common.util.concurrent.AtomicDouble bonus = new com.google.common.util.concurrent.AtomicDouble(0.0);
        weapon.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (attribute.equals(Attributes.ATTACK_DAMAGE)) {
                bonus.addAndGet(modifier.amount());
            }
        });
        double itemComputed = base + bonus.get();
        if (player.getMainHandItem() == weapon) {
            double attrVal = player.getAttributeValue(Attributes.ATTACK_DAMAGE);
            // If mainhand attribute hasn't refreshed on the exact hotbar-swap tick yet, use itemComputed immediately
            return Math.max(attrVal, itemComputed > 1.0 ? itemComputed : fallback);
        }
        return itemComputed > 1.0 ? itemComputed : fallback;
    }

    private static int getSpearWindupTicks(ItemStack weapon) {
        String path = BuiltInRegistries.ITEM.getKey(weapon.getItem()).getPath();
        if (path.contains("netherite")) return 10; // 0.50s
        if (path.contains("diamond")) return 11;   // 0.55s
        if (path.contains("iron")) return 12;      // 0.60s
        if (path.contains("copper") || path.contains("golden")) return 13; // 0.65s
        if (path.contains("stone")) return 14;     // 0.70s
        return 15; // Wooden: 0.75s
    }

    private static double getSpearChargeMultiplier(ItemStack weapon) {
        String path = BuiltInRegistries.ITEM.getKey(weapon.getItem()).getPath();
        if (path.contains("netherite")) return 1.2;
        if (path.contains("diamond")) return 1.075;
        if (path.contains("iron")) return 0.95;
        if (path.contains("stone") || path.contains("copper")) return 0.82;
        return 0.7; // Wooden / Golden
    }

    private static void renderLingeringReadout(GuiGraphicsExtractor graphics, int centerX, int baseY, long now) {
        long remaining = lingerUntilMs - now;
        long fadeWindow = Math.min(350L, getLingerDurationMs(false) / 2L);
        float alphaFactor = remaining < fadeWindow ? (remaining / (float) fadeWindow) : 1.0f;
        int alphaByte = Mth.clamp(Math.round(alphaFactor * 255.0f), 16, 255);
        int rgb = lingeringIsNewRecord ? GOLD_RECORD_RGB : (lingeringArgb & 0x00FFFFFF);
        int fadedArgb = (alphaByte << 24) | rgb;
        renderDamageReadout(graphics, centerX, baseY, lingeringDamage, fadedArgb, false);

        if (lingeringIsNewRecord || lingeringDidCrit) {
            var font = Minecraft.getInstance().font;
            Component badge = lingeringIsNewRecord
                    ? Component.literal(lingeringDidCrit ? "NEW CRIT RECORD!" : "NEW RECORD!").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
                    : Component.literal("CRIT!").withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD);
            float scale = 0.72f;
            int scaledW = Math.round(font.width(badge) * scale);
            int badgeY = baseY + 10;
            int bgAlpha = Math.round(alphaFactor * 140.0f);
            graphics.fill(centerX - scaledW / 2 - 3, badgeY - 1, centerX + scaledW / 2 + 3, badgeY + 7, (bgAlpha << 24) | 0x00111827);

            graphics.pose().pushMatrix();
            graphics.pose().translate((float) centerX, (float) badgeY);
            graphics.pose().scale(scale, scale);
            graphics.centeredText(font, badge, 0, 0, fadedArgb);
            graphics.pose().popMatrix();
        }
    }

    private static void renderDamageReadout(GuiGraphicsExtractor graphics, int centerX, int baseY, float damage, int argb, boolean isCritLine) {
        boolean useHearts = OverlaysConfig.INSTANCE.meleeDiveDamageUseHearts;
        // Half-down rounding: numbers ending in <= .5 round down (e.g. 223.5 -> 223), > .5 round up (223.6 -> 224)
        int wholeHp = Math.max(0, Math.round(damage - 0.001f));
        float displayValue = useHearts ? (wholeHp * 0.5f) : wholeHp;
        int prefixW = isCritLine ? 21 : 0; // "CRIT" (15px) + 2px gap + "+" (3px) + 1px gap
        int numW = useHearts
                ? NumberRenderer.getTinyDecimalWidth(displayValue)
                : NumberRenderer.getTinyIntWidth(wholeHp);
        int totalW = prefixW + numW + 9; // +2px gap + 7px unit ('HP' or 7x7 heart)
        int startX = centerX - (totalW / 2);

        int alpha = (argb >>> 24) & 0xFF;
        int borderArgb = (alpha << 24) | 0x0010141C;

        if (isCritLine) {
            drawOutlinedTinyCritPlus(graphics, startX, baseY + 1, argb, borderArgb);
        }
        int numX = startX + prefixW;
        if (useHearts) {
            NumberRenderer.drawTinyDecimalLeftAligned(graphics, numX, baseY + 1, displayValue, argb);
        } else {
            NumberRenderer.drawTinyIntLeftAligned(graphics, numX, baseY + 1, wholeHp, argb);
        }

        int unitX = numX + numW + 2;
        if (useHearts) {
            int heartArgb = (argb & 0xFF000000) | 0x00FFFFFF;
            graphics.blitSprite(
                    RenderPipelines.GUI_TEXTURED,
                    HEART_FULL_SPRITE,
                    unitX,
                    baseY,
                    7,
                    7,
                    heartArgb
            );
        } else {
            drawOutlinedTinyHp(graphics, unitX, baseY + 1, argb, borderArgb);
        }
    }

    private static void drawOutlinedTinyHp(GuiGraphicsExtractor graphics, int x, int y, int fgArgb, int borderArgb) {
        for (int ox = -1; ox <= 1; ox++) {
            for (int oy = -1; oy <= 1; oy++) {
                if (ox != 0 || oy != 0) {
                    drawTinyHpGlyphs(graphics, x + ox, y + oy, borderArgb);
                }
            }
        }
        drawTinyHpGlyphs(graphics, x, y, fgArgb);
    }

    private static void drawTinyHpGlyphs(GuiGraphicsExtractor graphics, int x, int y, int argb) {
        // 'H' (3x5)
        graphics.fill(x, y, x + 1, y + 5, argb);
        graphics.fill(x + 2, y, x + 3, y + 5, argb);
        graphics.fill(x + 1, y + 2, x + 2, y + 3, argb);
        // 'P' (3x5)
        drawTinyLoopTop(graphics, x + 4, y, argb);
    }

    private static void drawOutlinedTinyCritPlus(GuiGraphicsExtractor graphics, int x, int y, int fgArgb, int borderArgb) {
        for (int ox = -1; ox <= 1; ox++) {
            for (int oy = -1; oy <= 1; oy++) {
                if (ox != 0 || oy != 0) {
                    drawTinyCritPlusGlyphs(graphics, x + ox, y + oy, borderArgb);
                }
            }
        }
        drawTinyCritPlusGlyphs(graphics, x, y, fgArgb);
    }

    private static void drawTinyCritPlusGlyphs(GuiGraphicsExtractor graphics, int x, int y, int argb) {
        // 'C' (3x5) at x + 0
        drawTopAndBottomBars(graphics, x, y, argb);
        graphics.fill(x, y + 1, x + 1, y + 4, argb);
        // 'R' (3x5) at x + 4
        int rx = x + 4;
        drawTinyLoopTop(graphics, rx, y, argb);
        graphics.fill(rx + 2, y + 3, rx + 3, y + 5, argb);
        // 'I' (3x5) at x + 8
        int ix = x + 8;
        drawTopAndBottomBars(graphics, ix, y, argb);
        graphics.fill(ix + 1, y + 1, ix + 2, y + 4, argb);
        // 'T' (3x5) at x + 12
        int tx = x + 12;
        graphics.fill(tx, y, tx + 3, y + 1, argb);
        graphics.fill(tx + 1, y + 1, tx + 2, y + 5, argb);
        // '+' (3x5) at x + 17
        int px = x + 17;
        graphics.fill(px + 1, y + 1, px + 2, y + 4, argb);
        graphics.fill(px, y + 2, px + 3, y + 3, argb);
    }

    private static void drawTinyLoopTop(GuiGraphicsExtractor graphics, int x, int y, int argb) {
        graphics.fill(x, y, x + 1, y + 5, argb);
        graphics.fill(x + 1, y, x + 3, y + 1, argb);
        graphics.fill(x + 2, y + 1, x + 3, y + 2, argb);
        graphics.fill(x + 1, y + 2, x + 3, y + 3, argb);
    }

    private static void drawTopAndBottomBars(GuiGraphicsExtractor graphics, int x, int y, int argb) {
        graphics.fill(x, y, x + 3, y + 1, argb);
        graphics.fill(x, y + 4, x + 3, y + 5, argb);
    }

    private static int resolveAimColor(Minecraft mc, LocalPlayer player, WeaponKind kind, boolean trajectoryHitsEntity) {
        double fallDist = player.onGround() || player.isFallFlying() || player.isInWater() ? 0.0 : player.fallDistance;
        boolean ready = kind == WeaponKind.RIPTIDE_TRIDENT
                ? (player.isInWaterOrRain() || player.isAutoSpinAttack())
                : (fallDist > 1.5 || player.isFallFlying() || player.isUsingItem());
        boolean canHitNow = resolveDirectHitEntity(mc, player, kind) != null;
        if (canHitNow && (ready || kind == WeaponKind.SPEAR)) {
            boolean flash = ((System.currentTimeMillis() / 90L) & 1L) == 0L;
            return flash ? 0x22D3EE : 0xFFFFFF;
        }
        if (fallDist >= 8.0 || (kind == WeaponKind.RIPTIDE_TRIDENT && ready && trajectoryHitsEntity)) {
            return 0x22C55E;
        }
        if (fallDist >= 3.0 || (ready && trajectoryHitsEntity)) {
            return 0xFACC15;
        }
        return 0xEF4444;
    }

    private static float noteToPitch(int note) {
        int clamped = Mth.clamp(note, 0, 24);
        return (float) Math.pow(2.0, (clamped - 12) / 12.0);
    }

    public static void previewRecordSound(com.lockjinns.core.config.WarningSoundType sound, int note, int rings, int spacingMs, int volumePct) {
        int count = Mth.clamp(rings, 0, 3);
        long delayStepMs = Mth.clamp(spacingMs, 50, 1000);
        float volume = Mth.clamp(volumePct, 0, 100) / 100.0f;
        int gen = ++previewChimeGeneration;
        if (count == 0 || volume <= 0.0f) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        var resolved = sound != null ? sound : com.lockjinns.core.config.WarningSoundType.CHIME;
        float pitch = noteToPitch(note);

        for (int i = 0; i < count; i++) {
            long delayMs = i * delayStepMs;
            Runnable playTask = () -> {
                if (previewChimeGeneration == gen) {
                    mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                            resolved.getSoundEvent(),
                            pitch,
                            volume
                    ));
                }
            };
            if (delayMs == 0L) {
                playTask.run();
            } else {
                java.util.concurrent.CompletableFuture.runAsync(
                        playTask,
                        java.util.concurrent.CompletableFuture.delayedExecutor(delayMs, java.util.concurrent.TimeUnit.MILLISECONDS, mc)
                );
            }
        }
    }

    private static void triggerRecordChime(long now) {
        OverlaysConfig cfg = OverlaysConfig.INSTANCE;
        recordChimeStartMs = now;
        recordChimeTargetRings = Mth.clamp(cfg.meleeDiveRecordRings, 0, 3);
        recordChimeNotesPlayed = 0;
    }

    private static void tickRecordChime(LocalPlayer player, long now) {
        if (recordChimeNotesPlayed >= recordChimeTargetRings) {
            return;
        }
        OverlaysConfig cfg = OverlaysConfig.INSTANCE;
        float volume = Mth.clamp(cfg.meleeDiveRecordVolume, 0, 100) / 100.0f;
        if (volume <= 0.0f) {
            recordChimeNotesPlayed = recordChimeTargetRings;
            return;
        }
        long spacingMs = Mth.clamp(cfg.meleeDiveRecordSpacingMs, 50, 1000);
        long elapsed = now - recordChimeStartMs;
        int targetNote = (int) (elapsed / spacingMs);
        if (targetNote >= recordChimeNotesPlayed) {
            var sound = cfg.meleeDiveRecordSound != null ? cfg.meleeDiveRecordSound : com.lockjinns.core.config.WarningSoundType.CHIME;
            player.playSound(sound.getSoundEvent(), volume, noteToPitch(cfg.meleeDiveRecordNote));
            recordChimeNotesPlayed++;
        }
    }

    private static int getDensityLevel(ItemStack stack) {
        return getEnchantLevel(stack, "density");
    }

    private static int getEnchantLevel(ItemStack stack, String enchantPath) {
        ItemEnchantments enchantments = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        for (var entry : enchantments.entrySet()) {
            if (entry.getIntValue() <= 0) continue;
            var keyOpt = entry.getKey().unwrapKey();
            if (keyOpt.isPresent() && enchantPath.equals(keyOpt.get().identifier().getPath())) {
                return entry.getIntValue();
            }
        }
        return 0;
    }

    private enum WeaponKind {
        NONE,
        MACE,
        BREACH_SWORD,
        SPEAR,
        RIPTIDE_TRIDENT
    }

    private record ImpactTarget(
            @Nullable BlockPos hitBlockPos,
            @Nullable Direction hitFace,
            @Nullable Entity hitEntity,
            @Nullable Vec3 hitLocation
    ) {
    }

    private record DamageBreakdown(
            float normalDamage,
            float critDamage,
            boolean isCritActive,
            boolean canCrit
    ) {
        static final DamageBreakdown ZERO = new DamageBreakdown(0.0f, 0.0f, false, false);

        float actualDamage() {
            return (canCrit && isCritActive) ? critDamage : normalDamage;
        }
    }
}