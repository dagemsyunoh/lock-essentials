package com.lockjinns.core.render;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.block.Block;

import java.io.InputStream;
import java.util.*;

public class RenderUtils {
    private static final Identifier LAYER_FULL =
            Identifier.fromNamespaceAndPath("lock-core", "hud/heart/layer_full");
    private static final Identifier LAYER_HALF =
            Identifier.fromNamespaceAndPath("lock-core", "hud/heart/layer_half");

    private static final Map<String, Identifier> EFFECT_HEART_CACHE = new HashMap<>();
    private static final Map<String, String> RESOLVED_MATERIAL_CACHE = new HashMap<>();

    public static void drawChamferedBorder(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int topLeftEdge, int bottomRightEdge) {
        graphics.fill(x + 1, y, x + width - 1, y + 1, topLeftEdge);
        graphics.fill(x + 1, y + height - 1, x + width - 1, y + height, bottomRightEdge);
        graphics.fill(x, y + 1, x + 1, y + height - 1, topLeftEdge);
        graphics.fill(x + width - 1, y + 1, x + width, y + height - 1, bottomRightEdge);
    }

    public static void drawChamferedBox(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int fillColor, int topLeftEdge, int bottomRightEdge) {
        graphics.fill(x + 1, y, x + width - 1, y + height, fillColor);
        graphics.fill(x, y + 1, x + width, y + height - 1, fillColor);
        drawChamferedBorder(graphics, x, y, width, height, topLeftEdge, bottomRightEdge);
    }

    public static void drawCardBackground(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        graphics.fill(x + 2, y + height, x + width - 1, y + height + 1, 0x26050608);
        graphics.fill(x + width, y + 2, x + width + 1, y + height - 1, 0x26050608);
        drawChamferedBox(graphics, x, y, width, height, 0x55101218, 0x447C88A6, 0x333B4254);
        graphics.fill(x + 1, y + height / 2, x + width - 1, y + height - 1, 0x1005060A);
    }

    public static void drawChamferedBarFrame(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        drawChamferedBox(graphics, x, y, width, height, 0xE6090A0E, 0x664A5268, 0x664A5268);
    }

    public static void drawBarDividers(GuiGraphicsExtractor graphics, int barX, int barY, int trackW, int barH, int dividerPercent) {
        int divPct = Mth.clamp(dividerPercent, 5, 100);
        if (divPct >= 100) return;
        for (int pct = divPct; pct < 100; pct += divPct) {
            float tickXf = barX + 1 + (trackW * (pct / 100.0f));
            graphics.pose().pushMatrix();
            graphics.pose().translate(tickXf, (float) barY);
            graphics.fill(0, 1, 1, 3, 0x55000000);
            graphics.fill(0, barH - 3, 1, barH - 1, 0x55000000);
            graphics.pose().popMatrix();
        }
    }

