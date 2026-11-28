package com.lockjinns.client.config;

import com.lockjinns.client.hud.TargetInfoHud;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@SuppressWarnings({"rawtypes", "unchecked"})
public class EntityPortraitConfigScreen extends Screen {
    private enum ViewMode {
        BROWSER,
        CATEGORY_BUILDER,
        EDITOR
    }

    private enum DropdownType {
        NONE,
        CATEGORY,
        MOB
    }

    private static class MobEntryInfo {
        final EntityType<?> type;
        final Identifier id;
        final String displayName;
        final boolean hasBabyVariant;

        MobEntryInfo(EntityType<?> type, Identifier id, String displayName, boolean hasBabyVariant) {
            this.type = type;
            this.id = id;
            this.displayName = displayName;
            this.hasBabyVariant = hasBabyVariant;
        }
    }

    private final Screen parent;
    private final List allMobs = new ArrayList();
    private final Map previewCache = new HashMap();

    private ViewMode viewMode = ViewMode.BROWSER;
    private DropdownType openDropdown = DropdownType.NONE;
    private int dropdownScrollOffset = 0;

    // Browser state
    private EditBox browserSearchBox;
    private BrowserListWidget browserListWidget;
    private String browserSearchQuery = "";
    private String pendingDeleteCategoryName = null;
    private Button browserDeleteConfirmBtn = null;
    private Button browserDeleteCancelBtn = null;

    // Category builder state
    private EditBox categoryNameBox;
    private EditBox builderSearchBox;
    private BrowserListWidget builderListWidget;
    private String editingCategoryOriginalName = null;
    private String builderCategoryName = "";
    private String builderSearchQuery = "";
    private final Set builderSelectedKeys = new LinkedHashSet();
    private String pendingAddConfirmKey = null;
    private boolean pendingBuilderDeleteConfirm = false;
    private Button pendingConfirmBtn = null;
    private Button pendingCancelBtn = null;

    // Editor state
    private boolean groupEditMode = false;
    private String activeGroupName = null;
    private String activeIndividualKey = "minecraft:zombie";
    private final Set excludedFromGroup = new LinkedHashSet();
    private int groupStackScrollOffset = 0;
    private final List groupPreviewKeys = new ArrayList();
    private EntityPortraitConfig.PortraitOverride working;
    private final Map editorInitialSnapshots = new HashMap();
    private long lastPreviewStep = 0L;

    private EditBox quickSearchBox;
    private String quickSearchQuery = "";
    private Button categoryDropdownBtn;
    private Button mobDropdownBtn;
    private Button variantToggleBtn;

    private EditBox scaleBox;
    private EditBox shiftXBox;
    private EditBox shiftYBox;
    private EditBox bottomDropBox;
    private EditBox lookXBox;
    private EditBox lookYBox;
    private boolean syncingParamBoxes = false;

    public EntityPortraitConfigScreen(Screen parent) {
        this(parent, resolveCrosshairLivingTarget());
    }

