package com.lockjinns.client.hud;

import com.lockjinns.client.config.HudAnchor;
import com.lockjinns.client.config.HudConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.PitcherCropBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class TargetInfoHud {
    private static final Identifier HEART_CONTAINER = Identifier.withDefaultNamespace("hud/heart/container");
    private static final Identifier HEART_FULL = Identifier.fromNamespaceAndPath("lock-hud", "hud/heart/full");
    private static final Identifier HEART_HALF = Identifier.withDefaultNamespace("hud/heart/half");
    private static final Identifier HEART_FULL_PNG = Identifier.fromNamespaceAndPath("lock-hud", "textures/gui/sprites/hud/heart/layer_full.png");
    private static final Identifier HEART_HALF_PNG = Identifier.fromNamespaceAndPath("lock-hud", "textures/gui/sprites/hud/heart/layer_half.png");
    private static final Identifier HEART_ABSORBING_FULL = Identifier.fromNamespaceAndPath("lock-hud", "hud/heart/absorbing_full");
    private static final Identifier HEART_ABSORBING_HALF = Identifier.fromNamespaceAndPath("lock-hud", "hud/heart/absorbing_half");

    private static final Map RECOLORED_HEART_CACHE = new HashMap();

    private static int lastTrackedEntityId = -1;
    private static int lastTrackedHostility = -1;
    private static long aggroTransitionUntilMs = 0L;
    private static long aggroTransitionDurationMs = 450L;
    private static boolean aggroShouldShake = false;
    private static int aggroFromRgb = 0xF2B029;
    private static float trailingHealth = 0.0f;
    private static int currentRenderedHeight = 0;
    private static float smoothedPanelW = 0.0f;
    private static float smoothedPanelH = 0.0f;
    private static long lastFrameMs = 0L;

    public static int getCurrentHeight() {
        return currentRenderedHeight;
    }

    private static void resetState() {
        HudLayoutManager.resetModule(HudLayoutManager.Module.TARGET_INFO);
        lastTrackedEntityId = -1;
        lastTrackedHostility = -1;
        aggroTransitionUntilMs = 0L;
        aggroShouldShake = false;
        smoothedPanelW = 0.0f;
        smoothedPanelH = 0.0f;
        lastFrameMs = 0L;
    }

    public static void render(GuiGraphicsExtractor graphics, DeltaTracker tickCounter) {
        currentRenderedHeight = 0;
        HudConfig cfg = HudConfig.INSTANCE;
        if (!cfg.targetInfoEnabled) {
            resetState();
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null) {
            resetState();
            return;
        }

        HitResult hit = resolveLookTarget(mc, player);
        if (hit == null || hit.getType() == HitResult.Type.MISS) {
            resetState();
            return;
        }

        if (hit instanceof EntityHitResult && cfg.targetShowEntities) {
            EntityHitResult entityHit = (EntityHitResult) hit;
            renderEntityCard(graphics, mc.font, entityHit.getEntity(), cfg);
        } else if (hit instanceof BlockHitResult && cfg.targetShowBlocks) {
            BlockHitResult blockHit = (BlockHitResult) hit;
            renderBlockCard(graphics, mc.font, level, player, blockHit.getBlockPos(), cfg);
        } else {
            resetState();
        }
    }

    private static HitResult resolveLookTarget(Minecraft mc, LocalPlayer player) {
        double blockReach = player.blockInteractionRange();
        double entityReach = Math.max(16.0, player.entityInteractionRange());

        Vec3 eyePos = player.getEyePosition(1.0f);
        Vec3 lookVec = player.getViewVector(1.0f);

        Vec3 entityEndPos = eyePos.add(lookVec.scale(entityReach));

        BlockHitResult solidWallHit = player.level().clip(new net.minecraft.world.level.ClipContext(
                eyePos,
                entityEndPos,
                net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE,
                player
        ));
        double maxEntityDistSq = entityReach * entityReach;
        if (solidWallHit != null && solidWallHit.getType() != HitResult.Type.MISS) {
            maxEntityDistSq = eyePos.distanceToSqr(solidWallHit.getLocation());
        }

        AABB searchBox = player.getBoundingBox().expandTowards(lookVec.scale(entityReach)).inflate(1.0);
        EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(
                player,
                eyePos,
                entityEndPos,
                searchBox,
                e -> !e.isSpectator() && e.isPickable(),
                maxEntityDistSq
        );
        if (entityHit != null) {
            return entityHit;
        }

        if (mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK) {
            return mc.hitResult;
        }
        HitResult closeBlockHit = player.pick(blockReach, 1.0f, false);
        if (closeBlockHit != null && closeBlockHit.getType() != HitResult.Type.MISS) {
            return closeBlockHit;
        }
        return null;
    }

    // =========================================================================
    // BLOCK INSPECTION CARD
    // =========================================================================

    private static void renderBlockCard(GuiGraphicsExtractor graphics, Font font, ClientLevel level, LocalPlayer player, BlockPos pos, HudConfig cfg) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) {
            resetState();
            return;
        }

        Block block = state.getBlock();
        ItemStack iconStack = new ItemStack(block.asItem());
        String blockName = block.getName().getString();
        Identifier blockId = BuiltInRegistries.BLOCK.getKey(block);
        String modName = formatNamespace(blockId.getNamespace());

        int maxTitleW = 135;
        Component titleComp = Component.literal(blockName).withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD);
        List wrappedTitle = font.split(titleComp, maxTitleW);

        List extraLines = new ArrayList();
        Component stateDetail = getBlockStateDetail(state);
        if (stateDetail != null) {
            extraLines.add(stateDetail);
        }

        HarvestInfo harvestInfo = cfg.targetShowHarvestTool ? getHarvestInfo(state, player) : null;

        if (cfg.targetShowModName) {
            extraLines.add(Component.literal(modName).withStyle(ChatFormatting.BLUE, ChatFormatting.ITALIC));
        }

        boolean hasIcon = !iconStack.isEmpty();
        int pad = 6;
        int iconAreaW = hasIcon ? 22 : 0;

        int maxTextW = 0;
        for (int i = 0; i < wrappedTitle.size(); i++) {
            net.minecraft.util.FormattedCharSequence seq =
                    (net.minecraft.util.FormattedCharSequence) wrappedTitle.get(i);
            maxTextW = Math.max(maxTextW, font.width(seq));
        }
        for (int i = 0; i < extraLines.size(); i++) {
            Component c = (Component) extraLines.get(i);
            maxTextW = Math.max(maxTextW, font.width(c));
        }
        if (harvestInfo != null) {
            int iconsW = harvestInfo.toolIcons.size() * 14;
            int toolRowW = (iconsW > 0 ? (iconsW + 2) : 0) + font.width(harvestInfo.label);
            maxTextW = Math.max(maxTextW, toolRowW);
        }

        int totalRows = wrappedTitle.size() + extraLines.size() + (harvestInfo != null ? 1 : 0);
        int textBlockH = totalRows * 11 - 2;
        int targetW = Math.max(96, pad * 2 + iconAreaW + maxTextW);
        int targetH = Math.max(hasIcon ? 28 : 20, pad * 2 + textBlockH);

        int panelW = morphWidth(targetW);
        int panelH = morphHeight(targetH);
        float effectiveScale = 0.75f * Mth.clamp(cfg.targetInfoScale / 100.0f, 0.5f, 2.0f);
        currentRenderedHeight = Math.round(panelH * effectiveScale);

        int x = cfg.targetInfoAnchor.resolveX(graphics.guiWidth(), panelW, cfg.targetInfoOffsetX);
        int y = resolveTargetInfoY(cfg, graphics.guiHeight(), panelH);
        drawCardBackground(graphics, x, y, panelW, panelH);
        if (hasIcon) {
            int iconX = x + pad;
            int iconY = y + (panelH - 16) / 2;
            graphics.item(iconStack, iconX, iconY);
            ItemStack badge = getBlockBadgeIcon(level, pos, state, blockId);
            if (!badge.isEmpty()) {
                graphics.pose().pushMatrix();
                graphics.pose().translate((float) (iconX + 7), (float) (iconY + 7));
                graphics.pose().scale(0.5625f, 0.5625f);
                graphics.item(badge, 0, 0);
                graphics.pose().popMatrix();
            }
        }
        int textX = x + pad + iconAreaW;
        int cursorY = y + (panelH - textBlockH) / 2;
        for (int i = 0; i < wrappedTitle.size(); i++) {
            net.minecraft.util.FormattedCharSequence seq =
                    (net.minecraft.util.FormattedCharSequence) wrappedTitle.get(i);
            graphics.text(font, seq, textX, cursorY, 0xFFFFFFFF, true);
            cursorY += 11;
        }
        int nextLineIdx = 0;
        if (stateDetail != null && nextLineIdx < extraLines.size()) {
            graphics.text(font, (Component) extraLines.get(nextLineIdx), textX, cursorY, 0xFFFFFFFF, true);
            cursorY += 11;
            nextLineIdx++;
        }
        if (harvestInfo != null) {
            int rowX = textX;
            for (int i = 0; i < harvestInfo.toolIcons.size(); i++) {
                ItemStack toolStack = (ItemStack) harvestInfo.toolIcons.get(i);
                if (!toolStack.isEmpty()) {
                    graphics.pose().pushMatrix();
                    graphics.pose().translate((float) rowX, (float) (cursorY - 2));
                    graphics.pose().scale(0.75f, 0.75f);
                    graphics.item(toolStack, 0, 0);
                    graphics.pose().popMatrix();
                    rowX += 14;
                }
            }
            if (!harvestInfo.toolIcons.isEmpty()) {
                rowX += 2;
            }
            graphics.text(font, harvestInfo.label, rowX, cursorY, 0xFFFFFFFF, true);
            cursorY += 11;
        }
        if (nextLineIdx < extraLines.size()) {
            graphics.text(font, (Component) extraLines.get(nextLineIdx), textX, cursorY, 0xFFFFFFFF, true);
        }
    }
    private static ItemStack getBlockBadgeIcon(ClientLevel level, BlockPos pos, BlockState state, Identifier blockId) {
        if (blockId.getPath().startsWith("waxed_")) {
            return new ItemStack(Items.HONEYCOMB);
        }
        net.minecraft.world.level.block.entity.BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof net.minecraft.world.level.block.entity.SignBlockEntity) {
            net.minecraft.world.level.block.entity.SignBlockEntity signBe =
                    (net.minecraft.world.level.block.entity.SignBlockEntity) be;
            if (signBe.isWaxed()) {
                return new ItemStack(Items.HONEYCOMB);
            }
        }
        if (state.hasProperty(BlockStateProperties.LEVEL_HONEY) && state.getValue(BlockStateProperties.LEVEL_HONEY) >= 5) {
            return new ItemStack(Items.HONEY_BOTTLE);
        }
        if (state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT)) {
            return new ItemStack(Items.REDSTONE_TORCH);
        }
        if (state.hasProperty(BlockStateProperties.POWERED) && state.getValue(BlockStateProperties.POWERED)) {
            return new ItemStack(Items.REDSTONE_TORCH);
        }
        return ItemStack.EMPTY;
    }
    private static Component getBlockStateDetail(BlockState state) {
        Block block = state.getBlock();
        if (block instanceof CropBlock) {
            CropBlock crop = (CropBlock) block;
            int pct = Math.round((float) crop.getAge(state) / (float) crop.getMaxAge() * 100.0f);
            boolean mature = pct >= 100;
            return Component.literal("Growth: " + pct + "%" + (mature ? " (Mature)" : ""))
                    .withStyle(mature ? ChatFormatting.GREEN : ChatFormatting.YELLOW);
        }
        if (block instanceof StemBlock && state.hasProperty(StemBlock.AGE)) {
            int pct = Math.round((state.getValue(StemBlock.AGE) / 7.0f) * 100.0f);
            boolean mature = pct >= 100;
            return Component.literal("Growth: " + pct + "%" + (mature ? " (Mature)" : ""))
                    .withStyle(mature ? ChatFormatting.GREEN : ChatFormatting.YELLOW);
        }
        if (state.hasProperty(NetherWartBlock.AGE)) {
            int pct = Math.round((state.getValue(NetherWartBlock.AGE) / 3.0f) * 100.0f);
            boolean mature = pct >= 100;
            return Component.literal("Growth: " + pct + "%" + (mature ? " (Mature)" : ""))
                    .withStyle(mature ? ChatFormatting.GREEN : ChatFormatting.YELLOW);
        }
        if (state.hasProperty(SweetBerryBushBlock.AGE)) {
            int pct = Math.round((state.getValue(SweetBerryBushBlock.AGE) / 3.0f) * 100.0f);
            boolean mature = pct >= 100;
            return Component.literal("Growth: " + pct + "%" + (mature ? " (Mature)" : ""))
                    .withStyle(mature ? ChatFormatting.GREEN : ChatFormatting.YELLOW);
        }
        if (state.hasProperty(CocoaBlock.AGE)) {
            int pct = Math.round((state.getValue(CocoaBlock.AGE) / 2.0f) * 100.0f);
            boolean mature = pct >= 100;
            return Component.literal("Growth: " + pct + "%" + (mature ? " (Mature)" : ""))
                    .withStyle(mature ? ChatFormatting.GREEN : ChatFormatting.YELLOW);
        }
        if (block instanceof PitcherCropBlock && state.hasProperty(PitcherCropBlock.AGE)) {
            int pct = Math.round((state.getValue(PitcherCropBlock.AGE) / 4.0f) * 100.0f);
            boolean mature = pct >= 100;
            return Component.literal("Growth: " + pct + "%" + (mature ? " (Mature)" : ""))
                    .withStyle(mature ? ChatFormatting.GREEN : ChatFormatting.YELLOW);
        }
        if (state.hasProperty(BlockStateProperties.POWER)) {
            return Component.literal("Redstone Power: " + state.getValue(BlockStateProperties.POWER))
                    .withStyle(ChatFormatting.GRAY);
        }
        if (state.hasProperty(BlockStateProperties.LEVEL_HONEY)) {
            return Component.literal("Honey Level: " + state.getValue(BlockStateProperties.LEVEL_HONEY) + "/5")
                    .withStyle(ChatFormatting.GOLD);
        }
        if (state.hasProperty(BlockStateProperties.LEVEL_COMPOSTER)) {
            return Component.literal("Compost Level: " + state.getValue(BlockStateProperties.LEVEL_COMPOSTER) + "/8")
                    .withStyle(ChatFormatting.GRAY);
        }
        return null;
    }
    private static HarvestInfo getHarvestInfo(BlockState state, LocalPlayer player) {
        float destroySpeed = state.getBlock().defaultDestroyTime();
        if (destroySpeed <= -1.0f) {
            List icons = new ArrayList();
            icons.add(new ItemStack(Items.BEDROCK));
            return new HarvestInfo(
                    icons,
                    Component.literal("✖ Unbreakable").withStyle(ChatFormatting.RED)
            );
        }
        if (state.is(BlockTags.LEAVES)) {
            List icons = new ArrayList();
            icons.add(new ItemStack(Items.SHEARS));
            icons.add(new ItemStack(Items.WOODEN_HOE));
            icons.add(new ItemStack(Items.WOODEN_SWORD));
            ItemStack held = player.getMainHandItem();
            boolean ok = isHeldToolAny(held, state, "Shears", "Hoe", "Sword");
            Component label = Component.literal(ok ? "✔" : "✖")
                    .withStyle(ok ? ChatFormatting.GREEN : ChatFormatting.RED);
            return new HarvestInfo(icons, label);
        }
        if (state.is(Blocks.COBWEB)) {
            List icons = new ArrayList();
            icons.add(new ItemStack(Items.SHEARS));
            icons.add(new ItemStack(Items.WOODEN_SWORD));
            ItemStack held = player.getMainHandItem();
            boolean ok = isHeldToolAny(held, state, "Shears", "Sword");
            Component label = Component.literal(ok ? "✔" : "✖")
                    .withStyle(ok ? ChatFormatting.GREEN : ChatFormatting.RED);
            return new HarvestInfo(icons, label);
        }
        if (state.is(Blocks.BAMBOO) || state.is(Blocks.BAMBOO_SAPLING)) {
            List icons = new ArrayList();
            icons.add(new ItemStack(Items.WOODEN_SWORD));
            icons.add(new ItemStack(Items.WOODEN_AXE));
            ItemStack held = player.getMainHandItem();
            boolean ok = isHeldToolAny(held, state, "Sword", "Axe");
            Component label = Component.literal(ok ? "✔" : "✖")
                    .withStyle(ok ? ChatFormatting.GREEN : ChatFormatting.RED);
            return new HarvestInfo(icons, label);
        }
        String toolType = null;
        if (state.is(BlockTags.MINEABLE_WITH_PICKAXE)) {
            toolType = "Pickaxe";
        } else if (state.is(BlockTags.MINEABLE_WITH_AXE)) {
            toolType = "Axe";
        } else if (state.is(BlockTags.MINEABLE_WITH_SHOVEL)) {
            toolType = "Shovel";
        } else if (state.is(BlockTags.MINEABLE_WITH_HOE)) {
            toolType = "Hoe";
        } else if (state.is(BlockTags.WOOL)) {
            toolType = "Shears";
        }
        int tierLevel = 0;
        if (state.is(BlockTags.NEEDS_DIAMOND_TOOL)) {
            tierLevel = 3;
        } else if (state.is(BlockTags.NEEDS_IRON_TOOL)) {
            tierLevel = 2;
        } else if (state.is(BlockTags.NEEDS_STONE_TOOL)) {
            tierLevel = 1;
        }
        if (toolType == null && !state.requiresCorrectToolForDrops()) {
            return null;
        }
        ItemStack held = player.getMainHandItem();
        boolean hasDrops = !state.requiresCorrectToolForDrops() || player.hasCorrectToolForDrops(state);
        boolean isCorrectToolCategory = (toolType == null) || isHeldItemMatchingTool(held, state, toolType);
        boolean canHarvestProperly = hasDrops && isCorrectToolCategory;
        List icons = new ArrayList();
        ItemStack requiredIcon = getRequiredToolIcon(toolType, tierLevel);
        if (!requiredIcon.isEmpty()) {
            icons.add(requiredIcon);
        }
        Component label = Component.literal(canHarvestProperly ? "✔" : "✖")
                .withStyle(canHarvestProperly ? ChatFormatting.GREEN : ChatFormatting.RED);
        return new HarvestInfo(icons, label);
    }
    private static boolean isHeldToolAny(ItemStack held, BlockState state, String... toolTypes) {
        if (held.isEmpty()) return false;
        for (int i = 0; i < toolTypes.length; i++) {
            if (isHeldItemMatchingTool(held, state, toolTypes[i])) {
                return true;
            }
        }
        return false;
    }
    private static boolean isHeldItemMatchingTool(ItemStack held, BlockState state, String toolType) {
        if (held.isEmpty()) return false;
        if ("Shears".equals(toolType)) {
            return held.is(Items.SHEARS);
        }
        String path = BuiltInRegistries.ITEM.getKey(held.getItem()).getPath().toLowerCase(Locale.ROOT);
        if ("Pickaxe".equals(toolType) && path.contains("pickaxe")) return true;
        if ("Axe".equals(toolType) && path.contains("axe") && !path.contains("pickaxe")) return true;
        if ("Shovel".equals(toolType) && path.contains("shovel")) return true;
        if ("Hoe".equals(toolType) && path.contains("hoe")) return true;
        if ("Sword".equals(toolType) && path.contains("sword")) return true;
        return held.isCorrectToolForDrops(state);
    }
    private static ItemStack getRequiredToolIcon(String toolType, int tierLevel) {
        if ("Shears".equals(toolType)) return new ItemStack(Items.SHEARS);
        if ("Pickaxe".equals(toolType)) {
            if (tierLevel >= 3) return new ItemStack(Items.DIAMOND_PICKAXE);
            if (tierLevel == 2) return new ItemStack(Items.IRON_PICKAXE);
            if (tierLevel == 1) return new ItemStack(Items.STONE_PICKAXE);
            return new ItemStack(Items.WOODEN_PICKAXE);
        }
        if ("Axe".equals(toolType)) {
            if (tierLevel >= 3) return new ItemStack(Items.DIAMOND_AXE);
            if (tierLevel == 2) return new ItemStack(Items.IRON_AXE);
            if (tierLevel == 1) return new ItemStack(Items.STONE_AXE);
            return new ItemStack(Items.WOODEN_AXE);
        }
        if ("Shovel".equals(toolType)) {
            if (tierLevel >= 3) return new ItemStack(Items.DIAMOND_SHOVEL);
            if (tierLevel == 2) return new ItemStack(Items.IRON_SHOVEL);
            if (tierLevel == 1) return new ItemStack(Items.STONE_SHOVEL);
            return new ItemStack(Items.WOODEN_SHOVEL);
        }
        if ("Hoe".equals(toolType)) {
            if (tierLevel >= 3) return new ItemStack(Items.DIAMOND_HOE);
            if (tierLevel == 2) return new ItemStack(Items.IRON_HOE);
            if (tierLevel == 1) return new ItemStack(Items.STONE_HOE);
            return new ItemStack(Items.WOODEN_HOE);
        }
        return ItemStack.EMPTY;
    }
    // =========================================================================