    public static int shadeRgb(int rgb, float factor) {
        int r = Mth.clamp(Math.round(((rgb >>> 16) & 0xFF) * factor), 0, 255);
        int g = Mth.clamp(Math.round(((rgb >>> 8) & 0xFF) * factor), 0, 255);
        int b = Mth.clamp(Math.round((rgb & 0xFF) * factor), 0, 255);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    public static int lerpRgb(int fromRgb, int toRgb, float t) {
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

    public static int getEntityHostility(LivingEntity living) {
        if (living instanceof TamableAnimal tamable && tamable.isTame()) {
            return 0;
        }
        var player = Minecraft.getInstance().player;
        if (living instanceof net.minecraft.world.entity.animal.golem.IronGolem golem && golem.isPlayerCreated()) {
            return 1;
        }
        if (living instanceof NeutralMob neutral) {
            if (isNeutralMobAngryAtPlayer(living, neutral, player)) {
                return 2;
            }
            return 1;
        }
        if (living instanceof Enemy || living.getType().getCategory() == MobCategory.MONSTER) {
            return 2;
        }
        return 0;
    }

    @SuppressWarnings("resource")
    private static boolean isNeutralMobAngryAtPlayer(LivingEntity living, NeutralMob neutral, net.minecraft.client.player.LocalPlayer player) {
        if (player == null) {
            return false;
        }
        if (living instanceof Mob mob && mob.getTarget() == player) {
            return true;
        }
        if (living.getLastHurtByMob() == player) {
            return true;
        }
        var persistentTarget = neutral.getPersistentAngerTarget();
        if (persistentTarget != null && persistentTarget.getUUID().equals(player.getUUID())) {
            return true;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.getSingleplayerServer() != null) {
            var serverLevel = mc.getSingleplayerServer().getLevel(living.level().dimension());
            if (serverLevel != null && serverLevel.getEntity(living.getUUID()) instanceof NeutralMob serverNeutral) {
                var serverTarget = serverNeutral.getPersistentAngerTarget();
                if (serverTarget != null && serverTarget.getUUID().equals(player.getUUID())) {
                    return true;
                }
                return serverNeutral instanceof Mob serverMob
                        && serverMob.getTarget() != null
                        && serverMob.getTarget().getUUID().equals(player.getUUID());
            }
        }
        return false;
    }

    public static int getHeartLayerColor(int tier) {
        int idx = (tier - 2) % 6;
        if (idx == 0) return 0xFFFF8C1A;
        if (idx == 1) return 0xFFFFD60A;
        if (idx == 2) return 0xFF2ECC71;
        if (idx == 3) return 0xFF00D2FF;
        if (idx == 4) return 0xFFA855F7;
        return 0xFFFF3B9A;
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
            NativeImage img;
            try (InputStream in = resOpt.get().open()) {
                img = NativeImage.read(in);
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
            Identifier dynId = Identifier.fromNamespaceAndPath("lock-core", "dynamic/" + key);
            mc.getTextureManager().register(
                    dynId,
                    new DynamicTexture(() -> key, img)
            );
            EFFECT_HEART_CACHE.put(key, dynId);
            return dynId;
        } catch (Exception e) {
            return null;
        }
    }

    public static Identifier getDominantArmorTexture(LivingEntity entity) {
        if (entity == null) {
            return getArmorTexture("iron", "full");
        }
        String bestMat = "iron";
        int bestArmor = -1;

        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.HEAD, EquipmentSlot.FEET, EquipmentSlot.BODY}) {
            ItemStack stack = entity.getItemBySlot(slot);
            if (!stack.isEmpty()) {
                int val = getSlotArmor(stack, slot);
                if (val >= bestArmor) {
                    bestArmor = val;
                    bestMat = resolveArmorMaterialName(stack);
                }
            }
        }
        return getArmorTexture(bestMat, "full");
    }

    public static int getSlotArmor(ItemStack stack, EquipmentSlot slot) {
        if (stack.isEmpty()) return 0;
        com.google.common.util.concurrent.AtomicDouble armor = new com.google.common.util.concurrent.AtomicDouble(0.0);
        stack.forEachModifier(slot, (attribute, modifier) -> {
            if (attribute.equals(Attributes.ARMOR)) {
                armor.addAndGet(modifier.amount());
            }
        });
        if (armor.get() <= 0.0) {
            ItemAttributeModifiers mods = stack.getItem().components().get(DataComponents.ATTRIBUTE_MODIFIERS);
            if (mods != null) {
                for (ItemAttributeModifiers.Entry entry : mods.modifiers()) {
                    if (entry.attribute().equals(Attributes.ARMOR) && entry.slot().test(slot)) {
                        armor.addAndGet(entry.modifier().amount());
                    }
                }
            }
        }
        return (int) Math.round(armor.get());
    }

    public static String resolveArmorMaterialName(ItemStack stack) {
        if (stack.isEmpty()) return "iron";
        Identifier itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        String assetStr = (equippable != null && equippable.assetId().isPresent())
                ? equippable.assetId().get().toString()
                : "";
        String cacheKey = itemId + "|" + assetStr;
        String cached = RESOLVED_MATERIAL_CACHE.get(cacheKey);
        if (cached != null) return cached;
        Set<String> candidates = new LinkedHashSet<>();
        if (!assetStr.isEmpty()) {
            String cleanAsset = assetStr.replace("[", " ").replace("]", " ").trim();
            String[] parts = cleanAsset.split("[:/\\s]+");
            for (String part : parts) {
                String token = part.trim();
                if (!token.isEmpty() && !token.equals("minecraft") && !token.equals("resourcekey")) {
                    addNormalizedCandidates(candidates, token);
                }
            }
        }
        addNormalizedCandidates(candidates, itemId.getPath());
        var resourceManager = Minecraft.getInstance().getResourceManager();
        for (String candidate : candidates) {
            Identifier testId = Identifier.fromNamespaceAndPath(
                    "lock-core",
                    "textures/gui/sprites/hud/armor/" + candidate + "_armor_full.png"
            );
            if (resourceManager.getResource(testId).isPresent()) {
                RESOLVED_MATERIAL_CACHE.put(cacheKey, candidate);
                return candidate;
            }
        }
        RESOLVED_MATERIAL_CACHE.put(cacheKey, "iron");
        return "iron";
    }