    public EntityPortraitConfigScreen(Screen parent, LivingEntity initialTarget) {
        super(Component.literal("Entity Portrait Calibration"));
        this.parent = parent;

        ClientLevel level = Minecraft.getInstance().level;
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            if (level != null) {
                try {
                    Entity test = type.create(level, EntitySpawnReason.LOAD);
                    if (test instanceof LivingEntity le) {
                        Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
                        boolean hasBaby = supportsBabyVariant(le);
                        allMobs.add(new MobEntryInfo(type, id, formatMobName(id.getPath()), hasBaby));
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        allMobs.sort(Comparator.comparing(m -> ((MobEntryInfo) m).displayName));

        if (initialTarget != null) {
            Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(initialTarget.getType());
            boolean isBaby = initialTarget.isBaby()
                    || (initialTarget instanceof net.minecraft.world.entity.monster.cubemob.AbstractCubeMob cm && cm.getSize() == 1);
            if (isBaby && !supportsBabyVariant(initialTarget)) {
                isBaby = false;
            }
            this.groupEditMode = false;
            this.activeIndividualKey = EntityPortraitConfig.getKey(id, isBaby);
            this.viewMode = ViewMode.EDITOR;
        }
    }

    private static boolean supportsBabyVariant(LivingEntity le) {
        String path = BuiltInRegistries.ENTITY_TYPE.getKey(le.getType()).getPath();
        // Exclude mobs that extend AgeableMob/AbstractPiglin in code but have no baby variant in-game
        if ("parrot".equals(path)
                || "wandering_trader".equals(path)
                || "piglin_brute".equals(path)
                || "tadpole".equals(path)
                || "frog".equals(path)) {
            return false;
        }
        if (le instanceof net.minecraft.world.entity.monster.cubemob.AbstractCubeMob) {
            return true;
        }
        if (le instanceof AgeableMob ageable) {
            boolean wasBaby = ageable.isBaby();
            ageable.setBaby(true);
            boolean canBeBaby = ageable.isBaby();
            ageable.setBaby(wasBaby);
            return canBeBaby;
        }
        if (le instanceof net.minecraft.world.entity.monster.zombie.Zombie zombie) {
            boolean wasBaby = zombie.isBaby();
            zombie.setBaby(true);
            boolean canBeBaby = zombie.isBaby();
            zombie.setBaby(wasBaby);
            return canBeBaby;
        }
        if (le instanceof net.minecraft.world.entity.monster.piglin.AbstractPiglin piglin) {
            boolean wasBaby = piglin.isBaby();
            piglin.setBaby(true);
            boolean canBeBaby = piglin.isBaby();
            piglin.setBaby(wasBaby);
            return canBeBaby;
        }
        if (le instanceof net.minecraft.world.entity.monster.Zoglin zoglin) {
            boolean wasBaby = zoglin.isBaby();
            zoglin.setBaby(true);
            boolean canBeBaby = zoglin.isBaby();
            zoglin.setBaby(wasBaby);
            return canBeBaby;
        }
        return false;
    }

    private static LivingEntity resolveCrosshairLivingTarget() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.hitResult instanceof EntityHitResult ehr) {
            Entity ent = ehr.getEntity();
            if (ent instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragonPart part && part.parentMob != null) {
                ent = part.parentMob;
            }
            if (ent instanceof LivingEntity living) {
                return living;
            }
        }
        return null;
    }

    private LivingEntity getOrCreatePreviewForKey(String key) {
        LivingEntity cached = (LivingEntity) previewCache.get(key);
        if (cached != null) {
            return cached;
        }
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return null;

        boolean isBaby = key.endsWith(":baby");
        String rawId = isBaby ? key.substring(0, key.length() - 5) : key;
        Identifier id = Identifier.tryParse(rawId);
        if (id == null) return null;

        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        if (type == null) return null;

        try {
            Entity created = type.create(level, EntitySpawnReason.LOAD);
            if (created instanceof LivingEntity le) {
                le.setId(-3000 - previewCache.size());
                if (le instanceof AgeableMob ageable) {
                    ageable.setBaby(isBaby);
                } else if (le instanceof net.minecraft.world.entity.monster.zombie.Zombie zombie) {
                    zombie.setBaby(isBaby);
                } else if (le instanceof net.minecraft.world.entity.monster.piglin.AbstractPiglin piglin) {
                    piglin.setBaby(isBaby);
                } else if (le instanceof net.minecraft.world.entity.monster.Zoglin zoglin) {
                    zoglin.setBaby(isBaby);
                } else if (le instanceof net.minecraft.world.entity.monster.cubemob.AbstractCubeMob cubeMob) {
                    int targetSize = isBaby ? 1 : 4;
                    cubeMob.setSize(targetSize, true);
                    if (cubeMob.getSize() != targetSize) {
                        Class<?> cls = cubeMob.getClass();
                        while (cls != null && cls != net.minecraft.world.entity.Mob.class && cls != Object.class) {
                            for (java.lang.reflect.Field f : cls.getDeclaredFields()) {
                                try {
                                    f.setAccessible(true);
                                    if (net.minecraft.network.syncher.EntityDataAccessor.class.isAssignableFrom(f.getType())) {
                                        Object rawAccessor = f.get(null);
                                        if (rawAccessor instanceof net.minecraft.network.syncher.EntityDataAccessor<?> acc
                                                && acc.serializer() == net.minecraft.network.syncher.EntityDataSerializers.INT) {
                                            net.minecraft.network.syncher.EntityDataAccessor intAcc =
                                                    (net.minecraft.network.syncher.EntityDataAccessor) acc;
                                            cubeMob.getEntityData().set(intAcc, targetSize);
                                            cubeMob.onSyncedDataUpdated(intAcc);
                                        }
                                    } else if (f.getType() == int.class && f.getName().toLowerCase(Locale.ROOT).contains("size")) {
                                        f.setInt(cubeMob, targetSize);
                                    }
                                } catch (Throwable ignored) {
                                }
                            }
                            if (cubeMob.getSize() == targetSize) {
                                break;
                            }
                            cls = cls.getSuperclass();
                        }
                    }
                }
                le.refreshDimensions();
                previewCache.put(key, le);
                return le;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    @Override
    protected void init() {
        EntityPortraitConfig.load();
        this.clearWidgets();
        this.openDropdown = DropdownType.NONE;

        if (this.viewMode == ViewMode.BROWSER) {
            initBrowserView();
        } else if (this.viewMode == ViewMode.CATEGORY_BUILDER) {
            initCategoryBuilderView();
        } else {
            initEditorView();
        }
    }
    // =========================================================================
// VIEW 1: MAIN BROWSER (SEARCH + CATEGORIES + ADULT & BABY LIVE MODELS)
// =========================================================================
    private void initBrowserView() {
        int centerX = this.width / 2;
        int totalTopW = Math.min(390, this.width - 24);
        int startX = centerX - totalTopW / 2;
        int newCatW = 96;
        int searchW = totalTopW - newCatW - 6;
        this.browserSearchBox = new EditBox(this.font, startX, 24, searchW, 18, Component.literal("Search mobs or categories..."));
        this.browserSearchBox.setHint(Component.literal("Search mobs or categories...").withStyle(ChatFormatting.DARK_GRAY));
        this.browserSearchBox.setValue(this.browserSearchQuery);
        this.browserSearchBox.setResponder(q -> {
            this.browserSearchQuery = q;
            rebuildBrowserList();
        });
        this.addRenderableWidget(this.browserSearchBox);
        this.addRenderableWidget(Button.builder(Component.literal("+ New Category"), b -> openCategoryBuilder(null))
                .bounds(startX + searchW + 6, 24, newCatW, 18)
                .build());
        this.addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
                .bounds(this.width - 66, 6, 58, 18)
                .build());

        this.browserListWidget = this.addRenderableWidget(
                new BrowserListWidget(this.minecraft, this.width, this.height - 56, 48, 36)
        );
        rebuildBrowserList();

        int popupY = (this.height / 2) + 18;
        this.browserDeleteConfirmBtn = this.addRenderableWidget(Button.builder(Component.literal("Delete").withStyle(ChatFormatting.RED), b -> {
            if (this.pendingDeleteCategoryName != null) {
                EntityPortraitConfig.deleteCategory(this.pendingDeleteCategoryName);
                this.pendingDeleteCategoryName = null;
                setBrowserDeletePopupVisible(false);
                rebuildBrowserList();
            }
        }).bounds(centerX - 78, popupY, 72, 20).build());

        this.browserDeleteCancelBtn = this.addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> {
            this.pendingDeleteCategoryName = null;
            setBrowserDeletePopupVisible(false);
        }).bounds(centerX + 6, popupY, 72, 20).build());

        this.pendingDeleteCategoryName = null;
        setBrowserDeletePopupVisible(false);
    }

    private void setBrowserDeletePopupVisible(boolean visible) {
        if (this.browserDeleteConfirmBtn != null) {
            this.browserDeleteConfirmBtn.visible = visible;
            this.browserDeleteConfirmBtn.active = visible;
        }
        if (this.browserDeleteCancelBtn != null) {
            this.browserDeleteCancelBtn.visible = visible;
            this.browserDeleteCancelBtn.active = visible;
        }
        if (this.browserListWidget != null) {
            this.browserListWidget.active = !visible;
        }
    }
    private void rebuildBrowserList() {
        if (this.browserListWidget == null) return;
        this.browserListWidget.clearAllEntries();
        String q = this.browserSearchQuery.trim().toLowerCase(Locale.ROOT);
// 1. Grouped Categories Section
        List cats = EntityPortraitConfig.getCategories();
        List matchingCats = new ArrayList();
        for (int i = 0; i < cats.size(); i++) {
            EntityPortraitConfig.CustomCategory cat = (EntityPortraitConfig.CustomCategory) cats.get(i);
            boolean nameMatch = q.isEmpty() || cat.name.toLowerCase(Locale.ROOT).contains(q);
            boolean memberMatch = false;
            if (!nameMatch) {
                for (int k = 0; k < cat.keys.size(); k++) {
                    String key = (String) cat.keys.get(k);
                    if (key.toLowerCase(Locale.ROOT).contains(q)
                            || EntityPortraitConfig.formatKeyDisplayName(key).toLowerCase(Locale.ROOT).contains(q)) {
                        memberMatch = true;
                        break;
                    }
                }
            }
            if (nameMatch || memberMatch) {
                matchingCats.add(cat);
            }
        }
        if (!matchingCats.isEmpty()) {
            this.browserListWidget.addBrowserEntry(new SectionHeaderEntry("Grouped Categories (" + matchingCats.size() + ")"));
            for (int i = 0; i < matchingCats.size(); i++) {
                EntityPortraitConfig.CustomCategory cat = (EntityPortraitConfig.CustomCategory) matchingCats.get(i);
                this.browserListWidget.addBrowserEntry(new GroupBrowserRowEntry(cat));
            }
        }
        // 2. Individual Mobs & Variants Section (Adult and Baby listed as separate rows)
        List variantRows = new ArrayList();
        for (int i = 0; i < allMobs.size(); i++) {
            MobEntryInfo info = (MobEntryInfo) allMobs.get(i);
            String adultKey = EntityPortraitConfig.getKey(info.id, false);
            String adultLabel = EntityPortraitConfig.formatKeyDisplayName(adultKey);
            if (q.isEmpty()
                    || info.id.getPath().contains(q)
                    || adultLabel.toLowerCase(Locale.ROOT).contains(q)) {
                variantRows.add(new MobVariantRowEntry(info, false));
            }
            if (info.hasBabyVariant) {
                String babyKey = EntityPortraitConfig.getKey(info.id, true);
                String babyLabel = EntityPortraitConfig.formatKeyDisplayName(babyKey);
                if (q.isEmpty()
                        || info.id.getPath().contains(q)
                        || babyLabel.toLowerCase(Locale.ROOT).contains(q)) {
                    variantRows.add(new MobVariantRowEntry(info, true));
                }
            }
        }

        if (!variantRows.isEmpty()) {
            this.browserListWidget.addBrowserEntry(new SectionHeaderEntry("Individual Models (" + variantRows.size() + ")"));
            for (int i = 0; i < variantRows.size(); i++) {
                this.browserListWidget.addBrowserEntry((ContainerObjectSelectionList.Entry) variantRows.get(i));
            }
        }
    }
    private void openCategoryBuilder(EntityPortraitConfig.CustomCategory existing) {
        this.editingCategoryOriginalName = (existing != null) ? existing.name : null;
        this.builderCategoryName = (existing != null) ? existing.name : "";
        this.builderSearchQuery = "";
        this.builderSelectedKeys.clear();
        if (existing != null && existing.keys != null) {
            this.builderSelectedKeys.addAll(existing.keys);
        }
        this.viewMode = ViewMode.CATEGORY_BUILDER;
        this.init();
    }
    private void openEditorForGroup(String groupName) {
        this.groupEditMode = true;
        this.activeGroupName = groupName;
        this.excludedFromGroup.clear();
        this.groupStackScrollOffset = 0;
        this.viewMode = ViewMode.EDITOR;
        this.openDropdown = DropdownType.NONE;
        this.init();
    }
    private void openEditorForIndividual(String key) {
        this.groupEditMode = false;
        this.activeIndividualKey = key;
        this.viewMode = ViewMode.EDITOR;
        this.openDropdown = DropdownType.NONE;
        this.init();
    }
    // =========================================================================
// VIEW 2: CREATE / EDIT CUSTOM CATEGORY MODAL
// =========================================================================
    private void initCategoryBuilderView() {
        int centerX = this.width / 2;
        int rowW = Math.min(390, this.width - 24);
        int startX = centerX - rowW / 2;

        this.addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
                .bounds(this.width - 66, 6, 58, 18)
                .build());
        this.categoryNameBox = new EditBox(this.font, startX, 24, rowW, 18, Component.literal("Category Name"));
        this.categoryNameBox.setHint(Component.literal("Enter category name (e.g. Cubic Mobs)...").withStyle(ChatFormatting.DARK_GRAY));
        this.categoryNameBox.setValue(this.builderCategoryName);
        this.categoryNameBox.setResponder(val -> this.builderCategoryName = val);
        this.addRenderableWidget(this.categoryNameBox);
        this.builderSearchBox = new EditBox(this.font, startX, 46, rowW, 18, Component.literal("Filter mobs..."));
        this.builderSearchBox.setHint(Component.literal("Filter mobs to add/remove...").withStyle(ChatFormatting.DARK_GRAY));
        this.builderSearchBox.setValue(this.builderSearchQuery);
        this.builderSearchBox.setResponder(val -> {
            this.builderSearchQuery = val;
            rebuildBuilderList();
        });
        this.addRenderableWidget(this.builderSearchBox);
        this.builderListWidget = this.addRenderableWidget(
                new BrowserListWidget(this.minecraft, this.width, this.height - 104, 70, 24)
        );
        rebuildBuilderList();
        int btnY = this.height - 26;
        this.addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> {
            this.viewMode = ViewMode.BROWSER;
            this.init();
        }).bounds(centerX - 115, btnY, 70, 20).build());
        Button deleteBtn = this.addRenderableWidget(Button.builder(Component.literal("Delete").withStyle(ChatFormatting.RED), b -> {
            if (this.editingCategoryOriginalName != null) {
                this.pendingAddConfirmKey = null;
                this.pendingBuilderDeleteConfirm = true;
                this.pendingConfirmBtn.setMessage(Component.literal("Delete").withStyle(ChatFormatting.RED));
                setBuilderPopupVisible(true);
            }
        }).bounds(centerX - 38, btnY, 70, 20).build());
        deleteBtn.active = (this.editingCategoryOriginalName != null);

        this.addRenderableWidget(Button.builder(Component.literal("Save Category").withStyle(ChatFormatting.GREEN), b -> {
            if (!this.builderSelectedKeys.isEmpty()) {
                if (this.editingCategoryOriginalName != null && !this.editingCategoryOriginalName.equals(this.builderCategoryName.trim())) {
                    EntityPortraitConfig.deleteCategory(this.editingCategoryOriginalName);
                }
                List selectedList = new ArrayList(this.builderSelectedKeys);
                EntityPortraitConfig.saveCategory(this.builderCategoryName, selectedList);
            }
            this.viewMode = ViewMode.BROWSER;
            this.init();
        }).bounds(centerX + 39, btnY, 85, 20).build());

        // Confirmation popup buttons (shared by Add-Mob warning & Delete-Category warning)
        int popupY = (this.height / 2) + 18;
        this.pendingConfirmBtn = this.addRenderableWidget(Button.builder(Component.literal("Confirm").withStyle(ChatFormatting.YELLOW), b -> {
            if (this.pendingBuilderDeleteConfirm) {
                if (this.editingCategoryOriginalName != null) {
                    EntityPortraitConfig.deleteCategory(this.editingCategoryOriginalName);
                }
                this.pendingBuilderDeleteConfirm = false;
                setBuilderPopupVisible(false);
                this.viewMode = ViewMode.BROWSER;
                this.init();
                return;
            }
            if (this.pendingAddConfirmKey != null) {
                this.builderSelectedKeys.add(this.pendingAddConfirmKey);
                this.pendingAddConfirmKey = null;
                setBuilderPopupVisible(false);
                rebuildBuilderList();
            }
        }).bounds(centerX - 78, popupY, 72, 20).build());

        this.pendingCancelBtn = this.addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> {
            this.pendingAddConfirmKey = null;
            this.pendingBuilderDeleteConfirm = false;
            this.pendingConfirmBtn.setMessage(Component.literal("Confirm").withStyle(ChatFormatting.YELLOW));
            setBuilderPopupVisible(false);
        }).bounds(centerX + 6, popupY, 72, 20).build());

        this.pendingAddConfirmKey = null;
        this.pendingBuilderDeleteConfirm = false;
        setBuilderPopupVisible(false);
    }

    private void setBuilderPopupVisible(boolean visible) {
        if (this.pendingConfirmBtn != null) {
            this.pendingConfirmBtn.visible = visible;
            this.pendingConfirmBtn.active = visible;
        }
        if (this.pendingCancelBtn != null) {
            this.pendingCancelBtn.visible = visible;
            this.pendingCancelBtn.active = visible;
        }
        if (this.builderListWidget != null) {
            this.builderListWidget.active = !visible;
        }
    }
    private void rebuildBuilderList() {
        if (this.builderListWidget == null) return;
        this.builderListWidget.clearAllEntries();
        String q = this.builderSearchQuery.trim().toLowerCase(Locale.ROOT);

        List addedRows = new ArrayList();
        List otherRows = new ArrayList();

        for (int i = 0; i < allMobs.size(); i++) {
            MobEntryInfo info = (MobEntryInfo) allMobs.get(i);
            String adultKey = EntityPortraitConfig.getKey(info.id, false);
            String adultLabel = EntityPortraitConfig.formatKeyDisplayName(adultKey);
            if (q.isEmpty() || adultKey.contains(q) || adultLabel.toLowerCase(Locale.ROOT).contains(q)) {
                BuilderMemberRowEntry entry = new BuilderMemberRowEntry(adultKey, adultLabel);
                if (builderSelectedKeys.contains(adultKey)) {
                    addedRows.add(entry);
                } else {
                    otherRows.add(entry);
                }
            }
            if (info.hasBabyVariant) {
                String babyKey = EntityPortraitConfig.getKey(info.id, true);
                String babyLabel = EntityPortraitConfig.formatKeyDisplayName(babyKey);
                if (q.isEmpty() || babyKey.contains(q) || babyLabel.toLowerCase(Locale.ROOT).contains(q)) {
                    BuilderMemberRowEntry entry = new BuilderMemberRowEntry(babyKey, babyLabel);
                    if (builderSelectedKeys.contains(babyKey)) {
                        addedRows.add(entry);
                    } else {
                        otherRows.add(entry);
                    }
                }
            }
        }

        if (!addedRows.isEmpty()) {
            this.builderListWidget.addBrowserEntry(new SectionHeaderEntry("Added Members (" + addedRows.size() + ")"));
            for (int i = 0; i < addedRows.size(); i++) {
                this.builderListWidget.addBrowserEntry((ContainerObjectSelectionList.Entry) addedRows.get(i));
            }
        }
        if (!otherRows.isEmpty()) {
            this.builderListWidget.addBrowserEntry(new SectionHeaderEntry("Available Mobs (" + otherRows.size() + ")"));
            for (int i = 0; i < otherRows.size(); i++) {
                this.builderListWidget.addBrowserEntry((ContainerObjectSelectionList.Entry) otherRows.get(i));
            }
        }
    }
    // =========================================================================
