package com.lockjinns.core.config;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.jspecify.annotations.NonNull;

import java.util.*;
import java.util.function.*;

@SuppressWarnings({"rawtypes", "unchecked"})
public abstract class BaseConfigScreen extends Screen {
    protected final Screen parent;
    protected final List<ConfigGroup> groups = new ArrayList<>();
    private static final Set<String> collapsedModules = new HashSet<>();
    private static final Set<String> collapsedGroups = new HashSet<>();
    private ConfigListWidget list;

    public static void resetCollapsedState() {
        collapsedModules.clear();
        collapsedGroups.clear();
    }
    private String searchQuery = "";
    private KeyMapping rebindingKey = null;
    private Button rebindingButton = null;

    protected BaseConfigScreen(Component title, Screen parent) {
        super(title);
        this.parent = parent;
    }

    private static List<ConfigEntry> filterGroupEntries(ConfigGroup group, String q, boolean hideInactive) {
        boolean groupMatches = !q.isEmpty() && group.title.toLowerCase(Locale.ROOT).contains(q);
        List<ConfigEntry> matchedEntries = new ArrayList<>();
        for (Object rawEntry : group.entries) {
            ConfigEntry entry = (ConfigEntry) rawEntry;
            if (hideInactive && !entry.isDependencyActive()) {
                continue;
            }
            if (q.isEmpty() || groupMatches || entry.matches(q)) {
                matchedEntries.add(entry);
            }
        }
        return matchedEntries;
    }

    private static void notifyScreenChanged() {
        if (Minecraft.getInstance().gui.screen() instanceof BaseConfigScreen screen) {
            screen.rebuildList();
        }
    }

    protected void addModuleGroups(LockConfigRegistry.ModuleConfigProvider provider) {
        List<ConfigGroup> moduleGroups = new ArrayList<>();
        provider.buildGroups(this, moduleGroups);
        moduleGroups.sort(Comparator.comparing(g -> g.title, String.CASE_INSENSITIVE_ORDER));
        String moduleName = provider.getModuleName();
        for (ConfigGroup group : moduleGroups) {
            group.moduleName = moduleName;
            this.groups.add(group);
        }
    }

    private void toggleModuleCollapsed(String moduleName) {
        if (!collapsedModules.add(moduleName)) {
            collapsedModules.remove(moduleName);
        }
        this.rebuildList();
    }

    private static AbstractButton createHeaderClickTarget(Component label, Runnable onToggle) {
        return new AbstractButton(0, 0, 200, 22, label) {
            @Override
            public void onPress(@NonNull InputWithModifiers modifiers) {
                onToggle.run();
            }

            @Override
            protected void extractContents(@NonNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
                // Visuals are drawn by the header entry's extractContent
            }

            @Override
            protected void updateWidgetNarration(@NonNull NarrationElementOutput output) {
                this.defaultButtonNarrationText(output);
            }
        };
    }

    protected abstract void buildGroups();

    protected abstract void onCancel();

    protected abstract void onResetAll();

    protected abstract void onSave();

    private void toggleGroupCollapsed(String groupKey) {
        if (!collapsedGroups.add(groupKey)) {
            collapsedGroups.remove(groupKey);
        }
        this.rebuildList();
    }