    public static Identifier getArmorTexture(String material, String shapeName) {
        String safeMat = (material == null || material.isEmpty()) ? "iron" : material;
        return Identifier.fromNamespaceAndPath(
                "lock-core",
                "hud/armor/" + safeMat + "_armor_" + shapeName
        );
    }

    private static void addNormalizedCandidates(Set<String> out, String rawPath) {
        if (rawPath == null || rawPath.isEmpty()) return;
        String s = rawPath.toLowerCase(Locale.ROOT).trim();
        if (s.isEmpty()) return;
        out.add(s);
        String stripped = s.replaceAll("_(horse_armor|wolf_armor|helmet|chestplate|leggings|boots|cap|tunic|pants|shoes|crown|hood|robe|greaves|cuirass|plate|mail|armor|armour)$", "");
        if (!stripped.isEmpty()) {
            out.add(stripped);
            int lastUnderscore = stripped.lastIndexOf("_");
            if (lastUnderscore > 0 && lastUnderscore + 1 < stripped.length()) {
                out.add(stripped.substring(lastUnderscore + 1));
                out.add(stripped.substring(0, lastUnderscore));
            }
        }
        if (s.contains("golden")) out.add("gold");
        if (s.contains("wooden")) out.add("wood");
        if (s.contains("turtle")) out.add("turtle_scute");
    }

    public static String resolveCleanBlockName(Block block, ItemStack iconStack) {
        Identifier blockId = BuiltInRegistries.BLOCK.getKey(block);
        String name = block.getName().getString();
        String rawKey = block.getDescriptionId();
        if (isUntranslatedKey(name, rawKey)) {
            if (!iconStack.isEmpty()) {
                name = iconStack.getHoverName().getString();
            }
            if (isUntranslatedKey(name, rawKey)) {
                return toTitleCase(blockId.getPath());
            }
        }
        return name;
    }

    public static String resolveCleanItemName(ItemStack stack) {
        if (stack.isEmpty()) {
            return "";
        }
        Identifier itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        String name = stack.getHoverName().getString();
        String rawKey = stack.getItem().getDescriptionId();
        if (isUntranslatedKey(name, rawKey)) {
            return toTitleCase(itemId.getPath());
        }
        return name;
    }

    public static String resolveCleanEntityName(Entity entity) {
        Identifier entityId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        String name = entity.getDisplayName().getString();
        String rawKey = entity.getType().getDescriptionId();
        if (isUntranslatedKey(name, rawKey)) {
            return toTitleCase(entityId.getPath());
        }
        return name;
    }

    public static boolean isUntranslatedKey(String name, String rawKey) {
        return name == null
                || name.isEmpty()
                || name.equals(rawKey)
                || name.startsWith("block.")
                || name.startsWith("item.")
                || name.startsWith("entity.")
                || name.startsWith("effect.")
                || name.startsWith("enchantment.")
                || name.startsWith("potion.")
                || name.startsWith("attribute.");
    }

    public static net.minecraft.network.chat.Component sanitizeTooltipLine(net.minecraft.network.chat.Component line) {
        if (line == null) return net.minecraft.network.chat.Component.empty();
        String text = line.getString();
        if (text.isEmpty()) return line;

        String cleaned = sanitizeRawKeysInText(text);
        if (!cleaned.equals(text)) {
            return net.minecraft.network.chat.Component.literal(cleaned).withStyle(line.getStyle());
        }
        return line;
    }

    private static String sanitizeRawKeysInText(String text) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("\\b(?:block|item|entity|effect|enchantment|potion|attribute)\\.[a-z0-9_.-]+\\.([a-z0-9_]+)\\b")
                .matcher(text);
        if (!m.find()) {
            return text;
        }
        StringBuilder sb = new StringBuilder();
        do {
            String rawPath = m.group(1);
            m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(toTitleCase(rawPath)));
        } while (m.find());
        m.appendTail(sb);
        return sb.toString();
    }

    public static String toTitleCase(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        String[] parts = input.split("[_-]");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) {
                sb.append(part.substring(1).toLowerCase(Locale.ROOT));
            }
        }
        return sb.toString();
    }

}