// VIEW 3: MODEL CALIBRATION EDITOR (GROUP STACK + DROPDOWNS + AUTO-UNGROUP)
// =========================================================================
    private EntityPortraitConfig.CustomCategory getActiveCategory() {
        List cats = EntityPortraitConfig.getCategories();
        if (activeGroupName != null) {
            for (int i = 0; i < cats.size(); i++) {
                EntityPortraitConfig.CustomCategory c = (EntityPortraitConfig.CustomCategory) cats.get(i);
                if (activeGroupName.equals(c.name)) {
                    return c;
                }
            }
        }
        return !cats.isEmpty() ? (EntityPortraitConfig.CustomCategory) cats.get(0) : null;
    }
    private List getActiveGroupKeys() {
        EntityPortraitConfig.CustomCategory cat = getActiveCategory();
        List result = new ArrayList();
        if (cat == null) return result;
        for (int i = 0; i < cat.keys.size(); i++) {
            String k = (String) cat.keys.get(i);
            if (!excludedFromGroup.contains(k)) {
                result.add(k);
            }
        }
        return result;
    }
    private void initEditorView() {
        syncEditorWorkingState();
        int centerX = this.width / 2;
        int topY = 26;

        // Top-right Done button
        this.addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
                .bounds(this.width - 66, 6, 58, 18).build());

        // Top Row 1: Back to Browser (discards unsaved changes) + Quick Search Box
        this.addRenderableWidget(Button.builder(Component.literal("← Back"), b -> {
            discardEditorChanges();
            this.viewMode = ViewMode.BROWSER;
            this.openDropdown = DropdownType.NONE;
            this.init();
        }).bounds(centerX - 165, topY, 62, 18).build());
        this.quickSearchBox = new EditBox(this.font, centerX - 97, topY, 262, 18, Component.literal("Quick search mob or category..."));
        this.quickSearchBox.setHint(Component.literal("Quick search mob or category...").withStyle(ChatFormatting.DARK_GRAY));
        this.quickSearchBox.setValue(this.quickSearchQuery);
        this.quickSearchBox.setResponder(q -> {
            this.quickSearchQuery = q;
            this.dropdownScrollOffset = 0;
            if (!q.trim().isEmpty()) {
                this.openDropdown = DropdownType.MOB;
            }
        });
        this.addRenderableWidget(this.quickSearchBox);