    @Override
    protected void init() {
        buildGroups();
        this.groups.sort((a, b) -> {
            boolean coreA = "Lock's Core".equals(a.moduleName);
            boolean coreB = "Lock's Core".equals(b.moduleName);
            if (coreA != coreB) return coreA ? -1 : 1;
            String modA = a.moduleName != null ? a.moduleName : "";
            String modB = b.moduleName != null ? b.moduleName : "";
            int modCmp = String.CASE_INSENSITIVE_ORDER.compare(modA, modB);
            if (modCmp != 0) return modCmp;
            return String.CASE_INSENSITIVE_ORDER.compare(a.title, b.title);
        });

        int searchWidth = Math.min(320, this.width - 40);
        EditBox searchBox = new EditBox(this.font, (this.width - searchWidth) / 2, 22, searchWidth, 18, Component.literal("Search settings..."));
        searchBox.setHint(Component.literal("Search settings...").withStyle(ChatFormatting.DARK_GRAY));
        searchBox.setValue(this.searchQuery);
        searchBox.setResponder(query -> {
            this.searchQuery = query;
            this.rebuildList();
        });
        this.addRenderableWidget(searchBox);

        this.list = this.addRenderableWidget(new ConfigListWidget(this.minecraft, this.width, this.height - 80, 46, 26));
        this.rebuildList();

        int btnW = 100;
        int gap = 8;
        int totalW = btnW * 2 + gap;
        int startBtnX = (this.width - totalW) / 2;
        int btnY = this.height - 26;

        this.addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, _ -> {
            this.onCancel();
            this.minecraft.gui.setScreen(this.parent);
        }).bounds(startBtnX, btnY, btnW, 20).build());

        this.addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, _ -> {
            this.onSave();
            this.minecraft.gui.setScreen(this.parent);
        }).bounds(startBtnX + btnW + gap, btnY, btnW, 20).build());
    }

    public Minecraft getClient() {
        return this.minecraft;
    }

    public ToggleEntry toggle(String title, String desc, BooleanSupplier getter, BooleanConsumer setter, BooleanSupplier defaultGetter) {
        return new ToggleEntry(title, desc, getter, setter, defaultGetter);
    }

    public CycleOptionEntry modeSwitch(
            String title,
            String desc,
            String trueLabel,
            String falseLabel,
            BooleanSupplier getter,
            BooleanConsumer setter,
            BooleanSupplier defaultGetter
    ) {
        return new CycleOptionEntry(
                title,
                desc,
                () -> getter.getAsBoolean() ? trueLabel : falseLabel,
                () -> setter.accept(!getter.getAsBoolean()),
                () -> setter.accept(defaultGetter.getAsBoolean()),
                () -> getter.getAsBoolean() != defaultGetter.getAsBoolean()
        );
    }

    public CycleOptionEntry barColorOption(
            String title,
            String desc,
            IntSupplier getter,
            IntConsumer setter,
            IntSupplier defaultGetter
    ) {
        int[] presets = {0x3EC954, 0xF2B029, 0xE03834, 0x38BDF8, 0x00D2FF, 0xA855F7, 0xFF3B9A, 0xE2E8F0};
        String[] names = {"Emerald Green", "Amber Gold", "Crimson Red", "Sky Blue", "Vivid Cyan", "Royal Purple", "Hot Pink", "Silver White"};
        return new CycleOptionEntry(
                title,
                desc,
                () -> {
                    int current = getter.getAsInt() & 0xFFFFFF;
                    for (int i = 0; i < presets.length; i++) {
                        if (presets[i] == current) return names[i];
                    }
                    return String.format("#%06X", current);
                },
                () -> {
                    int current = getter.getAsInt() & 0xFFFFFF;
                    int nextIdx = 0;
                    for (int i = 0; i < presets.length; i++) {
                        if (presets[i] == current) {
                            nextIdx = (i + 1) % presets.length;
                            break;
                        }
                    }
                    setter.accept(presets[nextIdx]);
                },
                () -> setter.accept(defaultGetter.getAsInt()),
                () -> (getter.getAsInt() & 0xFFFFFF) != (defaultGetter.getAsInt() & 0xFFFFFF)
        );
    }

    public <E extends Enum<E>> CycleOptionEntry enumCycle(
            String title,
            String desc,
            E[] values,
            Function<E, String> labelFn,
            Supplier<E> getter,
            Consumer<E> setter,
            Supplier<E> defaultGetter
    ) {
        return new CycleOptionEntry(
                title,
                desc,
                () -> labelFn.apply(getter.get()),
                () -> setter.accept(values[(getter.get().ordinal() + 1) % values.length]),
                () -> setter.accept(defaultGetter.get()),
                () -> getter.get() != defaultGetter.get()
        );
    }

    public CycleOptionEntry anchor(String desc, Supplier<ScreenAnchor> getter, Consumer<ScreenAnchor> setter, Supplier<ScreenAnchor> defaultGetter) {
        return enumCycle("Position Anchor", desc, ScreenAnchor.values(), ScreenAnchor::getDisplayName, getter, setter, defaultGetter);
    }

    public OffsetEntry offset(String title, String desc, IntSupplier getter, IntConsumer setter, IntSupplier defaultGetter) {
        return new OffsetEntry(title, desc, -300, () -> 300, "px", getter, setter, defaultGetter);
    }

    public OffsetEntry intInput(String title, String desc, int min, IntSupplier maxSupplier, String suffix, IntSupplier getter, IntConsumer setter, IntSupplier defaultGetter) {
        return new OffsetEntry(title, desc, min, maxSupplier, suffix, getter, setter, defaultGetter);
    }

    public IntSliderEntry scaleSlider(String title, String desc, int min, int max, IntSupplier getter, IntConsumer setter, IntSupplier defaultGetter) {
        return new IntSliderEntry(title, desc, min, () -> max, "%", getter, setter, defaultGetter);
    }

    public IntSliderEntry intSlider(String title, String desc, int min, IntSupplier maxSupplier, String suffix, IntSupplier getter, IntConsumer setter, IntSupplier defaultGetter) {
        return new IntSliderEntry(title, desc, min, maxSupplier, suffix, getter, setter, defaultGetter);
    }

    public ActionEntry action(String title, String desc, String buttonLabel, Runnable onClick) {
        return new ActionEntry(title, desc, buttonLabel, onClick);
    }

    public KeybindEntry keybind(String title, String desc, KeyMapping key) {
        return new KeybindEntry(title, desc, key);
    }

    @Override
    public boolean keyPressed(@NonNull KeyEvent event) {
        if (this.rebindingKey != null) {
            if (event.key() == InputConstants.KEY_ESCAPE) {
                this.rebindingKey.setKey(InputConstants.UNKNOWN);
            } else {
                this.rebindingKey.setKey(InputConstants.getKey(event));
            }
            KeyMapping.resetMapping();
            this.minecraft.options.save();
            if (this.rebindingButton != null) {
                this.rebindingButton.setMessage(this.rebindingKey.getTranslatedKeyMessage());
            }
            this.rebindingKey = null;
            this.rebindingButton = null;
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void extractRenderState(@NonNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        graphics.centeredText(this.font, this.title, this.width / 2, 8, 0xFFFFFFFF);
    }

    @Override
    public void onClose() {
        this.minecraft.gui.setScreen(this.parent);
    }

    @FunctionalInterface
    public interface BooleanConsumer {
        void accept(boolean value);
    }

    @FunctionalInterface
    public interface StringSupplier {
        String get();
    }

    public void rebuildList() {
        if (this.list == null) return;
        double prevScroll = this.list.scrollAmount();
        this.list.clearAllEntries();
        String q = this.searchQuery.trim().toLowerCase(Locale.ROOT);
        boolean hideInactive = CoreConfig.INSTANCE.hideDisabledSubOptions;
        String currentModule = null;

        for (ConfigGroup group : this.groups) {
            List<ConfigEntry> matchedEntries = filterGroupEntries(group, q, hideInactive);
            if (matchedEntries.isEmpty()) {
                continue;
            }

            if (group.moduleName != null && !group.moduleName.isEmpty()) {
                boolean isCollapsed = q.isEmpty() && collapsedModules.contains(group.moduleName);
                if (!group.moduleName.equals(currentModule)) {
                    currentModule = group.moduleName;
                    String targetModule = currentModule;
                    this.list.addConfigEntry(new ModuleHeaderEntry(
                            targetModule,
                            isCollapsed,
                            () -> toggleModuleCollapsed(targetModule)
                    ));
                }
                if (isCollapsed) {
                    continue;
                }
            }

            String groupKey = (group.moduleName != null ? group.moduleName : "") + "::" + group.title;
            boolean groupCollapsed = group.collapsible && q.isEmpty() && collapsedGroups.contains(groupKey);
            this.list.addConfigEntry(new CategoryHeaderEntry(
                    group.title,
                    group.collapsible,
                    groupCollapsed,
                    group.collapsible ? () -> toggleGroupCollapsed(groupKey) : null
            ));
            if (groupCollapsed) {
                continue;
            }
            for (ConfigEntry matchedEntry : matchedEntries) {
                this.list.addConfigEntry(matchedEntry);
            }
        }
        this.list.setScrollAmount(prevScroll);
    }

    private static class ConfigListWidget extends ContainerObjectSelectionList {
        public ConfigListWidget(Minecraft minecraft, int width, int height, int y, int itemHeight) {
            super(minecraft, width, height, y, itemHeight);
        }

        @Override
        public int getRowWidth() {
            return Math.min(380, this.width - 20);
        }

        public void clearAllEntries() {
            this.clearEntries();
        }

        public void addConfigEntry(ConfigEntry entry) {
            this.addEntry(entry);
        }
    }

    public abstract static class ConfigEntry extends ContainerObjectSelectionList.Entry {
        protected final String title;
        protected final String description;
        private BooleanSupplier dependency = () -> true;
        private long hoverStartMs = 0L;

        protected ConfigEntry(String title, String description) {
            this.title = title;
            this.description = description;
        }

        protected static void renderWidgetAt(AbstractWidget widget, int wx, int wy, GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
            widget.setX(wx);
            widget.setY(wy);
            widget.extractRenderState(graphics, mouseX, mouseY, partialTick);
        }

        public <T extends ConfigEntry> T dependsOn(BooleanSupplier condition) {
            this.dependency = condition != null ? condition : () -> true;
            return (T) this;
        }

        public boolean isDependencyActive() {
            return this.dependency.getAsBoolean();
        }

        public boolean matches(String lowerQuery) {
            return this.title.toLowerCase(Locale.ROOT).contains(lowerQuery)
                    || this.description.toLowerCase(Locale.ROOT).contains(lowerQuery);
        }

        protected void drawLeftLabel(GuiGraphicsExtractor graphics, Font font, int x, int y, int maxTextWidth, boolean isHovered, boolean active) {
            int safeWidth = Math.max(20, maxTextWidth);
            int titleColor = active ? 0xFFFFFFFF : 0xFF6B7280;
            int descColor = active ? 0xFF9E9EA8 : 0xFF4B5563;
            graphics.text(font, this.title, x, y + 2, titleColor, true);
            if (this.description.isEmpty()) return;
            int fullWidth = font.width(this.description);
            if (!isHovered || fullWidth <= safeWidth) {
                this.hoverStartMs = 0L;
                String trimmed = font.plainSubstrByWidth(this.description, safeWidth);
                graphics.text(font, trimmed, x, y + 13, descColor, false);
                return;
            }
            long now = net.minecraft.util.Util.getMillis();
            if (this.hoverStartMs == 0L) {
                this.hoverStartMs = now;
            }
            double scrollOffset = getScrollOffset(fullWidth, safeWidth, now);
            graphics.enableScissor(x, y + 11, x + safeWidth, y + 23);
            graphics.text(font, this.description, x - (int) Math.round(scrollOffset), y + 13, active ? 0xFFCBD5E1 : descColor, false);
            graphics.disableScissor();
        }

        private double getScrollOffset(int fullWidth, int safeWidth, long now) {
            int overflow = fullWidth - safeWidth;
            double speedPxPerSec = 28.0;
            double pauseSec = 0.7;
            double travelSec = overflow / speedPxPerSec;
            double cycleSec = (pauseSec + travelSec) * 2.0;
            double elapsedSec = ((now - this.hoverStartMs) / 1000.0) % cycleSec;
            if (elapsedSec < pauseSec) {
                return 0.0;
            } else if (elapsedSec < pauseSec + travelSec) {
                return (elapsedSec - pauseSec) * speedPxPerSec;
            } else if (elapsedSec < (pauseSec * 2.0) + travelSec) {
                return overflow;
            } else {
                return overflow - (elapsedSec - (pauseSec * 2.0) - travelSec) * speedPxPerSec;
            }
        }

        protected int beginRow(GuiGraphicsExtractor graphics, Font font, int controlW, boolean isHovered) {
            int x = this.getX();
            int y = this.getY();
            int width = this.getWidth();
            boolean active = this.isDependencyActive();
            if (isHovered && active) {
                graphics.fill(x, y, x + width, y + this.getHeight(), 0x22FFFFFF);
            }
            drawLeftLabel(graphics, font, x + 6, y + 2, width - controlW - 18, isHovered, active);
            return x + width - 22;
        }

        @Override
        public @NonNull List narratables() {
            return children();
        }
    }

    public static class ConfigGroup {
        final String title;
        final List entries = new ArrayList<>();
        String moduleName;
        public boolean collapsible = true;

        public ConfigGroup(String title) {
            this.title = title;
        }

        public void add(ConfigEntry entry) {
            this.entries.add(entry);
        }
    }

    private static class ModuleHeaderEntry extends ConfigEntry {
        private final Component label;
        private final AbstractButton clickTarget;

        ModuleHeaderEntry(String moduleName, boolean collapsed, Runnable onToggle) {
            super(moduleName, "");
            this.label = Component.literal((collapsed ? "▶ " : "▼ ") + moduleName)
                    .withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD);
            this.clickTarget = createHeaderClickTarget(this.label, onToggle);
        }

        @Override
        public void extractContent(@NonNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean isHovered, float partialTick) {
            Font font = Minecraft.getInstance().font;
            int x = this.getX();
            int y = this.getY();
            int width = this.getWidth();
            this.clickTarget.setWidth(Math.max(40, width - 8));
            renderWidgetAt(this.clickTarget, x + 4, y + 2, graphics, mouseX, mouseY, partialTick);

            float textScale = 1.15f;
            int scaledTextW = Math.round(font.width(this.label) * textScale);
            int centerX = x + width / 2;
            int lineY = y + 13;
            int lineColor = isHovered ? 0xCC55FFFF : 0x8838BDF8;

            graphics.fill(x + 4, lineY, centerX - scaledTextW / 2 - 8, lineY + 1, lineColor);
            graphics.fill(centerX + scaledTextW / 2 + 8, lineY, x + width - 4, lineY + 1, lineColor);

            graphics.pose().pushMatrix();
            graphics.pose().translate((float) centerX, (float) (y + 8));
            graphics.pose().scale(textScale, textScale);
            graphics.centeredText(font, this.label, 0, 0, 0xFF55FFFF);
            graphics.pose().popMatrix();
        }

        @Override
        public @NonNull List children() {
            return List.of(this.clickTarget);
        }
    }

    private static class CategoryHeaderEntry extends ConfigEntry {
        private final boolean collapsible;
        private final Component label;
        private final AbstractButton clickTarget;

        CategoryHeaderEntry(String title, boolean collapsible, boolean collapsed, Runnable onToggle) {
            super(title, "");
            this.collapsible = collapsible;
            String displayTitle = collapsible ? ((collapsed ? "▶ " : "▼ ") + title) : title;
            this.label = Component.literal(displayTitle).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
            this.clickTarget = (collapsible && onToggle != null)
                    ? createHeaderClickTarget(this.label, onToggle)
                    : null;
        }

        @Override
        public void extractContent(@NonNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean isHovered, float partialTick) {
            Font font = Minecraft.getInstance().font;
            int x = this.getX();
            int y = this.getY();
            int width = this.getWidth();
            if (this.clickTarget != null) {
                this.clickTarget.setWidth(Math.max(40, width - 8));
                renderWidgetAt(this.clickTarget, x + 4, y + 2, graphics, mouseX, mouseY, partialTick);
            }
            int textW = font.width(this.label);
            int centerX = x + width / 2;
            int lineY = y + 13;
            int lineColor = (this.collapsible && isHovered) ? 0xAA99AABB : 0x668899AA;
            graphics.fill(x + 4, lineY, centerX - textW / 2 - 6, lineY + 1, lineColor);
            graphics.fill(centerX + textW / 2 + 6, lineY, x + width - 4, lineY + 1, lineColor);
            graphics.centeredText(font, this.label, centerX, y + 9, 0xFFFFD54F);
        }

        @Override
        public @NonNull List children() {
            return this.clickTarget != null ? List.of(this.clickTarget) : Collections.emptyList();
        }
    }

    public static class ToggleEntry extends ConfigEntry {
        private final BooleanSupplier getter;
        private final BooleanConsumer setter;
        private final BooleanSupplier defaultGetter;
        private final Button button;
        private final Button resetBtn;

        public ToggleEntry(String title, String desc, BooleanSupplier getter, BooleanConsumer setter, BooleanSupplier defaultGetter) {
            super(title, desc);
            this.getter = getter;
            this.setter = setter;
            this.defaultGetter = defaultGetter;
            this.button = Button.builder(formatToggleLabel(getter.getAsBoolean()), btn -> {
                boolean next = !this.getter.getAsBoolean();
                this.setter.accept(next);
                btn.setMessage(formatToggleLabel(next));
                notifyScreenChanged();
            }).bounds(0, 0, 56, 20).build();
            this.resetBtn = Button.builder(Component.literal("↺"), _ -> {
                boolean def = this.defaultGetter.getAsBoolean();
                this.setter.accept(def);
                this.button.setMessage(formatToggleLabel(def));
                notifyScreenChanged();
            }).bounds(0, 0, 18, 20).build();
        }

        private static Component formatToggleLabel(boolean enabled) {
            return enabled
                    ? Component.literal("ON").withStyle(ChatFormatting.GREEN)
                    : Component.literal("OFF").withStyle(ChatFormatting.RED);
        }

        @Override
        public void extractContent(@NonNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean isHovered, float partialTick) {
            int y = this.getY();
            boolean active = this.isDependencyActive();
            int resetX = beginRow(graphics, Minecraft.getInstance().font, 76, isHovered);
            this.button.active = active;
            renderWidgetAt(this.button, resetX - 58, y + 3, graphics, mouseX, mouseY, partialTick);
            this.resetBtn.active = active && this.getter.getAsBoolean() != this.defaultGetter.getAsBoolean();
            renderWidgetAt(this.resetBtn, resetX, y + 3, graphics, mouseX, mouseY, partialTick);
        }

        @Override
        public @NonNull List children() {
            return List.of(this.button, this.resetBtn);
        }
    }

    public static class CycleOptionEntry extends ConfigEntry {
        private final Button button;
        private final Button resetBtn;
        private final BooleanSupplier isModified;

        public CycleOptionEntry(String title, String desc, StringSupplier labelSupplier, Runnable onCycle, Runnable onReset, BooleanSupplier isModified) {
            super(title, desc);
            this.isModified = isModified;
            this.button = Button.builder(Component.literal(labelSupplier.get()), btn -> {
                onCycle.run();
                btn.setMessage(Component.literal(labelSupplier.get()));
                notifyScreenChanged();
            }).bounds(0, 0, 106, 20).build();
            this.resetBtn = Button.builder(Component.literal("↺"), _ -> {
                onReset.run();
                this.button.setMessage(Component.literal(labelSupplier.get()));
                notifyScreenChanged();
            }).bounds(0, 0, 18, 20).build();
        }

        @Override
        public void extractContent(@NonNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean isHovered, float partialTick) {
            int y = this.getY();
            boolean active = this.isDependencyActive();
            int resetX = beginRow(graphics, Minecraft.getInstance().font, 126, isHovered);
            this.button.active = active;
            renderWidgetAt(this.button, resetX - 108, y + 3, graphics, mouseX, mouseY, partialTick);
            this.resetBtn.active = active && this.isModified.getAsBoolean();
            renderWidgetAt(this.resetBtn, resetX, y + 3, graphics, mouseX, mouseY, partialTick);
        }

        @Override
        public @NonNull List children() {
            return List.of(this.button, this.resetBtn);
        }
    }

    public static class IntSliderEntry extends ConfigEntry {
        private final IntSupplier getter;
        private final IntConsumer setter;
        private final IntSupplier defaultGetter;
        private final IntSupplier maxSupplier;
        private final IntSliderWidget slider;
        private final Button resetBtn;

        public IntSliderEntry(String title, String desc, int min, IntSupplier maxSupplier, String suffix, IntSupplier getter, IntConsumer setter, IntSupplier defaultGetter) {
            super(title, desc);
            this.getter = getter;
            this.setter = setter;
            this.defaultGetter = defaultGetter;
            this.maxSupplier = maxSupplier;
            this.slider = new IntSliderWidget(min, maxSupplier.getAsInt(), suffix, getter.getAsInt(), setter);
            this.resetBtn = Button.builder(Component.literal("↺"), _ -> {
                int def = Math.min(this.defaultGetter.getAsInt(), this.maxSupplier.getAsInt());
                this.setter.accept(def);
                this.slider.setMax(this.maxSupplier.getAsInt(), def);
            }).bounds(0, 0, 18, 20).build();
        }

        @Override
        public void extractContent(@NonNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean isHovered, float partialTick) {
            int y = this.getY();
            boolean active = this.isDependencyActive();
            int currentMax = this.maxSupplier.getAsInt();
            int currentVal = this.getter.getAsInt();
            if (currentVal > currentMax) {
                currentVal = currentMax;
                this.setter.accept(currentVal);
            }
            this.slider.setMax(currentMax, currentVal);
            this.slider.active = active;
            int resetX = beginRow(graphics, Minecraft.getInstance().font, 126, isHovered);
            renderWidgetAt(this.slider, resetX - 108, y + 3, graphics, mouseX, mouseY, partialTick);
            this.resetBtn.active = active && currentVal != Math.min(this.defaultGetter.getAsInt(), currentMax);
            renderWidgetAt(this.resetBtn, resetX, y + 3, graphics, mouseX, mouseY, partialTick);
        }

        @Override
        public @NonNull List children() {
            return List.of(this.slider, this.resetBtn);
        }
    }

    public static class OffsetEntry extends ConfigEntry {
        private final int min;
        private final IntSupplier maxSupplier;
        private final IntSupplier getter;
        private final IntConsumer setter;
        private final IntSupplier defaultGetter;
        private final EditBox textField;
        private final IntSliderWidget slider;
        private final Button modeToggleBtn;
        private final Button resetBtn;
        private boolean typingMode = false;

        public OffsetEntry(String title, String desc, int min, IntSupplier maxSupplier, String suffix, IntSupplier getter, IntConsumer setter, IntSupplier defaultGetter) {
            super(title, desc);
            this.min = min;
            this.maxSupplier = maxSupplier;
            this.getter = getter;
            this.setter = setter;
            this.defaultGetter = defaultGetter;
            Font font = Minecraft.getInstance().font;
            int initialMax = Math.max(min, maxSupplier.getAsInt());
            int initial = Mth.clamp(getter.getAsInt(), min, initialMax);
            this.textField = new EditBox(font, 0, 0, 82, 18, Component.literal(title));
            this.textField.setValue(String.valueOf(initial));
            this.slider = new IntSliderWidget(min, initialMax, suffix, initial, val -> {
                this.setter.accept(val);
                if (!this.textField.getValue().equals(String.valueOf(val))) {
                    this.textField.setValue(String.valueOf(val));
                }
            });
            this.textField.setResponder(raw -> {
                if (!this.typingMode) return;
                String cleaned = raw.trim();
                if (cleaned.isEmpty() || cleaned.equals("-")) return;
                try {
                    int currentMax = Math.max(this.min, this.maxSupplier.getAsInt());
                    int parsed = Mth.clamp(Integer.parseInt(cleaned), this.min, currentMax);
                    this.setter.accept(parsed);
                    this.slider.setMax(currentMax, parsed);
                } catch (NumberFormatException ignored) {
                }
            });
            this.modeToggleBtn = Button.builder(Component.literal("✎"), btn -> {
                this.typingMode = !this.typingMode;
                btn.setMessage(Component.literal(this.typingMode ? "⇄" : "✎"));
                if (this.typingMode) {
                    this.textField.setValue(String.valueOf(this.getter.getAsInt()));
                } else {
                    int currentMax = Math.max(this.min, this.maxSupplier.getAsInt());
                    this.slider.setMax(currentMax, Mth.clamp(this.getter.getAsInt(), this.min, currentMax));
                }
            }).bounds(0, 0, 20, 20).build();
            this.resetBtn = Button.builder(Component.literal("↺"), _ -> {
                int currentMax = Math.max(this.min, this.maxSupplier.getAsInt());
                int def = Mth.clamp(this.defaultGetter.getAsInt(), this.min, currentMax);
                this.setter.accept(def);
                this.slider.setMax(currentMax, def);
                this.textField.setValue(String.valueOf(def));
            }).bounds(0, 0, 18, 20).build();
        }

        @Override
        public void extractContent(@NonNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean isHovered, float partialTick) {
            int y = this.getY();
            boolean active = this.isDependencyActive();
            int currentMax = Math.max(this.min, this.maxSupplier.getAsInt());
            int currentVal = Mth.clamp(this.getter.getAsInt(), this.min, currentMax);
            if (currentVal != this.getter.getAsInt()) {
                this.setter.accept(currentVal);
            }
            this.slider.setMax(currentMax, currentVal);
            int resetX = beginRow(graphics, Minecraft.getInstance().font, 126, isHovered);
            int btnX = resetX - 22;
            int inputX = btnX - 84;
            int clampedDef = Mth.clamp(this.defaultGetter.getAsInt(), this.min, currentMax);
            this.resetBtn.active = active && currentVal != clampedDef;
            this.modeToggleBtn.active = active;
            this.slider.active = active;
            this.textField.setEditable(active);
            renderWidgetAt(this.resetBtn, resetX, y + 3, graphics, mouseX, mouseY, partialTick);
            renderWidgetAt(this.modeToggleBtn, btnX, y + 3, graphics, mouseX, mouseY, partialTick);
            if (this.typingMode) {
                renderWidgetAt(this.textField, inputX, y + 4, graphics, mouseX, mouseY, partialTick);
            } else {
                this.slider.setWidth(82);
                renderWidgetAt(this.slider, inputX, y + 3, graphics, mouseX, mouseY, partialTick);
            }
        }

        @Override
        public @NonNull List children() {
            return this.typingMode
                    ? List.of(this.textField, this.modeToggleBtn, this.resetBtn)
                    : List.of(this.slider, this.modeToggleBtn, this.resetBtn);
        }
    }

    private static class IntSliderWidget extends AbstractSliderButton {
        private final int min;
        private final String suffix;
        private final IntConsumer setter;
        private int max;

        public IntSliderWidget(int min, int max, String suffix, int initialValue, IntConsumer setter) {
            super(0, 0, 106, 20, Component.empty(), max <= min ? 1.0 : Mth.clamp((double) (initialValue - min) / (max - min), 0.0, 1.0));
            this.min = min;
            this.max = Math.max(min, max);
            this.suffix = suffix;
            this.setter = setter;
            this.updateMessage();
        }

        public void setMax(int newMax, int currentVal) {
            int safeMax = Math.max(this.min, newMax);
            if (this.max != safeMax || getIntValue() != currentVal) {
                this.max = safeMax;
                this.setFromInt(currentVal);
            }
        }

        public void setFromInt(int val) {
            this.value = (this.max <= this.min) ? 1.0 : Mth.clamp((double) (val - this.min) / (this.max - this.min), 0.0, 1.0);
            this.updateMessage();
        }

        private int getIntValue() {
            return (int) Math.round(Mth.lerp(this.value, this.min, this.max));
        }

        @Override
        protected void updateMessage() {
            this.setMessage(Component.literal(getIntValue() + this.suffix));
        }

        @Override
        protected void applyValue() {
            this.setter.accept(getIntValue());
        }
    }

    public static class ActionEntry extends ConfigEntry {
        private final Button button;

        public ActionEntry(String title, String desc, String buttonLabel, Runnable onClick) {
            super(title, desc);
            this.button = Button.builder(Component.literal(buttonLabel), _ -> onClick.run())
                    .bounds(0, 0, 106, 20)
                    .build();
        }

        @Override
        public void extractContent(@NonNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean isHovered, float partialTick) {
            int y = this.getY();
            this.button.active = this.isDependencyActive();
            int resetX = beginRow(graphics, Minecraft.getInstance().font, 126, isHovered);
            renderWidgetAt(this.button, resetX - 108, y + 3, graphics, mouseX, mouseY, partialTick);
        }

        @Override
        public @NonNull List children() {
            return List.of(this.button);
        }
    }

    public class KeybindEntry extends ConfigEntry {
        private final KeyMapping key;
        private final Button bindBtn;
        private final Button resetBtn;

        public KeybindEntry(String title, String desc, KeyMapping key) {
            super(title, desc);
            this.key = key;
            Component initialLabel = key != null ? key.getTranslatedKeyMessage() : Component.literal("Unbound");
            this.bindBtn = Button.builder(initialLabel, btn -> {
                if (key == null) return;
                BaseConfigScreen.this.rebindingKey = key;
                BaseConfigScreen.this.rebindingButton = btn;
                btn.setMessage(Component.literal("> ").withStyle(ChatFormatting.YELLOW)
                        .append(key.getTranslatedKeyMessage().copy().withStyle(ChatFormatting.WHITE, ChatFormatting.UNDERLINE))
                        .append(Component.literal(" <").withStyle(ChatFormatting.YELLOW)));
            }).bounds(0, 0, 84, 20).build();
            this.resetBtn = Button.builder(Component.literal("↺"), _ -> {
                if (this.key == null) return;
                this.key.setKey(this.key.getDefaultKey());
                KeyMapping.resetMapping();
                BaseConfigScreen.this.minecraft.options.save();
                this.bindBtn.setMessage(this.key.getTranslatedKeyMessage());
            }).bounds(0, 0, 18, 20).build();
        }

        @Override
        public void extractContent(@NonNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean isHovered, float partialTick) {
            int y = this.getY();
            int resetX = beginRow(graphics, Minecraft.getInstance().font, 104, isHovered);
            renderWidgetAt(this.bindBtn, resetX - 86, y + 3, graphics, mouseX, mouseY, partialTick);
            this.resetBtn.active = this.key != null && !this.key.isDefault();
            renderWidgetAt(this.resetBtn, resetX, y + 3, graphics, mouseX, mouseY, partialTick);
        }

        @Override
        public @NonNull List children() {
            return List.of(this.bindBtn, this.resetBtn);
        }
    }
}