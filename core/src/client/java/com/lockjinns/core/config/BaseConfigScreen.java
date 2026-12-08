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
    private TagListEntry activeTagEntry = null;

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
        this.activeTagEntry = null;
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

    public TagListEntry tagList(
            String title,
            String desc,
            String placeholder,
            Supplier<List<String>> listGetter,
            Supplier<List<String>> suggestionsSupplier,
            Predicate<String> validator,
            Runnable onChanged,
            Supplier<List<String>> defaultGetter
    ) {
        return new TagListEntry(title, desc, placeholder, listGetter, suggestionsSupplier, validator, onChanged, defaultGetter);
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
        if (this.activeTagEntry != null && this.activeTagEntry.handleDropdownKey(event.key())) {
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.@NonNull MouseButtonEvent event, boolean doubleClick) {
        if (this.activeTagEntry != null && this.activeTagEntry.handleDropdownClick(event.x(), event.y(), event.button())) {
            return true;
        }
        boolean handled = super.mouseClicked(event, doubleClick);
        if (!handled && this.activeTagEntry != null && !this.activeTagEntry.isMouseOverInputOrDropdown(event.x(), event.y())) {
            this.activeTagEntry.dismissDropdown();
        }
        return handled;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (this.activeTagEntry != null && this.activeTagEntry.handleDropdownScroll(mouseX, mouseY, scrollY)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void extractRenderState(@NonNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        graphics.centeredText(this.font, this.title, this.width / 2, 8, 0xFFFFFFFF);
        if (this.activeTagEntry != null) {
            this.activeTagEntry.renderDropdownOverlay(graphics, mouseX, mouseY);
        }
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
        this.activeTagEntry = null;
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
                boolean isCollapsed = collapsedModules.contains(group.moduleName);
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
            boolean groupCollapsed = group.collapsible && collapsedGroups.contains(groupKey);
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
                if (matchedEntry instanceof TagListEntry tagEntry) {
                    tagEntry.appendItemRows(this.list);
                }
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

    private static class BlacklistChipEntry extends ConfigEntry {
        private final String entryLabel;
        private final BooleanSupplier activeSupplier;
        private final Button removeBtn;

        BlacklistChipEntry(String entryLabel, BooleanSupplier activeSupplier, Runnable onRemove) {
            super(entryLabel, "");
            this.entryLabel = entryLabel;
            this.activeSupplier = activeSupplier;
            this.removeBtn = Button.builder(Component.literal("×").withStyle(ChatFormatting.RED), _ -> onRemove.run())
                    .bounds(0, 0, 20, 20)
                    .build();
        }

        @Override
        public void extractContent(@NonNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean isHovered, float partialTick) {
            Font font = Minecraft.getInstance().font;
            int x = this.getX();
            int y = this.getY();
            int width = this.getWidth();
            boolean active = this.activeSupplier.getAsBoolean();

            graphics.fill(x + 12, y + 2, x + width - 26, y + 22, active ? 0x661E293B : 0x44111827);
            int accentColor = this.entryLabel.startsWith("#") ? 0xFF38BDF8 : 0xFF94A3B8;
            graphics.fill(x + 12, y + 2, x + 14, y + 22, active ? accentColor : 0xFF4B5563);

            int textColor = !active ? 0xFF6B7280 : (this.entryLabel.startsWith("#") ? 0xFF38BDF8 : 0xFFF1F5F9);
            String trimmed = font.plainSubstrByWidth(this.entryLabel, Math.max(20, width - 48));
            graphics.text(font, trimmed, x + 19, y + 8, textColor, false);

            this.removeBtn.active = active;
            renderWidgetAt(this.removeBtn, x + width - 22, y + 2, graphics, mouseX, mouseY, partialTick);
        }

        @Override
        public @NonNull List children() {
            return List.of(this.removeBtn);
        }
    }

    public class TagListEntry extends ConfigEntry {
        private static final int MAX_VISIBLE_SUGGESTIONS = 6;
        private final Supplier<List<String>> listGetter;
        private final Supplier<List<String>> suggestionsSupplier;
        private final Predicate<String> validator;
        private final Runnable onChanged;
        private final Supplier<List<String>> defaultGetter;
        private final EditBox inputBox;
        private final Button addBtn;
        private final Button resetBtn;
        private final AbstractButton[] suggestionButtons = new AbstractButton[MAX_VISIBLE_SUGGESTIONS];
        private final List<String> filteredSuggestions = new ArrayList<>();
        private int selectedSuggestionIndex = 0;
        private int suggestionScrollOffset = 0;
        private int dropdownX = 0;
        private int dropdownY = 0;

        public TagListEntry(
                String title,
                String desc,
                String placeholder,
                Supplier<List<String>> listGetter,
                Supplier<List<String>> suggestionsSupplier,
                Predicate<String> validator,
                Runnable onChanged,
                Supplier<List<String>> defaultGetter
        ) {
            super(title, desc);
            this.listGetter = listGetter;
            this.suggestionsSupplier = suggestionsSupplier;
            this.validator = validator != null ? validator : s -> !s.isEmpty();
            this.onChanged = onChanged;
            this.defaultGetter = defaultGetter;

            Font font = Minecraft.getInstance().font;
            this.inputBox = new EditBox(font, 0, 0, 128, 18, Component.literal(title));
            this.inputBox.setMaxLength(160);
            this.inputBox.setHint(Component.literal(placeholder).withStyle(ChatFormatting.DARK_GRAY));
            this.inputBox.setResponder(raw -> {
                updateFilteredSuggestions(raw);
                if (!this.filteredSuggestions.isEmpty()) {
                    BaseConfigScreen.this.activeTagEntry = this;
                }
            });

            this.addBtn = Button.builder(Component.literal("+"), _ -> commitCurrentInput())
                    .bounds(0, 0, 20, 20)
                    .build();

            this.resetBtn = Button.builder(Component.literal("↺"), _ -> {
                List<String> target = this.listGetter.get();
                target.clear();
                target.addAll(this.defaultGetter.get());
                this.inputBox.setValue("");
                dismissDropdown();
                if (this.onChanged != null) this.onChanged.run();
                notifyScreenChanged();
            }).bounds(0, 0, 18, 20).build();

            for (int i = 0; i < this.suggestionButtons.length; i++) {
                this.suggestionButtons[i] = BaseConfigScreen.this.addRenderableWidget(createSuggestionButton(i));
            }
        }

        private static String normalizeIdOrTag(String raw) {
            if (raw == null) return "";
            String trimmed = raw.trim();
            if (trimmed.isEmpty()) return "";
            int bracketIdx = trimmed.indexOf('[');
            String basePart = (bracketIdx >= 0 ? trimmed.substring(0, bracketIdx) : trimmed).trim().toLowerCase(Locale.ROOT);
            String nbtPart = bracketIdx >= 0 ? trimmed.substring(bracketIdx).trim() : "";
            if (basePart.isEmpty()) return "";
            boolean isTag = basePart.startsWith("#");
            String body = isTag ? basePart.substring(1).trim() : basePart;
            if (body.isEmpty()) return "";
            if (!body.contains(":")) {
                body = "minecraft:" + body;
            }
            return (isTag ? "#" : "") + body + nbtPart;
        }

        private AbstractButton createSuggestionButton(int slotIdx) {
            AbstractButton btn = new AbstractButton(0, 0, 160, 14, Component.empty()) {
                @Override
                public void onPress(@NonNull InputWithModifiers modifiers) {
                    int actualIdx = TagListEntry.this.suggestionScrollOffset + slotIdx;
                    if (actualIdx >= 0 && actualIdx < TagListEntry.this.filteredSuggestions.size()) {
                        selectSuggestion(TagListEntry.this.filteredSuggestions.get(actualIdx));
                    }
                }

                @Override
                protected void extractContents(@NonNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
                    // Visuals are drawn on top in renderDropdownOverlay
                }

                @Override
                protected void updateWidgetNarration(@NonNull NarrationElementOutput output) {
                    this.defaultButtonNarrationText(output);
                }
            };
            btn.visible = false;
            btn.active = false;
            return btn;
        }

        private void dismissDropdown() {
            this.filteredSuggestions.clear();
            this.selectedSuggestionIndex = 0;
            this.suggestionScrollOffset = 0;
            for (AbstractButton btn : this.suggestionButtons) {
                if (btn != null) {
                    btn.visible = false;
                    btn.active = false;
                }
            }
            if (BaseConfigScreen.this.activeTagEntry == this) {
                BaseConfigScreen.this.activeTagEntry = null;
            }
        }

        private boolean isMouseOverInputOrDropdown(double mx, double my) {
            if (this.inputBox.isMouseOver(mx, my)) return true;
            for (AbstractButton btn : this.suggestionButtons) {
                if (btn != null && btn.visible && btn.isMouseOver(mx, my)) return true;
            }
            return false;
        }

        private void commitCurrentInput() {
            addEntryValue(this.inputBox.getValue());
        }

        private boolean isValidCandidate(String raw) {
            String normalized = normalizeIdOrTag(raw);
            return !normalized.isEmpty() && this.validator.test(normalized);
        }

        private void addEntryValue(String raw) {
            String normalized = normalizeIdOrTag(raw);
            if (normalized.isEmpty() || !this.validator.test(normalized)) {
                return;
            }
            List<String> target = this.listGetter.get();
            if (!target.contains(normalized)) {
                target.add(normalized);
                if (this.onChanged != null) this.onChanged.run();
            }
            this.inputBox.setValue("");
            this.filteredSuggestions.clear();
            BaseConfigScreen.this.activeTagEntry = null;
            notifyScreenChanged();
        }

        private void updateFilteredSuggestions(String raw) {
            this.filteredSuggestions.clear();
            this.selectedSuggestionIndex = 0;
            this.suggestionScrollOffset = 0;
            if (!this.isDependencyActive()) return;
            String trimmedRaw = raw == null ? "" : raw.trim();
            if (trimmedRaw.isEmpty()) return;

            int bracketIdx = trimmedRaw.indexOf('[');
            if (bracketIdx > 0 && !trimmedRaw.contains("]")) {
                String baseItem = normalizeIdOrTag(trimmedRaw.substring(0, bracketIdx));
                String compQuery = trimmedRaw.substring(bracketIdx + 1).toLowerCase(Locale.ROOT);
                if (!compQuery.contains("=") && !compQuery.contains(",")) {
                    String compNoNs = compQuery.startsWith("minecraft:") ? compQuery.substring("minecraft:".length()) : compQuery;
                    for (net.minecraft.resources.Identifier compId : net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_TYPE.keySet()) {
                        String fullComp = compId.toString();
                        String shortComp = compId.getPath();
                        if (fullComp.startsWith(compQuery) || shortComp.startsWith(compNoNs)) {
                            this.filteredSuggestions.add(baseItem + "[" + shortComp + "=");
                        }
                    }
                    Collections.sort(this.filteredSuggestions);
                }
                return;
            }

            String q = trimmedRaw.toLowerCase(Locale.ROOT);
            String qNoHash = q.startsWith("#") ? q.substring(1) : q;
            List<String> existing = this.listGetter.get();
            List<String> all = this.suggestionsSupplier.get();

            List<String> prefixMatches = new ArrayList<>();
            List<String> containsMatches = new ArrayList<>();
            for (String candidate : all) {
                if (existing.contains(candidate)) continue;
                String lower = candidate.toLowerCase(Locale.ROOT);
                String lowerNoHash = lower.startsWith("#") ? lower.substring(1) : lower;
                if (q.startsWith("#") && !lower.startsWith("#")) continue;
                if (lower.startsWith(q) || lowerNoHash.startsWith(qNoHash)) {
                    prefixMatches.add(candidate);
                } else if (lower.contains(qNoHash)) {
                    containsMatches.add(candidate);
                }
            }
            this.filteredSuggestions.addAll(prefixMatches);
            this.filteredSuggestions.addAll(containsMatches);
        }

        private void appendItemRows(ConfigListWidget targetList) {
            List<String> items = this.listGetter.get();
            for (int i = 0; i < items.size(); i++) {
                final int idx = i;
                String label = items.get(i);
                targetList.addConfigEntry(new BlacklistChipEntry(label, this::isDependencyActive, () -> {
                    List<String> current = this.listGetter.get();
                    if (idx < current.size()) {
                        current.remove(idx);
                        if (this.onChanged != null) this.onChanged.run();
                        updateFilteredSuggestions(this.inputBox.getValue());
                        notifyScreenChanged();
                    }
                }));
            }
        }

        private void selectSuggestion(String chosen) {
            if (chosen.endsWith("=")) {
                this.inputBox.setValue(chosen);
                this.inputBox.setFocused(true);
                updateFilteredSuggestions(chosen);
                BaseConfigScreen.this.activeTagEntry = this;
            } else {
                addEntryValue(chosen);
            }
        }

        private void ensureSelectedSuggestionVisible() {
            int total = this.filteredSuggestions.size();
            if (total <= MAX_VISIBLE_SUGGESTIONS) {
                this.suggestionScrollOffset = 0;
                return;
            }
            if (this.selectedSuggestionIndex < this.suggestionScrollOffset) {
                this.suggestionScrollOffset = this.selectedSuggestionIndex;
            } else if (this.selectedSuggestionIndex >= this.suggestionScrollOffset + MAX_VISIBLE_SUGGESTIONS) {
                this.suggestionScrollOffset = this.selectedSuggestionIndex - MAX_VISIBLE_SUGGESTIONS + 1;
            }
            this.suggestionScrollOffset = Mth.clamp(this.suggestionScrollOffset, 0, total - MAX_VISIBLE_SUGGESTIONS);
        }

        public boolean handleDropdownScroll(double mx, double my, double scrollY) {
            if (!this.isDependencyActive() || this.filteredSuggestions.size() <= MAX_VISIBLE_SUGGESTIONS) {
                return false;
            }
            int dropW = 160;
            int dropH = MAX_VISIBLE_SUGGESTIONS * 14;
            if (mx < this.dropdownX || mx > this.dropdownX + dropW || my < this.dropdownY || my > this.dropdownY + dropH) {
                return false;
            }
            int maxOffset = this.filteredSuggestions.size() - MAX_VISIBLE_SUGGESTIONS;
            int step = scrollY > 0 ? -1 : 1;
            this.suggestionScrollOffset = Mth.clamp(this.suggestionScrollOffset + step, 0, maxOffset);
            return true;
        }

        public boolean handleDropdownKey(int keyCode) {
            if (!this.isDependencyActive() || this.filteredSuggestions.isEmpty()) {
                return false;
            }
            if (keyCode == InputConstants.KEY_ESCAPE) {
                dismissDropdown();
                return true;
            }
            if (keyCode == InputConstants.KEY_DOWN) {
                this.inputBox.setFocused(true);
                this.selectedSuggestionIndex = (this.selectedSuggestionIndex + 1) % this.filteredSuggestions.size();
                ensureSelectedSuggestionVisible();
                return true;
            }
            if (keyCode == InputConstants.KEY_UP) {
                this.inputBox.setFocused(true);
                this.selectedSuggestionIndex = (this.selectedSuggestionIndex - 1 + this.filteredSuggestions.size()) % this.filteredSuggestions.size();
                ensureSelectedSuggestionVisible();
                return true;
            }
            if (keyCode == InputConstants.KEY_RETURN || keyCode == 335) {
                int idx = Mth.clamp(this.selectedSuggestionIndex, 0, this.filteredSuggestions.size() - 1);
                selectSuggestion(this.filteredSuggestions.get(idx));
                return true;
            }
            if (keyCode == InputConstants.KEY_TAB) {
                int idx = Mth.clamp(this.selectedSuggestionIndex, 0, this.filteredSuggestions.size() - 1);
                this.inputBox.setValue(this.filteredSuggestions.get(idx));
                this.inputBox.setFocused(true);
                return true;
            }
            return false;
        }

        public boolean handleDropdownClick(double mx, double my, int button) {
            if (button != 0 || !this.isDependencyActive() || this.filteredSuggestions.isEmpty()) {
                return false;
            }
            int dropW = 160;
            int visibleCount = Math.min(MAX_VISIBLE_SUGGESTIONS, this.filteredSuggestions.size());
            for (int i = 0; i < visibleCount; i++) {
                int actualIdx = this.suggestionScrollOffset + i;
                if (actualIdx >= this.filteredSuggestions.size()) break;
                int rowTop = this.dropdownY + (i * 14);
                int rowBottom = rowTop + 14;
                if (mx >= this.dropdownX && mx <= this.dropdownX + dropW && my >= rowTop && my <= rowBottom) {
                    selectSuggestion(this.filteredSuggestions.get(actualIdx));
                    return true;
                }
            }
            return false;
        }

        public void renderDropdownOverlay(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
            int total = this.filteredSuggestions.size();
            boolean show = this.isDependencyActive() && total > 0;
            int visibleCount = Math.min(MAX_VISIBLE_SUGGESTIONS, total);
            this.suggestionScrollOffset = total > MAX_VISIBLE_SUGGESTIONS
                    ? Mth.clamp(this.suggestionScrollOffset, 0, total - MAX_VISIBLE_SUGGESTIONS)
                    : 0;

            for (int i = 0; i < this.suggestionButtons.length; i++) {
                AbstractButton btn = this.suggestionButtons[i];
                if (btn == null) continue;
                if (show && i < visibleCount) {
                    btn.visible = true;
                    btn.active = true;
                    btn.setX(this.dropdownX);
                    btn.setY(this.dropdownY + (i * 14));
                } else {
                    btn.visible = false;
                    btn.active = false;
                }
            }
            if (!show) {
                return;
            }

            Font font = Minecraft.getInstance().font;
            int dropW = 160;
            boolean hasScrollbar = total > MAX_VISIBLE_SUGGESTIONS;
            int textMaxW = hasScrollbar ? (dropW - 14) : (dropW - 10);
            int cursorY = this.dropdownY;

            for (int i = 0; i < visibleCount; i++) {
                int actualIdx = this.suggestionScrollOffset + i;
                String suggestion = this.filteredSuggestions.get(actualIdx);
                int rowTop = cursorY;
                int rowBottom = rowTop + 14;
                boolean rowHover = mouseX >= this.dropdownX && mouseX <= this.dropdownX + dropW && mouseY >= rowTop && mouseY <= rowBottom;
                if (rowHover) {
                    this.selectedSuggestionIndex = actualIdx;
                }
                boolean highlighted = (actualIdx == this.selectedSuggestionIndex);
                graphics.fill(this.dropdownX, rowTop, this.dropdownX + dropW, rowBottom, highlighted ? 0xF51E293B : 0xF0090D16);
                graphics.fill(this.dropdownX, rowTop, this.dropdownX + 2, rowBottom, highlighted ? 0xFF7DD3FC : 0xFF38BDF8);
                graphics.fill(this.dropdownX, rowBottom - 1, this.dropdownX + dropW, rowBottom, 0x4438BDF8);
                String trimmed = font.plainSubstrByWidth(suggestion, textMaxW);
                graphics.text(font, trimmed, this.dropdownX + 5, rowTop + 3, highlighted ? 0xFFFFFFFF : 0xFFE2E8F0, false);
                cursorY += 14;
            }

            if (hasScrollbar) {
                int totalH = visibleCount * 14;
                int trackX = this.dropdownX + dropW - 4;
                graphics.fill(trackX, this.dropdownY, trackX + 3, this.dropdownY + totalH, 0x660F172A);
                int thumbH = Math.max(10, Math.round((visibleCount / (float) total) * totalH));
                int maxScroll = total - visibleCount;
                int thumbY = this.dropdownY + Math.round((this.suggestionScrollOffset / (float) maxScroll) * (totalH - thumbH));
                graphics.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, 0xCC38BDF8);
            }
        }

        @Override
        public boolean keyPressed(@NonNull KeyEvent event) {
            if (this.inputBox.isFocused()) {
                if (handleDropdownKey(event.key())) {
                    return true;
                }
                if (event.key() == InputConstants.KEY_RETURN || event.key() == 335) {
                    commitCurrentInput();
                    return true;
                }
            }
            return super.keyPressed(event);
        }

        @Override
        public void extractContent(@NonNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean isHovered, float partialTick) {
            Font font = Minecraft.getInstance().font;
            int x = this.getX();
            int y = this.getY();
            int width = this.getWidth();
            boolean active = this.isDependencyActive();

            int controlsW = 172;
            if (isHovered && active) {
                graphics.fill(x, y, x + width, y + this.getHeight(), 0x22FFFFFF);
            }
            drawLeftLabel(graphics, font, x + 6, y + 2, width - controlsW - 18, isHovered, active);

            int resetX = x + width - 22;
            int addX = resetX - 22;
            int inputX = addX - 130;

            this.resetBtn.active = active && !this.listGetter.get().equals(this.defaultGetter.get());
            this.addBtn.active = active && isValidCandidate(this.inputBox.getValue());
            this.inputBox.setEditable(active);

            renderWidgetAt(this.resetBtn, resetX, y + 3, graphics, mouseX, mouseY, partialTick);
            renderWidgetAt(this.addBtn, addX, y + 3, graphics, mouseX, mouseY, partialTick);
            renderWidgetAt(this.inputBox, inputX, y + 4, graphics, mouseX, mouseY, partialTick);

            this.dropdownX = inputX;
            int dropdownH = Math.min(MAX_VISIBLE_SUGGESTIONS, this.filteredSuggestions.size()) * 14;
            int belowY = y + 23;
            this.dropdownY = (belowY + dropdownH > BaseConfigScreen.this.height - 30)
                    ? Math.max(46, y - dropdownH - 1)
                    : belowY;
            if (active && !this.filteredSuggestions.isEmpty()) {
                BaseConfigScreen.this.activeTagEntry = this;
            } else {
                for (AbstractButton btn : this.suggestionButtons) {
                    if (btn != null) {
                        btn.visible = false;
                        btn.active = false;
                    }
                }
                if (BaseConfigScreen.this.activeTagEntry == this) {
                    BaseConfigScreen.this.activeTagEntry = null;
                }
            }
        }

        @Override
        public @NonNull List children() {
            return List.of(this.inputBox, this.addBtn, this.resetBtn);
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