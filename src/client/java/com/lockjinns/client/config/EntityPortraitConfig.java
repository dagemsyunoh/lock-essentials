package com.lockjinns.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.cubemob.AbstractCubeMob;

import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

@SuppressWarnings({"rawtypes", "unchecked"})
public class EntityPortraitConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = FabricLoader.getInstance()
            .getConfigDir()
            .resolve("lock-hud-portraits.json");
    private static final Path GROUPS_PATH = FabricLoader.getInstance()
            .getConfigDir()
            .resolve("lock-hud-portrait-groups.json");

    public static class PortraitOverride {
        public float scale = 1.0f;
        public float shiftX = 0.0f;
        public float shiftY = 0.0f;
        public float bottomDrop = 0.0f;
        public float lookX = 0.0f;
        public float lookY = 0.0f;

        public PortraitOverride() {}

        public PortraitOverride(float scale, float shiftX, float shiftY, float bottomDrop, float lookX, float lookY) {
            this.scale = scale;
            this.shiftX = shiftX;
            this.shiftY = shiftY;
            this.bottomDrop = bottomDrop;
            this.lookX = lookX;
            this.lookY = lookY;
        }

        public PortraitOverride copy() {
            return new PortraitOverride(scale, shiftX, shiftY, bottomDrop, lookX, lookY);
        }

        public boolean isGeneralDefault() {
            return Math.abs(scale - 1.0f) < 0.001f
                    && Math.abs(shiftX) < 0.001f
                    && Math.abs(shiftY) < 0.001f
                    && Math.abs(bottomDrop) < 0.001f
                    && Math.abs(lookX) < 0.001f
                    && Math.abs(lookY) < 0.001f;
        }

        public String signature() {
            return String.format(Locale.ROOT, "%.3f|%.2f|%.2f|%.2f|%.1f|%.1f",
                    scale, shiftX, shiftY, bottomDrop, lookX, lookY);
        }
    }

    public static class CustomCategory {
        public String name;
        public List<String> keys = new ArrayList<>();

        public CustomCategory() {}

        public CustomCategory(String name, List<String> keys) {
            this.name = name;
            this.keys = new ArrayList<>(keys);
        }
    }

    private static final Map<String, PortraitOverride> DEFAULTS = createDefaults();
    private static Map<String, PortraitOverride> overrides = new LinkedHashMap<>();
    private static List<CustomCategory> categories = new ArrayList<>();

    static {
        load();
    }

    public static String getKey(Identifier entityId, boolean isBaby) {
        return entityId.toString() + (isBaby ? ":baby" : "");
    }

    public static String getKey(LivingEntity entity) {
        Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        boolean isBaby = entity.isBaby();
        if (!isBaby && entity instanceof AbstractCubeMob) {
            isBaby = ((AbstractCubeMob) entity).getSize() == 1;
        }
        return getKey(id, isBaby);
    }

    public static PortraitOverride getOverride(LivingEntity entity) {
        return overrides.get(getKey(entity));
    }

    public static PortraitOverride getOverrideByKey(String key) {
        return overrides.get(key);
    }

    public static PortraitOverride getDefault(String key) {
        PortraitOverride def = DEFAULTS.get(key);
        return def != null ? def.copy() : new PortraitOverride();
    }

    public static PortraitOverride getOrCreate(String key) {
        PortraitOverride existing = overrides.get(key);
        if (existing == null) {
            existing = getDefault(key);
            overrides.put(key, existing);
        }
        return existing;
    }

    /**
     * Individual mob save: writes the override AND automatically removes this mob key
     * from any category it belonged to.
     */
    public static void setOverride(String key, PortraitOverride value) {
        overrides.put(key, value);
        if (removeKeyFromAllCategoriesInternal(key)) {
            saveGroups();
        }
        save();
    }

    /**
     * Group save: applies the override to all provided keys WITHOUT removing them from their category.
     */
    public static void setGroupOverride(List<String> keys, PortraitOverride value) {
        for (int i = 0; i < keys.size(); i++) {
            overrides.put(keys.get(i), value.copy());
        }
        save();
    }

    public static void removeOverride(String key) {
        PortraitOverride def = DEFAULTS.get(key);
        if (def != null) {
            overrides.put(key, def.copy());
        } else {
            overrides.remove(key);
        }
        save();
    }

    // =========================================================================
    // CATEGORY MANAGEMENT (AUTO-GROUPED BY IDENTICAL PRESET + CUSTOM USER GROUPS)
    // =========================================================================

    public static List<CustomCategory> getCategories() {
        return categories;
    }

    public static CustomCategory findCategoryForKey(String key) {
        for (int i = 0; i < categories.size(); i++) {
            CustomCategory cat = categories.get(i);
            if (cat.keys.contains(key)) {
                return cat;
            }
        }
        return null;
    }

    public static void saveCategory(String name, List memberKeys) {
        String cleanName = (name == null || name.trim().isEmpty()) ? "Custom Group" : name.trim();
        CustomCategory existing = null;
        for (int i = 0; i < categories.size(); i++) {
            if (Objects.equals(categories.get(i).name, cleanName)) {
                existing = categories.get(i);
                break;
            }
        }

        // Determine the category's current baseline values from its first existing member (or first selected member)
        PortraitOverride categoryTemplate = null;
        if (existing != null && existing.keys != null && !existing.keys.isEmpty()) {
            categoryTemplate = getOrCreate((String) existing.keys.get(0)).copy();
        } else if (memberKeys != null && !memberKeys.isEmpty()) {
            categoryTemplate = getOrCreate((String) memberKeys.get(0)).copy();
        }

        List uniqueKeys = new ArrayList(new LinkedHashSet(memberKeys));
        if (existing != null) {
            existing.keys = uniqueKeys;
        } else {
            categories.add(new CustomCategory(cleanName, uniqueKeys));
        }

        // Sync all members in this category to the category's values
        if (categoryTemplate != null && !uniqueKeys.isEmpty()) {
            setGroupOverride(uniqueKeys, categoryTemplate);
        }

        cleanupEmptyCategories();
        saveGroups();
    }

    public static void deleteCategory(String name) {
        categories.removeIf(c -> Objects.equals(c.name, name));
        saveGroups();
    }

    private static boolean removeKeyFromAllCategoriesInternal(String key) {
        boolean modified = false;
        for (int i = 0; i < categories.size(); i++) {
            CustomCategory cat = categories.get(i);
            if (cat.keys.remove(key)) {
                modified = true;
            }
        }
        if (modified) {
            cleanupEmptyCategories();
        }
        return modified;
    }

    private static void cleanupEmptyCategories() {
        categories.removeIf(c -> c.keys == null || c.keys.isEmpty());
    }

    public static void load() {
        if (Files.exists(CONFIG_PATH)) {
            try (Reader reader = Files.newBufferedReader(CONFIG_PATH)) {
                Type type = TypeToken.getParameterized(LinkedHashMap.class, String.class, PortraitOverride.class).getType();
                Map<String, PortraitOverride> loaded = GSON.fromJson(reader, type);
                if (loaded != null) {
                    overrides = loaded;
                    boolean changed = false;
                    for (Map.Entry<String, PortraitOverride> entry : DEFAULTS.entrySet()) {
                        if (!overrides.containsKey(entry.getKey())) {
                            overrides.put(entry.getKey(), entry.getValue().copy());
                            changed = true;
                        }
                    }
                    if (changed) {
                        save();
                    }
                    loadGroups();
                    return;
                }
            } catch (Exception ignored) {
            }
        }
        seedDefaults();
        save();
        loadGroups();
    }

    private static void loadGroups() {
        if (Files.exists(GROUPS_PATH)) {
            try (Reader reader = Files.newBufferedReader(GROUPS_PATH)) {
                Type type = TypeToken.getParameterized(ArrayList.class, CustomCategory.class).getType();
                List<CustomCategory> loaded = GSON.fromJson(reader, type);
                if (loaded != null) {
                    categories = loaded;
                    cleanupEmptyCategories();
                    return;
                }
            } catch (Exception ignored) {
            }
        }
        seedAutoGroupedCategories();
        saveGroups();
    }

    public static void saveGroups() {
        try {
            Files.createDirectories(GROUPS_PATH.getParent());
            try (Writer writer = Files.newBufferedWriter(GROUPS_PATH)) {
                GSON.toJson(categories, writer);
            }
        } catch (Exception ignored) {
        }
    }

    /**
     * Automatically groups mobs that share the exact same non-default preset values.
     */
    public static void seedAutoGroupedCategories() {
        categories.clear();
        categories.add(new CustomCategory("Cow & Sheep", List.of(
                "minecraft:cow", "minecraft:sheep", "minecraft:mooshroom", "minecraft:mule"
        )));
        categories.add(new CustomCategory("Baby Zombie Variants", List.of(
                "minecraft:drowned:baby", "minecraft:husk:baby", "minecraft:zombie:baby"
        )));
        categories.add(new CustomCategory("Baby Sniffer/Hoglin Variants", List.of(
                "minecraft:sniffer:baby", "minecraft:zoglin:baby", "minecraft:hoglin:baby"
        )));
        categories.add(new CustomCategory("Squid Variants", List.of(
                "minecraft:glow_squid", "minecraft:squid"
        )));
        categories.add(new CustomCategory("Baby Villager/Piglin Variants", List.of(
                "minecraft:piglin:baby", "minecraft:villager:baby", "minecraft:zombie_villager:baby", "minecraft:zombified_piglin:baby"
        )));
        categories.add(new CustomCategory("Camel Variants", List.of(
                "minecraft:camel", "minecraft:camel_husk"
        )));
        categories.add(new CustomCategory("Baby Cow Variants", List.of(
                "minecraft:cow:baby", "minecraft:mooshroom:baby"
        )));
        categories.add(new CustomCategory("Nautilus Variants", List.of(
                "minecraft:nautilus", "minecraft:zombie_nautilus"
        )));
        categories.add(new CustomCategory("Baby Horse Variants", List.of(
                "minecraft:horse:baby", "minecraft:zombie_horse:baby"
        )));
        categories.add(new CustomCategory("Baby Llama Variants", List.of(
                "minecraft:llama:baby", "minecraft:trader_llama:baby"
        )));
        categories.add(new CustomCategory("Slime Variants", List.of(
                "minecraft:magma_cube", "minecraft:slime"
        )));
        categories.add(new CustomCategory("Baby Slime Variants", List.of(
                "minecraft:magma_cube:baby", "minecraft:slime:baby"
        )));
        categories.add(new CustomCategory("Horse Variants", List.of(
                "minecraft:horse", "minecraft:zombie_horse"
        )));
        categories.add(new CustomCategory("Bear Variants", List.of(
                "minecraft:panda:baby", "minecraft:polar_bear:baby"
        )));
        categories.add(new CustomCategory("Piglin Variants", List.of(
                "minecraft:piglin", "minecraft:piglin_brute", "minecraft:zombified_piglin"
        )));
        categories.add(new CustomCategory("Llama Variants", List.of(
                "minecraft:llama", "minecraft:trader_llama"
        )));
        categories.add(new CustomCategory("Big 4-Legged Mobs", List.of(
                "minecraft:panda", "minecraft:polar_bear", "minecraft:ravager", "minecraft:sniffer", "minecraft:zombie_nautilus:baby"
        )));
    }
    public static String formatKeyDisplayName(String key) {
        boolean isBaby = key.endsWith(":baby");
        String raw = isBaby ? key.substring(0, key.length() - 5) : key;
        int colon = raw.indexOf(':');
        String path = (colon >= 0) ? raw.substring(colon + 1) : raw;
        String[] parts = path.split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(p.substring(0, 1).toUpperCase(Locale.ROOT)).append(p.substring(1));
        }
        return isBaby ? ("Baby " + sb) : sb.toString();
    }
    public static void save() {
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            try (Writer writer = Files.newBufferedWriter(CONFIG_PATH)) {
                GSON.toJson(overrides, writer);
            }
        } catch (Exception ignored) {
        }
    }
    private static void seedDefaults() {
        overrides.clear();
        for (Map.Entry<String, PortraitOverride> entry : DEFAULTS.entrySet()) {
            overrides.put(entry.getKey(), entry.getValue().copy());
        }
    }
