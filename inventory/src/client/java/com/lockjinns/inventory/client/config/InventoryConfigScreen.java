package com.lockjinns.inventory.client.config;

import com.google.gson.Gson;
import com.lockjinns.core.config.BaseConfigScreen;
import com.lockjinns.core.config.LockConfigRegistry;
import com.lockjinns.inventory.client.LockInventoryClient;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

public class InventoryConfigScreen extends BaseConfigScreen {
    public static final LockConfigRegistry.ModuleConfigProvider PROVIDER = new LockConfigRegistry.ModuleConfigProvider() {
        @Override
        public String getModuleName() {
            return "Lock's Inventory";
        }

        @Override
        public void buildGroups(BaseConfigScreen screen, List<ConfigGroup> outGroups) {
            appendGroups(screen, outGroups);
        }

        @Override
        public void onSave() {
            InventoryConfig.save();
        }

        @Override
        public void onResetAll() {
            InventoryConfig.INSTANCE = new InventoryConfig();
            boolean changed = false;
            for (KeyMapping mapping : new KeyMapping[]{
                    LockInventoryClient.cycleDownKey,
                    LockInventoryClient.cycleUpKey,
                    LockInventoryClient.wholeHotbarModifierKey
            }) {
                if (mapping != null) {
                    mapping.setKey(mapping.getDefaultKey());
                    changed = true;
                }
            }
            if (changed) {
                KeyMapping.resetMapping();
                Minecraft.getInstance().options.save();
            }
        }

        @Override
        public String createSnapshot() {
            String downStr = LockInventoryClient.cycleDownKey != null
                    ? LockInventoryClient.cycleDownKey.saveString()
                    : "";
            String upStr = LockInventoryClient.cycleUpKey != null
                    ? LockInventoryClient.cycleUpKey.saveString()
                    : "";
            String modStr = LockInventoryClient.wholeHotbarModifierKey != null
                    ? LockInventoryClient.wholeHotbarModifierKey.saveString()
                    : "";
            return downStr + "|" + upStr + "|" + modStr + "\n" + SNAPSHOT_GSON.toJson(InventoryConfig.INSTANCE);
        }

        @Override
        public void restoreSnapshot(String snapshot) {
            if (snapshot == null) return;
            int nl = snapshot.indexOf('\n');
            String keysPart = nl >= 0 ? snapshot.substring(0, nl) : "";
            String json = nl >= 0 ? snapshot.substring(nl + 1) : snapshot;
            try {
                InventoryConfig restored = SNAPSHOT_GSON.fromJson(json, InventoryConfig.class);
                if (restored != null) {
                    InventoryConfig.INSTANCE = restored;
                }
            } catch (Exception ignored) {
            }
            String[] keys = keysPart.split("\\|", -1);
            KeyMapping[] mappings = {
                    LockInventoryClient.cycleDownKey,
                    LockInventoryClient.cycleUpKey,
                    LockInventoryClient.wholeHotbarModifierKey
            };
            boolean changed = false;
            for (int i = 0; i < mappings.length && i < keys.length; i++) {
                if (mappings[i] != null && !keys[i].isEmpty()) {
                    try {
                        mappings[i].setKey(InputConstants.getKey(keys[i]));
                        changed = true;
                    } catch (Exception ignored) {
                    }
                }
            }
            if (changed) {
                KeyMapping.resetMapping();
                Minecraft.getInstance().options.save();
            }
        }
    };
    private static final Gson SNAPSHOT_GSON = new Gson();
    private static final InventoryConfig DEFAULTS = new InventoryConfig();
    private String snapshotBeforeEdit;

    public InventoryConfigScreen(Screen parent) {
        super(Component.literal("Lock's Inventory Settings"), parent);
    }