// Top Row 2: Category Dropdown + Mob Dropdown
        int dropY = topY + 22;
        this.categoryDropdownBtn = this.addRenderableWidget(Button.builder(getCategoryDropdownLabel(), b -> {
            this.openDropdown = (this.openDropdown == DropdownType.CATEGORY) ? DropdownType.NONE : DropdownType.CATEGORY;
            this.dropdownScrollOffset = 0;
        }).bounds(centerX - 165, dropY, 162, 18).build());
        this.mobDropdownBtn = this.addRenderableWidget(Button.builder(getMobDropdownLabel(), b -> {
            this.openDropdown = (this.openDropdown == DropdownType.MOB) ? DropdownType.NONE : DropdownType.MOB;
            this.dropdownScrollOffset = 0;
        }).bounds(centerX + 3, dropY, 162, 18).build());
        // Row 3: Adult / Baby Toggle (for Individual Mode)
        int variantY = dropY + 22;
        this.variantToggleBtn = this.addRenderableWidget(Button.builder(
                getVariantButtonLabel(),
                b -> toggleIndividualVariant()
        ).bounds(centerX - 85, variantY, 170, 18).build());
        updateVariantToggleActive();
        // Parameter Adjustment Rows (each row has [-], an editable text box, and [+])
        int controlsX = centerX - 10;
        int rowY = variantY + 26;

        this.scaleBox = addAdjustRow(controlsX, rowY,
                delta -> working.scale = Math.max(0.2f, Math.min(3.0f, working.scale + delta * 0.04f)),
                val -> working.scale = Math.max(0.2f, Math.min(3.0f, val)));
        rowY += 21;

        this.shiftXBox = addAdjustRow(controlsX, rowY,
                delta -> working.shiftX += delta,
                val -> working.shiftX = Math.max(-200.0f, Math.min(200.0f, val)));
        rowY += 21;

        this.shiftYBox = addAdjustRow(controlsX, rowY,
                delta -> working.shiftY += delta,
                val -> working.shiftY = Math.max(-200.0f, Math.min(200.0f, val)));
        rowY += 21;

        this.bottomDropBox = addAdjustRow(controlsX, rowY,
                delta -> working.bottomDrop += delta,
                val -> working.bottomDrop = Math.max(-200.0f, Math.min(200.0f, val)));
        rowY += 21;

        this.lookXBox = addAdjustRow(controlsX, rowY,
                delta -> working.lookX += delta * 5.0f,
                val -> working.lookX = Math.max(-180.0f, Math.min(180.0f, val)));
        rowY += 21;

        this.lookYBox = addAdjustRow(controlsX, rowY,
                delta -> working.lookY += delta * 5.0f,
                val -> working.lookY = Math.max(-180.0f, Math.min(180.0f, val)));
        rowY += 25;

        refreshParamBoxes();

        // Save (commits & returns to list) + Reset
        this.addRenderableWidget(Button.builder(Component.literal("Save"), b -> {
            commitEditorChangesAndReturn();
        }).bounds(centerX - 88, rowY, 82, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal(groupEditMode ? "Reset Group" : "Reset Mob"), b -> resetCurrentSelection())
                .bounds(centerX + 2, rowY, 86, 20).build());
    }
    private void captureSnapshotIfAbsent(String key) {
        if (!editorInitialSnapshots.containsKey(key)) {
            editorInitialSnapshots.put(key, EntityPortraitConfig.getOrCreate(key).copy());
        }
    }

    private void discardEditorChanges() {
        for (Object entryObj : editorInitialSnapshots.entrySet()) {
            Map.Entry entry = (Map.Entry) entryObj;
            String key = (String) entry.getKey();
            EntityPortraitConfig.PortraitOverride snap = (EntityPortraitConfig.PortraitOverride) entry.getValue();
            EntityPortraitConfig.getOrCreate(key).scale = snap.scale;
            EntityPortraitConfig.getOrCreate(key).shiftX = snap.shiftX;
            EntityPortraitConfig.getOrCreate(key).shiftY = snap.shiftY;
            EntityPortraitConfig.getOrCreate(key).bottomDrop = snap.bottomDrop;
            EntityPortraitConfig.getOrCreate(key).lookX = snap.lookX;
            EntityPortraitConfig.getOrCreate(key).lookY = snap.lookY;
        }
        editorInitialSnapshots.clear();
        EntityPortraitConfig.load();
    }

    private void commitEditorChangesAndReturn() {
        if (working != null) {
            if (groupEditMode) {
                List activeKeys = getActiveGroupKeys();
                EntityPortraitConfig.setGroupOverride(activeKeys, working);
            } else {
                EntityPortraitConfig.setOverride(activeIndividualKey, working.copy());
            }
        }
        editorInitialSnapshots.clear();
        this.viewMode = ViewMode.BROWSER;
        this.openDropdown = DropdownType.NONE;
        this.init();
    }

    private void previewLiveInMemory() {
        if (working == null) return;
        if (groupEditMode) {
            List activeKeys = getActiveGroupKeys();
            for (int i = 0; i < activeKeys.size(); i++) {
                String k = (String) activeKeys.get(i);
                captureSnapshotIfAbsent(k);
                EntityPortraitConfig.PortraitOverride live = EntityPortraitConfig.getOrCreate(k);
                live.scale = working.scale;
                live.shiftX = working.shiftX;
                live.shiftY = working.shiftY;
                live.bottomDrop = working.bottomDrop;
                live.lookX = working.lookX;
                live.lookY = working.lookY;
            }
        } else {
            captureSnapshotIfAbsent(activeIndividualKey);
            EntityPortraitConfig.PortraitOverride live = EntityPortraitConfig.getOrCreate(activeIndividualKey);
            live.scale = working.scale;
            live.shiftX = working.shiftX;
            live.shiftY = working.shiftY;
            live.bottomDrop = working.bottomDrop;
            live.lookX = working.lookX;
            live.lookY = working.lookY;
        }
    }

    private void syncEditorWorkingState() {
        editorInitialSnapshots.clear();
        groupPreviewKeys.clear();
        if (groupEditMode) {
            EntityPortraitConfig.CustomCategory cat = getActiveCategory();
            if (cat != null && !cat.keys.isEmpty()) {
                groupPreviewKeys.addAll(cat.keys);
                for (int i = 0; i < cat.keys.size(); i++) {
                    captureSnapshotIfAbsent((String) cat.keys.get(i));
                }
                List active = getActiveGroupKeys();
                String repKey = !active.isEmpty() ? (String) active.get(0) : (String) cat.keys.get(0);
                working = EntityPortraitConfig.getOrCreate(repKey).copy();
            } else {
                groupEditMode = false;
            }
        }
        if (!groupEditMode) {
            captureSnapshotIfAbsent(activeIndividualKey);
            working = EntityPortraitConfig.getOrCreate(activeIndividualKey).copy();
        }
        refreshEditorButtons();
        refreshParamBoxes();
    }
    private Component getCategoryDropdownLabel() {
        if (groupEditMode && getActiveCategory() != null) {
            return Component.literal("Group: " + getActiveCategory().name + " ▼").withStyle(ChatFormatting.GOLD);
        }
        EntityPortraitConfig.CustomCategory memberOf = EntityPortraitConfig.findCategoryForKey(activeIndividualKey);
        String label = (memberOf != null) ? memberOf.name : "Categories";
        return Component.literal("Group: " + label + " ▼");
    }
    private Component getMobDropdownLabel() {
        if (groupEditMode) {
            return Component.literal("Active (" + getActiveGroupKeys().size() + "/" + groupPreviewKeys.size() + ") ▼")
                    .withStyle(ChatFormatting.GOLD);
        }
        return Component.literal("Mob: " + EntityPortraitConfig.formatKeyDisplayName(activeIndividualKey) + " ▼");
    }
    private Component getVariantButtonLabel() {
        if (groupEditMode) {
            return Component.literal("Group Mode (Editing Stack)");
        }
        boolean isBaby = activeIndividualKey.endsWith(":baby");
        return Component.literal(isBaby ? "Variant: Baby (Switch to Adult)" : "Variant: Adult (Switch to Baby)");
    }
    private void updateVariantToggleActive() {
        if (this.variantToggleBtn == null) return;
        if (groupEditMode) {
            this.variantToggleBtn.active = false;
            return;
        }
        boolean isBaby = activeIndividualKey.endsWith(":baby");
        String rawId = isBaby ? activeIndividualKey.substring(0, activeIndividualKey.length() - 5) : activeIndividualKey;
        LivingEntity test = getOrCreatePreviewForKey(rawId);
        this.variantToggleBtn.active = (test != null && supportsBabyVariant(test));
    }
    private void refreshEditorButtons() {
        if (this.categoryDropdownBtn != null) this.categoryDropdownBtn.setMessage(getCategoryDropdownLabel());
        if (this.mobDropdownBtn != null) this.mobDropdownBtn.setMessage(getMobDropdownLabel());
        if (this.variantToggleBtn != null) {
            this.variantToggleBtn.setMessage(getVariantButtonLabel());
            updateVariantToggleActive();
        }
    }
    private void toggleIndividualVariant() {
        if (groupEditMode) return;
        boolean isBaby = activeIndividualKey.endsWith(":baby");
        String rawId = isBaby ? activeIndividualKey.substring(0, activeIndividualKey.length() - 5) : activeIndividualKey;
        activeIndividualKey = rawId + (isBaby ? "" : ":baby");
        syncEditorWorkingState();
    }
    private interface FloatConsumer {
        void accept(float value);
    }

    private EditBox addAdjustRow(int x, int y, FloatConsumer stepAdjuster, FloatConsumer directSetter) {
        this.addRenderableWidget(Button.builder(Component.literal("-"), b -> {
            if (this.openDropdown != DropdownType.NONE) return;
            float step = (this.minecraft != null && this.minecraft.hasShiftDown()) ? -5.0f : -1.0f;
            stepAdjuster.accept(step);
            refreshParamBoxes();
            previewLiveInMemory();
        }).bounds(x + 72, y, 20, 18).build());

        EditBox box = new EditBox(this.font, x + 94, y, 52, 18, Component.literal("Value"));
        box.setMaxLength(10);
        box.setResponder(text -> {
            if (this.syncingParamBoxes || working == null) return;
            String cleaned = text.trim();
            if (cleaned.endsWith("x") || cleaned.endsWith("X")) {
                cleaned = cleaned.substring(0, cleaned.length() - 1).trim();
            }
            if (cleaned.isEmpty() || "-".equals(cleaned) || ".".equals(cleaned) || "-.".equals(cleaned)) {
                return;
            }
            try {
                float parsed = Float.parseFloat(cleaned);
                if (!Float.isNaN(parsed) && !Float.isInfinite(parsed)) {
                    directSetter.accept(parsed);
                    previewLiveInMemory();
                }
            } catch (NumberFormatException ignored) {
            }
        });
        this.addRenderableWidget(box);

        this.addRenderableWidget(Button.builder(Component.literal("+"), b -> {
            if (this.openDropdown != DropdownType.NONE) return;
            float step = (this.minecraft != null && this.minecraft.hasShiftDown()) ? 5.0f : 1.0f;
            stepAdjuster.accept(step);
            refreshParamBoxes();
            previewLiveInMemory();
        }).bounds(x + 148, y, 20, 18).build());

        return box;
    }

    private void refreshParamBoxes() {
        if (working == null) return;
        this.syncingParamBoxes = true;
        try {
            if (this.scaleBox != null) this.scaleBox.setValue(String.format(Locale.ROOT, "%.2f", working.scale));
            if (this.shiftXBox != null) this.shiftXBox.setValue(String.format(Locale.ROOT, "%.1f", working.shiftX));
            if (this.shiftYBox != null) this.shiftYBox.setValue(String.format(Locale.ROOT, "%.1f", working.shiftY));
            if (this.bottomDropBox != null) this.bottomDropBox.setValue(String.format(Locale.ROOT, "%.1f", working.bottomDrop));
            if (this.lookXBox != null) this.lookXBox.setValue(String.format(Locale.ROOT, "%.0f", working.lookX));
            if (this.lookYBox != null) this.lookYBox.setValue(String.format(Locale.ROOT, "%.0f", working.lookY));
        } finally {
            this.syncingParamBoxes = false;
        }
    }

    private void applyLiveToConfig() {
        previewLiveInMemory();
    }

    private void resetCurrentSelection() {
        if (groupEditMode) {
            List activeKeys = getActiveGroupKeys();
            for (int i = 0; i < activeKeys.size(); i++) {
                EntityPortraitConfig.removeOverride((String) activeKeys.get(i));
            }
            if (!activeKeys.isEmpty()) {
                working = EntityPortraitConfig.getDefault((String) activeKeys.get(0));
            }
        } else {
            EntityPortraitConfig.removeOverride(activeIndividualKey);
            working = EntityPortraitConfig.getDefault(activeIndividualKey);
        }
        refreshParamBoxes();
        previewLiveInMemory();
    }
    // =========================================================================