private static Map<String, PortraitOverride> createDefaults() {
        Map<String, PortraitOverride> map = new LinkedHashMap<>();
        map.put("minecraft:armadillo:baby", new PortraitOverride(1.60f, 0.0f, 0.0f, 5.0f, 0.0f, 0.0f));
        map.put("minecraft:armor_stand", new PortraitOverride(0.92f, 0.0f, -5.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:axolotl", new PortraitOverride(1.08f, 1.0f, 5.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:axolotl:baby", new PortraitOverride(1.24f, 1.0f, 1.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:bee:baby", new PortraitOverride(1.50f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:camel", new PortraitOverride(1.32f, 0.0f, 0.0f, 25.0f, 0.0f, 0.0f));
        map.put("minecraft:camel:baby", new PortraitOverride(1.0f, 0.0f, 0.0f, 35.0f, 0.0f, 0.0f));
        map.put("minecraft:camel_husk", new PortraitOverride(1.32f, 0.0f, 0.0f, 25.0f, 0.0f, 0.0f));
        map.put("minecraft:cat", new PortraitOverride(1.63f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:cat:baby", new PortraitOverride(1.57f, 0.0f, 0.0f, 10.0f, 0.0f, 0.0f));
        map.put("minecraft:cave_spider", new PortraitOverride(1.30f, 0.0f, 5.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:chicken", new PortraitOverride(1.26f, 0.0f, 0.0f, 30.0f, 0.0f, 0.0f));
        map.put("minecraft:chicken:baby", new PortraitOverride(1.86f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:cod", new PortraitOverride(1.43f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:copper_golem", new PortraitOverride(0.86f, 0.0f, -8.0f, 38.0f, 0.0f, 0.0f));
        map.put("minecraft:cow", new PortraitOverride(1.20f, 0.0f, 0.0f, 5.0f, 0.0f, 0.0f));
        map.put("minecraft:cow:baby", new PortraitOverride(1.30f, 0.0f, 0.0f, 45.0f, 0.0f, 0.0f));
        map.put("minecraft:creaking", new PortraitOverride(0.88f, 1.0f, 0.0f, -6.0f, 0.0f, 0.0f));
        map.put("minecraft:creeper", new PortraitOverride(1.32f, 0.0f, 0.0f, 3.0f, 0.0f, 0.0f));
        map.put("minecraft:dolphin:baby", new PortraitOverride(1.30f, 0.0f, 0.0f, 2.0f, 0.0f, 0.0f));
        map.put("minecraft:donkey", new PortraitOverride(1.48f, 0.0f, 0.0f, 25.0f, 0.0f, 0.0f));
        map.put("minecraft:donkey:baby", new PortraitOverride(0.64f, 0.0f, 0.0f, 35.0f, 0.0f, 0.0f));
        map.put("minecraft:drowned:baby", new PortraitOverride(1.00f, 0.0f, 0.0f, 10.0f, 0.0f, 0.0f));
        map.put("minecraft:elder_guardian", new PortraitOverride(0.75f, 0.0f, 0.0f, -5.0f, 0.0f, 0.0f));
        map.put("minecraft:enderman", new PortraitOverride(1.20f, 0.0f, 0.0f, 30.0f, 0.0f, 0.0f));
        map.put("minecraft:fox", new PortraitOverride(1.30f, 0.0f, 0.0f, 5.0f, 0.0f, 0.0f));
        map.put("minecraft:fox:baby", new PortraitOverride(1.69f, 0.0f, 0.0f, 13.0f, 0.0f, 0.0f));
        map.put("minecraft:frog", new PortraitOverride(1.20f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:ghast", new PortraitOverride(0.88f, 0.0f, 0.0f, -1.0f, 0.0f, 0.0f));
        map.put("minecraft:giant", new PortraitOverride(1.0f, 0.0f, 0.0f, 35.0f, 0.0f, 0.0f));
        map.put("minecraft:glow_squid", new PortraitOverride(0.88f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:goat", new PortraitOverride(1.08f, 0.0f, 0.0f, 15.0f, 0.0f, 0.0f));
        map.put("minecraft:goat:baby", new PortraitOverride(1.25f, 0.0f, 0.0f, 30.0f, 0.0f, 0.0f));
        map.put("minecraft:guardian", new PortraitOverride(0.70f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:happy_ghast:baby", new PortraitOverride(0.70f, 0.0f, -10.0f, 10.0f, 0.0f, 0.0f));
        map.put("minecraft:hoglin:baby", new PortraitOverride(0.80f, 0.0f, 2.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:horse", new PortraitOverride(1.32f, 0.0f, 0.0f, 40.0f, 0.0f, 0.0f));
        map.put("minecraft:horse:baby", new PortraitOverride(1.09f, 0.0f, 0.0f, 25.0f, 0.0f, 0.0f));
        map.put("minecraft:husk:baby", new PortraitOverride(1.00f, 0.0f, 0.0f, 10.0f, 0.0f, 0.0f));
        map.put("minecraft:iron_golem", new PortraitOverride(1.32f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:llama", new PortraitOverride(1.0f, 0.0f, 0.0f, 10.0f, 0.0f, 0.0f));
        map.put("minecraft:llama:baby", new PortraitOverride(1.0f, 0.0f, 0.0f, 45.0f, 0.0f, 0.0f));
        map.put("minecraft:magma_cube", new PortraitOverride(1.48f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:magma_cube:baby", new PortraitOverride(1.40f, 0.0f, 5.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:mooshroom", new PortraitOverride(1.20f, 0.0f, 0.0f, 20.0f, 0.0f, 0.0f));
        map.put("minecraft:mooshroom:baby", new PortraitOverride(1.30f, 0.0f, 0.0f, 45.0f, 0.0f, 0.0f));
        map.put("minecraft:mule", new PortraitOverride(1.20f, 0.0f, 0.0f, 20.0f, 0.0f, 0.0f));
        map.put("minecraft:mule:baby", new PortraitOverride(0.76f, 0.0f, 0.0f, 45.0f, 0.0f, 0.0f));
        map.put("minecraft:nautilus", new PortraitOverride(0.7f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:nautilus:baby", new PortraitOverride(1.2f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:ocelot", new PortraitOverride(1.83f, 0.0f, 0.0f, 20.0f, 0.0f, 0.0f));
        map.put("minecraft:ocelot:baby", new PortraitOverride(1.60f, 0.0f, 0.0f, 10.0f, 0.0f, 0.0f));
        map.put("minecraft:panda", new PortraitOverride(1.20f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:panda:baby", new PortraitOverride(1.40f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:pig", new PortraitOverride(1.0f, 0.0f, 0.0f, 30.0f, 0.0f, 0.0f));
        map.put("minecraft:pig:baby", new PortraitOverride(1.30f, 0.0f, 0.0f, 20.0f, 0.0f, 0.0f));
        map.put("minecraft:piglin", new PortraitOverride(1.0f, 0.0f, -5.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:piglin:baby", new PortraitOverride(1.0f, 0.0f, 0.0f, 5.0f, 0.0f, 0.0f));
        map.put("minecraft:piglin_brute", new PortraitOverride(1.0f, 0.0f, -5.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:polar_bear", new PortraitOverride(1.20f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:polar_bear:baby", new PortraitOverride(1.40f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:pufferfish", new PortraitOverride(1.20f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:rabbit", new PortraitOverride(1.20f, 0.0f, 0.0f, 35.0f, 0.0f, 0.0f));
        map.put("minecraft:rabbit:baby", new PortraitOverride(1.41f, 0.0f, 0.0f, 30.0f, 0.0f, 0.0f));
        map.put("minecraft:ravager", new PortraitOverride(1.20f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:salmon", new PortraitOverride(1.0f, 0.0f, -5.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:sheep", new PortraitOverride(1.20f, 0.0f, 0.0f, 5.0f, 0.0f, 0.0f));
        map.put("minecraft:sheep:baby", new PortraitOverride(1.45f, 0.0f, 0.0f, 30.0f, 0.0f, 0.0f));
        map.put("minecraft:shulker", new PortraitOverride(0.60f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:silverfish", new PortraitOverride(1.0f, 0.0f, 0.0f, 5.0f, 0.0f, 0.0f));
        map.put("minecraft:skeleton_horse", new PortraitOverride(1.40f, 0.0f, 0.0f, 25.0f, 0.0f, 0.0f));
        map.put("minecraft:skeleton_horse:baby", new PortraitOverride(1.15f, 0.0f, 0.0f, 25.0f, 0.0f, 0.0f));
        map.put("minecraft:slime", new PortraitOverride(1.48f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:slime:baby", new PortraitOverride(1.40f, 0.0f, 5.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:sniffer", new PortraitOverride(1.20f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:sniffer:baby", new PortraitOverride(0.80f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:snow_golem", new PortraitOverride(1.0f, 0.0f, 0.0f, -10.0f, 0.0f, 0.0f));
        map.put("minecraft:spider", new PortraitOverride(1.20f, 0.0f, 5.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:squid", new PortraitOverride(0.88f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:strider:baby", new PortraitOverride(1.40f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:sulfur_cube", new PortraitOverride(1.40f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:sulfur_cube:baby", new PortraitOverride(1.48f, 0.0f, 5.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:tadpole", new PortraitOverride(1.50f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:trader_llama", new PortraitOverride(1.0f, 0.0f, 0.0f, 10.0f, 0.0f, 0.0f));
        map.put("minecraft:trader_llama:baby", new PortraitOverride(1.0f, 0.0f, 0.0f, 45.0f, 0.0f, 0.0f));
        map.put("minecraft:tropical_fish", new PortraitOverride(1.20f, 0.0f, -3.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:turtle", new PortraitOverride(1.00f, 0.0f, 5.0f, 0.0f, -15.0f, 15.0f));
        map.put("minecraft:turtle:baby", new PortraitOverride(1.83f, 0.0f, -3.0f, 0.0f, 0.0f, 30.0f));
        map.put("minecraft:villager:baby", new PortraitOverride(1.0f, 0.0f, 0.0f, 5.0f, 0.0f, 0.0f));
        map.put("minecraft:warden", new PortraitOverride(0.54f, 0.0f, -5.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:wither", new PortraitOverride(0.44f, 0.0f, 0.0f, -5.0f, 0.0f, 0.0f));
        map.put("minecraft:wither_skeleton", new PortraitOverride(1.0f, 0.0f, -5.0f, 8.0f, 0.0f, 0.0f));
        map.put("minecraft:wolf", new PortraitOverride(1.28f, 0.0f, 0.0f, 20.0f, 0.0f, 0.0f));
        map.put("minecraft:zoglin", new PortraitOverride(0.96f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:zoglin:baby", new PortraitOverride(0.80f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:zombie:baby", new PortraitOverride(1.00f, 0.0f, 0.0f, 10.0f, 0.0f, 0.0f));
        map.put("minecraft:zombie_horse", new PortraitOverride(1.32f, 0.0f, 0.0f, 40.0f, 0.0f, 0.0f));
        map.put("minecraft:zombie_horse:baby", new PortraitOverride(1.09f, 0.0f, 0.0f, 25.0f, 0.0f, 0.0f));
        map.put("minecraft:zombie_nautilus", new PortraitOverride(0.7f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:zombie_nautilus:baby", new PortraitOverride(1.2f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:zombie_villager", new PortraitOverride(1.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:zombie_villager:baby", new PortraitOverride(1.0f, 0.0f, 0.0f, 5.0f, 0.0f, 0.0f));
        map.put("minecraft:zombified_piglin", new PortraitOverride(1.00f, 0.0f, -5.0f, 0.0f, 0.0f, 0.0f));
        map.put("minecraft:zombified_piglin:baby", new PortraitOverride(1.0f, 0.0f, 0.0f, 5.0f, 0.0f, 0.0f));
        return Collections.unmodifiableMap(map);
    }
}