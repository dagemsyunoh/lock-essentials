package com.lockjinns.core.config;

import net.minecraft.client.KeyMapping;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class LockConfigRegistry {
    private static final List<ModuleConfigProvider> PROVIDERS = new ArrayList<>();
    private static final List<KeybindSpec> KEYBINDS = new ArrayList<>();

    private LockConfigRegistry() {
    }

    public static void register(ModuleConfigProvider provider) {
        PROVIDERS.add(provider);
    }

    public static void registerKeybind(String title, String description, KeyMapping mapping) {
        if (mapping != null) {
            KEYBINDS.add(new KeybindSpec(title, description, mapping));
        }
    }

    public static List<ModuleConfigProvider> getProviders() {
        return Collections.unmodifiableList(PROVIDERS);
    }

    public static List<KeybindSpec> getKeybinds() {
        return Collections.unmodifiableList(KEYBINDS);
    }

    public interface ModuleConfigProvider {
        /**
         * Display name shown in the module divider/header (e.g., "Lock's HUD", "Lock's Overlays").
         */
        String getModuleName();

        /**
         * Adds this module's ConfigGroups to the unified screen.
         */
        void buildGroups(BaseConfigScreen screen, List<BaseConfigScreen.ConfigGroup> outGroups);

        /**
         * Called when the user clicks Save.
         */
        void onSave();

        /**
         * Called when the user clicks Reset All.
         */
        void onResetAll();

        /**
         * Captures a snapshot string for Cancel rollback.
         */
        String createSnapshot();

        /**
         * Restores state from a snapshot string on Cancel.
         */
        void restoreSnapshot(String snapshot);
    }

    public record KeybindSpec(String title, String description, KeyMapping mapping) {
    }
}