// DROPDOWNS, MOUSE INPUT & RENDERING
// =========================================================================
    private static class DropdownOption {
        final String label;
        final boolean isSelected;
        final Runnable onSelect;
        DropdownOption(String label, boolean isSelected, Runnable onSelect) {
            this.label = label;
            this.isSelected = isSelected;
            this.onSelect = onSelect;
        }
    }
    private List buildActiveDropdownOptions() {
        List options = new ArrayList();
        if (this.openDropdown == DropdownType.CATEGORY) {
            List cats = EntityPortraitConfig.getCategories();
            for (int i = 0; i < cats.size(); i++) {
                EntityPortraitConfig.CustomCategory cat = (EntityPortraitConfig.CustomCategory) cats.get(i);
                options.add(new DropdownOption(
                        cat.name + " (" + cat.keys.size() + ")",
                        groupEditMode && cat.name.equals(activeGroupName),
                        () -> {
                            this.groupEditMode = true;
                            this.activeGroupName = cat.name;
                            this.excludedFromGroup.clear();
                            this.groupStackScrollOffset = 0;
                            this.openDropdown = DropdownType.NONE;
                            syncEditorWorkingState();
                        }
                ));
            }
        } else if (this.openDropdown == DropdownType.MOB) {
            String q = this.quickSearchQuery.trim().toLowerCase(Locale.ROOT);
            for (int i = 0; i < allMobs.size(); i++) {
                MobEntryInfo info = (MobEntryInfo) allMobs.get(i);
                String adultKey = EntityPortraitConfig.getKey(info.id, false);
                String adultName = EntityPortraitConfig.formatKeyDisplayName(adultKey);
                if (q.isEmpty() || adultKey.contains(q) || adultName.toLowerCase(Locale.ROOT).contains(q)) {
                    options.add(new DropdownOption(
                            adultName,
                            !groupEditMode && adultKey.equals(activeIndividualKey),
                            () -> selectIndividualFromDropdown(adultKey)
                    ));
                }
                if (info.hasBabyVariant) {
                    String babyKey = EntityPortraitConfig.getKey(info.id, true);
                    String babyName = EntityPortraitConfig.formatKeyDisplayName(babyKey);
                    if (q.isEmpty() || babyKey.contains(q) || babyName.toLowerCase(Locale.ROOT).contains(q)) {
                        options.add(new DropdownOption(
                                babyName,
                                !groupEditMode && babyKey.equals(activeIndividualKey),
                                () -> selectIndividualFromDropdown(babyKey)
                        ));
                    }
                }
            }
        }
        return options;
    }
    private void selectIndividualFromDropdown(String key) {
        this.groupEditMode = false;
        this.activeIndividualKey = key;
        this.quickSearchQuery = "";
        if (this.quickSearchBox != null) {
            this.quickSearchBox.setValue("");
        }
        this.openDropdown = DropdownType.NONE;
        syncEditorWorkingState();
    }
    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        int centerX = this.width / 2;
        if (this.viewMode == ViewMode.EDITOR && this.openDropdown != DropdownType.NONE) {
            int dropY = 62;
            int boxX = (this.openDropdown == DropdownType.CATEGORY) ? (centerX - 165) : (centerX - 35);
            int boxW = (this.openDropdown == DropdownType.CATEGORY) ? 162 : 200;
            List options = buildActiveDropdownOptions();
            int maxVisible = Math.min(8, Math.max(1, options.size()));
            int boxH = maxVisible * 16 + 4;
            if (mouseX >= boxX && mouseX <= boxX + boxW && mouseY >= dropY && mouseY <= dropY + boxH) {
                int relY = (int) (mouseY - (dropY + 2));
                int clickedIdx = this.dropdownScrollOffset + (relY / 16);
                if (clickedIdx >= 0 && clickedIdx < options.size()) {
                    ((DropdownOption) options.get(clickedIdx)).onSelect.run();
                }
                return true;
            }
            boolean onCatBtn = this.categoryDropdownBtn != null && this.categoryDropdownBtn.isMouseOver(mouseX, mouseY);
            boolean onMobBtn = this.mobDropdownBtn != null && this.mobDropdownBtn.isMouseOver(mouseX, mouseY);
            boolean onSearch = this.quickSearchBox != null && this.quickSearchBox.isMouseOver(mouseX, mouseY);
            if (!onCatBtn && !onMobBtn && !onSearch) {
                this.openDropdown = DropdownType.NONE;
                return true;
            }
        }
