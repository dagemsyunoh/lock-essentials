package com.lockjinns.core.config;

import com.lockjinns.core.LockCoreClient;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.*;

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

        // 0A. Core General Settings & Resets
        ConfigGroup general = new ConfigGroup("General");
        general.moduleName = "Lock's Core";
        general.collapsible = true;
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
                () -> confirmReset(
                        "Reset All Settings?",
                        "This will restore every Lock's Essentials module and keybind back to their default values.",
                        this::onResetAll
                )
        ));
        general.add(action(
                "Reset Lock's Core",
                "Restore Lock's Core keybind and inactive-option behavior back to defaults",
                "Reset Core",
                () -> confirmReset(
                        "Reset Lock's Core?",
                        "This will restore Lock's Core keybind and inactive-option behavior back to defaults.",
                        this::resetCoreOnly
                )
        ));

        List<LockConfigRegistry.ModuleConfigProvider> sortedProviders =
                new ArrayList<>(LockConfigRegistry.getProviders());
        sortedProviders.sort(Comparator.comparing(
                LockConfigRegistry.ModuleConfigProvider::getModuleName,
                String.CASE_INSENSITIVE_ORDER
        ));

        for (LockConfigRegistry.ModuleConfigProvider provider : sortedProviders) {
            String modName = provider.getModuleName();
            general.add(action(
                    "Reset " + modName,
                    "Restore all " + modName + " options and keybinds back to default values",
                    "Reset " + modName.replaceFirst("^Lock's\\s+", ""),
                    () -> confirmReset(
                            "Reset " + modName + "?",
                            "This will restore all " + modName + " options and keybinds back to their default values.",
                            provider::onResetAll
                    )
            ));
        }
        this.groups.add(general);

        // 0B. Unified Keybinds
        ConfigGroup keybinds = new ConfigGroup("Keybinds");
        keybinds.moduleName = "Lock's Core";
        keybinds.collapsible = true;
        keybinds.add(keybind(
                "Open Settings Key",
                "Keybind used to open Lock's unified configuration screen",
                LockCoreClient.openConfigKey
        ));
        List<LockConfigRegistry.KeybindSpec> sortedKeybinds =
                new ArrayList<>(LockConfigRegistry.getKeybinds());
        sortedKeybinds.sort(Comparator.comparing(
                LockConfigRegistry.KeybindSpec::title,
                String.CASE_INSENSITIVE_ORDER
        ));
        for (LockConfigRegistry.KeybindSpec spec : sortedKeybinds) {
            keybinds.add(keybind(spec.title(), spec.description(), spec.mapping()));
        }
        this.groups.add(keybinds);

        // Append groups from every installed mini-mod in alphabetical order
        for (LockConfigRegistry.ModuleConfigProvider provider : sortedProviders) {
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

    private void confirmReset(String title, String message, Runnable resetAction) {
        this.minecraft.gui.setScreen(new ConfirmScreen(
                confirmed -> {
                    if (confirmed) {
                        resetAction.run();
                        this.buildGroups();
                        this.rebuildList();
                    }
                    this.minecraft.gui.setScreen(this);
                },
                Component.literal(title).withStyle(ChatFormatting.RED, ChatFormatting.BOLD),
                Component.literal(message),
                Component.literal("Reset").withStyle(ChatFormatting.RED),
                CommonComponents.GUI_CANCEL
        ));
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
