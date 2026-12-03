package com.lockjinns.inventory.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.lockjinns.core.config.LockConfigRegistry;

import java.nio.file.Files;
import java.nio.file.Path;

public class InventoryConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = LockConfigRegistry.getConfigFile("lock-inventory.json");

    public static InventoryConfig INSTANCE = new InventoryConfig();

    // ==========================================
    // 1. Slot Cycler
    // ==========================================
    public boolean slotCyclerEnabled = true;
    public boolean slotCyclerSkipEmpty = true;
    public boolean slotCyclerWholeHotbar = false;
    public boolean slotCyclerWholeHotbarPreview = true;
    public boolean slotCyclerScrollWhileHolding = false;
    public boolean slotCyclerShowHud = true;
    public boolean slotCyclerHudHorizontal = false; // false = Vertical, true = Horizontal
    public boolean slotCyclerHudOnlyWhenCycling = false; // false = Always visible, true = Fade out after cycling

    public static void load() {
        if (Files.exists(CONFIG_PATH)) {
            try {
                InventoryConfig loaded = GSON.fromJson(Files.readString(CONFIG_PATH), InventoryConfig.class);
                if (loaded != null) {
                    INSTANCE = loaded;
                }
            } catch (Exception ignored) {
            }
        }
        save();
    }

    public static void save() {
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            Files.writeString(CONFIG_PATH, GSON.toJson(INSTANCE));
        } catch (Exception ignored) {
        }
    }
}
