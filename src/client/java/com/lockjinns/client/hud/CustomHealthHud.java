package com.lockjinns.client.hud;

import com.lockjinns.client.config.HudConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Util;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

public class CustomHealthHud {
    private static final Identifier LAYER_FULL =
            Identifier.fromNamespaceAndPath("lock-hud", "hud/heart/layer_full");
    private static final Identifier LAYER_FULL_BLINKING =
            Identifier.fromNamespaceAndPath("lock-hud", "hud/heart/layer_full_blinking");
    private static final Identifier LAYER_HALF =
            Identifier.fromNamespaceAndPath("lock-hud", "hud/heart/layer_half");
    private static final Identifier LAYER_HALF_BLINKING =
            Identifier.fromNamespaceAndPath("lock-hud", "hud/heart/layer_half_blinking");
    private static final Identifier LAYER_HARDCORE_FULL =
            Identifier.fromNamespaceAndPath("lock-hud", "hud/heart/layer_hardcore_full");
    private static final Identifier LAYER_HARDCORE_FULL_BLINKING =
            Identifier.fromNamespaceAndPath("lock-hud", "hud/heart/layer_hardcore_full_blinking");
    private static final Identifier LAYER_HARDCORE_HALF =
            Identifier.fromNamespaceAndPath("lock-hud", "hud/heart/layer_hardcore_half");
    private static final Identifier LAYER_HARDCORE_HALF_BLINKING =
            Identifier.fromNamespaceAndPath("lock-hud", "hud/heart/layer_hardcore_half_blinking");

    private static final RandomSource RANDOM = RandomSource.create();
    private static int tickCount = 0;
    private static int lastHealth = 0;
    private static int displayHealth = 0;
    private static long lastHealthTime = 0L;
    private static long healthBlinkTime = 0L;

    public static void tick() {
        tickCount++;
    }

    public static void render(GuiGraphicsExtractor graphics) {
        HudConfig cfg = HudConfig.INSTANCE;
        if (!cfg.healthEnabled) return;

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || player.isCreative() || player.isSpectator()) return;

        int currentHealth = Mth.ceil(player.getHealth());
        boolean blink = healthBlinkTime > (long) tickCount && ((healthBlinkTime - (long) tickCount) / 3L) % 2L == 1L;
        long millis = Util.getMillis();

        if (currentHealth < lastHealth && player.isTemporarilyInvulnerable()) {
            lastHealthTime = millis;
            healthBlinkTime = tickCount + 20;
        } else if (currentHealth > lastHealth && player.isTemporarilyInvulnerable()) {
            lastHealthTime = millis;
            healthBlinkTime = tickCount + 10;
        }

        if (millis - lastHealthTime > 1000L) {
            displayHealth = currentHealth;
            lastHealthTime = millis;
        }

        lastHealth = currentHealth;
        int prevDisplayHealth = displayHealth;
        RANDOM.setSeed((long) tickCount * 312871L);

        float maxHealth = Math.max((float) player.getAttributeValue(Attributes.MAX_HEALTH), (float) Math.max(prevDisplayHealth, currentHealth));
        int currentAbsorption = cfg.healthAbsorptionHearts ? Mth.ceil(player.getAbsorptionAmount()) : 0;

        int heartOffsetByRegen = -1;
        if (player.hasEffect(MobEffects.REGENERATION)) {
            heartOffsetByRegen = tickCount % Mth.ceil(Math.min(20.0F, maxHealth) + 5.0F);
        }

        int leftX = graphics.guiWidth() / 2 - 91;
        int baseY = graphics.guiHeight() - 39 - HudBarState.getExtraBarLift();

        renderSingleRowHearts(graphics, player, leftX, baseY, heartOffsetByRegen, maxHealth, currentHealth, prevDisplayHealth, currentAbsorption, blink);

        int totalSingleRowHp = currentHealth + currentAbsorption;

        // 1. Keep multiplier badge ("2x", "3x") in its normal spot on the left of the hearts
        if (cfg.healthMultiplierBadge && totalSingleRowHp > 20) {
            NumberRenderer.drawMultiplier(graphics, leftX - 2, baseY, totalSingleRowHp, true, 0xFFFFFFFF);
        }