// ENTITY INSPECTION & LIVE PORTRAIT + HEALTH BAR / HEARTS CARD
// =========================================================================
    private static void renderEntityCard(GuiGraphicsExtractor graphics, Font font, Entity entity, HudConfig cfg) {
        if (entity instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragonPart part && part.parentMob != null) {
            entity = part.parentMob;
        }
        String entityName = entity.getDisplayName().getString();
        Identifier entityId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        String modName = formatNamespace(entityId.getNamespace());
        boolean isLiving = entity instanceof LivingEntity;
        if (!isLiving) {
            List lines = new ArrayList();
            lines.add(Component.literal(entityName).withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD));
            if (cfg.targetShowModName) {
                lines.add(Component.literal(modName).withStyle(ChatFormatting.BLUE, ChatFormatting.ITALIC));
            }
            int pad = 6;
            int maxW = 0;
            for (int i = 0; i < lines.size(); i++) {
                Component c = (Component) lines.get(i);
                maxW = Math.max(maxW, font.width(c));
            }
            int targetW = Math.max(88, pad * 2 + maxW);
            int targetH = pad * 2 + lines.size() * 10 - 1;
            int panelW = morphWidth(targetW);
            int panelH = morphHeight(targetH);
            currentRenderedHeight = panelH;
            int x = cfg.targetInfoAnchor.resolveX(graphics.guiWidth(), panelW, cfg.targetInfoOffsetX);
            int y = HudLayoutManager.resolveStackedY(
                    HudLayoutManager.Module.TARGET_INFO,
                    cfg.targetInfoAnchor,
                    graphics.guiHeight(),
                    panelH,
                    cfg.targetInfoOffsetY
            );
            drawCardBackground(graphics, x, y, panelW, panelH);
            for (int i = 0; i < lines.size(); i++) {
                Component c = (Component) lines.get(i);
                graphics.text(font, c, x + pad, y + pad + i * 10, 0xFFFFFFFF, true);
            }
            return;
        }
        LivingEntity living = (LivingEntity) entity;
        float hp = Math.max(0.0f, living.getHealth());
        float maxHp = Math.max(1.0f, living.getMaxHealth());
        float absorption = Math.max(0.0f, living.getAbsorptionAmount());
        int armor = living.getArmorValue();
        int currentHostility = getEntityHostility(living);
        long nowMs = System.currentTimeMillis();
        if (living.getId() != lastTrackedEntityId) {
            lastTrackedEntityId = living.getId();
            lastTrackedHostility = currentHostility;
            aggroTransitionUntilMs = 0L;
            aggroShouldShake = false;
            trailingHealth = hp;
        } else {
            if (lastTrackedHostility == 1 && currentHostility == 2) {
                aggroFromRgb = cfg.targetNeutralBarColor;
                aggroTransitionDurationMs = 450L;
                aggroTransitionUntilMs = nowMs + aggroTransitionDurationMs;
                aggroShouldShake = true;
            } else if (lastTrackedHostility == 2 && currentHostility == 1) {
                aggroFromRgb = cfg.targetHostileBarColor;
                aggroTransitionDurationMs = 350L;
                aggroTransitionUntilMs = nowMs + aggroTransitionDurationMs;
                aggroShouldShake = false;
            }
            lastTrackedHostility = currentHostility;
            if (trailingHealth > hp) {
                trailingHealth = Mth.lerp(0.15f, trailingHealth, hp);
                if (trailingHealth - hp < 0.05f) {
                    trailingHealth = hp;
                }
            } else {
                trailingHealth = hp;
            }
        }
        Component animalStatusLine = getAnimalStatusLine(living);
        List visibleEffects = new ArrayList();
        for (MobEffectInstance inst : living.getActiveEffects()) {
            if (inst.showIcon()) {
                visibleEffects.add(inst);
            }
        }
        int displayHp = Mth.ceil(hp + absorption);
        int displayMaxHp = Mth.ceil(maxHp);
        String numStr = String.valueOf(displayHp);
        String denStr = String.valueOf(displayMaxHp);
        int fracW = (numStr.length() + 1 + denStr.length()) * 4 - 1;
        int pad = 6;
        int portraitSize = 36;
        int portraitGap = 6;
        int barW = 112;
        int barH = 9;
        int heartsDisplayCount = Math.min(10, Math.max(1, Mth.ceil(maxHp / 2.0f)));
        int multExtraW = (displayHp > 20 || displayMaxHp > 20) ? 14 : 0;
        int heartsRowW = (heartsDisplayCount * 8 + 1) + 4 + fracW + multExtraW;
        String armorText = armor > 0 ? String.valueOf(armor) : "";
        int armorExtraW = armor > 0 ? (11 + font.width(armorText) + 6) : 0;
        int maxEntityNameW = Math.max(96, 145 - armorExtraW);
        Component entityTitleComp = Component.literal(entityName).withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD);
        List wrappedEntityTitle = font.split(entityTitleComp, maxEntityNameW);
        int maxNameLineW = 0;
        for (int i = 0; i < wrappedEntityTitle.size(); i++) {
            net.minecraft.util.FormattedCharSequence seq =
                    (net.minecraft.util.FormattedCharSequence) wrappedEntityTitle.get(i);
            maxNameLineW = Math.max(maxNameLineW, font.width(seq));
        }
        int headerW = maxNameLineW + armorExtraW;
        int animalW = animalStatusLine != null ? font.width(animalStatusLine) : 0;
        int effectsW = !visibleEffects.isEmpty() ? (Math.min(6, visibleEffects.size()) * 20 - 2) : 0;
        int healthSectionW = cfg.targetEntityUseHearts ? heartsRowW : barW;
        int rightContentW = Math.max(healthSectionW, Math.max(headerW, Math.max(animalW, effectsW)));
        int titleBlockH = wrappedEntityTitle.size() * 11 - 1;
        int rightContentH = titleBlockH + 3 + barH;
        if (animalStatusLine != null) {
            rightContentH += 11;
        }
        if (!visibleEffects.isEmpty()) {
            rightContentH += 22;
        }
        if (cfg.targetShowModName) {
            rightContentH += 11;
        }
        int targetW = pad * 2 + portraitSize + portraitGap + rightContentW;
        int targetH = pad * 2 + Math.max(portraitSize, rightContentH);
        int panelW = morphWidth(targetW);
        int panelH = morphHeight(targetH);
        float effectiveScale = 0.75f * Mth.clamp(cfg.targetInfoScale / 100.0f, 0.5f, 2.0f);
        currentRenderedHeight = Math.round(panelH * effectiveScale);
        int x = cfg.targetInfoAnchor.resolveX(graphics.guiWidth(), panelW, cfg.targetInfoOffsetX);
        int y = resolveTargetInfoY(cfg, graphics.guiHeight(), panelH);
        drawCardBackground(graphics, x, y, panelW, panelH);
        int portX = x + pad;
        int portY = y + (panelH - portraitSize) / 2;
        renderEntityPortraitBox(graphics, portX, portY, portraitSize, living);
        int rightColX = portX + portraitSize + portraitGap;
        int cursorY = y + (panelH - rightContentH) / 2;
        if (armor > 0) {
            int armorTextW = font.width(armorText);
            int rightX = x + panelW - pad;
            graphics.text(font, armorText, rightX - armorTextW, cursorY, 0xFFE2E8F0, true);
            Identifier armorTex = CustomArmorHud.getDominantArmorTexture(living);
            graphics.blit(RenderPipelines.GUI_TEXTURED, armorTex, rightX - armorTextW - 11, cursorY - 1, 0, 0, 9, 9, 9, 9);
        }
        for (int i = 0; i < wrappedEntityTitle.size(); i++) {
            net.minecraft.util.FormattedCharSequence seq =
                    (net.minecraft.util.FormattedCharSequence) wrappedEntityTitle.get(i);
            graphics.text(font, seq, rightColX, cursorY, 0xFFFFFFFF, true);
            cursorY += 11;
        }
        cursorY += 1;
        int barX = rightColX;
        int innerBarW = rightContentW;
        if (cfg.targetEntityUseHearts) {
            renderEntityHeartsRow(graphics, barX, cursorY, displayHp, displayMaxHp, Mth.ceil(absorption), heartsDisplayCount, fracW);
        } else {
            renderEntityHealthBar(graphics, living, barX, cursorY, innerBarW, barH, hp, maxHp, absorption, displayHp, displayMaxHp, fracW);
        }
        cursorY += barH + 3;
        if (animalStatusLine != null) {
            graphics.text(font, animalStatusLine, barX, cursorY, 0xFFFFFFFF, true);
            cursorY += 11;
        }
        if (!visibleEffects.isEmpty()) {
            int slotW = 20;
            int count = Math.min(6, visibleEffects.size());
            for (int i = 0; i < count; i++) {
                MobEffectInstance inst = (MobEffectInstance) visibleEffects.get(i);
                int slotX = barX + i * slotW;
                Identifier iconSprite = Hud.getMobEffectSprite(inst.getEffect());
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, iconSprite, slotX + 3, cursorY, 12, 12);
                String timer = inst.isInfiniteDuration() ? "∞" : formatEffectTicks(inst.getDuration());
                graphics.pose().pushMatrix();
                graphics.pose().translate((float) (slotX + 9), (float) (cursorY + 13));
                graphics.pose().scale(0.65f, 0.65f);
                int tw = font.width(timer);
                graphics.text(font, timer, -tw / 2, 0, 0xFFE2E8F0, true);
                graphics.pose().popMatrix();
            }
            cursorY += 22;
        }
        if (cfg.targetShowModName) {
            graphics.text(font, Component.literal(modName).withStyle(ChatFormatting.BLUE, ChatFormatting.ITALIC), barX, cursorY, 0xFF5599FF, true);
        }
    }
    public static void renderEntityPortraitBox(GuiGraphicsExtractor graphics, int x, int y, int size, LivingEntity living) {
        renderEntityPortraitBox(graphics, x, y, size, living, null);
    }
    public static void renderEntityPortraitBox(GuiGraphicsExtractor graphics, int x, int y, int size, LivingEntity living, String explicitKey) {
        drawPortraitFrame(graphics, x, y, size, size);
        HudConfig cfg = HudConfig.INSTANCE;
        float effectiveScale = 0.75f * (Mth.clamp(cfg.targetInfoScale, 50, 200) / 100.0f);
        int screenW = graphics.guiWidth();
        int screenH = graphics.guiHeight();
        String anchorName = cfg.targetInfoAnchor.name();
        float pivotX = anchorName.contains("RIGHT") ? (float) screenW : (anchorName.contains("CENTER") ? screenW / 2.0f : 0.0f);
        float pivotY = anchorName.contains("BOTTOM") ? (float) screenH : (anchorName.startsWith("MIDDLE") ? screenH / 2.0f : 0.0f);
        int screenBoxX1 = Math.round(pivotX + ((x + 2) - pivotX) * effectiveScale);
        int screenBoxY1 = Math.round(pivotY + ((y + 2) - pivotY) * effectiveScale);
        int screenBoxX2 = Math.round(pivotX + ((x + size - 2) - pivotX) * effectiveScale);
        int screenBoxY2 = Math.round(pivotY + ((y + size - 2) - pivotY) * effectiveScale);
        boolean isDragon = living instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon;
        LivingEntity renderEntity = isDragon ? getStationaryPortraitDummy(living) : living;
        if (renderEntity instanceof net.minecraft.world.entity.monster.cubemob.AbstractCubeMob cubeMob) {
            if (cubeMob.getSize() <= 0) {
                cubeMob.setSize(1, true);
            }
            cubeMob.squish = 0.0f;
            cubeMob.oSquish = 0.0f;
        }
        String resolvedKey = (explicitKey != null) ? explicitKey : com.lockjinns.client.config.EntityPortraitConfig.getKey(renderEntity);
        boolean isBabyKey = resolvedKey.endsWith(":baby");
        float bbHeight = Math.max(0.4f, renderEntity.getBbHeight());
        float bbWidth = Math.max(0.4f, renderEntity.getBbWidth());
        float eyeHeight = Math.max(0.25f, renderEntity.getEyeHeight());
        float widthFactor = Mth.clamp(bbWidth, 0.6f, 4.5f);
        float rawBaseScale;
        if (renderEntity instanceof net.minecraft.world.entity.monster.cubemob.AbstractCubeMob cubeMob) {
            int cubeSize = Math.max(1, cubeMob.getSize());
            if (!isBabyKey && cubeSize <= 1) {
                rawBaseScale = 30.0f;
            } else {
                rawBaseScale = (cubeSize <= 1) ? 22.0f : (30.0f / cubeSize);
            }
        } else if (isDragon) {
            rawBaseScale = 8.5f;
        } else if (bbHeight < 1.05f && widthFactor <= 1.15f) {
            rawBaseScale = 36.0f;
        } else if (bbHeight < 1.05f) {
            rawBaseScale = 32.0f;
        } else if (widthFactor > 1.2f) {
            rawBaseScale = 28.0f / widthFactor;
        } else {
            rawBaseScale = 26.0f;
        }
        if (!isDragon && !(renderEntity instanceof net.minecraft.world.entity.monster.cubemob.AbstractCubeMob) && bbHeight > 2.5f && widthFactor > 1.05f) {
            rawBaseScale = Math.min(rawBaseScale, 42.0f / Math.max(bbHeight, widthFactor));
        }
        float scaledEntityFloat = Mth.clamp(rawBaseScale, 6.5f, 49.0f) * effectiveScale;
        int renderShiftX = 0;
        int renderShiftY = 0;
        int extraBottomDrop;
        boolean isLargeFlyer = !isDragon && bbWidth >= 2.5f && bbHeight >= 2.5f;
        if (isDragon) {
            renderShiftX = Math.round(9.0f * effectiveScale);
            renderShiftY = Math.round(1.0f * effectiveScale);
            extraBottomDrop = Math.round(4.0f * effectiveScale);
        } else if (renderEntity instanceof net.minecraft.world.entity.monster.cubemob.AbstractCubeMob) {
            extraBottomDrop = Math.round(2.0f * effectiveScale);
        } else if (isLargeFlyer) {
            scaledEntityFloat *= 0.76f;
            extraBottomDrop = Math.round(12.0f * effectiveScale);
        } else if (bbHeight < 1.05f && widthFactor <= 1.15f) {
            extraBottomDrop = Math.round(2.0f * effectiveScale);
        } else {
            int rawDrop = Math.max(Math.round(3.0f * effectiveScale), Math.round((eyeHeight - 0.65f) * scaledEntityFloat * 1.18f));
            extraBottomDrop = Math.min(rawDrop, Math.round(36.0f * effectiveScale));
        }
        com.lockjinns.client.config.EntityPortraitConfig.PortraitOverride custom =
                com.lockjinns.client.config.EntityPortraitConfig.getOverrideByKey(resolvedKey);
        if (custom != null) {
            scaledEntityFloat *= custom.scale;
            renderShiftX += Math.round(custom.shiftX * effectiveScale);
            renderShiftY += Math.round(custom.shiftY * effectiveScale);
            extraBottomDrop += Math.round(custom.bottomDrop * effectiveScale);
        }
        int entityScale = Math.max(1, Math.round(scaledEntityFloat));
        int boxCenterY = (screenBoxY1 + screenBoxY2) / 2;
        float fixedLookX = ((screenBoxX1 + screenBoxX2) / 2.0f) - (10.0f * effectiveScale);
        float fixedLookY = (float) boxCenterY;
        if (custom != null) {
            fixedLookX += custom.lookX * effectiveScale;
            fixedLookY += custom.lookY * effectiveScale;
        }
        graphics.pose().pushMatrix();
        graphics.pose().identity();
        graphics.enableScissor(screenBoxX1, screenBoxY1, screenBoxX2, screenBoxY2);
        float savedBodyRot = renderEntity.yBodyRot;
        float savedBodyRotO = renderEntity.yBodyRotO;
        float savedYRot = renderEntity.getYRot();
        float savedYRotO = renderEntity.yRotO;
        float savedHeadRot = renderEntity.yHeadRot;
        float savedHeadRotO = renderEntity.yHeadRotO;
        float savedXRot = renderEntity.getXRot();
        float savedXRotO = renderEntity.xRotO;
        if (isDragon) {
            float dragonLookYaw = 5.0f + (custom != null ? custom.lookX : 0.0f);
            renderEntity.yBodyRot = dragonLookYaw;
            renderEntity.yBodyRotO = dragonLookYaw;
            renderEntity.setYRot(dragonLookYaw);
            renderEntity.yRotO = dragonLookYaw;
            renderEntity.yHeadRot = dragonLookYaw;
            renderEntity.yHeadRotO = dragonLookYaw;
            renderEntity.setXRot(0.0f);
            renderEntity.xRotO = 0.0f;
            fixedLookX = ((screenBoxX1 + screenBoxX2) / 2.0f) + (custom != null ? custom.lookX * effectiveScale : 0.0f);
            fixedLookY = screenBoxY1 - (65.0f * effectiveScale) + (custom != null ? custom.lookY * effectiveScale : 0.0f);
        }
        try {
            InventoryScreen.extractEntityInInventoryFollowsMouse(
                    graphics,
                    screenBoxX1 + (isDragon ? 0 : renderShiftX),
                    screenBoxY1 + renderShiftY,
                    screenBoxX2 + (isDragon ? (renderShiftX * 2) : renderShiftX),
                    screenBoxY2 + renderShiftY + extraBottomDrop,
                    entityScale,
                    (isDragon || isLargeFlyer) ? -1.2f : 0.0625f,
                    fixedLookX,
                    fixedLookY,
                    renderEntity
            );
        } finally {
            if (isDragon) {
                renderEntity.yBodyRot = savedBodyRot;
                renderEntity.yBodyRotO = savedBodyRotO;
                renderEntity.setYRot(savedYRot);
                renderEntity.yRotO = savedYRotO;
                renderEntity.yHeadRot = savedHeadRot;
                renderEntity.yHeadRotO = savedHeadRotO;
                renderEntity.setXRot(savedXRot);
                renderEntity.xRotO = savedXRotO;
            }
        }
        graphics.disableScissor();
        graphics.pose().popMatrix();
        if (living instanceof net.minecraft.world.entity.AgeableMob clientAgeable && clientAgeable.isBaby()) {
            Entity serverEnt = resolveServerEntityIfIntegrated(living);
            net.minecraft.world.entity.AgeableMob authAgeable = (serverEnt instanceof net.minecraft.world.entity.AgeableMob sa) ? sa : clientAgeable;
            if (isBabyGrowthPaused(authAgeable, living)) {
                ItemStack badge = getGoldenDandelionIcon();
                float badgePx = (float) Math.sqrt((size * size) / 8.0);
                float badgeScale = badgePx / 16.0f;
                int offset = Math.round(badgePx) + 1;
                graphics.pose().pushMatrix();
                graphics.pose().translate((float) (x + size - offset), (float) (y + size - offset));
                graphics.pose().scale(badgeScale, badgeScale);
                graphics.item(badge, 0, 0);
                graphics.pose().popMatrix();
            }
        }
    }
    private static final Map PORTRAIT_DUMMY_CACHE = new HashMap();
    private static ClientLevel lastDummyLevel = null;
    private static LivingEntity getStationaryPortraitDummy(LivingEntity source) {
        if (!(source.level() instanceof ClientLevel level)) {
            return source;
        }
        if (lastDummyLevel != level) {
            PORTRAIT_DUMMY_CACHE.clear();
            lastDummyLevel = level;
        }
        LivingEntity dummy = (LivingEntity) PORTRAIT_DUMMY_CACHE.get(source.getType());
        if (dummy == null) {
            try {
                Entity created = source.getType().create(level, net.minecraft.world.entity.EntitySpawnReason.LOAD);
                if (created instanceof LivingEntity le) {
                    le.setId(-1000 - PORTRAIT_DUMMY_CACHE.size());
                    if (le instanceof net.minecraft.world.entity.Mob mob) {
                        mob.setNoAi(true);
                    }
                    dummy = le;
                    PORTRAIT_DUMMY_CACHE.put(source.getType(), dummy);
                }
            } catch (Throwable ignored) {
            }
        }
        if (dummy == null) {
            return source;
        }
        int idleTicks = (int) (System.currentTimeMillis() / 50L);
        dummy.tickCount = idleTicks;
        if (dummy instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon dragon) {
            if (source instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon liveDragon) {
                dragon.oFlapTime = liveDragon.oFlapTime;
                dragon.flapTime = liveDragon.flapTime;
                dragon.tickCount = liveDragon.tickCount;
                try {
                    java.lang.reflect.Field growlField = net.minecraft.world.entity.boss.enderdragon.EnderDragon.class.getDeclaredField("growlTime");
                    growlField.setAccessible(true);
                    growlField.setInt(dragon, growlField.getInt(liveDragon));
                } catch (Throwable ignored) {
                }
            }
            com.lockjinns.client.config.EntityPortraitConfig.PortraitOverride dragonOverride =
                    com.lockjinns.client.config.EntityPortraitConfig.getOverride(dragon);
            float dragonYawDeg = 25.0f + (dragonOverride != null ? dragonOverride.lookX * 0.5f : 0.0f);
            float headLift = 0.12f + (dragonOverride != null ? dragonOverride.lookY * 0.01f : 0.0f);
            for (int i = 0; i < 64; i++) {
                dragon.flightHistory.record(i * headLift, dragonYawDeg);
            }
        }
        if (dummy instanceof net.minecraft.world.entity.AgeableMob dummyAge && source instanceof net.minecraft.world.entity.AgeableMob srcAge) {
            dummyAge.setBaby(srcAge.isBaby());
        }
        return dummy;
    }
    private static void renderEntityHeartsRow(
            GuiGraphicsExtractor graphics,
            int startX,
            int y,
            int totalHp,
            int maxHp,
            int absorption,
            int heartContainers,
            int fracW
    ) {
        int regularHp = Math.max(0, totalHp - absorption);
        int activeTier = Math.max(1, (int) Math.ceil(regularHp / 20.0));
        int tierHp = regularHp - (activeTier - 1) * 20;
        for (int i = 0; i < heartContainers; i++) {
            int hx = startX + i * 8;
            int heartStart = i * 2;
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_CONTAINER, hx, y, 9, 9);
            if (activeTier > 1) {
                drawTierHeart(graphics, hx, y, activeTier - 1, false);
            }
            if (heartStart + 1 < tierHp) {
                drawTierHeart(graphics, hx, y, activeTier, false);
            } else if (heartStart < tierHp) {
                drawTierHeart(graphics, hx, y, activeTier, true);
            }
            if (absorption > 0 && heartStart < absorption) {
                Identifier absSprite = (heartStart + 1 < absorption) ? HEART_ABSORBING_FULL : HEART_ABSORBING_HALF;
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, absSprite, hx, y, 9, 9);
            }
        }
        int cursorX = startX + heartContainers * 8 + 5;
        NumberRenderer.drawTinyFraction(
                graphics,
                cursorX + fracW,
                y + 2,
                totalHp,
                maxHp,
                0xFFFFFFFF
        );
        cursorX += fracW + 3;
        if (regularHp > 20) {
            NumberRenderer.drawMultiplier(graphics, cursorX, y, regularHp, false, 0xFFFFFFFF);
        }
    }
    private static void drawTierHeart(GuiGraphicsExtractor graphics, int x, int y, int tier, boolean half) {
        if (tier <= 1) {
            Identifier sprite = half ? HEART_HALF : HEART_FULL;
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, y, 9, 9);
            return;
        }
        int color = getHeartLayerColor(tier);
        Identifier tex = getOrCreateRecoloredHeart(tier, half, color);
        if (tex != null) {
            graphics.blit(RenderPipelines.GUI_TEXTURED, tex, x, y, 0, 0, 9, 9, 9, 9);
        } else {
            Identifier sprite = half ? HEART_HALF : HEART_FULL;
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, y, 9, 9);
        }
    }
    private static int getHeartLayerColor(int tier) {
        int idx = (tier - 2) % 6;
        if (idx == 0) return 0xFFFF8C1A;
        if (idx == 1) return 0xFFFFD60A;
        if (idx == 2) return 0xFF2ECC71;
        if (idx == 3) return 0xFF00D2FF;
        if (idx == 4) return 0xFFA855F7;
        return 0xFFFF3B9A;
    }
    private static Identifier getOrCreateRecoloredHeart(int tier, boolean half, int targetRgb) {
        String key = "tier_" + tier + "_" + (half ? "half" : "full");
        Identifier cached = (Identifier) RECOLORED_HEART_CACHE.get(key);
        if (cached != null) return cached;
        try {
            Minecraft mc = Minecraft.getInstance();
            Identifier sourcePng = half ? HEART_HALF_PNG : HEART_FULL_PNG;
            java.util.Optional resOpt = mc.getResourceManager().getResource(sourcePng);
            if (resOpt.isEmpty()) return null;
            net.minecraft.server.packs.resources.Resource res =
                    (net.minecraft.server.packs.resources.Resource) resOpt.get();
            com.mojang.blaze3d.platform.NativeImage img;
            try (java.io.InputStream in = res.open()) {
                img = com.mojang.blaze3d.platform.NativeImage.read(in);
            }
            float tr = ((targetRgb >>> 16) & 0xFF) / 255.0f;
            float tg = ((targetRgb >>> 8) & 0xFF) / 255.0f;
            float tb = (targetRgb & 0xFF) / 255.0f;
            for (int py = 0; py < img.getHeight(); py++) {
                for (int px = 0; px < img.getWidth(); px++) {
                    int argb = img.getPixel(px, py);
                    int a = (argb >>> 24) & 0xFF;
                    if (a == 0) continue;
                    int r = (argb >>> 16) & 0xFF;
                    int g = (argb >>> 8) & 0xFF;
                    int b = argb & 0xFF;
                    boolean isOutline = (r < 40 && g < 40 && b < 40);
                    boolean isShinePixel = (g > 140 && b > 140);
                    if (isShinePixel) {
                        img.setPixel(px, py, (a << 24) | 0x00FFFFFF);
                    } else if (!isOutline) {
                        float lum = Mth.clamp(r / 255.0f, 0.25f, 1.0f);
                        int nr = Mth.clamp(Math.round(tr * lum * 255.0f), 0, 255);
                        int ng = Mth.clamp(Math.round(tg * lum * 255.0f), 0, 255);
                        int nb = Mth.clamp(Math.round(tb * lum * 255.0f), 0, 255);
                        img.setPixel(px, py, (a << 24) | (nr << 16) | (ng << 8) | nb);
                    }
                }
            }
            Identifier dynId = Identifier.fromNamespaceAndPath("lock-hud", "dynamic/" + key);
            mc.getTextureManager().register(
                    dynId,
                    new net.minecraft.client.renderer.texture.DynamicTexture(() -> key, img)
            );
            RECOLORED_HEART_CACHE.put(key, dynId);
            return dynId;
        } catch (Exception e) {
            return null;
        }
    }
    private static void renderEntityHealthBar(
            GuiGraphicsExtractor graphics,
            LivingEntity living,
            int barX,
            int cursorY,
            int innerBarW,
            int barH,
            float hp,
            float maxHp,
            float absorption,
            int displayHp,
            int displayMaxHp,
            int fracW
    ) {
        long now = System.currentTimeMillis();
        int shakeX = 0;
        int shakeY = 0;
        float aggroBlend = 1.0f;
        if (aggroTransitionUntilMs > now && aggroTransitionDurationMs > 0L) {
            float remaining = (float) (aggroTransitionUntilMs - now) / (float) aggroTransitionDurationMs;
            aggroBlend = 1.0f - remaining;
            if (aggroShouldShake) {
                double phase = (aggroTransitionDurationMs - (aggroTransitionUntilMs - now)) * 0.065;
                shakeX = Math.round((float) Math.sin(phase) * 2.2f * remaining);
                shakeY = Math.round((float) Math.cos(phase * 1.4) * 1.1f * remaining);
            }
        }
        int drawBarX = barX + shakeX;
        int drawBarY = cursorY + shakeY;
        drawChamferedBarFrame(graphics, drawBarX, drawBarY, innerBarW, barH);
        float trailPct = Mth.clamp(trailingHealth / maxHp, 0.0f, 1.0f);
        float hpPct = Mth.clamp(hp / maxHp, 0.0f, 1.0f);
        int targetRgb = resolveHealthBarBaseRgb(living, hpPct);
        int baseRgb = (aggroBlend < 1.0f && HudConfig.INSTANCE.targetHostilityBarColors)
                ? lerpRgb(aggroFromRgb, targetRgb, aggroBlend)
                : targetRgb;
        int trackW = innerBarW - 2;
        int trailFillW = Math.round(trackW * trailPct);
        int hpFillW = Math.round(trackW * hpPct);
        if (trailFillW > hpFillW) {
            graphics.fill(drawBarX + 1, drawBarY + 1, drawBarX + 1 + trailFillW, drawBarY + barH - 1, 0xFFFFE082);
        }
        if (hpFillW > 0) {
            int fillLeft = drawBarX + 1;
            int fillRight = drawBarX + 1 + hpFillW;
            graphics.fill(fillLeft, drawBarY + 1, fillRight, drawBarY + barH - 1, 0xFF000000 | (baseRgb & 0xFFFFFF));
            graphics.fill(fillLeft, drawBarY + 1, fillRight, drawBarY + 3, shadeRgb(baseRgb, 1.28f));
            graphics.fill(fillLeft, drawBarY + barH - 3, fillRight, drawBarY + barH - 1, shadeRgb(baseRgb, 0.72f));
        }
        if (maxHp > 10.0f && maxHp <= 100.0f) {
            int segments = Mth.floor(maxHp / 10.0f);
            for (int s = 1; s < segments; s++) {
                int tickX = drawBarX + 1 + Math.round((s * 10.0f / maxHp) * trackW);
                if (tickX > drawBarX + 2 && tickX < drawBarX + innerBarW - 2) {
                    graphics.fill(tickX, drawBarY + 1, tickX + 1, drawBarY + 3, 0x55000000);
                    graphics.fill(tickX, drawBarY + barH - 3, tickX + 1, drawBarY + barH - 1, 0x55000000);
                }
            }
        }
        if (absorption > 0.0f) {
            float absPct = Mth.clamp(absorption / maxHp, 0.0f, 1.0f);
            int absW = Math.max(2, Math.round(trackW * absPct));
            graphics.fill(drawBarX + 1, drawBarY + barH - 2, drawBarX + 1 + absW, drawBarY + barH - 1, 0xFFFFD54F);
        }
        NumberRenderer.drawTinyFraction(
                graphics,
                drawBarX + (innerBarW + fracW) / 2,
                drawBarY + 2,
                displayHp,
                displayMaxHp,
                0xFFFFFFFF
        );
    }
    private static final Map<java.util.UUID, Long> CLIENT_CURING_START_MS = new HashMap<>();
    private static final Map<java.util.UUID, Long> CLIENT_BABY_SEEN_MS = new HashMap<>();
    private static Entity resolveServerEntityIfIntegrated(Entity clientEntity) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getSingleplayerServer() == null || clientEntity == null) {
            return null;
        }
        var serverLevel = mc.getSingleplayerServer().getLevel(clientEntity.level().dimension());
        if (serverLevel == null) {
            return null;
        }
        return serverLevel.getEntity(clientEntity.getUUID());
    }
    private static Component getAnimalStatusLine(LivingEntity living) {
        Entity serverEntity = resolveServerEntityIfIntegrated(living);
        LivingEntity authoritative = (serverEntity instanceof LivingEntity) ? (LivingEntity) serverEntity : living;
        if (living instanceof net.minecraft.world.entity.monster.zombie.ZombieVillager zv) {
            if (!zv.isConverting()) {
                CLIENT_CURING_START_MS.remove(living.getUUID());
                return null;
            }
            int remainingTicks = -1;
            if (authoritative instanceof net.minecraft.world.entity.monster.zombie.ZombieVillager serverZv) {
                try {
                    java.lang.reflect.Field f = net.minecraft.world.entity.monster.zombie.ZombieVillager.class.getDeclaredField("villagerConversionTime");
                    f.setAccessible(true);
                    remainingTicks = f.getInt(serverZv);
                } catch (Throwable ignored) {
                }
            }
            if (remainingTicks > 0) {
                return Component.literal("Curing: " + formatEffectTicks(remainingTicks))
                        .withStyle(ChatFormatting.GOLD);
            }
            long now = System.currentTimeMillis();
            long started = CLIENT_CURING_START_MS.computeIfAbsent(living.getUUID(), k -> now);
            int elapsedTicks = (int) ((now - started) / 50L);
            int estRemaining = Math.max(0, 4800 - elapsedTicks);
            return Component.literal("Curing: ~" + formatEffectTicks(estRemaining))
                    .withStyle(ChatFormatting.GOLD);
        }
        if (authoritative instanceof Animal animal) {
            if (animal.isInLove()) {
                int loveTicks = animal.getInLoveTime();
                String timer = loveTicks > 0 ? (" (" + formatEffectTicks(loveTicks) + ")") : "";
                return Component.literal("♥ In Love" + timer).withStyle(ChatFormatting.LIGHT_PURPLE);
            }
            int age = animal.getAge();
            if (age >= 20) {
                return Component.literal("Breeding Cooldown: " + formatEffectTicks(age))
                        .withStyle(ChatFormatting.GRAY);
            }
        }
        if (authoritative instanceof net.minecraft.world.entity.AgeableMob ageable) {
            if (ageable.isBaby() && isBabyGrowthPaused(ageable, living)) {
                CLIENT_BABY_SEEN_MS.remove(living.getUUID());
                return Component.literal("Baby Growth: Paused")
                        .withStyle(ChatFormatting.GOLD);
            }
            int age = ageable.getAge();
            if (age <= -20) {
                CLIENT_BABY_SEEN_MS.remove(living.getUUID());
                int pct = Mth.clamp(Math.round((1.0f + (age / 24000.0f)) * 100.0f), 0, 99);
                return Component.literal("Baby Growth: " + pct + "% (" + formatEffectTicks(-age) + ")")
                        .withStyle(ChatFormatting.AQUA);
            }
            if (ageable.isBaby()) {
                long now = System.currentTimeMillis();
                long seenAt = CLIENT_BABY_SEEN_MS.computeIfAbsent(living.getUUID(), k -> now);
                int elapsedTicks = (int) ((now - seenAt) / 50L);
                int estRemaining = Math.max(0, 24000 - elapsedTicks);
                int pct = Mth.clamp(Math.round((elapsedTicks / 24000.0f) * 100.0f), 0, 99);
                return Component.literal("Baby Growth: ~" + pct + "% (~" + formatEffectTicks(estRemaining) + ")")
                        .withStyle(ChatFormatting.AQUA);
            } else {
                CLIENT_BABY_SEEN_MS.remove(living.getUUID());
            }
        }
        return null;
    }
    private static boolean isBabyGrowthPaused(net.minecraft.world.entity.AgeableMob authoritative, LivingEntity clientEntity) {
        for (net.minecraft.world.entity.AgeableMob target : new net.minecraft.world.entity.AgeableMob[]{
                authoritative,
                (clientEntity instanceof net.minecraft.world.entity.AgeableMob c) ? c : null
        }) {
            if (target == null) continue;
            for (String methodName : new String[]{"isAgeLocked", "ageLocked", "isGrowthPaused"}) {
                try {
                    java.lang.reflect.Method m = net.minecraft.world.entity.AgeableMob.class.getMethod(methodName);
                    Object res = m.invoke(target);
                    if (res instanceof Boolean b && b) return true;
                } catch (Throwable ignored) {
                }
            }
            for (String fieldName : new String[]{"ageLocked", "forcedAge"}) {
                try {
                    java.lang.reflect.Field f = net.minecraft.world.entity.AgeableMob.class.getDeclaredField(fieldName);
                    f.setAccessible(true);
                    Object val = f.get(target);
                    if (val instanceof Boolean b && b) return true;
                } catch (Throwable ignored) {
                }
            }
        }
        return false;
    }
    private static ItemStack getGoldenDandelionIcon() {
        var opt = BuiltInRegistries.ITEM.getOptional(Identifier.withDefaultNamespace("golden_dandelion"));
        return opt.map(ItemStack::new).orElseGet(() -> new ItemStack(Items.DANDELION));
    }
    private static String formatEffectTicks(int ticks) {
        int totalSeconds = Math.max(0, ticks / 20);
        int minutes = totalSeconds / 60;
        int seconds = totalSeconds % 60;
        return String.format("%d:%02d", minutes, seconds);
    }
    // =========================================================================
