package com.lockjinns.core.config;

import com.lockjinns.core.LockCoreClient;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.HashMap;
import java.util.Map;

public class LockUnifiedConfigScreen extends BaseConfigScreen {

    private static final CoreConfig CORE_DEFAULTS = new CoreConfig();
    private final Map<LockConfigRegistry.ModuleConfigProvider, String> initialSnapshots = new HashMap<>();
    private final boolean initialHideDisabled;
    private final InputConstants.Key initialKeybind;

    public LockUnifiedConfigScreen(Screen parent) {
        super(Component.literal("Lock's Essentials Settings"), parent);
        this.initialHideDisabled = CoreConfig.INSTANCE.hideDisabledSubOptions;
        for (LockConfigRegistry.ModuleConfigProvider provider : LockConfigRegistry.getProviders()) {
            this.initialSnapshots.put(provider, provider.createSnapshot());
        }
        InputConstants.Key resolved = InputConstants.UNKNOWN;
        if (LockCoreClient.openConfigKey != null) {
            try {
                resolved = InputConstants.getKey(LockCoreClient.openConfigKey.saveString());
            } catch (Exception ignored) {
            }
        }
        this.initialKeybind = resolved;
    }

    @Override
    protected void buildGroups() {
        this.groups.clear();

        // 0. Unified Keybind, Core Behavior & Resets
        ConfigGroup general = new ConfigGroup("General & Keybind");
        general.moduleName = "Lock's Core";
        general.collapsible = false;
        general.add(keybind(
                "Open Settings Key",
                "Keybind used to open Lock's unified configuration screen",
                LockCoreClient.openConfigKey
        ));
        for (LockConfigRegistry.KeybindSpec spec : LockConfigRegistry.getKeybinds()) {
            general.add(keybind(spec.title(), spec.description(), spec.mapping()));
        }
        general.add(modeSwitch(
                "Inactive Feature Options",
                "Hide sub-options or keep them visible as disabled when a feature is turned OFF",
                "Hide",
                "Disable",
                () -> CoreConfig.INSTANCE.hideDisabledSubOptions,
                v -> CoreConfig.INSTANCE.hideDisabledSubOptions = v,
                () -> CORE_DEFAULTS.hideDisabledSubOptions
        ));
        general.add(action(
                "Reset All Settings",
                "Restore every Lock's Essentials module and keybind back to default values",
                "Reset All Config",
                () -> {
                    this.onResetAll();
                    this.buildGroups();
                    this.rebuildList();
                }
        ));
        general.add(action(
                "Reset Lock's Core",
                "Restore Lock's Core keybind and inactive-option behavior back to defaults",
                "Reset Lock's Core Config",
                () -> {
                    resetCoreOnly();
                    this.buildGroups();
                    this.rebuildList();
                }
        ));
        for (LockConfigRegistry.ModuleConfigProvider provider : LockConfigRegistry.getProviders()) {
            String modName = provider.getModuleName();
            general.add(action(
                    "Reset " + modName,
                    "Restore all " + modName + " options and keybinds back to default values",
                    "Reset" + modName + " Config",
                    () -> {
                        provider.onResetAll();
                        this.buildGroups();
                        this.rebuildList();
                    }
            ));
        }
        this.groups.add(general);

        // Append groups from every installed mini-mod
        for (LockConfigRegistry.ModuleConfigProvider provider : LockConfigRegistry.getProviders()) {
            addModuleGroups(provider);
        }
    }

    @Override
    protected void onCancel() {
        CoreConfig.INSTANCE.hideDisabledSubOptions = this.initialHideDisabled;
        for (Map.Entry<LockConfigRegistry.ModuleConfigProvider, String> entry : this.initialSnapshots.entrySet()) {
            entry.getKey().restoreSnapshot(entry.getValue());
        }
        if (LockCoreClient.openConfigKey != null) {
            LockCoreClient.openConfigKey.setKey(this.initialKeybind);
            KeyMapping.resetMapping();
            this.minecraft.options.save();
        }
    }

    private void resetCoreOnly() {
        CoreConfig.INSTANCE = new CoreConfig();
        if (LockCoreClient.openConfigKey != null) {
            LockCoreClient.openConfigKey.setKey(LockCoreClient.openConfigKey.getDefaultKey());
            KeyMapping.resetMapping();
            this.minecraft.options.save();
        }
    }

    @Override
    protected void onResetAll() {
        resetCoreOnly();
        for (LockConfigRegistry.ModuleConfigProvider provider : LockConfigRegistry.getProviders()) {
            provider.onResetAll();
        }
    }

    @Override
    protected void onSave() {
        CoreConfig.save();
        for (LockConfigRegistry.ModuleConfigProvider provider : LockConfigRegistry.getProviders()) {
            provider.onSave();
        }
    }
}