        // 2. Move only the tiny HP fraction ("36/20") directly above the hearts
        if (cfg.healthNumericText) {
            String numStr = String.valueOf(Math.max(0, totalSingleRowHp));
            String denStr = String.valueOf(Math.max(0, Mth.ceil(maxHealth)));
            int totalWidth = (numStr.length() + 1 + denStr.length()) * 4 - 1;

            NumberRenderer.drawTinyFraction(
                    graphics,
                    leftX + 1 + totalWidth,
                    baseY - 8,
                    totalSingleRowHp,
                    Mth.ceil(maxHealth),
                    0xFFFFFFFF
            );
        }
    }

    private static void renderSingleRowHearts(
            GuiGraphicsExtractor graphics,
            Player player,
            int posX,
            int posY,
            int heartOffsetByRegen,
            float maxHealth,
            int currentHealth,
            int prevDisplayHealth,
            int currentAbsorptionHealth,
            boolean blink
    ) {
        var level = Minecraft.getInstance().level;
        boolean hardcore = level != null && level.getLevelData().isHardcore();
        int totalContainers = Math.min(10, Mth.ceil((double) maxHealth / 2.0));
        HeartKind baseType = HeartKind.forPlayer(player);

        for (int i = 0; i < totalContainers; i++) {
            int x = posX + i * 8;
            int y = posY;

            if (currentHealth + currentAbsorptionHealth <= 4) {
                y += RANDOM.nextInt(2);
            }
            if (heartOffsetByRegen == i) {
                y -= 2;
            }

            blitHeart(HeartKind.CONTAINER, graphics, x, y, blink, false, hardcore, false);

            if (blink && prevDisplayHealth > 0) {
                drawTieredHeartSlot(graphics, baseType, x, y, i, prevDisplayHealth, true, hardcore);
            }

            if (currentHealth > 0) {
                drawTieredHeartSlot(graphics, baseType, x, y, i, currentHealth, false, hardcore);
            }

            if (currentAbsorptionHealth > 0) {
                int tierAbsorb = currentAbsorptionHealth % 20;
                if (tierAbsorb == 0) tierAbsorb = 20;
                int slotStart = i * 2;

                if (currentAbsorptionHealth > 20) {
                    blitHeart(HeartKind.ABSORBING, graphics, x, y, false, false, hardcore, false);
                }

                if (slotStart + 1 < tierAbsorb) {
                    blitHeart(HeartKind.ABSORBING, graphics, x, y, false, false, hardcore, false);
                } else if (slotStart < tierAbsorb) {
                    blitHeart(HeartKind.ABSORBING, graphics, x, y, false, true, hardcore, false);
                }
            }
        }
    }

    private static void drawTieredHeartSlot(
            GuiGraphicsExtractor graphics,
            HeartKind baseType,
            int x,
            int y,
            int slotIndex,
            int hpValue,
            boolean blinking,
            boolean hardcore
    ) {
        int slotStart = slotIndex * 2;
        if (hpValue <= 20) {
            if (slotStart + 1 < hpValue) {
                blitHeart(baseType, graphics, x, y, blinking, false, hardcore, false);
            } else if (slotStart < hpValue) {
                blitHeart(baseType, graphics, x, y, blinking, true, hardcore, false);
            }
        } else {
            blitHeart(baseType, graphics, x, y, blinking, false, hardcore, false);

            int overflow = hpValue % 20;
            if (overflow == 0) overflow = 20;

            if (slotStart + 1 < overflow) {
                blitHeart(baseType, graphics, x, y, blinking, false, hardcore, true);
            } else if (slotStart < overflow) {
                blitHeart(baseType, graphics, x, y, blinking, true, hardcore, true);
            }
        }
    }

    private static final java.util.Map<String, Identifier> EFFECT_HEART_CACHE = new java.util.HashMap<>();

    private static void blitHeart(
            HeartKind heartType,
            GuiGraphicsExtractor graphics,
            int posX,
            int posY,
            boolean blinking,
            boolean halfHeart,
            boolean hardcore,
            boolean secondLayer
    ) {
        if ((heartType == HeartKind.POISONED || heartType == HeartKind.WITHERED) && secondLayer) {
            Identifier baseSprite = getLayerSprite(hardcore, halfHeart, blinking);
            int effectRgb = (heartType == HeartKind.POISONED) ? 0xFF6B851D : 0xFF474242;
            int shineRgb = (heartType == HeartKind.POISONED) ? 0x00FFFFFF : 0x00A8A3A3;
            Identifier recolored = getOrCreateRecoloredHeart(baseSprite, effectRgb, shineRgb);
            if (recolored != null) {
                graphics.blit(RenderPipelines.GUI_TEXTURED, recolored, posX, posY, 0, 0, 9, 9, 9, 9, 0xFFFFFFFF);
                return;
            }
        }

        Identifier sprite;
        if (secondLayer && heartType == HeartKind.NORMAL) {
            sprite = getLayerSprite(hardcore, halfHeart, blinking);
        } else {
            sprite = heartType.getSprite(hardcore, halfHeart, blinking);
        }
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, posX, posY, 9, 9);
    }

    public static Identifier getOrCreateRecoloredHeart(boolean half, int targetRgb) {
        Identifier spriteId = half ? LAYER_HALF : LAYER_FULL;
        return getOrCreateRecoloredHeart(spriteId, targetRgb, 0x00FFFFFF);
    }

    public static Identifier getOrCreateRecoloredHeart(Identifier spriteId, int targetRgb, int shineRgb) {
        String key = "hud_effect_" + spriteId.getNamespace() + "_" + spriteId.getPath().replace('/', '_')
                + "_" + Integer.toHexString(targetRgb & 0xFFFFFF)
                + "_" + Integer.toHexString(shineRgb & 0xFFFFFF);
        Identifier existing = EFFECT_HEART_CACHE.get(key);
        if (existing != null) return existing;
        try {
            Minecraft mc = Minecraft.getInstance();
            Identifier sourcePng = Identifier.fromNamespaceAndPath(
                    spriteId.getNamespace(),
                    "textures/gui/sprites/" + spriteId.getPath() + ".png"
            );
            var resOpt = mc.getResourceManager().getResource(sourcePng);
            if (resOpt.isEmpty()) return null;
            com.mojang.blaze3d.platform.NativeImage img;
            try (java.io.InputStream in = resOpt.get().open()) {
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
                        img.setPixel(px, py, (a << 24) | (shineRgb & 0xFFFFFF));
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
            EFFECT_HEART_CACHE.put(key, dynId);
            return dynId;
        } catch (Exception e) {
            return null;
        }
    }

    private static Identifier getLayerSprite(boolean hardcore, boolean halfHeart, boolean blinking) {
        if (hardcore) {
            if (halfHeart) {
                return blinking ? LAYER_HARDCORE_HALF_BLINKING : LAYER_HARDCORE_HALF;
            }
            return blinking ? LAYER_HARDCORE_FULL_BLINKING : LAYER_HARDCORE_FULL;
        }
        if (halfHeart) {
            return blinking ? LAYER_HALF_BLINKING : LAYER_HALF;
        }
        return blinking ? LAYER_FULL_BLINKING : LAYER_FULL;
    }

    private enum HeartKind {
        CONTAINER("container", false),
        NORMAL("full", "half"),
        POISONED("poisoned_full", "poisoned_half"),
        WITHERED("withered_full", "withered_half"),
        ABSORBING("absorbing_full", "absorbing_half"),
        FROZEN("frozen_full", "frozen_half");

        private final String fullName;
        private final String halfName;
        private final boolean hasHalf;

        HeartKind(String singleName, boolean hasHalf) {
            this.fullName = singleName;
            this.halfName = singleName;
            this.hasHalf = hasHalf;
        }

        HeartKind(String fullName, String halfName) {
            this.fullName = fullName;
            this.halfName = halfName;
            this.hasHalf = true;
        }
        public static HeartKind forPlayer(Player player) {
            if (player.hasEffect(MobEffects.WITHER)) return WITHERED;
            if (player.hasEffect(MobEffects.POISON)) return POISONED;
            if (player.isFullyFrozen()) return FROZEN;
            return NORMAL;
        }
        public Identifier getSprite(boolean hardcore, boolean halfHeart, boolean blinking) {
            String base = (halfHeart && this.hasHalf) ? this.halfName : this.fullName;
            String hcPrefix = (hardcore && this != CONTAINER) ? "hardcore_" : "";
            String blinkSuffix = blinking ? "_blinking" : "";
            String path = "hud/heart/" + hcPrefix + base + blinkSuffix;
            boolean hasCustomSprite = !blinking && (
                    (!halfHeart && this != CONTAINER)
                    || (halfHeart && (this == ABSORBING || this == POISONED || this == WITHERED || this == FROZEN))
            );
            if (hasCustomSprite) {
                return Identifier.fromNamespaceAndPath("lock-hud", path);
            }
            return Identifier.withDefaultNamespace(path);
        }
    }
}