// SHARED TOOLTIP & BAR RENDER HELPERS
// =========================================================================
    private static int morphWidth(int targetW) {
        long now = System.currentTimeMillis();
        float dt = (lastFrameMs == 0L) ? 0.016f : Mth.clamp((now - lastFrameMs) / 1000.0f, 0.001f, 0.1f);
        lastFrameMs = now;
        if (smoothedPanelW <= 1.0f) {
            smoothedPanelW = targetW;
        } else {
            float blend = 1.0f - (float) Math.exp(-22.0f * dt);
            smoothedPanelW = Mth.lerp(blend, smoothedPanelW, (float) targetW);
            if (Math.abs(targetW - smoothedPanelW) < 0.5f) {
                smoothedPanelW = targetW;
            }
        }
        return Math.round(smoothedPanelW);
    }
    private static int morphHeight(int targetH) {
        if (smoothedPanelH <= 1.0f) {
            smoothedPanelH = targetH;
        } else {
            float blend = 0.30f;
            smoothedPanelH = Mth.lerp(blend, smoothedPanelH, (float) targetH);
            if (Math.abs(targetH - smoothedPanelH) < 0.5f) {
                smoothedPanelH = targetH;
            }
        }
        return Math.round(smoothedPanelH);
    }
    public static int activeBossBarBottomY = 0;
    private static int resolveTargetInfoY(HudConfig cfg, int screenHeight, int panelHeight) {
        int baseY = HudLayoutManager.resolveStackedY(
                HudLayoutManager.Module.TARGET_INFO,
                cfg.targetInfoAnchor,
                screenHeight,
                panelHeight,
                cfg.targetInfoOffsetY
        );
        if (cfg.targetInfoAnchor == HudAnchor.TOP_CENTER && activeBossBarBottomY > 0) {
            return Math.max(baseY, activeBossBarBottomY + 4);
        }
        return baseY;
    }
    private static void drawCardBackground(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        graphics.fill(x + 2, y + height, x + width - 1, y + height + 1, 0x26050608);
        graphics.fill(x + width, y + 2, x + width + 1, y + height - 1, 0x26050608);
        graphics.fill(x + 1, y, x + width - 1, y + height, 0x55101218);
        graphics.fill(x, y + 1, x + width, y + height - 1, 0x55101218);
        int midY = y + height / 2;
        graphics.fill(x + 1, midY, x + width - 1, y + height - 1, 0x1005060A);
        int topEdge = 0x447C88A6;
        int bottomEdge = 0x333B4254;
        graphics.fill(x + 1, y, x + width - 1, y + 1, topEdge);
        graphics.fill(x + 1, y + height - 1, x + width - 1, y + height, bottomEdge);
        graphics.fill(x, y + 1, x + 1, y + height - 1, topEdge);
        graphics.fill(x + width - 1, y + 1, x + width, y + height - 1, bottomEdge);
    }
    private static void drawChamferedBarFrame(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        graphics.fill(x + 1, y, x + width - 1, y + height, 0xE6090A0E);
        graphics.fill(x, y + 1, x + width, y + height - 1, 0xE6090A0E);
        int border = 0x664A5268;
        graphics.fill(x + 1, y, x + width - 1, y + 1, border);
        graphics.fill(x + 1, y + height - 1, x + width - 1, y + height, border);
        graphics.fill(x, y + 1, x + 1, y + height - 1, border);
        graphics.fill(x + width - 1, y + 1, x + width, y + height - 1, border);
    }
    private static void drawPortraitFrame(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        graphics.fill(x + 1, y, x + width - 1, y + height, 0x6664728C);
        graphics.fill(x, y + 1, x + width, y + height - 1, 0x6664728C);
        graphics.fill(x + 1, y + 1, x + width - 1, y + height / 2, 0x26CBD5E1);
        int border = 0x99A3B3CC;
        graphics.fill(x + 1, y, x + width - 1, y + 1, border);
        graphics.fill(x + 1, y + height - 1, x + width - 1, y + height, border);
        graphics.fill(x, y + 1, x + 1, y + height - 1, border);
        graphics.fill(x + width - 1, y + 1, x + width, y + height - 1, border);
    }
    private static int getEntityHostility(LivingEntity living) {
        if (living instanceof net.minecraft.world.entity.TamableAnimal) {
            net.minecraft.world.entity.TamableAnimal tamable =
                    (net.minecraft.world.entity.TamableAnimal) living;
            if (tamable.isTame()) {
                return 0;
            }
        }
        boolean clientAggro = false;
        if (living instanceof net.minecraft.world.entity.Mob) {
            net.minecraft.world.entity.Mob mob = (net.minecraft.world.entity.Mob) living;
            if (mob.isAggressive() || mob.getTarget() != null) {
                clientAggro = true;
            }
        }
        if (living instanceof net.minecraft.world.entity.NeutralMob) {
            net.minecraft.world.entity.NeutralMob neutral =
                    (net.minecraft.world.entity.NeutralMob) living;
            if (neutral.isAngry() || clientAggro || living.hurtTime > 0) {
                return 2;
            }
            return 1;
        }
        if (living instanceof net.minecraft.world.entity.monster.Enemy
                || living.getType().getCategory() == net.minecraft.world.entity.MobCategory.MONSTER) {
            return 2;
        }
        return 0;
    }
    private static int resolveHealthBarBaseRgb(LivingEntity living, float hpPct) {
        HudConfig cfg = HudConfig.INSTANCE;
        if (!cfg.targetHostilityBarColors) {
            if (hpPct > 0.55f) return 0x3EC954;
            if (hpPct > 0.25f) return 0xF2B029;
            return 0xE03834;
        }
        int hostility = getEntityHostility(living);
        if (hostility == 0) return cfg.targetFriendlyBarColor;
        if (hostility == 1) return cfg.targetNeutralBarColor;
        return cfg.targetHostileBarColor;
    }
    private static int shadeRgb(int rgb, float factor) {
        int r = Mth.clamp(Math.round(((rgb >>> 16) & 0xFF) * factor), 0, 255);
        int g = Mth.clamp(Math.round(((rgb >>> 8) & 0xFF) * factor), 0, 255);
        int b = Mth.clamp(Math.round((rgb & 0xFF) * factor), 0, 255);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
    private static int lerpRgb(int fromRgb, int toRgb, float t) {
        int r1 = (fromRgb >>> 16) & 0xFF;
        int g1 = (fromRgb >>> 8) & 0xFF;
        int b1 = fromRgb & 0xFF;
        int r2 = (toRgb >>> 16) & 0xFF;
        int g2 = (toRgb >>> 8) & 0xFF;
        int b2 = toRgb & 0xFF;
        int r = Math.round(Mth.lerp(t, r1, r2));
        int g = Math.round(Mth.lerp(t, g1, g2));
        int b = Math.round(Mth.lerp(t, b1, b2));
        return (r << 16) | (g << 8) | b;
    }
    private static String formatNamespace(String namespace) {
        if (namespace == null || namespace.isEmpty()) {
            return "Minecraft";
        }
        String[] parts = namespace.split("[_-]");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            String p = parts[i];
            if (p.isEmpty()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(p.substring(0, 1).toUpperCase(Locale.ROOT)).append(p.substring(1));
        }
        return sb.toString();
    }
    private static class HarvestInfo {
        final List toolIcons;
        final Component label;
        HarvestInfo(List toolIcons, Component label) {
            this.toolIcons = toolIcons;
            this.label = label;
        }
    }
}