    public static void appendGroups(BaseConfigScreen screen, List<ConfigGroup> outGroups) {
        InventoryConfig cfg = InventoryConfig.INSTANCE;

        ConfigGroup cycler = new ConfigGroup("Slot Cycler");
        cycler.add(screen.toggle(
                "Slot Cycler",
                "Cycle items from your inventory column into your active hotbar slot using J and K (hold Alt for whole hotbar)",
                () -> cfg.slotCyclerEnabled,
                v -> cfg.slotCyclerEnabled = v,
                () -> DEFAULTS.slotCyclerEnabled
        ));
        cycler.add(screen.toggle(
                "Skip Empty Slots",
                "Skips empty rows in the column unless all inventory slots in that column are empty",
                () -> cfg.slotCyclerSkipEmpty,
                v -> cfg.slotCyclerSkipEmpty = v,
                () -> DEFAULTS.slotCyclerSkipEmpty
        ).dependsOn(() -> cfg.slotCyclerEnabled));
        cycler.add(screen.toggle(
                "Cycle Whole Hotbar",
                "Rotates all 9 hotbar columns at once instead of only your currently selected hotbar slot",
                () -> cfg.slotCyclerWholeHotbar,
                v -> cfg.slotCyclerWholeHotbar = v,
                () -> DEFAULTS.slotCyclerWholeHotbar
        ).dependsOn(() -> cfg.slotCyclerEnabled));
        cycler.add(screen.toggle(
                "Whole Hotbar Preview",
                "Pop up two preview rows above and below the main hotbar when holding Alt (when OFF, items slide directly inside the main hotbar)",
                () -> cfg.slotCyclerWholeHotbarPreview,
                v -> cfg.slotCyclerWholeHotbarPreview = v,
                () -> DEFAULTS.slotCyclerWholeHotbarPreview
        ).dependsOn(() -> cfg.slotCyclerEnabled));
        cycler.add(screen.toggle(
                "Scroll to Cycle Whole Hotbar",
                "Use the mouse scroll wheel while holding the Whole Hotbar Modifier key (Alt) to cycle all 9 hotbar columns",
                () -> cfg.slotCyclerScrollWhileHolding,
                v -> cfg.slotCyclerScrollWhileHolding = v,
                () -> DEFAULTS.slotCyclerScrollWhileHolding
        ).dependsOn(() -> cfg.slotCyclerEnabled));
        cycler.add(screen.toggle(
                "Show Cycler HUD Slot",
                "Displays the Before, On-Hand, and After items on the opposite side of your offhand slot",
                () -> cfg.slotCyclerShowHud,
                v -> cfg.slotCyclerShowHud = v,
                () -> DEFAULTS.slotCyclerShowHud
        ).dependsOn(() -> cfg.slotCyclerEnabled));
        cycler.add(screen.modeSwitch(
                "HUD Orientation",
                "Arrange the 3 preview slots horizontally side-by-side or stacked vertically",
                "Horizontal",
                "Vertical",
                () -> cfg.slotCyclerHudHorizontal,
                v -> cfg.slotCyclerHudHorizontal = v,
                () -> DEFAULTS.slotCyclerHudHorizontal
        ).dependsOn(() -> cfg.slotCyclerEnabled && cfg.slotCyclerShowHud));
        cycler.add(screen.modeSwitch(
                "HUD Visibility Mode",
                "Keep the preview slots visible at all times or only briefly after cycling",
                "On Cycle Only",
                "Always",
                () -> cfg.slotCyclerHudOnlyWhenCycling,
                v -> cfg.slotCyclerHudOnlyWhenCycling = v,
                () -> DEFAULTS.slotCyclerHudOnlyWhenCycling
        ).dependsOn(() -> cfg.slotCyclerEnabled && cfg.slotCyclerShowHud));
        outGroups.add(cycler);
    }

    @Override
    protected void init() {
        this.snapshotBeforeEdit = PROVIDER.createSnapshot();
        super.init();
    }

    @Override
    protected void buildGroups() {
        this.groups.clear();
        appendGroups(this, this.groups);
    }

    @Override
    protected void onCancel() {
        PROVIDER.restoreSnapshot(this.snapshotBeforeEdit);
    }

    @Override
    protected void onResetAll() {
        PROVIDER.onResetAll();
    }

    @Override
    protected void onSave() {
        PROVIDER.onSave();
    }
}