// Group mode: click [✓] / [✕] row on the left stack to include/exclude mobs from group edits
        if (this.viewMode == ViewMode.EDITOR && this.groupEditMode && this.openDropdown == DropdownType.NONE && !groupPreviewKeys.isEmpty()) {
            int stackX = centerX - 185;
            int stackY = 98;
            int rowH = 30;
            int maxVisible = 4;
            int visibleCount = Math.min(maxVisible, groupPreviewKeys.size());
            if (mouseX >= stackX && mouseX <= stackX + 165 && mouseY >= stackY && mouseY < stackY + visibleCount * rowH) {
                int clickedRow = this.groupStackScrollOffset + (int) ((mouseY - stackY) / rowH);
                if (clickedRow >= 0 && clickedRow < groupPreviewKeys.size()) {
                    String clickedKey = (String) groupPreviewKeys.get(clickedRow);
                    if (excludedFromGroup.contains(clickedKey)) {
                        excludedFromGroup.remove(clickedKey);
                        applyLiveToConfig();
                    } else if (getActiveGroupKeys().size() > 1) {
                        excludedFromGroup.add(clickedKey);
                    }
                    refreshEditorButtons();
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (this.viewMode == ViewMode.EDITOR && this.openDropdown != DropdownType.NONE) {
            List options = buildActiveDropdownOptions();
            int maxVisible = 8;
            int maxOffset = Math.max(0, options.size() - maxVisible);
            if (scrollY < 0) {
                this.dropdownScrollOffset = Math.min(maxOffset, this.dropdownScrollOffset + 1);
            } else if (scrollY > 0) {
                this.dropdownScrollOffset = Math.max(0, this.dropdownScrollOffset - 1);
            }
            return true;
        }
        if (this.viewMode == ViewMode.EDITOR && this.groupEditMode && groupPreviewKeys.size() > 4) {
            int centerX = this.width / 2;
            if (mouseX >= centerX - 190 && mouseX <= centerX - 15) {
                int maxOffset = Math.max(0, groupPreviewKeys.size() - 4);
                if (scrollY < 0) {
                    this.groupStackScrollOffset = Math.min(maxOffset, this.groupStackScrollOffset + 1);
                } else if (scrollY > 0) {
                    this.groupStackScrollOffset = Math.max(0, this.groupStackScrollOffset - 1);
                }
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }
    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractRenderState(graphics, mouseX, mouseY, delta);

        int centerX = this.width / 2;
        graphics.centeredText(this.font, this.title, centerX, 8, 0xFFFFFFFF);

        if (this.viewMode == ViewMode.BROWSER && this.pendingDeleteCategoryName != null) {
            drawWarningPopup(
                    graphics,
                    centerX,
                    "⚠ Delete Category?",
                    "Delete '" + this.pendingDeleteCategoryName + "'?",
                    "Mobs will keep their current values individually.",
                    0xFFEF4444
            );
            if (this.browserDeleteConfirmBtn != null) this.browserDeleteConfirmBtn.extractRenderState(graphics, mouseX, mouseY, delta);
            if (this.browserDeleteCancelBtn != null) this.browserDeleteCancelBtn.extractRenderState(graphics, mouseX, mouseY, delta);
            return;
        }

        if (this.viewMode == ViewMode.CATEGORY_BUILDER && (this.pendingAddConfirmKey != null || this.pendingBuilderDeleteConfirm)) {
            if (this.pendingBuilderDeleteConfirm) {
                String targetName = (this.editingCategoryOriginalName != null) ? this.editingCategoryOriginalName : "this category";
                drawWarningPopup(
                        graphics,
                        centerX,
                        "⚠ Delete Category?",
                        "Delete '" + targetName + "'?",
                        "Mobs will keep their current values individually.",
                        0xFFEF4444
                );
            } else {
                String mobLabel = EntityPortraitConfig.formatKeyDisplayName(this.pendingAddConfirmKey);
                String catTitle = this.builderCategoryName.trim().isEmpty() ? "this category" : this.builderCategoryName.trim();
                drawWarningPopup(
                        graphics,
                        centerX,
                        "⚠ Overwrite Portrait Values?",
                        "Adding " + mobLabel + " to '" + catTitle + "'",
                        "will set its values to match the category.",
                        0xFFF59E0B
                );
            }
            if (this.pendingConfirmBtn != null) this.pendingConfirmBtn.extractRenderState(graphics, mouseX, mouseY, delta);
            if (this.pendingCancelBtn != null) this.pendingCancelBtn.extractRenderState(graphics, mouseX, mouseY, delta);
            return;
        }

        if (this.viewMode != ViewMode.EDITOR) {
            return;
        }
        if (groupEditMode) {
            String banner = "Editing Group: " + activeGroupName + " (" + getActiveGroupKeys().size() + "/" + groupPreviewKeys.size() + " active)";
            graphics.centeredText(this.font, Component.literal(banner).withStyle(ChatFormatting.GOLD), centerX, 85, 0xFFFFD54F);
        } else {
            EntityPortraitConfig.CustomCategory cat = EntityPortraitConfig.findCategoryForKey(activeIndividualKey);
            String note = (cat != null) ? " [In '" + cat.name + "' — Saving ungroups]" : "";
            String banner = "Editing: " + EntityPortraitConfig.formatKeyDisplayName(activeIndividualKey) + note;
            graphics.centeredText(this.font, Component.literal(banner).withStyle(ChatFormatting.AQUA), centerX, 85, 0xFF93C5FD);
        }
        long currentStep = System.currentTimeMillis() / 50L;
        boolean advanceTick = (lastPreviewStep != currentStep);
        if (advanceTick) {
            lastPreviewStep = currentStep;
        }
        HudConfig cfg = HudConfig.INSTANCE;
        float effectiveScale = 0.75f * (Math.max(50, Math.min(200, cfg.targetInfoScale)) / 100.0f);
        String anchorName = cfg.targetInfoAnchor.name();
        float pivotX = anchorName.contains("RIGHT") ? (float) graphics.guiWidth() : (anchorName.contains("CENTER") ? graphics.guiWidth() / 2.0f : 0.0f);
        float pivotY = anchorName.contains("BOTTOM") ? (float) graphics.guiHeight() : (anchorName.startsWith("MIDDLE") ? graphics.guiHeight() / 2.0f : 0.0f);
        if (groupEditMode && !groupPreviewKeys.isEmpty()) {
            int stackX = centerX - 185;
            int stackY = 98;
            int rowH = 30;
            int maxVisible = 4;
            int visibleCount = Math.min(maxVisible, groupPreviewKeys.size());
            this.groupStackScrollOffset = Mth.clamp(this.groupStackScrollOffset, 0, Math.max(0, groupPreviewKeys.size() - visibleCount));
            for (int i = 0; i < visibleCount; i++) {
                int idx = this.groupStackScrollOffset + i;
                String key = (String) groupPreviewKeys.get(idx);
                LivingEntity ent = getOrCreatePreviewForKey(key);
                boolean excluded = excludedFromGroup.contains(key);
                int itemY = stackY + i * rowH;
                if (ent != null) {
                    if (advanceTick) {
                        stepPreviewEntity(ent, currentStep);
                    }
                    int boxScreenX = stackX + 2;
                    int boxScreenY = itemY + 1;
                    int unscaledBoxX = Math.round(pivotX + (boxScreenX - pivotX) / effectiveScale);
                    int unscaledBoxY = Math.round(pivotY + (boxScreenY - pivotY) / effectiveScale);
                    graphics.pose().pushMatrix();
                    graphics.pose().translate(pivotX, pivotY);
                    graphics.pose().scale(effectiveScale, effectiveScale);
                    graphics.pose().translate(-pivotX, -pivotY);
                    TargetInfoHud.renderEntityPortraitBox(graphics, unscaledBoxX, unscaledBoxY, 36, ent, key);
                    graphics.pose().popMatrix();
                }
                String mobLabel = EntityPortraitConfig.formatKeyDisplayName(key);
                String trimmedName = this.font.plainSubstrByWidth(mobLabel, 110);
                Component statusTag = excluded
                        ? Component.literal("[✕] ").withStyle(ChatFormatting.RED)
                        : Component.literal("[✓] ").withStyle(ChatFormatting.GREEN);
                int nameColor = excluded ? 0xFF64748B : 0xFFFFFFFF;
                graphics.text(this.font, statusTag.copy().append(Component.literal(trimmedName)), stackX + 32, itemY + 9, nameColor, true);
            }
            if (groupPreviewKeys.size() > maxVisible) {
                graphics.text(this.font, "Scroll stack (" + (this.groupStackScrollOffset + 1) + "-" + (this.groupStackScrollOffset + visibleCount) + "/" + groupPreviewKeys.size() + ")", stackX + 2, stackY + visibleCount * rowH + 2, 0xFF94A3B8, false);
            }
        } else {
            LivingEntity single = getOrCreatePreviewForKey(activeIndividualKey);
            if (single != null) {
                if (advanceTick) {
                    stepPreviewEntity(single, currentStep);
                }
                int previewBoxX = centerX - 140;
                int previewBoxY = 122;
                graphics.pose().pushMatrix();
                graphics.pose().translate(pivotX, pivotY);
                graphics.pose().scale(effectiveScale, effectiveScale);
                graphics.pose().translate(-pivotX, -pivotY);
                TargetInfoHud.renderEntityPortraitBox(graphics, previewBoxX, previewBoxY, 36, single, activeIndividualKey);
                graphics.pose().popMatrix();
            }
        }
        int controlsX = centerX - 10;
        int rowY = 92;
        if (working != null) {
            drawParam(graphics, controlsX, rowY, "Scale", String.format(Locale.ROOT, "%.2fx", working.scale));
            drawParam(graphics, controlsX, rowY + 21, "Shift X", String.format(Locale.ROOT, "%.1f", working.shiftX));
            drawParam(graphics, controlsX, rowY + 42, "Shift Y", String.format(Locale.ROOT, "%.1f", working.shiftY));
            drawParam(graphics, controlsX, rowY + 63, "Bottom Drop", String.format(Locale.ROOT, "%.1f", working.bottomDrop));
            drawParam(graphics, controlsX, rowY + 84, "Look X", String.format(Locale.ROOT, "%.0f", working.lookX));
            drawParam(graphics, controlsX, rowY + 105, "Look Y", String.format(Locale.ROOT, "%.0f", working.lookY));
        }
        graphics.centeredText(this.font, "Tip: Hold SHIFT while clicking - / + for 5x steps", centerX, rowY + 154, 0xFF94A3B8);
        if (this.openDropdown != DropdownType.NONE) {
            renderDropdownOverlay(graphics, mouseX, mouseY);
        }
    }

    private void drawWarningPopup(GuiGraphicsExtractor graphics, int centerX, String header, String line1, String line2, int borderColor) {
        int boxW = Math.min(310, this.width - 24);
        int boxH = 82;
        int boxX = centerX - boxW / 2;
        int boxY = (this.height / 2) - 38;

        graphics.fill(0, 0, this.width, this.height, 0x88000000);
        graphics.fill(boxX - 1, boxY - 1, boxX + boxW + 1, boxY + boxH + 1, borderColor);
        graphics.fill(boxX, boxY, boxX + boxW, boxY + boxH, 0xF5111622);

        graphics.centeredText(this.font, Component.literal(header).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), centerX, boxY + 10, 0xFFFFD54F);
        graphics.centeredText(this.font, this.font.plainSubstrByWidth(line1, boxW - 16), centerX, boxY + 25, 0xFFFFFFFF);
        graphics.centeredText(this.font, this.font.plainSubstrByWidth(line2, boxW - 16), centerX, boxY + 37, 0xFFCBD5E1);
    }

    private void stepPreviewEntity(LivingEntity ent, long currentStep) {
        int prevTicks = ent.tickCount;
        try {
            ent.setDeltaMovement(0.0, 0.0, 0.0);
            ent.setPos(0.0, 0.0, 0.0);
            if (ent instanceof net.minecraft.world.entity.ambient.Bat bat) {
                bat.setResting(false);
            }
            if (ent instanceof net.minecraft.world.entity.monster.cubemob.AbstractCubeMob cubeMob) {
                cubeMob.squish = 0.0f;
                cubeMob.oSquish = 0.0f;
            } else {
                ent.tick();
                ent.aiStep();
            }
        } catch (Throwable ignored) {
        }
        if (ent.tickCount == prevTicks) {
            ent.tickCount = prevTicks + 1;
        }
        if (ent instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon dragon) {
            float flap = (currentStep % 200L) / 200.0f;
            dragon.oFlapTime = flap;
            dragon.flapTime = flap;
            float yaw = 25.0f + (working != null ? working.lookX * 0.5f : 0.0f);
            float pitch = 0.12f + (working != null ? working.lookY * 0.01f : 0.0f);
            for (int i = 0; i < 64; i++) {
                dragon.flightHistory.record(i * pitch, yaw);
            }
        }
    }
    private void renderDropdownOverlay(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int centerX = this.width / 2;
        int dropY = 62;
        int boxX = (this.openDropdown == DropdownType.CATEGORY) ? (centerX - 165) : (centerX - 35);
        int boxW = (this.openDropdown == DropdownType.CATEGORY) ? 162 : 200;
        List options = buildActiveDropdownOptions();
        if (options.isEmpty()) {
            graphics.fill(boxX, dropY, boxX + boxW, dropY + 20, 0xF210141F);
            graphics.text(this.font, "No matching items", boxX + 6, dropY + 6, 0xFF94A3B8, false);
            return;
        }
        int maxVisible = 8;
        int visibleCount = Math.min(maxVisible, options.size());
        int boxH = visibleCount * 16 + 4;
        this.dropdownScrollOffset = Mth.clamp(this.dropdownScrollOffset, 0, Math.max(0, options.size() - visibleCount));
        graphics.fill(boxX - 1, dropY - 1, boxX + boxW + 1, dropY + boxH + 1, 0xFF64748B);
        graphics.fill(boxX, dropY, boxX + boxW, dropY + boxH, 0xF50E121B);
        for (int i = 0; i < visibleCount; i++) {
            int optIdx = this.dropdownScrollOffset + i;
            DropdownOption opt = (DropdownOption) options.get(optIdx);
            int itemY = dropY + 2 + i * 16;
            boolean hovered = mouseX >= boxX && mouseX <= boxX + boxW && mouseY >= itemY && mouseY < itemY + 16;
            if (hovered) {
                graphics.fill(boxX + 1, itemY, boxX + boxW - 1, itemY + 16, 0xFF2563EB);
            } else if (opt.isSelected) {
                graphics.fill(boxX + 1, itemY, boxX + boxW - 1, itemY + 16, 0xFF1E293B);
            }
            int color = opt.isSelected ? 0xFFFFD54F : 0xFFFFFFFF;
            String trimmed = this.font.plainSubstrByWidth(opt.label, boxW - 12);
            graphics.text(this.font, trimmed, boxX + 6, itemY + 4, color, true);
        }
    }
    private void drawParam(GuiGraphicsExtractor graphics, int x, int y, String name, String val) {
        graphics.text(this.font, name, x, y + 5, 0xFFE2E8F0, true);
    }
    private static String formatMobName(String path) {
        String[] parts = path.split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(p.substring(0, 1).toUpperCase(Locale.ROOT)).append(p.substring(1));
        }
        return sb.toString();
    }
    @Override
    public void onClose() {
        EntityPortraitConfig.save();
        EntityPortraitConfig.saveGroups();
        if (this.minecraft != null) {
            this.minecraft.setScreenAndShow(this.parent);
        }
    }
    // =========================================================================
// LIST WIDGETS & ENTRIES (BROWSER & CATEGORY BUILDER)
// =========================================================================
    private static class BrowserListWidget extends ContainerObjectSelectionList {
        public BrowserListWidget(Minecraft minecraft, int width, int height, int y, int itemHeight) {
            super(minecraft, width, height, y, itemHeight);
        }
        @Override
        public int getRowWidth() {
            return Math.min(390, this.width - 20);
        }
        public void clearAllEntries() {
            this.clearEntries();
        }
        public void addBrowserEntry(ContainerObjectSelectionList.Entry entry) {
            this.addEntry(entry);
        }
    }
    private static class SectionHeaderEntry extends ContainerObjectSelectionList.Entry {
        private final String title;
        SectionHeaderEntry(String title) {
            this.title = title;
        }
        @Override
        public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean isHovered, float partialTick) {
            Font font = Minecraft.getInstance().font;
            int x = this.getX();
            int y = this.getY();
            int width = this.getWidth();
            int textW = font.width(title);
            int centerX = x + width / 2;
            int lineY = y + 18;
            graphics.fill(x + 4, lineY, centerX - textW / 2 - 6, lineY + 1, 0x668899AA);
            graphics.fill(centerX + textW / 2 + 6, lineY, x + width - 4, lineY + 1, 0x668899AA);
            graphics.centeredText(font, Component.literal(title).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), centerX, y + 14, 0xFFFFD54F);
        }
        @Override
        public List children() {
            return List.of();
        }
        @Override
        public List narratables() {
            return List.of();
        }
    }
    private class GroupBrowserRowEntry extends ContainerObjectSelectionList.Entry {
        private final EntityPortraitConfig.CustomCategory category;
        private final Button editGroupBtn;
        private final Button membersBtn;
        private final Button deleteBtn;

        GroupBrowserRowEntry(EntityPortraitConfig.CustomCategory category) {
            this.category = category;
            this.editGroupBtn = Button.builder(Component.literal("Edit Group"), b -> {
                if (pendingDeleteCategoryName == null) openEditorForGroup(category.name);
            }).bounds(0, 0, 64, 20).build();

            this.membersBtn = Button.builder(Component.literal("Members"), b -> {
                if (pendingDeleteCategoryName == null) openCategoryBuilder(category);
            }).bounds(0, 0, 52, 20).build();

            this.deleteBtn = Button.builder(Component.literal("✕").withStyle(ChatFormatting.RED), b -> {
                if (pendingDeleteCategoryName == null) {
                    pendingDeleteCategoryName = category.name;
                    setBrowserDeletePopupVisible(true);
                }
            }).bounds(0, 0, 20, 20).build();
        }

        @Override
        public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean isHovered, float partialTick) {
            Font font = Minecraft.getInstance().font;
            int x = this.getX();
            int y = this.getY();
            int width = this.getWidth();
            if (isHovered && pendingDeleteCategoryName == null) {
                graphics.fill(x, y, x + width, y + this.getHeight(), 0x22FFFFFF);
            }

            int rightControlsW = 148;
            int textMaxW = Math.max(40, width - rightControlsW - 12);
            String titleLine = category.name + " (" + category.keys.size() + ")";
            graphics.text(font, Component.literal(titleLine).withStyle(ChatFormatting.GOLD), x + 6, y + 6, 0xFFFFD54F, true);

            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < category.keys.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(EntityPortraitConfig.formatKeyDisplayName((String) category.keys.get(i)));
            }
            String trimmedSub = font.plainSubstrByWidth(sb.toString(), textMaxW);
            graphics.text(font, trimmedSub, x + 6, y + 19, 0xFF94A3B8, false);

            int delX = x + width - 24;
            int membersX = delX - 55;
            int editX = membersX - 67;

            this.editGroupBtn.setX(editX);
            this.editGroupBtn.setY(y + 7);
            this.editGroupBtn.extractRenderState(graphics, mouseX, mouseY, partialTick);

            this.membersBtn.setX(membersX);
            this.membersBtn.setY(y + 7);
            this.membersBtn.extractRenderState(graphics, mouseX, mouseY, partialTick);

            this.deleteBtn.setX(delX);
            this.deleteBtn.setY(y + 7);
            this.deleteBtn.extractRenderState(graphics, mouseX, mouseY, partialTick);
        }

        @Override
        public List children() {
            return List.of(this.editGroupBtn, this.membersBtn, this.deleteBtn);
        }

        @Override
        public List narratables() {
            return List.of(this.editGroupBtn, this.membersBtn, this.deleteBtn);
        }
    }
    private class MobVariantRowEntry extends ContainerObjectSelectionList.Entry {
        private final MobEntryInfo info;
        private final boolean isBaby;
        private final String key;
        private final String label;
        private final Button editBtn;

        MobVariantRowEntry(MobEntryInfo info, boolean isBaby) {
            this.info = info;
            this.isBaby = isBaby;
            this.key = EntityPortraitConfig.getKey(info.id, isBaby);
            this.label = EntityPortraitConfig.formatKeyDisplayName(this.key);

            this.editBtn = Button.builder(Component.literal("Edit"), b -> openEditorForIndividual(this.key))
                    .bounds(0, 0, 52, 20)
                    .build();
        }

        @Override
        public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean isHovered, float partialTick) {
            Font font = Minecraft.getInstance().font;
            int x = this.getX();
            int y = this.getY();
            int width = this.getWidth();
            if (isHovered) {
                graphics.fill(x, y, x + width, y + this.getHeight(), 0x22FFFFFF);
            }

            HudConfig cfg = HudConfig.INSTANCE;
            float effectiveScale = 0.75f * (Math.max(50, Math.min(200, cfg.targetInfoScale)) / 100.0f);
            String anchorName = cfg.targetInfoAnchor.name();
            float pivotX = anchorName.contains("RIGHT") ? (float) graphics.guiWidth() : (anchorName.contains("CENTER") ? graphics.guiWidth() / 2.0f : 0.0f);
            float pivotY = anchorName.contains("BOTTOM") ? (float) graphics.guiHeight() : (anchorName.startsWith("MIDDLE") ? graphics.guiHeight() / 2.0f : 0.0f);

            LivingEntity previewEnt = getOrCreatePreviewForKey(this.key);
            if (previewEnt != null) {
                long step = System.currentTimeMillis() / 50L;
                stepPreviewEntity(previewEnt, step);
                int boxScreenX = x + 4;
                int boxScreenY = y + 4;
                int unscaledX = Math.round(pivotX + (boxScreenX - pivotX) / effectiveScale);
                int unscaledY = Math.round(pivotY + (boxScreenY - pivotY) / effectiveScale);
                graphics.pose().pushMatrix();
                graphics.pose().translate(pivotX, pivotY);
                graphics.pose().scale(effectiveScale, effectiveScale);
                graphics.pose().translate(-pivotX, -pivotY);
                TargetInfoHud.renderEntityPortraitBox(graphics, unscaledX, unscaledY, 36, previewEnt, this.key);
                graphics.pose().popMatrix();
            }

            int textStartX = x + 36;
            int titleColor = this.isBaby ? 0xFF93C5FD : 0xFFFFFFFF;
            graphics.text(font, this.label, textStartX, y + 7, titleColor, true);

            EntityPortraitConfig.CustomCategory cat = EntityPortraitConfig.findCategoryForKey(this.key);
            String sub = (cat != null) ? ("Group: " + cat.name) : this.key;
            int rightControlsW = 60;
            String trimmedSub = font.plainSubstrByWidth(sub, Math.max(30, (x + width - rightControlsW) - textStartX));
            graphics.text(font, trimmedSub, textStartX, y + 19, (cat != null) ? 0xFFFFD54F : 0xFF94A3B8, false);

            this.editBtn.setX(x + width - 56);
            this.editBtn.setY(y + 7);
            this.editBtn.extractRenderState(graphics, mouseX, mouseY, partialTick);
        }

        @Override
        public List children() {
            return List.of(this.editBtn);
        }

        @Override
        public List narratables() {
            return List.of(this.editBtn);
        }
    }

    private class BuilderMemberRowEntry extends ContainerObjectSelectionList.Entry {
        private final String key;
        private final String label;
        private final String lockedInCategory;
        private final Button toggleBtn;

        BuilderMemberRowEntry(String key, String label) {
            this.key = key;
            this.label = label;

            EntityPortraitConfig.CustomCategory existingCat = EntityPortraitConfig.findCategoryForKey(key);
            boolean belongsToOther = existingCat != null
                    && !java.util.Objects.equals(existingCat.name, editingCategoryOriginalName);
            this.lockedInCategory = belongsToOther ? existingCat.name : null;

            if (this.lockedInCategory != null) {
                this.toggleBtn = Button.builder(Component.literal("In Group").withStyle(ChatFormatting.DARK_GRAY), b -> {})
                        .bounds(0, 0, 64, 18)
                        .build();
                this.toggleBtn.active = false;
            } else {
                this.toggleBtn = Button.builder(formatCheckLabel(builderSelectedKeys.contains(key)), b -> {
                    if (pendingAddConfirmKey != null) return;
                    if (builderSelectedKeys.contains(key)) {
                        builderSelectedKeys.remove(key);
                        b.setMessage(formatCheckLabel(false));
                    } else {
                        pendingAddConfirmKey = key;
                        setBuilderPopupVisible(true);
                    }
                }).bounds(0, 0, 64, 18).build();
            }
        }

        private Component formatCheckLabel(boolean selected) {
            return selected
                    ? Component.literal("Added").withStyle(ChatFormatting.GREEN)
                    : Component.literal("Add").withStyle(ChatFormatting.GRAY);
        }

        @Override
        public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean isHovered, float partialTick) {
            Font font = Minecraft.getInstance().font;
            int x = this.getX();
            int y = this.getY();
            int width = this.getWidth();
            if (isHovered && this.lockedInCategory == null) {
                graphics.fill(x, y, x + width, y + this.getHeight(), 0x22FFFFFF);
            }

            if (this.lockedInCategory != null) {
                String info = label + " (In: " + this.lockedInCategory + ")";
                String trimmed = font.plainSubstrByWidth(info, Math.max(40, width - 82));
                graphics.text(font, trimmed, x + 8, y + 6, 0xFF64748B, false);
            } else {
                graphics.text(font, label, x + 8, y + 6, builderSelectedKeys.contains(key) ? 0xFFFFD54F : 0xFFFFFFFF, true);
            }

            this.toggleBtn.setX(x + width - 70);
            this.toggleBtn.setY(y + 2);
            this.toggleBtn.extractRenderState(graphics, mouseX, mouseY, partialTick);
        }

        @Override
        public List children() {
            return List.of(this.toggleBtn);
        }

        @Override
        public List narratables() {
            return List.of(this.toggleBtn);
        }
    }
}