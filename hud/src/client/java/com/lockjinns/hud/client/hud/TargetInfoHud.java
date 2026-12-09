package com.lockjinns.hud.client.hud;

import com.lockjinns.core.config.ScreenAnchor;
import com.lockjinns.core.render.NumberRenderer;
import com.lockjinns.core.render.RenderUtils;
import com.lockjinns.hud.client.config.EntityPortraitConfig;
import com.lockjinns.hud.client.config.HudConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.*;

import java.util.*;

public class TargetInfoHud {
    private static final Identifier HEART_CONTAINER = Identifier.withDefaultNamespace("hud/heart/container");
    private static final Identifier HEART_FULL = Identifier.fromNamespaceAndPath("lock-core", "hud/heart/full");
    private static final Identifier HEART_HALF = Identifier.fromNamespaceAndPath("lock-core", "hud/heart/half");
    private static final Identifier HEART_ABSORBING_FULL = Identifier.fromNamespaceAndPath("lock-core", "hud/heart/absorbing_full");
    private static final Identifier HEART_ABSORBING_HALF = Identifier.fromNamespaceAndPath("lock-core", "hud/heart/absorbing_half");

    private static int lastTrackedEntityId = -1;
    private static int lastTrackedHostility = -1;
    private static long aggroTransitionUntilMs = 0L;
    private static long aggroTransitionDurationMs = 450L;
    private static boolean aggroShouldShake = false;
    private static int aggroFromRgb = 0xF2B029;
    private static float trailingHealth = 0.0f;
    private static int currentRenderedHeight = 0;
    private static float smoothedPanelW = 0.0f;
    private static float smoothedPanelH = 0.0f;
    private static final Map<String, BrewingProgressData> JADE_BREWING_PROGRESS = new HashMap<>();
    private static float smoothedPanelY = Float.NaN;
    private static long lastFrameMs = 0L;

    private static final Map<String, FurnaceProgressData> JADE_FURNACE_PROGRESS = new HashMap<>();
    private static float lastFrameDt = 0.016f;
    private static final Map<String, List<ItemStack>> OPENED_CONTAINER_CACHE = new HashMap<>();
    private static java.lang.reflect.Field mainCameraField = null;
    private static final Set<String> PLACED_CONTAINER_BLOCKS = new HashSet<>();
    private static final Set<String> JADE_LOOT_CONTAINERS = new HashSet<>();
    private static final Map<String, DynamicGuiBlueprint> MODDED_GUI_LAYOUTS = new HashMap<>();
    private static final Map<String, Long> TRIAL_SPAWNER_COOLDOWN_START_MS = new HashMap<>();
    private static final Map<java.util.UUID, String> OWNER_NAME_CACHE = new HashMap<>();
    private static boolean moddedGuiLayoutsLoaded = false;
    private static String loadedContainerCacheContext = "";
    private static BlockPos pendingContainerPos = null;
    private static String pendingContainerKey = null;
    private static String pendingConnectedKey = null;
    private static String pendingBlockId = null;
    private static long pendingContainerTimestampMs = 0L;
    private static boolean containerCacheDirty = false;
    private static long containerCacheSaveAtMs = 0L;

    private static java.nio.file.Path getGuiLayoutsPath() {
        return net.fabricmc.loader.api.FabricLoader.getInstance()
                .getConfigDir()
                .resolve("lock-hud-containers")
                .resolve("gui-layouts.nbt");
    }

    private static void ensureGuiLayoutsLoaded() {
        if (moddedGuiLayoutsLoaded) return;
        moddedGuiLayoutsLoaded = true;
        java.nio.file.Path path = getGuiLayoutsPath();
        if (!java.nio.file.Files.exists(path)) return;
        try {
            net.minecraft.nbt.CompoundTag root = net.minecraft.nbt.NbtIo.readCompressed(path, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
            var listOpt = root.getList("Layouts");
            if (listOpt.isEmpty()) return;
            for (int i = 0; i < listOpt.get().size(); i++) {
                var tagOpt = listOpt.get().getCompound(i);
                if (tagOpt.isEmpty()) continue;
                var tag = tagOpt.get();
                String id = tag.getString("BlockId").orElse("");
                int w = tag.getInt("W").orElse(0);
                int h = tag.getInt("H").orElse(0);
                var slotsOpt = tag.getList("Slots");
                if (id.isEmpty() || w <= 0 || h <= 0 || slotsOpt.isEmpty()) continue;
                List<DynamicSlotPos> slots = new ArrayList<>();
                for (int j = 0; j < slotsOpt.get().size(); j++) {
                    var sOpt = slotsOpt.get().getCompound(j);
                    if (sOpt.isEmpty()) continue;
                    slots.add(new DynamicSlotPos(sOpt.get().getInt("X").orElse(0), sOpt.get().getInt("Y").orElse(0)));
                }
                if (!slots.isEmpty()) {
                    MODDED_GUI_LAYOUTS.put(id, new DynamicGuiBlueprint(w, h, slots));
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static net.minecraft.nbt.CompoundTag serializeBlueprintEntry(String blockId, DynamicGuiBlueprint blueprint) {
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        tag.putString("BlockId", blockId);
        tag.putInt("W", blueprint.width());
        tag.putInt("H", blueprint.height());
        net.minecraft.nbt.ListTag slotsTag = new net.minecraft.nbt.ListTag();
        for (DynamicSlotPos p : blueprint.slots()) {
            net.minecraft.nbt.CompoundTag sTag = new net.minecraft.nbt.CompoundTag();
            sTag.putInt("X", p.x());
            sTag.putInt("Y", p.y());
            slotsTag.add(sTag);
        }
        tag.put("Slots", slotsTag);
        return tag;
    }

    private static void saveGuiLayoutsAsync() {
        try {
            net.minecraft.nbt.CompoundTag root = new net.minecraft.nbt.CompoundTag();
            net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
            for (var entry : MODDED_GUI_LAYOUTS.entrySet()) {
                list.add(serializeBlueprintEntry(entry.getKey(), entry.getValue()));
            }
            root.put("Layouts", list);
            java.nio.file.Path path = getGuiLayoutsPath();
            net.minecraft.util.Util.ioPool().execute(() -> {
                try {
                    java.nio.file.Files.createDirectories(path.getParent());
                    net.minecraft.nbt.NbtIo.writeCompressed(root, path);
                } catch (Exception ignored) {
                }
            });
        } catch (Exception ignored) {
        }
    }

    private static void captureModdedGuiBlueprintIfApplicable(String blockIdStr, List<net.minecraft.world.inventory.Slot> containerSlots) {
        if (blockIdStr == null || blockIdStr.startsWith("minecraft:")) return;
        int count = containerSlots.size();
        if (count < 1 || count > 12) return;
        ensureGuiLayoutsLoaded();

        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (net.minecraft.world.inventory.Slot s : containerSlots) {
            minX = Math.min(minX, s.x);
            minY = Math.min(minY, s.y);
            maxX = Math.max(maxX, s.x);
            maxY = Math.max(maxY, s.y);
        }
        // Scale from vanilla 18px slot spacing down to compact 14px mini-slot spacing
        float scale = 14.0f / 18.0f;
        List<DynamicSlotPos> normalized = new ArrayList<>(count);
        int maxRelX = 0;
        int maxRelY = 0;
        for (net.minecraft.world.inventory.Slot s : containerSlots) {
            int nx = Math.round((s.x - minX) * scale);
            int ny = Math.round((s.y - minY) * scale);
            normalized.add(new DynamicSlotPos(nx, ny));
            maxRelX = Math.max(maxRelX, nx);
            maxRelY = Math.max(maxRelY, ny);
        }
        DynamicGuiBlueprint next = new DynamicGuiBlueprint(maxRelX + 13, maxRelY + 13, normalized);
        DynamicGuiBlueprint prev = MODDED_GUI_LAYOUTS.get(blockIdStr);
        if (!next.equals(prev)) {
            MODDED_GUI_LAYOUTS.put(blockIdStr, next);
            saveGuiLayoutsAsync();
        }
    }

    public static void onPlayerPlacedBlock(ClientLevel level, BlockPos pos, ItemStack placedStack) {
        if (level == null || pos == null) return;
        ensureContainerCacheLoaded(Minecraft.getInstance());
        String key = level.dimension().identifier() + "|" + pos.asLong();
        PLACED_CONTAINER_BLOCKS.add(key);

        List<ItemStack> initialItems = List.of();
        if (!placedStack.isEmpty()) {
            var containerComp = placedStack.get(net.minecraft.core.component.DataComponents.CONTAINER);
            if (containerComp != null) {
                net.minecraft.core.NonNullList<ItemStack> slots = net.minecraft.core.NonNullList.withSize(27, ItemStack.EMPTY);
                containerComp.copyInto(slots);
                initialItems = new ArrayList<>(slots);
            }
        }
        OPENED_CONTAINER_CACHE.put(key, initialItems);
        markContainerCacheDirty();
        JadeCompat.invalidateBlock(pos);
    }
    private static boolean mainCameraFieldChecked = false;

    private static void markContainerCacheDirty() {
        containerCacheDirty = true;
        containerCacheSaveAtMs = System.currentTimeMillis() + 1200L;
    }

    private static void flushContainerCacheIfDue(Minecraft mc) {
        if (!containerCacheDirty || System.currentTimeMillis() < containerCacheSaveAtMs) {
            return;
        }
        containerCacheDirty = false;
        saveContainerCacheAsync(mc);
    }

    private static String resolveContainerCacheContext(Minecraft mc) {
        String uuid = mc.player != null ? mc.player.getStringUUID() : "unknown";
        if (mc.getCurrentServer() != null) {
            return "mp_" + mc.getCurrentServer().ip.replaceAll("[^a-zA-Z0-9._-]", "_") + "_" + uuid;
        }
        if (mc.hasSingleplayerServer() && mc.getSingleplayerServer() != null) {
            return "sp_" + mc.getSingleplayerServer().getWorldData().getLevelName().replaceAll("[^a-zA-Z0-9._-]", "_") + "_" + uuid;
        }
        return "default_" + uuid;
    }

    private static java.nio.file.Path getContainerCachePath(String contextKey) {
        return net.fabricmc.loader.api.FabricLoader.getInstance()
                .getConfigDir()
                .resolve("lock-hud-containers")
                .resolve(contextKey + ".nbt");
    }

    private static void ensureContainerCacheLoaded(Minecraft mc) {
        if (mc.level == null || mc.player == null) return;
        String ctx = resolveContainerCacheContext(mc);
        if (ctx.equals(loadedContainerCacheContext)) return;
        loadedContainerCacheContext = ctx;
        OPENED_CONTAINER_CACHE.clear();

        java.nio.file.Path path = getContainerCachePath(ctx);
        if (!java.nio.file.Files.exists(path)) return;
        try {
            net.minecraft.nbt.CompoundTag root = net.minecraft.nbt.NbtIo.readCompressed(path, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
            var entriesOpt = root.getList("Containers");
            if (entriesOpt.isEmpty()) return;
            var ops = mc.level.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
            for (int i = 0; i < entriesOpt.get().size(); i++) {
                var cOpt = entriesOpt.get().getCompound(i);
                if (cOpt.isEmpty()) continue;
                var cTag = cOpt.get();
                String key = cTag.getString("Key").orElse("");
                if (key.isEmpty()) continue;
                var itemsOpt = cTag.getList("Items");
                int size = cTag.getInt("Size").orElse(27);
                List<ItemStack> stacks = new ArrayList<>(Math.max(0, size));
                for (int s = 0; s < size; s++) stacks.add(ItemStack.EMPTY);
                if (itemsOpt.isPresent()) {
                    for (int j = 0; j < itemsOpt.get().size(); j++) {
                        var entryTagOpt = itemsOpt.get().getCompound(j);
                        if (entryTagOpt.isEmpty()) continue;
                        var entryTag = entryTagOpt.get();
                        int slotIdx = entryTag.getInt("Slot").orElse(-1);
                        var itemTagOpt = entryTag.getCompound("Item");
                        if (slotIdx >= 0 && slotIdx < stacks.size() && itemTagOpt.isPresent()) {
                            stacks.set(slotIdx, ItemStack.CODEC.parse(ops, itemTagOpt.get()).result().orElse(ItemStack.EMPTY));
                        }
                    }
                }
                OPENED_CONTAINER_CACHE.put(key, stacks);
            }
        } catch (Exception ignored) {
        }
    }

    private static void saveContainerCacheAsync(Minecraft mc) {
        if (mc.level == null || mc.player == null) return;
        String ctx = resolveContainerCacheContext(mc);
        loadedContainerCacheContext = ctx;
        try {
            net.minecraft.nbt.CompoundTag root = new net.minecraft.nbt.CompoundTag();
            net.minecraft.nbt.ListTag containersList = new net.minecraft.nbt.ListTag();
            var ops = mc.level.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
            for (var entry : OPENED_CONTAINER_CACHE.entrySet()) {
                net.minecraft.nbt.CompoundTag cTag = new net.minecraft.nbt.CompoundTag();
                cTag.putString("Key", entry.getKey());
                net.minecraft.nbt.ListTag itemsList = new net.minecraft.nbt.ListTag();
                List<ItemStack> list = entry.getValue();
                for (int slotIdx = 0; slotIdx < list.size(); slotIdx++) {
                    ItemStack s = list.get(slotIdx);
                    if (s.isEmpty()) continue;
                    var encodedOpt = ItemStack.CODEC.encodeStart(ops, s).result();
                    if (encodedOpt.isPresent() && encodedOpt.get() instanceof net.minecraft.nbt.CompoundTag itemTag) {
                        net.minecraft.nbt.CompoundTag slotTag = new net.minecraft.nbt.CompoundTag();
                        slotTag.putInt("Slot", slotIdx);
                        slotTag.put("Item", itemTag);
                        itemsList.add(slotTag);
                    }
                }
                cTag.putInt("Size", list.size());
                cTag.put("Items", itemsList);
                containersList.add(cTag);
            }
            root.put("Containers", containersList);
            java.nio.file.Path path = getContainerCachePath(ctx);
            net.minecraft.util.Util.ioPool().execute(() -> {
                try {
                    java.nio.file.Files.createDirectories(path.getParent());
                    net.minecraft.nbt.NbtIo.writeCompressed(root, path);
                } catch (Exception ignored) {
                }
            });
        } catch (Exception ignored) {
        }
    }

    public static void onPlayerInteractBlock(ClientLevel level, BlockPos pos) {
        if (level == null || pos == null) return;
        BlockState state = level.getBlockState(pos);
        String dim = level.dimension().identifier().toString();
        pendingContainerPos = pos.immutable();
        pendingContainerKey = dim + "|" + pos.asLong();
        pendingConnectedKey = null;
        pendingBlockId = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        if (state.getBlock() instanceof ChestBlock
                && state.hasProperty(ChestBlock.TYPE)
                && state.getValue(ChestBlock.TYPE) != net.minecraft.world.level.block.state.properties.ChestType.SINGLE) {
            net.minecraft.core.Direction connectedDir = ChestBlock.getConnectedDirection(state);
            pendingConnectedKey = dim + "|" + pos.relative(connectedDir).asLong();
        }
        pendingContainerTimestampMs = System.currentTimeMillis();
        JadeCompat.invalidateBlock(pos);
    }

    public static void tickCache(Minecraft mc) {
        ensureContainerCacheLoaded(mc);
        ensureGuiLayoutsLoaded();
        flushContainerCacheIfDue(mc);
        if (pendingContainerKey == null || mc.player == null) return;
        var menu = mc.player.containerMenu;
        if (menu instanceof net.minecraft.world.inventory.InventoryMenu) {
            if (System.currentTimeMillis() - pendingContainerTimestampMs > 2500L) {
                pendingContainerPos = null;
                pendingContainerKey = null;
                pendingConnectedKey = null;
                pendingBlockId = null;
            }
            return;
        }
        net.minecraft.world.entity.player.Inventory playerInv = mc.player.getInventory();
        List<ItemStack> containerItems = new ArrayList<>();
        List<net.minecraft.world.inventory.Slot> containerSlots = new ArrayList<>();
        for (net.minecraft.world.inventory.Slot slot : menu.slots) {
            if (slot.container != playerInv) {
                containerItems.add(slot.getItem().copy());
                containerSlots.add(slot);
            }
        }
        if (containerItems.isEmpty()) return;
        captureModdedGuiBlueprintIfApplicable(pendingBlockId, containerSlots);

        boolean changed = false;
        if (pendingConnectedKey != null && containerItems.size() >= 54) {
            List<ItemStack> firstHalf = new ArrayList<>(containerItems.subList(0, 27));
            List<ItemStack> secondHalf = new ArrayList<>(containerItems.subList(27, 54));
            if (stackListsDiffer(OPENED_CONTAINER_CACHE.get(pendingContainerKey), firstHalf)) {
                OPENED_CONTAINER_CACHE.put(pendingContainerKey, firstHalf);
                changed = true;
            }
            if (stackListsDiffer(OPENED_CONTAINER_CACHE.get(pendingConnectedKey), secondHalf)) {
                OPENED_CONTAINER_CACHE.put(pendingConnectedKey, secondHalf);
                changed = true;
            }
        } else {
            if (stackListsDiffer(OPENED_CONTAINER_CACHE.get(pendingContainerKey), containerItems)) {
                OPENED_CONTAINER_CACHE.put(pendingContainerKey, containerItems);
                changed = true;
            }
            if (pendingConnectedKey != null && OPENED_CONTAINER_CACHE.remove(pendingConnectedKey) != null) {
                changed = true;
            }
        }
        if (changed) {
            markContainerCacheDirty();
            if (pendingContainerPos != null) {
                JadeCompat.invalidateBlock(pendingContainerPos);
            }
        }
    }

    private static boolean stackListsDiffer(List<ItemStack> a, List<ItemStack> b) {
        if (a == null || b == null || a.size() != b.size()) return true;
        for (int i = 0; i < a.size(); i++) {
            if (!ItemStack.matches(a.get(i), b.get(i))) return true;
        }
        return false;
    }

    public static void cacheSingleSlot(ClientLevel level, BlockPos pos, int totalSlots, int slotIdx, ItemStack stack) {
        if (level == null || pos == null || slotIdx < 0 || slotIdx >= totalSlots) return;
        Minecraft mc = Minecraft.getInstance();
        ensureContainerCacheLoaded(mc);
        String key = level.dimension().identifier() + "|" + pos.asLong();
        List<ItemStack> existing = OPENED_CONTAINER_CACHE.get(key);
        List<ItemStack> updated = new ArrayList<>(totalSlots);
        for (int i = 0; i < totalSlots; i++) {
            updated.add(existing != null && i < existing.size() ? existing.get(i) : ItemStack.EMPTY);
        }
        if (!ItemStack.matches(updated.get(slotIdx), stack)) {
            updated.set(slotIdx, stack.copy());
            OPENED_CONTAINER_CACHE.put(key, updated);
            markContainerCacheDirty();
        }
    }

    private static boolean hasServerBookshelfSyncSupport() {
        var loader = net.fabricmc.loader.api.FabricLoader.getInstance();
        for (String modId : new String[]{
                "bookshelf-inspector",
                "bookshelf_inspector",
                "chiseled-bookshelf-visualizer",
                "chiseled_bookshelf_visualizer",
                "jade",
                "wthit"
        }) {
            if (loader.isModLoaded(modId)) {
                return true;
            }
        }
        if (BookshelfInspectorCompat.isServerSupported() || JadeCompat.isServerConnected()) {
            return true;
        }
        var conn = Minecraft.getInstance().getConnection();
        if (conn != null) {
            for (Identifier channel : net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.getSendable()) {
                String ns = channel.getNamespace();
                if (ns.contains("bookshelf") || ns.equals("jade") || ns.equals("wthit")) {
                    return true;
                }
            }
        }
        return false;
    }

    private static List<ItemStack> getCachedBlockItems(ClientLevel level, BlockPos pos) {
        if (level == null || pos == null) return List.of();
        ensureContainerCacheLoaded(Minecraft.getInstance());
        String key = level.dimension().identifier() + "|" + pos.asLong();
        return OPENED_CONTAINER_CACHE.getOrDefault(key, List.of());
    }

    public static int getCurrentHeight() {
        return currentRenderedHeight;
    }

    public static void applyJadeServerBlockData(ClientLevel level, BlockPos pos, net.minecraft.nbt.CompoundTag tag) {
        if (level == null || pos == null || tag == null || tag.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ensureContainerCacheLoaded(mc);
        var ops = level.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);

        net.minecraft.world.level.block.entity.BlockEntity be = level.getBlockEntity(pos);
        int defaultSize = (be instanceof net.minecraft.world.Container c) ? c.getContainerSize() : 27;
        if (defaultSize <= 0) defaultSize = 27;

        String posKey = level.dimension().identifier() + "|" + pos.asLong();
        boolean hasItemStorageTag = tag.contains("minecraft:item_storage") || tag.contains("jade:item_storage");
        if (tag.getBooleanOr("Loot", false)) {
            JADE_LOOT_CONTAINERS.add(posKey);
        } else if (hasItemStorageTag) {
            JADE_LOOT_CONTAINERS.remove(posKey);
        }
        List<ItemStack> parsedSlots = null;

        // 1. Decode Jade's FurnaceProvider$Data ("minecraft:furnace" -> CompoundTag via NbtOps OR ByteArrayTag via StreamCodec)
        net.minecraft.nbt.Tag rawFurnaceTag = tag.get("minecraft:furnace");
        if (rawFurnaceTag instanceof net.minecraft.nbt.CompoundTag fTag) {
            int spent = fTag.getIntOr("progress", 0);
            int total = fTag.getIntOr("total", 200);
            if (spent > 0 && total > 0) {
                JADE_FURNACE_PROGRESS.put(posKey, new FurnaceProgressData(spent, total, System.currentTimeMillis()));
            } else {
                JADE_FURNACE_PROGRESS.remove(posKey);
            }
            var invOpt = fTag.getList("inventory");
            if (invOpt.isPresent()) {
                parsedSlots = new ArrayList<>(Math.max(3, defaultSize));
                for (int i = 0; i < invOpt.get().size(); i++) {
                    var itemCompOpt = invOpt.get().getCompound(i);
                    ItemStack decoded = itemCompOpt.map(compoundTag -> ItemStack.OPTIONAL_CODEC.parse(ops, compoundTag).result().orElse(ItemStack.EMPTY)).orElse(ItemStack.EMPTY);
                    parsedSlots.add(decoded);
                }
            }
        } else if (rawFurnaceTag instanceof net.minecraft.nbt.ByteArrayTag byteArrTag && byteArrTag.getAsByteArray().length > 0) {
            io.netty.buffer.ByteBuf rawBuf = io.netty.buffer.Unpooled.wrappedBuffer(byteArrTag.getAsByteArray());
            try {
                net.minecraft.network.RegistryFriendlyByteBuf regBuf =
                        new net.minecraft.network.RegistryFriendlyByteBuf(rawBuf, level.registryAccess());
                int spent = net.minecraft.network.codec.ByteBufCodecs.VAR_INT.decode(regBuf);
                int total = net.minecraft.network.codec.ByteBufCodecs.VAR_INT.decode(regBuf);
                if (spent > 0 && total > 0) {
                    JADE_FURNACE_PROGRESS.put(posKey, new FurnaceProgressData(spent, total, System.currentTimeMillis()));
                } else {
                    JADE_FURNACE_PROGRESS.remove(posKey);
                }
                List<ItemStack> inv = ItemStack.OPTIONAL_LIST_STREAM_CODEC.decode(regBuf);
                parsedSlots = new ArrayList<>(Math.max(3, defaultSize));
                parsedSlots.addAll(inv);
                while (parsedSlots.size() < defaultSize) {
                    parsedSlots.add(ItemStack.EMPTY);
                }
            } catch (Throwable t) {
                org.slf4j.LoggerFactory.getLogger("lock-hud-jade").warn("[LockHUD] Failed to decode Jade furnace tag: {}", rawFurnaceTag, t);
            } finally {
                rawBuf.release();
            }
        } else if (rawFurnaceTag != null) {
            org.slf4j.LoggerFactory.getLogger("lock-hud-jade").info("[LockHUD] Unexpected minecraft:furnace tag type {}: {}", rawFurnaceTag.getClass().getSimpleName(), rawFurnaceTag);
        }

        // 1b. Decode Jade's BrewingStandProvider ("minecraft:brewing_stand" -> CompoundTag OR ByteArrayTag)
        net.minecraft.nbt.Tag rawBrewingTag = tag.get("minecraft:brewing_stand");
        if (rawBrewingTag instanceof net.minecraft.nbt.CompoundTag bTag) {
            int remainingTime = bTag.getIntOr("time", bTag.getIntOr("BrewTime", 0));
            if (remainingTime > 0 && remainingTime <= 400) {
                JADE_BREWING_PROGRESS.put(posKey, new BrewingProgressData(remainingTime, System.currentTimeMillis()));
            } else {
                JADE_BREWING_PROGRESS.remove(posKey);
            }
            var invOpt = bTag.getList("inventory");
            if (invOpt.isPresent() && parsedSlots == null) {
                parsedSlots = new ArrayList<>(Math.max(5, defaultSize));
                for (int i = 0; i < invOpt.get().size(); i++) {
                    var itemCompOpt = invOpt.get().getCompound(i);
                    ItemStack decoded = itemCompOpt.map(compoundTag -> ItemStack.OPTIONAL_CODEC.parse(ops, compoundTag).result().orElse(ItemStack.EMPTY)).orElse(ItemStack.EMPTY);
                    parsedSlots.add(decoded);
                }
            }
        } else if (rawBrewingTag instanceof net.minecraft.nbt.ByteArrayTag brewBytes && brewBytes.getAsByteArray().length > 0) {
            io.netty.buffer.ByteBuf rawBuf = io.netty.buffer.Unpooled.wrappedBuffer(brewBytes.getAsByteArray());
            try {
                net.minecraft.network.RegistryFriendlyByteBuf regBuf =
                        new net.minecraft.network.RegistryFriendlyByteBuf(rawBuf, level.registryAccess());
                int remainingTime = net.minecraft.network.codec.ByteBufCodecs.VAR_INT.decode(regBuf);
                net.minecraft.network.codec.ByteBufCodecs.VAR_INT.decode(regBuf); // fuel
                if (remainingTime > 0 && remainingTime <= 400) {
                    JADE_BREWING_PROGRESS.put(posKey, new BrewingProgressData(remainingTime, System.currentTimeMillis()));
                } else {
                    JADE_BREWING_PROGRESS.remove(posKey);
                }
                if (parsedSlots == null && regBuf.isReadable()) {
                    List<ItemStack> inv = ItemStack.OPTIONAL_LIST_STREAM_CODEC.decode(regBuf);
                    parsedSlots = new ArrayList<>(Math.max(5, defaultSize));
                    parsedSlots.addAll(inv);
                    while (parsedSlots.size() < defaultSize) {
                        parsedSlots.add(ItemStack.EMPTY);
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                rawBuf.release();
            }
        }

        // 2. Decode Jade's ItemStorageProvider ("minecraft:item_storage" / "jade:item_storage")
        if (parsedSlots == null) {
            net.minecraft.nbt.Tag rawStorageTag = tag.contains("minecraft:item_storage")
                    ? tag.get("minecraft:item_storage")
                    : tag.get("jade:item_storage");
            if (rawStorageTag instanceof net.minecraft.nbt.CompoundTag sTag) {
                var groupsOpt = sTag.getList("value");
                if (groupsOpt.isPresent()) {
                    parsedSlots = new ArrayList<>(defaultSize);
                    for (int g = 0; g < groupsOpt.get().size(); g++) {
                        var groupCompOpt = groupsOpt.get().getCompound(g);
                        if (groupCompOpt.isEmpty()) continue;
                        var viewsOpt = groupCompOpt.get().getList("views");
                        if (viewsOpt.isEmpty()) continue;
                        for (int v = 0; v < viewsOpt.get().size(); v++) {
                            var itemCompOpt = viewsOpt.get().getCompound(v);
                            if (itemCompOpt.isEmpty()) continue;
                            ItemStack decoded = ItemStack.OPTIONAL_CODEC.parse(ops, itemCompOpt.get()).result().orElse(ItemStack.EMPTY);
                            if (!decoded.isEmpty()) {
                                var customData = decoded.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
                                if (customData != null) {
                                    int jadeCount = customData.copyTag().getIntOr("__JadeCount", 0);
                                    if (jadeCount > 0) {
                                        decoded.setCount(jadeCount);
                                        decoded.remove(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
                                    }
                                }
                                parsedSlots.add(decoded);
                            }
                        }
                    }
                }
            } else if (rawStorageTag instanceof net.minecraft.nbt.ByteArrayTag storageBytes && storageBytes.getAsByteArray().length > 0) {
                io.netty.buffer.ByteBuf rawBuf = io.netty.buffer.Unpooled.wrappedBuffer(storageBytes.getAsByteArray());
                try {
                    net.minecraft.network.RegistryFriendlyByteBuf regBuf =
                            new net.minecraft.network.RegistryFriendlyByteBuf(rawBuf, level.registryAccess());
                    Identifier.STREAM_CODEC.decode(regBuf); // target type id (e.g. "minecraft:item_storage.default")
                    int groupCount = net.minecraft.network.codec.ByteBufCodecs.VAR_INT.decode(regBuf);
                    parsedSlots = new ArrayList<>(defaultSize);
                    for (int g = 0; g < groupCount; g++) {
                        int viewCount = net.minecraft.network.codec.ByteBufCodecs.VAR_INT.decode(regBuf);
                        for (int v = 0; v < viewCount; v++) {
                            ItemStack decoded = ItemStack.OPTIONAL_STREAM_CODEC.decode(regBuf);
                            if (!decoded.isEmpty()) {
                                var customData = decoded.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
                                if (customData != null) {
                                    int jadeCount = customData.copyTag().getIntOr("__JadeCount", 0);
                                    if (jadeCount > 0) {
                                        decoded.setCount(jadeCount);
                                        decoded.remove(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
                                    }
                                }
                                parsedSlots.add(decoded);
                            }
                        }
                        if (regBuf.isReadable()) {
                            boolean hasExtraData = regBuf.readBoolean();
                            if (hasExtraData && regBuf.isReadable()) {
                                net.minecraft.network.codec.ByteBufCodecs.COMPOUND_TAG.decode(regBuf);
                            }
                        }
                    }
                } catch (Throwable t) {
                    org.slf4j.LoggerFactory.getLogger("lock-hud-jade").warn("[LockHUD] Failed to decode Jade item_storage bytes (len={})", storageBytes.getAsByteArray().length, t);
                } finally {
                    rawBuf.release();
                }
            }
            if (parsedSlots == null && rawStorageTag != null && !tag.getBooleanOr("Loot", false)) {
                parsedSlots = List.of();
            }
        }

        // 3. Fallback: check standard "Items" list if present
        if (parsedSlots == null && tag.getList("Items").isPresent()) {
            var itemsList = tag.getList("Items").get();
            parsedSlots = new ArrayList<>(defaultSize);
            for (int i = 0; i < defaultSize; i++) parsedSlots.add(ItemStack.EMPTY);
            for (int i = 0; i < itemsList.size(); i++) {
                var itemCompOpt = itemsList.getCompound(i);
                if (itemCompOpt.isEmpty()) continue;
                var itemComp = itemCompOpt.get();
                int slot = itemComp.getByteOr("Slot", (byte) i);
                if (slot < 0) slot = i;
                while (parsedSlots.size() <= slot) {
                    parsedSlots.add(ItemStack.EMPTY);
                }
                ItemStack decoded = ItemStack.OPTIONAL_CODEC.parse(ops, itemComp).result().orElse(ItemStack.EMPTY);
                parsedSlots.set(slot, decoded);
            }
        }

        if (parsedSlots != null) {
            if (mc.player != null && !(mc.player.containerMenu instanceof net.minecraft.world.inventory.InventoryMenu)) {
                return;
            }
            BlockState stateAtPos = level.getBlockState(pos);
            if (stateAtPos.getBlock() instanceof ChestBlock
                    && stateAtPos.hasProperty(ChestBlock.TYPE)
                    && stateAtPos.getValue(ChestBlock.TYPE) != net.minecraft.world.level.block.state.properties.ChestType.SINGLE) {
                BlockPos neighborPos = pos.relative(ChestBlock.getConnectedDirection(stateAtPos));
                String neighborKey = level.dimension().identifier() + "|" + neighborPos.asLong();
                if (parsedSlots.isEmpty()) {
                    boolean changed = stackListsDiffer(OPENED_CONTAINER_CACHE.get(posKey), List.of())
                            || stackListsDiffer(OPENED_CONTAINER_CACHE.get(neighborKey), List.of());
                    OPENED_CONTAINER_CACHE.put(posKey, List.of());
                    OPENED_CONTAINER_CACHE.put(neighborKey, List.of());
                    if (changed) {
                        markContainerCacheDirty();
                    }
                } else if (parsedSlots.size() >= 54) {
                    List<ItemStack> firstHalf = new ArrayList<>(parsedSlots.subList(0, 27));
                    List<ItemStack> secondHalf = new ArrayList<>(parsedSlots.subList(27, 54));
                    boolean changed = false;
                    if (stackListsDiffer(OPENED_CONTAINER_CACHE.get(posKey), firstHalf)) {
                        OPENED_CONTAINER_CACHE.put(posKey, firstHalf);
                        changed = true;
                    }
                    if (stackListsDiffer(OPENED_CONTAINER_CACHE.get(neighborKey), secondHalf)) {
                        OPENED_CONTAINER_CACHE.put(neighborKey, secondHalf);
                        changed = true;
                    }
                    if (changed) {
                        markContainerCacheDirty();
                    }
                } else if (stackListsDiffer(OPENED_CONTAINER_CACHE.get(posKey), parsedSlots)) {
                    OPENED_CONTAINER_CACHE.put(posKey, parsedSlots);
                    OPENED_CONTAINER_CACHE.remove(neighborKey);
                    markContainerCacheDirty();
                }
            } else if (stackListsDiffer(OPENED_CONTAINER_CACHE.get(posKey), parsedSlots)) {
                OPENED_CONTAINER_CACHE.put(posKey, parsedSlots);
                markContainerCacheDirty();
            }

            if (be instanceof net.minecraft.world.level.block.entity.ChiseledBookShelfBlockEntity shelfBe) {
                for (int i = 0; i < 6 && i < parsedSlots.size(); i++) {
                    shelfBe.setItem(i, parsedSlots.get(i));
                }
            } else if (be instanceof net.minecraft.world.level.block.entity.LecternBlockEntity lecternBe && !parsedSlots.isEmpty()) {
                lecternBe.setBook(parsedSlots.getFirst());
            } else if (be instanceof net.minecraft.world.level.block.entity.ShelfBlockEntity shelfBlockBe) {
                for (int i = 0; i < 3 && i < parsedSlots.size(); i++) {
                    shelfBlockBe.setItem(i, parsedSlots.get(i));
                }
            }
        } else if (hasItemStorageTag && !tag.getBooleanOr("Loot", false)) {
            if (!OPENED_CONTAINER_CACHE.containsKey(posKey)) {
                OPENED_CONTAINER_CACHE.put(posKey, List.of());
                markContainerCacheDirty();
            }
        }
    }

    public static void render(GuiGraphicsExtractor graphics) {
        currentRenderedHeight = 0;
        HudConfig cfg = HudConfig.INSTANCE;
        if (!cfg.targetInfoEnabled) {
            resetState();
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null) {
            resetState();
            return;
        }

        HitResult hit = resolveLookTarget(mc, player);
        if (hit == null || hit.getType() == HitResult.Type.MISS) {
            resetState();
            return;
        }

        if (hit instanceof EntityHitResult entityHit && cfg.targetShowEntities) {
            renderEntityCard(graphics, mc.font, entityHit.getEntity(), cfg);
        } else if (hit instanceof BlockHitResult blockHit && cfg.targetShowBlocks) {
            renderBlockCard(graphics, mc.font, level, player, blockHit, cfg);
        } else {
            resetState();
        }
    }

    private static boolean isUnopenedLootContainer(ClientLevel level, BlockPos pos, net.minecraft.world.level.block.entity.BlockEntity be) {
        if (be instanceof net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity lootBe && lootBe.getLootTable() != null) {
            return true;
        }
        // In singleplayer, if lootBe.getLootTable() is null, we already know it's genuinely empty
        if (Minecraft.getInstance().getSingleplayerServer() != null) {
            return false;
        }
        if (!(be instanceof net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity)) {
            return false;
        }
        String key = level.dimension().identifier() + "|" + pos.asLong();
        if (JadeCompat.isServerConnected()) {
            if (JadeCompat.isAwaitingInitialData(pos)) {
                return false;
            }
            if (JADE_LOOT_CONTAINERS.contains(key)) {
                return true;
            }
            BlockState state = level.getBlockState(pos);
            if (state.getBlock() instanceof ChestBlock
                    && state.hasProperty(ChestBlock.TYPE)
                    && state.getValue(ChestBlock.TYPE) != net.minecraft.world.level.block.state.properties.ChestType.SINGLE) {
                String neighborKey = level.dimension().identifier() + "|" + pos.relative(ChestBlock.getConnectedDirection(state)).asLong();
                return JADE_LOOT_CONTAINERS.contains(neighborKey);
            }
            return false;
        }
        // Fallback when server has no Jade: only treat uncached/unplaced containers as potential unopened loot
        ensureContainerCacheLoaded(Minecraft.getInstance());
        if (OPENED_CONTAINER_CACHE.containsKey(key) || PLACED_CONTAINER_BLOCKS.contains(key)) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock
                && state.hasProperty(ChestBlock.TYPE)
                && state.getValue(ChestBlock.TYPE) != net.minecraft.world.level.block.state.properties.ChestType.SINGLE) {
            String neighborKey = level.dimension().identifier() + "|" + pos.relative(ChestBlock.getConnectedDirection(state)).asLong();
            return !OPENED_CONTAINER_CACHE.containsKey(neighborKey) && !PLACED_CONTAINER_BLOCKS.contains(neighborKey);
        }
        return true;
    }

    private static void resetState() {
        HudLayoutManager.resetModule(HudLayoutManager.Module.TARGET_INFO);
        lastTrackedEntityId = -1;
        lastTrackedHostility = -1;
        aggroTransitionUntilMs = 0L;
        aggroShouldShake = false;
        smoothedPanelW = 0.0f;
        smoothedPanelH = 0.0f;
        smoothedPanelY = Float.NaN;
        lastFrameDt = 0.016f;
        lastFrameMs = 0L;
    }

    private static net.minecraft.client.Camera resolveMainCamera(Minecraft mc) {
        try {
            if (!mainCameraFieldChecked) {
                mainCameraFieldChecked = true;
                for (java.lang.reflect.Field f : mc.gameRenderer.getClass().getDeclaredFields()) {
                    if (net.minecraft.client.Camera.class.isAssignableFrom(f.getType())) {
                        f.setAccessible(true);
                        mainCameraField = f;
                        break;
                    }
                }
            }
            if (mainCameraField != null) {
                return (net.minecraft.client.Camera) mainCameraField.get(mc.gameRenderer);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static HitResult resolveLookTarget(Minecraft mc, LocalPlayer player) {
        Entity cameraEntity = mc.getCameraEntity() != null ? mc.getCameraEntity() : player;
        net.minecraft.client.Camera mainCamera = resolveMainCamera(mc);
        boolean useDetachedCamera = mainCamera != null && mainCamera.isInitialized() && mainCamera.isDetached();

        double blockReach = player.blockInteractionRange();
        double entityReach = Math.max(16.0, player.entityInteractionRange());
        boolean showLiquids = HudConfig.INSTANCE.targetShowLiquids;

        Vec3 eyePos = useDetachedCamera ? mainCamera.position() : cameraEntity.getEyePosition(1.0f);
        Vec3 lookVec = useDetachedCamera
                ? Vec3.directionFromRotation(mainCamera.xRot(), mainCamera.yRot())
                : cameraEntity.getViewVector(1.0f);

        Vec3 entityEndPos = eyePos.add(lookVec.scale(entityReach));

        ClientLevel level = mc.level;
        double maxEntityDistSq = entityReach * entityReach;
        if (level != null) {
            BlockHitResult solidWallHit = level.clip(new net.minecraft.world.level.ClipContext(
                    eyePos,
                    entityEndPos,
                    net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    showLiquids ? net.minecraft.world.level.ClipContext.Fluid.ANY : net.minecraft.world.level.ClipContext.Fluid.NONE,
                    cameraEntity
            ));
            if (solidWallHit.getType() != HitResult.Type.MISS) {
                maxEntityDistSq = eyePos.distanceToSqr(solidWallHit.getLocation());
            }
        }

        AABB searchBox = new AABB(eyePos, eyePos).expandTowards(lookVec.scale(entityReach)).inflate(1.0);
        EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(
                cameraEntity,
                eyePos,
                entityEndPos,
                searchBox,
                e -> !e.isSpectator() && e.isPickable() && (useDetachedCamera || e != cameraEntity),
                maxEntityDistSq
        );
        if (entityHit != null) {
            return entityHit;
        }

        if (!useDetachedCamera && !showLiquids && mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK && cameraEntity == player) {
            return mc.hitResult;
        }
        if (level != null) {
            Vec3 blockEndPos = eyePos.add(lookVec.scale(blockReach));
            BlockHitResult closeBlockHit = level.clip(new net.minecraft.world.level.ClipContext(
                    eyePos,
                    blockEndPos,
                    net.minecraft.world.level.ClipContext.Block.OUTLINE,
                    showLiquids ? net.minecraft.world.level.ClipContext.Fluid.ANY : net.minecraft.world.level.ClipContext.Fluid.NONE,
                    cameraEntity
            ));
            if (closeBlockHit.getType() != HitResult.Type.MISS) {
                return closeBlockHit;
            }
        }
        return null;
    }

    // =========================================================================
    // BLOCK INSPECTION CARD
    // =========================================================================

    private static void renderBlockCard(GuiGraphicsExtractor graphics, Font font, ClientLevel level, LocalPlayer player, BlockHitResult blockHit, HudConfig cfg) {
        BlockPos pos = blockHit.getBlockPos();
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) {
            resetState();
            return;
        }

        String pistonHeadOverrideName = null;
        // Merge extended Piston Head with its Piston / Sticky Piston base behind it
        if (state.getBlock() instanceof net.minecraft.world.level.block.piston.PistonHeadBlock
                && state.hasProperty(net.minecraft.world.level.block.piston.PistonHeadBlock.FACING)) {
            boolean isStickyHead = state.hasProperty(net.minecraft.world.level.block.piston.PistonHeadBlock.TYPE)
                    && state.getValue(net.minecraft.world.level.block.piston.PistonHeadBlock.TYPE) == net.minecraft.world.level.block.state.properties.PistonType.STICKY;
            pistonHeadOverrideName = isStickyHead ? "Sticky Piston Head" : "Piston Head";
            net.minecraft.core.Direction headFacing = state.getValue(net.minecraft.world.level.block.piston.PistonHeadBlock.FACING);
            BlockPos basePos = pos.relative(headFacing.getOpposite());
            BlockState baseState = level.getBlockState(basePos);
            if (baseState.getBlock() instanceof net.minecraft.world.level.block.piston.PistonBaseBlock) {
                pos = basePos;
                state = baseState;
            }
        }

        boolean isOpenContainerMenu = !(player.containerMenu instanceof net.minecraft.world.inventory.InventoryMenu)
                && pos.equals(pendingContainerPos);
        if (!isOpenContainerMenu) {
            JadeCompat.requestBlockIfNeeded(level, blockHit);
        }
        Block block = state.getBlock();
        ItemStack iconStack = new ItemStack(block.asItem());
        if (iconStack.isEmpty()) {
            iconStack = state.getCloneItemStack(level, pos, true);
        }
        if (iconStack.isEmpty() && !state.getFluidState().isEmpty()) {
            iconStack = new ItemStack(state.getFluidState().getType().getBucket());
        }
        Identifier blockId = BuiltInRegistries.BLOCK.getKey(block);
        String blockName = (pistonHeadOverrideName != null)
                ? pistonHeadOverrideName
                : RenderUtils.resolveCleanBlockName(block, iconStack);
        String modName = formatNamespace(blockId.getNamespace());

        int maxTitleW = 135;
        Component titleComp = Component.literal(blockName).withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD);
        List<net.minecraft.util.FormattedCharSequence> wrappedTitle = font.split(titleComp, maxTitleW);

        com.lockjinns.hud.client.config.BlockContentsDisplayMode contentsMode =
                (cfg.targetBlockContentsMode != null)
                        ? cfg.targetBlockContentsMode
                        : com.lockjinns.hud.client.config.BlockContentsDisplayMode.BOTH;
        com.lockjinns.hud.client.config.ChiseledBookshelfDisplayMode shelfMode =
                (cfg.targetChiseledBookshelfMode != null)
                        ? cfg.targetChiseledBookshelfMode
                        : com.lockjinns.hud.client.config.ChiseledBookshelfDisplayMode.ALL_SLOTS;

        ChiseledShelfInfo shelfInfo = (contentsMode != com.lockjinns.hud.client.config.BlockContentsDisplayMode.OFF)
                ? getChiseledShelfInfo(level, pos, state, blockHit)
                : null;
        boolean showShelfIcon = (shelfInfo != null && contentsMode.showsIcon());
        boolean showShelfSingleIcon = (!cfg.targetSmallContainerExactLayout && shelfMode == com.lockjinns.hud.client.config.ChiseledBookshelfDisplayMode.HOVERED_ONLY);

        BlockContentsInfo contentsInfo = (contentsMode != com.lockjinns.hud.client.config.BlockContentsDisplayMode.OFF
                && shelfInfo == null
                && !(state.getBlock() instanceof ChiseledBookShelfBlock))
                ? getBlockContentsInfo(level, pos, state, cfg.targetContainerMaxSlots, cfg.targetSmallContainerExactLayout)
                : null;
        boolean showContentsIcon = (contentsInfo != null && contentsMode.showsIcon() && !contentsInfo.entries().isEmpty());

        List<Component> stateDetails = getBlockStateDetails(level, pos, state);
        List<Component> extraLines = new ArrayList<>(stateDetails);

        List<net.minecraft.util.FormattedCharSequence> wrappedHoveredBook = new ArrayList<>();
        if (shelfInfo != null && contentsMode.showsText()) {
            Component hoveredLabel = buildHoveredShelfSlotLabel(shelfInfo);
            wrappedHoveredBook.addAll(font.split(hoveredLabel, maxTitleW));
        } else if (contentsInfo != null && contentsMode.showsText() && !contentsInfo.labels().isEmpty()) {
            for (Component lbl : contentsInfo.labels()) {
                wrappedHoveredBook.addAll(font.split(lbl, maxTitleW));
            }
        }

        HarvestInfo harvestInfo = cfg.targetShowHarvestTool ? getHarvestInfo(state, player) : null;

        if (cfg.targetShowModName) {
            extraLines.add(Component.literal(modName).withStyle(ChatFormatting.BLUE, ChatFormatting.ITALIC));
        }

        boolean hasIcon = !iconStack.isEmpty();
        int pad = 6;
        int iconAreaW = hasIcon ? 22 : 0;

        int maxTextW = 0;
        for (net.minecraft.util.FormattedCharSequence seq : wrappedTitle) {
            maxTextW = Math.max(maxTextW, font.width(seq));
        }

        boolean isCustomSmallGui = showContentsIcon && contentsInfo.layout() != ContainerGuiLayout.GENERIC;
        boolean isStackedGuiWithBelowText = showContentsIcon
                && (contentsInfo.layout() == ContainerGuiLayout.HOPPER
                || (!isCustomSmallGui && (contentsInfo.entries().size() != 1 || contentsInfo.hasOverflow())));
        boolean hasSideWidget = (showShelfIcon || (showContentsIcon && !isStackedGuiWithBelowText));
        int widgetW = 0;
        int widgetH = 0;
        int widgetSideGap = 5;

        if (showShelfIcon) {
            int shelfSlotSize = showShelfSingleIcon ? 18 : 13;
            int shelfGap = 1;
            widgetW = showShelfSingleIcon ? shelfSlotSize : (shelfSlotSize * 3 + shelfGap * 2);
            widgetH = showShelfSingleIcon ? shelfSlotSize : (shelfSlotSize * 2 + shelfGap);
        } else if (showContentsIcon) {
            int[] dim = measureContentsWidget(contentsInfo);
            widgetW = dim[0];
            widgetH = dim[1];
        }

        int hoveredBookW = 0;
        for (net.minecraft.util.FormattedCharSequence seq : wrappedHoveredBook) {
            hoveredBookW = Math.max(hoveredBookW, font.width(seq));
        }
        int harvestRowW = 0;
        if (harvestInfo != null) {
            int iconsW = harvestInfo.toolIcons().size() * 14;
            harvestRowW = (iconsW > 0 ? (iconsW + 2) : 0) + font.width(harvestInfo.label());
        }

        if (hasSideWidget) {
            maxTextW = Math.max(maxTextW, widgetW + (hoveredBookW > 0 ? (widgetSideGap + hoveredBookW) : 0));
        } else {
            maxTextW = Math.max(maxTextW, hoveredBookW);
            if (isStackedGuiWithBelowText) {
                maxTextW = Math.max(maxTextW, widgetW);
            }
        }
        for (Component c : extraLines) {
            maxTextW = Math.max(maxTextW, font.width(c));
        }
        if (harvestInfo != null) {
            maxTextW = Math.max(maxTextW, harvestRowW);
        }

        int hoveredTextH = !wrappedHoveredBook.isEmpty() ? (wrappedHoveredBook.size() * 10 - 1) : 0;
        int contentsSectionH;
        if (hasSideWidget) {
            contentsSectionH = Math.max(widgetH, hoveredTextH);
        } else if (isStackedGuiWithBelowText) {
            contentsSectionH = widgetH + (hoveredTextH > 0 ? (2 + hoveredTextH) : 0);
        } else {
            contentsSectionH = hoveredTextH;
        }

        int footerRowsCount = extraLines.size() + (harvestInfo != null ? 1 : 0);
        int footerH = footerRowsCount > 0 ? (footerRowsCount * 10 - 1) : 0;
        int bodyH = contentsSectionH + ((contentsSectionH > 0 && footerH > 0) ? 3 : 0) + footerH;
        int titleH = wrappedTitle.size() * 11 - 1;
        int textBlockH = titleH + (bodyH > 0 ? (2 + bodyH) : 0);
        int targetW = Math.max(96, pad * 2 + iconAreaW + maxTextW);
        int targetH = Math.max(hasIcon ? 28 : 20, pad * 2 + textBlockH);

        int[] cardBounds = prepareTargetCard(graphics, cfg, targetW, targetH);
        int x = cardBounds[0];
        int y = cardBounds[1];
        int panelH = cardBounds[3];
        if (hasIcon) {
            int iconX = x + pad;
            int iconY = y + (panelH - 16) / 2;
            drawScaledItem(graphics, iconStack, iconX, iconY, 1.0f);
            ItemStack badge = getBlockBadgeIcon(level, pos, state, blockId);
            if (!badge.isEmpty()) {
                drawScaledItem(graphics, badge, iconX + 7, iconY + 7, 0.5625f);
            }
        }
        int textX = x + pad + iconAreaW;
        int cursorY = y + (panelH - textBlockH) / 2;
        for (net.minecraft.util.FormattedCharSequence seq : wrappedTitle) {
            graphics.text(font, seq, textX, cursorY, 0xFFFFFFFF, true);
            cursorY += 11;
        }
        cursorY += 1;

        int rowStepY = (hasSideWidget || isStackedGuiWithBelowText) ? 10 : 11;
        int sectionStartY = cursorY;
        if (showShelfIcon) {
            renderChiseledShelfGrid(graphics, textX, cursorY, shelfInfo, showShelfSingleIcon);
            int sideTextX = textX + widgetW + widgetSideGap;
            int sideY = sectionStartY;
            for (net.minecraft.util.FormattedCharSequence seq : wrappedHoveredBook) {
                graphics.text(font, seq, sideTextX, sideY, 0xFFFFFFFF, true);
                sideY += rowStepY;
            }
            cursorY = sectionStartY + contentsSectionH + 3;
        } else if (hasSideWidget && contentsInfo != null) {
            renderBlockContentsGrid(graphics, textX, cursorY, contentsInfo);
            int sideTextX = textX + widgetW + widgetSideGap;
            int sideY = sectionStartY;
            for (net.minecraft.util.FormattedCharSequence seq : wrappedHoveredBook) {
                graphics.text(font, seq, sideTextX, sideY, 0xFFFFFFFF, true);
                sideY += rowStepY;
            }
            cursorY = sectionStartY + contentsSectionH + 3;
        } else if (isStackedGuiWithBelowText && contentsInfo != null) {
            renderBlockContentsGrid(graphics, textX, cursorY, contentsInfo);
            cursorY += widgetH + 2;
            for (net.minecraft.util.FormattedCharSequence seq : wrappedHoveredBook) {
                graphics.text(font, seq, textX, cursorY, 0xFFFFFFFF, true);
                cursorY += rowStepY;
            }
            cursorY += 1;
        } else if (!wrappedHoveredBook.isEmpty()) {
            for (net.minecraft.util.FormattedCharSequence seq : wrappedHoveredBook) {
                graphics.text(font, seq, textX, cursorY, 0xFFFFFFFF, true);
                cursorY += rowStepY;
            }
            cursorY += 1;
        }

        int nextLineIdx = 0;
        while (nextLineIdx < stateDetails.size() && nextLineIdx < extraLines.size()) {
            graphics.text(font, extraLines.get(nextLineIdx), textX, cursorY, 0xFFFFFFFF, true);
            cursorY += rowStepY;
            nextLineIdx++;
        }
        if (harvestInfo != null) {
            int rowX = textX;
            for (ItemStack toolStack : harvestInfo.toolIcons()) {
                if (!toolStack.isEmpty()) {
                    drawScaledItem(graphics, toolStack, rowX, cursorY - 2, 0.75f);
                    rowX += 14;
                }
            }
            if (!harvestInfo.toolIcons().isEmpty()) {
                rowX += 2;
            }
            graphics.text(font, harvestInfo.label(), rowX, cursorY, 0xFFFFFFFF, true);
            cursorY += rowStepY;
        }
        while (nextLineIdx < extraLines.size()) {
            graphics.text(font, extraLines.get(nextLineIdx), textX, cursorY, 0xFFFFFFFF, true);
            cursorY += rowStepY;
            nextLineIdx++;
        }
    }

    private static ChiseledShelfInfo getChiseledShelfInfo(ClientLevel level, BlockPos pos, BlockState state, BlockHitResult hit) {
        if (!(state.getBlock() instanceof ChiseledBookShelfBlock)) {
            return null;
        }

        boolean isSingleplayer = Minecraft.getInstance().getSingleplayerServer() != null;
        net.minecraft.world.level.block.entity.BlockEntity authBe = resolveAuthoritativeBlockEntity(level, pos);
        net.minecraft.world.level.block.entity.BlockEntity clientBe = level.getBlockEntity(pos);

        // Extract real synced/server ItemStacks (Enchanted Books, Written Books, etc.)
        List<ItemStack> extracted = extractChiseledShelfItems(authBe, level);
        if (extracted.isEmpty() && clientBe != authBe) {
            extracted = extractChiseledShelfItems(clientBe, level);
        }
        if (extracted.isEmpty()) {
            List<ItemStack> cached = getCachedBlockItems(level, pos);
            for (ItemStack s : cached) {
                if (!s.isEmpty()) {
                    extracted = cached;
                    break;
                }
            }
        }

        // Check whether any slot is occupied on the blockstate
        boolean hasAnyOccupiedProp = false;
        for (int i = 0; i < ChiseledBookShelfBlock.SLOT_OCCUPIED_PROPERTIES.size(); i++) {
            var prop = ChiseledBookShelfBlock.SLOT_OCCUPIED_PROPERTIES.get(i);
            if (state.hasProperty(prop) && state.getValue(prop)) {
                hasAnyOccupiedProp = true;
                break;
            }
        }

        // On multiplayer servers, only show the shelf preview if a server mod actually synced book items to the client BlockEntity
        // (or if the shelf is completely empty and a bookshelf-sync mod is present on the server).
        if (!isSingleplayer && extracted.isEmpty() && (hasAnyOccupiedProp || !hasServerBookshelfSyncSupport())) {
            return null;
        }

        List<ItemStack> slots = new ArrayList<>(6);
        for (int i = 0; i < 6; i++) {
            ItemStack stack = (i < extracted.size()) ? extracted.get(i).copy() : ItemStack.EMPTY;
            if (stack.isEmpty() && isSingleplayer && i < ChiseledBookShelfBlock.SLOT_OCCUPIED_PROPERTIES.size()) {
                var prop = ChiseledBookShelfBlock.SLOT_OCCUPIED_PROPERTIES.get(i);
                if (state.hasProperty(prop) && state.getValue(prop)) {
                    stack = new ItemStack(Items.BOOK);
                }
            }
            slots.add(stack);
        }

        int hoveredSlot = -1;
        if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            net.minecraft.core.Direction facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
            if (hit.getDirection() == facing) {
                Vec3 local = hit.getLocation().subtract(pos.getX(), pos.getY(), pos.getZ());
                double u = switch (facing) {
                    case NORTH -> 1.0 - local.x;
                    case SOUTH -> local.x;
                    case WEST -> local.z;
                    case EAST -> 1.0 - local.z;
                    default -> -1.0;
                };
                double v = 1.0 - local.y;
                if (u >= 0.0 && u <= 1.0 && v >= 0.0 && v <= 1.0) {
                    int col = Mth.clamp((int) (u * 3.0), 0, 2);
                    int row = (v < 0.5) ? 0 : 1;
                    hoveredSlot = row * 3 + col;
                }
            }
        }

        return new ChiseledShelfInfo(slots, hoveredSlot);
    }

    private static boolean hasLiveCookingProgressSupport() {
        return Minecraft.getInstance().getSingleplayerServer() != null || JadeCompat.isServerConnected();
    }

    private static List<ItemStack> extractChiseledShelfItems(net.minecraft.world.level.block.entity.BlockEntity be, ClientLevel level) {
        if (be == null) return List.of();

        // 1. Try ChiseledBookShelfBlockEntity.getItem(int) directly
        if (be instanceof net.minecraft.world.level.block.entity.ChiseledBookShelfBlockEntity shelf) {
            List<ItemStack> items = new ArrayList<>(6);
            boolean anyNonEmpty = false;
            for (int i = 0; i < 6; i++) {
                ItemStack s = shelf.getItem(i);
                if (!s.isEmpty()) anyNonEmpty = true;
                items.add(s);
            }
            if (anyNonEmpty) return items;
        }

        // 2. Try ItemContainerContents or List<ItemStack> fields on the BlockEntity
        for (Class<?> cls = be.getClass(); cls != null && cls != Object.class; cls = cls.getSuperclass()) {
            for (java.lang.reflect.Field f : cls.getDeclaredFields()) {
                try {
                    f.setAccessible(true);
                    Object val = f.get(be);
                    if (val instanceof net.minecraft.world.item.component.ItemContainerContents contents) {
                        List<ItemStack> items = new ArrayList<>(6);
                        for (int i = 0; i < 6; i++) items.add(ItemStack.EMPTY);
                        boolean anyNonEmpty = false;
                        int idx = 0;
                        for (var template : contents.nonEmptyItems()) {
                            ItemStack s = template.create();
                            if (idx < 6 && !s.isEmpty()) {
                                anyNonEmpty = true;
                                items.set(idx, s);
                            }
                            idx++;
                        }
                        if (anyNonEmpty) return items;
                    } else if (val instanceof List<?> list && list.size() == 6) {
                        List<ItemStack> items = new ArrayList<>(6);
                        boolean valid = true;
                        boolean anyNonEmpty = false;
                        for (Object elem : list) {
                            if (elem instanceof ItemStack s) {
                                if (!s.isEmpty()) anyNonEmpty = true;
                                items.add(s);
                            } else {
                                valid = false;
                                break;
                            }
                        }
                        if (valid && anyNonEmpty) return items;
                    }
                } catch (Throwable ignored) {
                }
            }
        }

        // 3. Serialize BlockEntity NBT via saveWithoutMetadata and decode "Items" with ItemStack.CODEC
        if (level != null) {
            try {
                net.minecraft.nbt.CompoundTag tag = be.saveWithoutMetadata(level.registryAccess());
                var ops = level.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
                var itemsOpt = tag.getList("Items");
                if (itemsOpt.isPresent()) {
                    List<ItemStack> items = new ArrayList<>(6);
                    for (int i = 0; i < 6; i++) items.add(ItemStack.EMPTY);
                    boolean anyNonEmpty = false;
                    for (net.minecraft.nbt.Tag entryTag : itemsOpt.get()) {
                        if (entryTag instanceof net.minecraft.nbt.CompoundTag itemCompound) {
                            int slot = itemCompound.getByteOr("Slot", (byte) -1);
                            if (slot >= 0 && slot < 6) {
                                var parsed = ItemStack.CODEC.parse(ops, itemCompound).result();
                                if (parsed.isPresent() && !parsed.get().isEmpty()) {
                                    items.set(slot, parsed.get());
                                    anyNonEmpty = true;
                                }
                            }
                        }
                    }
                    if (anyNonEmpty) return items;
                }
            } catch (Throwable ignored) {
            }
        }

        return List.of();
    }

    private static void renderChiseledShelfGrid(GuiGraphicsExtractor graphics, int startX, int startY, ChiseledShelfInfo info, boolean singleHoveredOnly) {
        if (singleHoveredOnly) {
            int slotSize = 18;
            int hovered = info.hoveredSlot();
            ItemStack activeStack = (hovered >= 0 && hovered < 6) ? info.slots().get(hovered) : ItemStack.EMPTY;
            boolean hasActiveBook = !activeStack.isEmpty();

            int fillColor = hasActiveBook ? 0x55FACC15 : 0x441E293B;
            int edgeColor = hasActiveBook ? 0xFFFACC15 : 0x8864748B;
            RenderUtils.drawChamferedBox(graphics, startX, startY, slotSize, slotSize, fillColor, edgeColor, edgeColor);

            if (hasActiveBook) {
                drawScaledItem(graphics, activeStack, startX + 1, startY + 1, 1.0f);
            }
            return;
        }

        int slotSize = 13;
        int gap = 1;
        for (int i = 0; i < 6; i++) {
            int row = i / 3;
            int col = i % 3;
            int sx = startX + col * (slotSize + gap);
            int sy = startY + row * (slotSize + gap);
            boolean isHovered = (i == info.hoveredSlot());

            int fillColor = isHovered ? 0x55FACC15 : 0x441E293B;
            int edgeColor = isHovered ? 0xFFFACC15 : 0x8864748B;
            RenderUtils.drawChamferedBox(graphics, sx, sy, slotSize, slotSize, fillColor, edgeColor, edgeColor);

            ItemStack stack = info.slots().get(i);
            if (!stack.isEmpty()) {
                drawScaledItem(graphics, stack, sx + 1, sy + 1, 0.6875f);
            }
        }
    }

    private static Component buildHoveredShelfSlotLabel(ChiseledShelfInfo info) {
        int slot = info.hoveredSlot();
        if (slot < 0 || slot >= 6) {
            int filled = 0;
            for (ItemStack s : info.slots()) {
                if (!s.isEmpty()) filled++;
            }
            return Component.literal("Books: " + filled + "/6").withStyle(ChatFormatting.GRAY);
        }
        ItemStack stack = info.slots().get(slot);
        int displaySlotNum = slot + 1;
        if (stack.isEmpty()) {
            return Component.literal("Slot " + displaySlotNum + ": Empty").withStyle(ChatFormatting.DARK_GRAY);
        }
        String name = stack.getHoverName().getString();
        var storedEnch = stack.get(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS);
        if (storedEnch != null && !storedEnch.isEmpty()) {
            List<String> enchNames = new ArrayList<>();
            for (var entry : storedEnch.entrySet()) {
                enchNames.add(net.minecraft.world.item.enchantment.Enchantment.getFullname(entry.getKey(), entry.getIntValue()).getString());
            }
            return Component.literal("Slot " + displaySlotNum + ": " + String.join(", ", enchNames))
                    .withStyle(ChatFormatting.AQUA);
        }
        return Component.literal("Slot " + displaySlotNum + ": " + name)
                .withStyle(ChatFormatting.GOLD);
    }

    private static int[] measureContentsWidget(BlockContentsInfo info) {
        boolean showBar = hasLiveCookingProgressSupport();
        return switch (info.layout()) {
            case FURNACE -> new int[]{showBar ? 38 : 31, 27};
            case ALLOY_SMELTER -> new int[]{showBar ? 52 : 45, 31};
            case BREWING_STAND -> new int[]{55, 31};
            case HOPPER -> new int[]{69, 13};
            case CAMPFIRE -> new int[]{27, 27};
            case GRID_3X3 -> new int[]{41, 41};
            case DYNAMIC_GUI -> {
                if (info.dynamicBlueprint() != null) {
                    yield new int[]{info.dynamicBlueprint().width(), info.dynamicBlueprint().height()};
                }
                yield new int[]{18, 18};
            }
            case GENERIC -> {
                int count = Math.max(1, info.entries().size() + (info.hasOverflow() ? 1 : 0));
                if (count == 1 && !info.hasOverflow()) yield new int[]{18, 18};
                int cols = Math.min(9, count);
                int rows = (count + cols - 1) / cols;
                yield new int[]{cols * 13 + (cols - 1), rows * 13 + (rows - 1)};
            }
        };
    }

    private static int readLecternPageCount(net.minecraft.world.level.block.entity.LecternBlockEntity lectern) {
        for (Class<?> cls = lectern.getClass(); cls != null && cls != Object.class; cls = cls.getSuperclass()) {
            try {
                java.lang.reflect.Field f = cls.getDeclaredField("pageCount");
                f.setAccessible(true);
                return f.getInt(lectern);
            } catch (Throwable ignored) {
            }
        }
        return 0;
    }

    private static boolean isModdedSmelterBlock(Block block, net.minecraft.world.level.block.entity.BlockEntity be) {
        String idPath = BuiltInRegistries.BLOCK.getKey(block).getPath().toLowerCase(Locale.ROOT);
        String clsName = be.getClass().getSimpleName().toLowerCase(Locale.ROOT);
        return idPath.contains("smelter")
                || idPath.contains("furnace")
                || idPath.contains("alloy")
                || clsName.contains("smelter")
                || clsName.contains("furnace")
                || clsName.contains("alloy");
    }

    private static float readFurnaceCookingProgress(net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity furnace) {
        for (Class<?> cls = furnace.getClass(); cls != null && cls != Object.class; cls = cls.getSuperclass()) {
            for (java.lang.reflect.Field f : cls.getDeclaredFields()) {
                if (net.minecraft.world.inventory.ContainerData.class.isAssignableFrom(f.getType())) {
                    try {
                        f.setAccessible(true);
                        if (f.get(furnace) instanceof net.minecraft.world.inventory.ContainerData data && data.getCount() >= 4) {
                            int cookTime = data.get(2);
                            int cookTotal = Math.max(1, data.get(3));
                            if (cookTime > 0) {
                                return Mth.clamp((float) cookTime / (float) cookTotal, 0.0f, 1.0f);
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        return 0.0f;
    }

    private static float readBrewingProgress(net.minecraft.world.level.block.entity.BrewingStandBlockEntity brewing) {
        for (Class<?> cls = brewing.getClass(); cls != null && cls != Object.class; cls = cls.getSuperclass()) {
            for (java.lang.reflect.Field f : cls.getDeclaredFields()) {
                if (net.minecraft.world.inventory.ContainerData.class.isAssignableFrom(f.getType())) {
                    try {
                        f.setAccessible(true);
                        if (f.get(brewing) instanceof net.minecraft.world.inventory.ContainerData data && data.getCount() >= 1) {
                            int remainingTicks = data.get(0);
                            if (remainingTicks > 0 && remainingTicks <= 400) {
                                return Mth.clamp((400.0f - remainingTicks) / 400.0f, 0.0f, 1.0f);
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        return 0.0f;
    }

    private static BlockContentsInfo getBlockContentsInfo(ClientLevel level, BlockPos pos, BlockState state, int maxContainerSlots, boolean exactSmallGui) {
        Block block = state.getBlock();

        // 1. Flower Pot (always synced on client via block class)
        if (block instanceof FlowerPotBlock flowerPot) {
            Block potted = flowerPot.getPotted();
            if (potted != Blocks.AIR) {
                ItemStack plantStack = new ItemStack(potted.asItem());
                if (!plantStack.isEmpty()) {
                    return new BlockContentsInfo(
                            List.of(new ContentEntry(plantStack, 1, 1)),
                            Component.literal(plantStack.getHoverName().getString()).withStyle(ChatFormatting.GREEN)
                    );
                }
            }
            return null;
        }

        net.minecraft.world.level.block.entity.BlockEntity authBe = resolveAuthoritativeBlockEntity(level, pos);
        net.minecraft.world.level.block.entity.BlockEntity clientBe = level.getBlockEntity(pos);
        net.minecraft.world.level.block.entity.BlockEntity be = (authBe != null) ? authBe : clientBe;
        if (be == null) return null;

        // Modded smelters / alloy furnaces (e.g., BetterEnd End Stone Smelter) using Container
        if (!(be instanceof net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity)
                && be instanceof net.minecraft.world.Container smelterContainer
                && isModdedSmelterBlock(block, be)) {
            int rawSize = smelterContainer.getContainerSize();
            int slotCount = Math.min(4, rawSize);
            ItemStack[] slots = new ItemStack[slotCount];
            java.util.Arrays.fill(slots, ItemStack.EMPTY);
            boolean hasAnyItem = false;
            for (int i = 0; i < slotCount; i++) {
                slots[i] = smelterContainer.getItem(i);
                if (!slots[i].isEmpty()) hasAnyItem = true;
            }
            if (!hasAnyItem) {
                List<ItemStack> cached = getCachedBlockItems(level, pos);
                for (int i = 0; i < slotCount && i < cached.size(); i++) {
                    slots[i] = cached.get(i);
                    if (!slots[i].isEmpty()) hasAnyItem = true;
                }
            }
            if (!hasAnyItem) return null;

            List<Component> labels = new ArrayList<>(1);
            int outputIdx = slotCount - 1;
            ItemStack out = slots[outputIdx];
            if (!out.isEmpty()) {
                labels.add(Component.literal("Output: " + (out.getCount() != 1 ? out.getCount() + "x " : "") + out.getHoverName().getString())
                        .withStyle(ChatFormatting.GREEN));
            }

            if (exactSmallGui && (slotCount == 3 || slotCount == 4)) {
                List<ContentEntry> exactSlots = new ArrayList<>(slotCount);
                for (ItemStack s : slots) {
                    exactSlots.add(s.isEmpty() ? new ContentEntry(ItemStack.EMPTY, 0, 0) : new ContentEntry(s.copy(), s.getCount(), 1));
                }
                ContainerGuiLayout layout = (slotCount == 4) ? ContainerGuiLayout.ALLOY_SMELTER : ContainerGuiLayout.FURNACE;
                return new BlockContentsInfo(layout, exactSlots, labels, 0.0f, 0.0f, false);
            }
            var nonEmpty = new ArrayList<ItemStack>(slotCount);
            for (ItemStack s : slots) {
                if (!s.isEmpty()) nonEmpty.add(s);
            }
            return new BlockContentsInfo(ContainerGuiLayout.GENERIC, mergeItemStacks(nonEmpty, slotCount), labels, 0.0f, 0.0f, false);
        }

        // Dynamic captured GUI layout for any modded machine/container (1..12 slots)
        String blockIdStr = BuiltInRegistries.BLOCK.getKey(block).toString();
        if (exactSmallGui && !blockIdStr.startsWith("minecraft:") && be instanceof net.minecraft.world.Container moddedContainer) {
            ensureGuiLayoutsLoaded();
            DynamicGuiBlueprint bp = MODDED_GUI_LAYOUTS.get(blockIdStr);
            if (bp != null && bp.slots().size() == moddedContainer.getContainerSize()) {
                int slotCount = bp.slots().size();
                ItemStack[] slots = new ItemStack[slotCount];
                boolean hasAnyItem = false;
                int totalItems = 0;
                for (int i = 0; i < slotCount; i++) {
                    slots[i] = moddedContainer.getItem(i);
                    if (!slots[i].isEmpty()) {
                        hasAnyItem = true;
                        totalItems += slots[i].getCount();
                    }
                }
                if (!hasAnyItem) {
                    List<ItemStack> cached = getCachedBlockItems(level, pos);
                    for (int i = 0; i < slotCount && i < cached.size(); i++) {
                        slots[i] = cached.get(i);
                        if (!slots[i].isEmpty()) {
                            hasAnyItem = true;
                            totalItems += slots[i].getCount();
                        }
                    }
                }
                if (hasAnyItem) {
                    List<ContentEntry> exactSlots = new ArrayList<>(slotCount);
                    int occupied = 0;
                    for (ItemStack s : slots) {
                        if (!s.isEmpty()) occupied++;
                        exactSlots.add(s.isEmpty() ? new ContentEntry(ItemStack.EMPTY, 0, 0) : new ContentEntry(s.copy(), s.getCount(), 1));
                    }
                    Component label = Component.literal(totalItems + " items (" + occupied + "/" + slotCount + ")").withStyle(ChatFormatting.GRAY);
                    return new BlockContentsInfo(ContainerGuiLayout.DYNAMIC_GUI, exactSlots, List.of(label), 0.0f, 0.0f, false, bp);
                }
            }
        }

        return switch (be) {
            // 2. Lectern
            case net.minecraft.world.level.block.entity.LecternBlockEntity lectern -> {
                ItemStack book = lectern.getBook();
                if (book.isEmpty()) yield null;
                String title = book.getHoverName().getString();
                int totalPages = readLecternPageCount(lectern);
                var written = book.get(net.minecraft.core.component.DataComponents.WRITTEN_BOOK_CONTENT);
                if (written != null) {
                    if (!written.title().raw().isEmpty()) {
                        title = written.title().raw();
                    }
                    if (totalPages == 0) totalPages = written.pages().size();
                } else {
                    var writable = book.get(net.minecraft.core.component.DataComponents.WRITABLE_BOOK_CONTENT);
                    if (writable != null && totalPages == 0) {
                        totalPages = writable.pages().size();
                    }
                }
                int currentPage = Math.max(1, lectern.getPage() + 1);
                String pageSuffix = (totalPages != 0)
                        ? (" (p." + currentPage + "/" + totalPages + ")")
                        : (" (p." + currentPage + ")");
                yield new BlockContentsInfo(
                        List.of(new ContentEntry(book.copy(), 1, 1)),
                        Component.literal(title + pageSuffix).withStyle(ChatFormatting.GOLD)
                );
            }

            // 3. Jukebox
            case net.minecraft.world.level.block.entity.JukeboxBlockEntity jukebox -> {
                ItemStack disc = jukebox.getTheItem();
                if (disc.isEmpty()) yield null;
                yield new BlockContentsInfo(
                        List.of(new ContentEntry(disc.copy(), 1, 1)),
                        Component.literal(disc.getHoverName().getString()).withStyle(ChatFormatting.AQUA)
                );
            }

            // 4. Decorated Pot
            case net.minecraft.world.level.block.entity.DecoratedPotBlockEntity pot -> {
                ItemStack stored = pot.getTheItem();
                if (stored.isEmpty()) yield null;
                String countPrefix = stored.getCount() > 1 ? (stored.getCount() + "x ") : "";
                yield new BlockContentsInfo(
                        List.of(new ContentEntry(stored.copy(), stored.getCount(), 1)),
                        Component.literal(countPrefix + stored.getHoverName().getString()).withStyle(ChatFormatting.GOLD)
                );
            }

            // 5. Campfire / Soul Campfire (4 slots)
            case net.minecraft.world.level.block.entity.CampfireBlockEntity campfire -> {
                var items = campfire.getItems();
                List<ItemStack> rawCooking = new ArrayList<>(4);
                for (ItemStack s : items) {
                    if (!s.isEmpty()) rawCooking.add(s);
                }
                if (rawCooking.isEmpty()) yield null;

                Component label = (rawCooking.size() == 1)
                        ? Component.literal("Cooking: " + rawCooking.getFirst().getHoverName().getString()).withStyle(ChatFormatting.YELLOW)
                        : Component.literal("Cooking: " + rawCooking.size() + "/4").withStyle(ChatFormatting.YELLOW);

                if (exactSmallGui) {
                    List<ContentEntry> exact4 = new ArrayList<>(4);
                    for (int i = 0; i <= 3; i++) {
                        ItemStack s = (i < items.size()) ? items.get(i) : ItemStack.EMPTY;
                        exact4.add(s.isEmpty() ? new ContentEntry(ItemStack.EMPTY, 0, 0) : new ContentEntry(s.copy(), 1, 1));
                    }
                    yield new BlockContentsInfo(ContainerGuiLayout.CAMPFIRE, exact4, label, 0.0f, 0.0f);
                }
                yield new BlockContentsInfo(mergeItemStacks(rawCooking, 4), label);
            }

            // 6. Furnace / Smoker / Blast Furnace (3 slots: input, fuel, output)
            case net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity furnace -> {
                ItemStack[] slots = new ItemStack[]{furnace.getItem(0), furnace.getItem(1), furnace.getItem(2)};
                boolean hasAnyItem = !slots[0].isEmpty() || !slots[1].isEmpty() || !slots[2].isEmpty();
                if (!hasAnyItem) {
                    List<ItemStack> cached = getCachedBlockItems(level, pos);
                    for (int i = 0; i < 3 && i < cached.size(); i++) {
                        slots[i] = cached.get(i);
                        if (!slots[i].isEmpty()) hasAnyItem = true;
                    }
                }
                if (!hasAnyItem) yield null;

                List<Component> labels = new ArrayList<>(1);
                ItemStack out = slots[2];
                if (!out.isEmpty()) {
                    labels.add(Component.literal("Output: " + (out.getCount() != 1 ? out.getCount() + "x " : "") + out.getHoverName().getString())
                            .withStyle(ChatFormatting.GREEN));
                }

                float cookPct = 0.0f;
                if (hasLiveCookingProgressSupport()) {
                    cookPct = readFurnaceCookingProgress(furnace);
                    if (cookPct == 0.0f) {
                        FurnaceProgressData jadeProg = JADE_FURNACE_PROGRESS.get(level.dimension().identifier() + "|" + pos.asLong());
                        if (jadeProg != null && (System.currentTimeMillis() - jadeProg.updatedAtMs()) < 2000L) {
                            int elapsedTicks = (int) ((System.currentTimeMillis() - jadeProg.updatedAtMs()) / 50L);
                            int cookTime = Math.min(jadeProg.cookTotal(), jadeProg.cookTime() + elapsedTicks);
                            int cookTotal = Math.max(1, jadeProg.cookTotal());
                            cookPct = cookTime > 0 ? Mth.clamp((float) cookTime / (float) cookTotal, 0.0f, 1.0f) : 0.0f;
                        }
                    }
                }

                if (exactSmallGui) {
                    List<ContentEntry> exact3 = new ArrayList<>(3);
                    for (ItemStack s : slots) {
                        exact3.add(s.isEmpty() ? new ContentEntry(ItemStack.EMPTY, 0, 0) : new ContentEntry(s.copy(), s.getCount(), 1));
                    }
                    yield new BlockContentsInfo(ContainerGuiLayout.FURNACE, exact3, labels, 0.0f, cookPct, false);
                }
                var nonEmpty = new ArrayList<ItemStack>(3);
                for (ItemStack s : slots) {
                    if (!s.isEmpty()) nonEmpty.add(s);
                }
                yield new BlockContentsInfo(ContainerGuiLayout.GENERIC, mergeItemStacks(nonEmpty, 3), labels, 0.0f, cookPct, false);
            }

            // 7. Brewing Stand (5 slots: 3 bottles + ingredient + blaze fuel)
            case net.minecraft.world.level.block.entity.BrewingStandBlockEntity brewing -> {
                ItemStack[] slots = new ItemStack[5];
                int occupied = 0;
                int totalItems = 0;
                for (int i = 0; i != 5; i++) {
                    slots[i] = brewing.getItem(i);
                    if (!slots[i].isEmpty()) {
                        occupied++;
                        totalItems += slots[i].getCount();
                    }
                }
                if (occupied == 0) {
                    List<ItemStack> cached = getCachedBlockItems(level, pos);
                    for (int i = 0; i < 5 && i < cached.size(); i++) {
                        slots[i] = cached.get(i);
                        if (!slots[i].isEmpty()) {
                            occupied++;
                            totalItems += slots[i].getCount();
                        }
                    }
                }
                if (occupied == 0) yield null;

                float brewPct = 0.0f;
                if (hasLiveCookingProgressSupport()) {
                    brewPct = readBrewingProgress(brewing);
                    if (brewPct == 0.0f) {
                        BrewingProgressData jadeBrew = JADE_BREWING_PROGRESS.get(level.dimension().identifier() + "|" + pos.asLong());
                        if (jadeBrew != null && (System.currentTimeMillis() - jadeBrew.updatedAtMs()) < 2000L) {
                            int elapsedTicks = (int) ((System.currentTimeMillis() - jadeBrew.updatedAtMs()) / 50L);
                            int remaining = Math.max(0, jadeBrew.remainingTicks() - elapsedTicks);
                            if (remaining > 0 && remaining <= 400) {
                                brewPct = Mth.clamp((400.0f - remaining) / 400.0f, 0.0f, 1.0f);
                            }
                        }
                    }
                }

                Component label = Component.literal(totalItems + " items (" + occupied + "/5)").withStyle(ChatFormatting.GRAY);

                if (exactSmallGui) {
                    List<ContentEntry> exact5 = new ArrayList<>(5);
                    for (ItemStack s : slots) {
                        exact5.add(s.isEmpty() ? new ContentEntry(ItemStack.EMPTY, 0, 0) : new ContentEntry(s.copy(), s.getCount(), 1));
                    }
                    yield new BlockContentsInfo(ContainerGuiLayout.BREWING_STAND, exact5, label, 0.0f, brewPct);
                }
                var nonEmpty = new ArrayList<ItemStack>(5);
                for (ItemStack s : slots) {
                    if (!s.isEmpty()) nonEmpty.add(s);
                }
                yield new BlockContentsInfo(ContainerGuiLayout.GENERIC, mergeItemStacks(nonEmpty, 5), label, 0.0f, brewPct);
            }

            // 8. Hopper (5 slots + Locked/Unlocked status even when empty)
            case net.minecraft.world.level.block.entity.HopperBlockEntity hopper -> {
                ItemStack[] slots = new ItemStack[5];
                var nonEmpty = new ArrayList<ItemStack>(5);
                int totalItems = 0;
                for (int i = 0; i != 5; i++) {
                    slots[i] = hopper.getItem(i);
                    if (!slots[i].isEmpty()) {
                        totalItems += slots[i].getCount();
                        nonEmpty.add(slots[i]);
                    }
                }
                if (nonEmpty.isEmpty()) {
                    List<ItemStack> cached = getCachedBlockItems(level, pos);
                    for (int i = 0; i < 5 && i < cached.size(); i++) {
                        slots[i] = cached.get(i);
                        if (!slots[i].isEmpty()) {
                            totalItems += slots[i].getCount();
                            nonEmpty.add(slots[i]);
                        }
                    }
                }
                boolean isLocked = state.hasProperty(BlockStateProperties.ENABLED) && !state.getValue(BlockStateProperties.ENABLED);
                if (nonEmpty.isEmpty() && !isLocked) yield null;
                List<Component> labels = new ArrayList<>(2);
                if (isLocked) {
                    labels.add(Component.literal("Locked").withStyle(ChatFormatting.RED));
                }
                if (!nonEmpty.isEmpty()) {
                    labels.add(Component.literal(totalItems + " items (" + nonEmpty.size() + "/5)").withStyle(ChatFormatting.GRAY));
                }
                if (exactSmallGui) {
                    List<ContentEntry> exact5 = new ArrayList<>(5);
                    for (ItemStack s : slots) {
                        exact5.add(s.isEmpty() ? new ContentEntry(ItemStack.EMPTY, 0, 0) : new ContentEntry(s.copy(), s.getCount(), 1));
                    }
                    yield new BlockContentsInfo(ContainerGuiLayout.HOPPER, exact5, labels, 0.0f, 0.0f, false);
                }
                yield new BlockContentsInfo(ContainerGuiLayout.GENERIC, mergeItemStacks(nonEmpty, 5), labels, 0.0f, 0.0f, false);
            }

            // 9. Crafter (9 slots with locked-slot visual + powered state)
            case net.minecraft.world.level.block.entity.CrafterBlockEntity crafter -> {
                var nonEmpty = new ArrayList<ItemStack>(9);
                var exact9 = new ArrayList<ContentEntry>(9);
                int totalItems = 0;
                int lockedCount = 0;
                for (int i = 0; i != 9; i++) {
                    boolean isLocked = crafter.isSlotDisabled(i);
                    if (isLocked) lockedCount++;
                    ItemStack s = crafter.getItem(i);
                    if (!s.isEmpty()) {
                        totalItems += s.getCount();
                        nonEmpty.add(s);
                        exact9.add(new ContentEntry(s.copy(), s.getCount(), 1, isLocked));
                    } else {
                        exact9.add(new ContentEntry(ItemStack.EMPTY, 0, 0, isLocked));
                    }
                }
                if (nonEmpty.isEmpty() && lockedCount == 0) yield null;
                List<Component> labels = new ArrayList<>(1);
                if (!nonEmpty.isEmpty()) {
                    labels.add(Component.literal(totalItems + " items (" + nonEmpty.size() + "/" + (9 - lockedCount) + ")")
                            .withStyle(ChatFormatting.GRAY));
                }
                if (exactSmallGui) {
                    yield new BlockContentsInfo(ContainerGuiLayout.GRID_3X3, exact9, labels, 0.0f, 0.0f, false);
                }
                yield new BlockContentsInfo(ContainerGuiLayout.GENERIC, mergeItemStacks(nonEmpty, 9), labels, 0.0f, 0.0f, false);
            }

            // 10. Dispenser / Dropper (9 slots)
            case net.minecraft.world.level.block.entity.DispenserBlockEntity dispenser -> {
                ItemStack[] slots = new ItemStack[9];
                var nonEmpty = new ArrayList<ItemStack>(9);
                int totalItems = 0;
                for (int i = 0; i != 9; i++) {
                    slots[i] = dispenser.getItem(i);
                    if (!slots[i].isEmpty()) {
                        totalItems += slots[i].getCount();
                        nonEmpty.add(slots[i]);
                    }
                }
                if (nonEmpty.isEmpty()) {
                    List<ItemStack> cached = getCachedBlockItems(level, pos);
                    for (int i = 0; i < 9 && i < cached.size(); i++) {
                        slots[i] = cached.get(i);
                        if (!slots[i].isEmpty()) {
                            totalItems += slots[i].getCount();
                            nonEmpty.add(slots[i]);
                        }
                    }
                }
                if (nonEmpty.isEmpty()) yield null;
                Component label = Component.literal(totalItems + " items (" + nonEmpty.size() + "/9)").withStyle(ChatFormatting.GRAY);
                if (exactSmallGui) {
                    List<ContentEntry> exact9 = new ArrayList<>(9);
                    for (ItemStack s : slots) {
                        exact9.add(s.isEmpty() ? new ContentEntry(ItemStack.EMPTY, 0, 0) : new ContentEntry(s.copy(), s.getCount(), 1));
                    }
                    yield new BlockContentsInfo(ContainerGuiLayout.GRID_3X3, exact9, label, 0.0f, 0.0f);
                }
                yield new BlockContentsInfo(mergeItemStacks(nonEmpty, 9), label);
            }

            // 10. Wooden Shelf (3 slots, synced via Bookshelf Inspector or singleplayer)
            case net.minecraft.world.level.block.entity.ShelfBlockEntity shelfBlock -> {
                ItemStack[] slots = new ItemStack[3];
                var nonEmpty = new ArrayList<ItemStack>(3);
                int totalItems = 0;
                for (int i = 0; i < 3; i++) {
                    slots[i] = shelfBlock.getItem(i);
                    if (!slots[i].isEmpty()) {
                        totalItems += slots[i].getCount();
                        nonEmpty.add(slots[i]);
                    }
                }
                if (nonEmpty.isEmpty()) {
                    List<ItemStack> cached = getCachedBlockItems(level, pos);
                    for (int i = 0; i < 3 && i < cached.size(); i++) {
                        slots[i] = cached.get(i);
                        if (!slots[i].isEmpty()) {
                            totalItems += slots[i].getCount();
                            nonEmpty.add(slots[i]);
                        }
                    }
                }
                if (nonEmpty.isEmpty()) yield null;
                Component label = Component.literal(totalItems + " items (" + nonEmpty.size() + "/3)").withStyle(ChatFormatting.GRAY);
                yield new BlockContentsInfo(mergeItemStacks(nonEmpty, 3), label);
            }

            // 11. Generic Containers (Chests, Double Chests, Barrels, Shulker Boxes, etc.)
            case net.minecraft.world.Container container -> {
                if (maxContainerSlots <= 0) yield null;
                List<net.minecraft.world.Container> containersToScan = new ArrayList<>(2);
                containersToScan.add(container);

                // Resolve connected half of a Double Chest directly via chunk lookup so both halves are always read safely
                if (block instanceof ChestBlock
                        && state.hasProperty(ChestBlock.TYPE)
                        && state.getValue(ChestBlock.TYPE) != net.minecraft.world.level.block.state.properties.ChestType.SINGLE) {
                    net.minecraft.core.Direction connectedDir = ChestBlock.getConnectedDirection(state);
                    BlockPos neighborPos = pos.relative(connectedDir);
                    net.minecraft.world.level.block.entity.BlockEntity neighborBe = resolveAuthoritativeBlockEntity(level, neighborPos);
                    if (neighborBe instanceof net.minecraft.world.Container neighborContainer && neighborContainer != container) {
                        containersToScan.add(neighborContainer);
                    }
                }

                List<ItemStack> allNonEmpty = new ArrayList<>();
                int totalItems = 0;
                for (net.minecraft.world.Container c : containersToScan) {
                    for (int i = 0; i < c.getContainerSize(); i++) {
                        ItemStack s = c.getItem(i);
                        if (!s.isEmpty()) {
                            totalItems += s.getCount();
                            allNonEmpty.add(s);
                        }
                    }
                }
                if (allNonEmpty.isEmpty()) {
                    for (ItemStack s : getCachedBlockItems(level, pos)) {
                        if (!s.isEmpty()) {
                            totalItems += s.getCount();
                            allNonEmpty.add(s);
                        }
                    }
                    if (block instanceof ChestBlock
                            && state.hasProperty(ChestBlock.TYPE)
                            && state.getValue(ChestBlock.TYPE) != net.minecraft.world.level.block.state.properties.ChestType.SINGLE) {
                        BlockPos neighborPos = pos.relative(ChestBlock.getConnectedDirection(state));
                        for (ItemStack s : getCachedBlockItems(level, neighborPos)) {
                            if (!s.isEmpty()) {
                                totalItems += s.getCount();
                                allNonEmpty.add(s);
                            }
                        }
                    }
                }
                if (allNonEmpty.isEmpty()) {
                    if (isUnopenedLootContainer(level, pos, be)) {
                        yield new BlockContentsInfo(
                                ContainerGuiLayout.GENERIC,
                                List.of(),
                                List.of(Component.literal("What could it be?").withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC)),
                                0.0f,
                                0.0f,
                                false
                        );
                    }
                    yield null;
                }

                if (exactSmallGui && containersToScan.size() == 1 && container.getContainerSize() <= 9) {
                    int size = container.getContainerSize();
                    ContainerGuiLayout smallLayout = (size == 5) ? ContainerGuiLayout.HOPPER
                            : (size == 4) ? ContainerGuiLayout.CAMPFIRE
                            : (size == 9) ? ContainerGuiLayout.GRID_3X3
                            : ContainerGuiLayout.GENERIC;
                    Component label = Component.literal(totalItems + " items (" + allNonEmpty.size() + "/" + size + ")").withStyle(ChatFormatting.GRAY);
                    if (smallLayout != ContainerGuiLayout.GENERIC) {
                        yield new BlockContentsInfo(smallLayout, buildExactSlotEntries(container, size), label, 0.0f, 0.0f);
                    }
                }

                List<ContentEntry> allMerged = mergeItemStacks(allNonEmpty, Integer.MAX_VALUE);
                boolean hasOverflow = allMerged.size() > maxContainerSlots;
                List<ContentEntry> visibleMerged = hasOverflow ? allMerged.subList(0, maxContainerSlots) : allMerged;

                Component label;
                if (allMerged.size() == 1) {
                    ContentEntry only = allMerged.getFirst();
                    String prefix = only.totalCount() != 1 ? (only.totalCount() + "x ") : "";
                    label = Component.literal(prefix + only.stack().getHoverName().getString()).withStyle(ChatFormatting.GRAY);
                } else {
                    label = Component.literal(totalItems + " items (" + allNonEmpty.size() + " stacks)").withStyle(ChatFormatting.GRAY);
                }
                yield new BlockContentsInfo(ContainerGuiLayout.GENERIC, visibleMerged, List.of(label), 0.0f, 0.0f, hasOverflow);
            }

            default -> null;
        };
    }

    private static List<ContentEntry> buildExactSlotEntries(net.minecraft.world.Container container, int slotCount) {
        List<ContentEntry> slots = new ArrayList<>(slotCount);
        for (int i = 0; i < slotCount; i++) {
            ItemStack s = (i < container.getContainerSize()) ? container.getItem(i) : ItemStack.EMPTY;
            slots.add(s.isEmpty() ? new ContentEntry(ItemStack.EMPTY, 0, 0) : new ContentEntry(s.copy(), s.getCount(), 1));
        }
        return slots;
    }

    private static void renderBlockContentsGrid(GuiGraphicsExtractor graphics, int startX, int startY, BlockContentsInfo info) {
        List<ContentEntry> entries = info.entries();
        if (entries.isEmpty()) return;

        switch (info.layout()) {
            case FURNACE -> {
                boolean showBar = hasLiveCookingProgressSupport();
                drawMiniSlot(graphics, startX, startY, entries.getFirst());
                drawMiniSlot(graphics, startX, startY + 14, entries.size() != 1 ? entries.get(1) : null);
                drawMiniSlot(graphics, startX + (showBar ? 25 : 18), startY + 7, entries.size() == 3 ? entries.get(2) : null);

                if (showBar) {
                    int progX = startX + 15;
                    int progY = startY + 12;
                    int progW = 8;
                    graphics.fill(progX, progY, progX + progW, progY + 3, 0x660F172A);
                    if (info.progressPct() > 0.0f) {
                        int fillW = Math.max(1, Math.round(progW * info.progressPct()));
                        graphics.fill(progX, progY, progX + fillW, progY + 3, 0xFFFACC15);
                    }
                }
                return;
            }
            case ALLOY_SMELTER -> {
                boolean showBar = hasLiveCookingProgressSupport();
                drawMiniSlot(graphics, startX, startY, entries.getFirst());
                drawMiniSlot(graphics, startX + 14, startY, entries.size() >= 2 ? entries.get(1) : null);
                drawMiniSlot(graphics, startX + 7, startY + 18, entries.size() >= 3 ? entries.get(2) : null);
                drawMiniSlot(graphics, startX + (showBar ? 39 : 32), startY + 9, entries.size() >= 4 ? entries.get(3) : null);

                if (showBar) {
                    int progX = startX + 29;
                    int progY = startY + 14;
                    int progW = 8;
                    graphics.fill(progX, progY, progX + progW, progY + 3, 0x660F172A);
                    if (info.progressPct() > 0.0f) {
                        int fillW = Math.max(1, Math.round(progW * info.progressPct()));
                        graphics.fill(progX, progY, progX + fillW, progY + 3, 0xFFFACC15);
                    }
                }
                return;
            }
            case BREWING_STAND -> {
                drawMiniSlot(graphics, startX, startY, entries.size() == 5 ? entries.get(4) : null);
                drawMiniSlot(graphics, startX + 28, startY, entries.size() == 5 ? entries.get(3) : null);
                drawMiniSlot(graphics, startX + 14, startY + 15, entries.getFirst());
                drawMiniSlot(graphics, startX + 28, startY + 18, entries.size() != 1 ? entries.get(1) : null);
                drawMiniSlot(graphics, startX + 42, startY + 15, entries.size() == 5 ? entries.get(2) : null);

                if (hasLiveCookingProgressSupport()) {
                    int barX = startX + 44;
                    int barY = startY + 1;
                    int barW = 3;
                    int barH = 12;
                    graphics.fill(barX, barY, barX + barW, barY + barH, 0x660F172A);
                    if (info.progressPct() > 0.0f) {
                        int fillH = Math.max(1, Math.round(barH * info.progressPct()));
                        graphics.fill(barX, barY, barX + barW, barY + fillH, 0xFFFACC15);
                    }
                }
                return;
            }
            case HOPPER -> {
                for (int i = 0; i != 5; i++) {
                    drawMiniSlot(graphics, startX + i * 14, startY, i != entries.size() ? entries.get(i) : null);
                }
                return;
            }
            case CAMPFIRE -> {
                for (int i = 0; i != 4; i++) {
                    int row = i / 2;
                    int col = i % 2;
                    drawMiniSlot(graphics, startX + col * 14, startY + row * 14, i != entries.size() ? entries.get(i) : null);
                }
                return;
            }
            case GRID_3X3 -> {
                for (int i = 0; i != 9; i++) {
                    int row = i / 3;
                    int col = i % 3;
                    drawMiniSlot(graphics, startX + col * 14, startY + row * 14, i != entries.size() ? entries.get(i) : null);
                }
                return;
            }
            case DYNAMIC_GUI -> {
                DynamicGuiBlueprint bp = info.dynamicBlueprint();
                if (bp != null) {
                    List<DynamicSlotPos> positions = bp.slots();
                    for (int i = 0; i < positions.size(); i++) {
                        DynamicSlotPos p = positions.get(i);
                        drawMiniSlot(graphics, startX + p.x(), startY + p.y(), i < entries.size() ? entries.get(i) : null);
                    }
                }
                return;
            }
            case GENERIC -> {
            }
        }

        if (entries.size() == 1 && !info.hasOverflow()) {
            int slotSize = 18;
            RenderUtils.drawChamferedBox(graphics, startX, startY, slotSize, slotSize, 0x441E293B, 0x8864748B, 0x8864748B);
            ContentEntry entry = entries.getFirst();
            drawScaledItem(graphics, entry.stack(), startX + 1, startY + 1, 1.0f);
            if (entry.occupiedStacks() != 1 && entry.stack().getMaxStackSize() > 1) {
                drawTinyCornerNumber(graphics, startX + slotSize - 1, startY + 1, entry.occupiedStacks(), 0.75f);
            }
            if (entry.totalCount() != 1) {
                drawTinyCornerNumber(graphics, startX + slotSize - 1, startY + slotSize - 5, entry.totalCount(), 0.75f);
            }
            return;
        }
        int slotSize = 13;
        int gap = 1;
        int totalBoxes = entries.size() + (info.hasOverflow() ? 1 : 0);
        int cols = Math.min(9, totalBoxes);
        for (int i = 0; i != entries.size(); i++) {
            int row = i / cols;
            int col = i % cols;
            int sx = startX + col * (slotSize + gap);
            int sy = startY + row * (slotSize + gap);
            drawMiniSlot(graphics, sx, sy, entries.get(i));
        }
        if (info.hasOverflow()) {
            int idx = entries.size();
            int row = idx / cols;
            int col = idx % cols;
            int sx = startX + col * (slotSize + gap);
            int sy = startY + row * (slotSize + gap);
            drawEllipsisSlot(graphics, sx, sy);
        }
    }

    private static List<ContentEntry> mergeItemStacks(List<ItemStack> rawStacks, int maxEntries) {
        class MutableGroup {
            final ItemStack template;
            int totalCount;
            int occupiedStacks;

            MutableGroup(ItemStack first, int stacksCount) {
                this.template = first.copy();
                this.totalCount = first.getCount();
                this.occupiedStacks = stacksCount;
            }
        }

        List<MutableGroup> groups = new ArrayList<>();
        for (ItemStack s : rawStacks) {
            int maxStack = Math.max(1, s.getMaxStackSize());
            int stacksInEntry = Math.max(1, Mth.ceil((float) s.getCount() / (float) maxStack));
            boolean matched = false;
            for (MutableGroup g : groups) {
                if (canMergeForPreview(g.template, s)) {
                    g.totalCount += s.getCount();
                    g.occupiedStacks += stacksInEntry;
                    if (g.template.isDamageableItem() && g.template.isDamaged() && !s.isDamaged()) {
                        g.template.setDamageValue(0);
                    }
                    matched = true;
                    break;
                }
            }
            if (!matched) {
                if (groups.size() >= maxEntries) {
                    continue;
                }
                groups.add(new MutableGroup(s, stacksInEntry));
            }
        }

        List<ContentEntry> result = new ArrayList<>(groups.size());
        for (MutableGroup g : groups) {
            result.add(new ContentEntry(g.template, g.totalCount, g.occupiedStacks));
        }
        return result;
    }

    private static boolean canMergeForPreview(ItemStack a, ItemStack b) {
        if (!ItemStack.isSameItem(a, b)) {
            return false;
        }
        if (ItemStack.isSameItemSameComponents(a, b)) {
            return true;
        }
        if (!a.isDamageableItem() || !b.isDamageableItem()) {
            return false;
        }
        ItemStack normA = a.copy();
        ItemStack normB = b.copy();
        normA.remove(net.minecraft.core.component.DataComponents.DAMAGE);
        normB.remove(net.minecraft.core.component.DataComponents.DAMAGE);
        normA.remove(net.minecraft.core.component.DataComponents.REPAIR_COST);
        normB.remove(net.minecraft.core.component.DataComponents.REPAIR_COST);
        return ItemStack.isSameItemSameComponents(normA, normB);
    }

    private static void drawMiniSlot(GuiGraphicsExtractor graphics, int sx, int sy, ContentEntry entry) {
        int slotSize = 13;
        boolean locked = entry != null && entry.locked();
        int fill = locked ? 0x66451A1A : 0x441E293B;
        int border = locked ? 0xAAEF4444 : 0x8864748B;
        RenderUtils.drawChamferedBox(graphics, sx, sy, slotSize, slotSize, fill, border, border);
        if (locked) {
            // Imitate Crafter disabled/locked slot plate
            graphics.fill(sx + 2, sy + 2, sx + slotSize - 2, sy + slotSize - 2, 0x557F1D1D);
            for (int d = 3; d != slotSize - 3; d++) {
                graphics.fill(sx + d, sy + d, sx + d + 1, sy + d + 1, 0xCCF87171);
                graphics.fill(sx + slotSize - 1 - d, sy + d, sx + slotSize - d, sy + d + 1, 0xCCF87171);
            }
        }
        if (entry != null && !entry.stack().isEmpty()) {
            drawScaledItem(graphics, entry.stack(), sx + 1, sy + 1, 0.6875f);
            if (entry.occupiedStacks() != 1 && entry.stack().getMaxStackSize() > 1) {
                drawTinyCornerNumber(graphics, sx + slotSize - 1, sy + 1, entry.occupiedStacks(), 0.62f);
            }
            if (entry.totalCount() != 1) {
                drawTinyCornerNumber(graphics, sx + slotSize - 1, sy + slotSize - 4, entry.totalCount(), 0.62f);
            }
        }
    }

    private static void drawEllipsisSlot(GuiGraphicsExtractor graphics, int sx, int sy) {
        int slotSize = 13;
        RenderUtils.drawChamferedBox(graphics, sx, sy, slotSize, slotSize, 0x551E293B, 0xAA94A3B8, 0xAA94A3B8);
        int dotY = sy + 6;
        graphics.fill(sx + 3, dotY, sx + 4, dotY + 1, 0xFFE2E8F0);
        graphics.fill(sx + 6, dotY, sx + 7, dotY + 1, 0xFFE2E8F0);
        graphics.fill(sx + 9, dotY, sx + 10, dotY + 1, 0xFFE2E8F0);
    }

    private record FurnaceProgressData(int cookTime, int cookTotal, long updatedAtMs) {
    }

    private static List<Component> getBlockStateDetails(ClientLevel level, BlockPos pos, BlockState state) {
        Block block = state.getBlock();
        if (block instanceof CropBlock crop) {
            int pct = Math.round((float) crop.getAge(state) / (float) crop.getMaxAge() * 100.0f);
            boolean mature = pct >= 100;
            return List.of(Component.literal("Growth: " + pct + "%" + (mature ? " (Mature)" : ""))
                    .withStyle(mature ? ChatFormatting.GREEN : ChatFormatting.YELLOW));
        }
        if (block instanceof StemBlock && state.hasProperty(StemBlock.AGE)) {
            int pct = Math.round((state.getValue(StemBlock.AGE) / 7.0f) * 100.0f);
            boolean mature = pct >= 100;
            return List.of(Component.literal("Growth: " + pct + "%" + (mature ? " (Mature)" : ""))
                    .withStyle(mature ? ChatFormatting.GREEN : ChatFormatting.YELLOW));
        }
        if (state.hasProperty(NetherWartBlock.AGE)) {
            int pct = Math.round((state.getValue(NetherWartBlock.AGE) / 3.0f) * 100.0f);
            boolean mature = pct >= 100;
            return List.of(Component.literal("Growth: " + pct + "%" + (mature ? " (Mature)" : ""))
                    .withStyle(mature ? ChatFormatting.GREEN : ChatFormatting.YELLOW));
        }
        if (state.hasProperty(SweetBerryBushBlock.AGE)) {
            int pct = Math.round((state.getValue(SweetBerryBushBlock.AGE) / 3.0f) * 100.0f);
            boolean mature = pct >= 100;
            return List.of(Component.literal("Growth: " + pct + "%" + (mature ? " (Mature)" : ""))
                    .withStyle(mature ? ChatFormatting.GREEN : ChatFormatting.YELLOW));
        }
        if (state.hasProperty(CocoaBlock.AGE)) {
            int pct = Math.round((state.getValue(CocoaBlock.AGE) / 2.0f) * 100.0f);
            boolean mature = pct >= 100;
            return List.of(Component.literal("Growth: " + pct + "%" + (mature ? " (Mature)" : ""))
                    .withStyle(mature ? ChatFormatting.GREEN : ChatFormatting.YELLOW));
        }
        switch (block) {
            case PitcherCropBlock _ when state.hasProperty(PitcherCropBlock.AGE) -> {
                int pct = Math.round((state.getValue(PitcherCropBlock.AGE) / 4.0f) * 100.0f);
                boolean mature = pct >= 100;
                return List.of(Component.literal("Growth: " + pct + "%" + (mature ? " (Mature)" : ""))
                        .withStyle(mature ? ChatFormatting.GREEN : ChatFormatting.YELLOW));
            }
            case RepeaterBlock _ -> {
                List<Component> lines = new ArrayList<>(2);
                if (state.hasProperty(RepeaterBlock.DELAY)) {
                    int delayTicks = state.getValue(RepeaterBlock.DELAY);
                    lines.add(Component.literal("Delay: " + delayTicks)
                            .withStyle(ChatFormatting.YELLOW));
                }
                if (state.hasProperty(RepeaterBlock.LOCKED) && state.getValue(RepeaterBlock.LOCKED)) {
                    lines.add(Component.literal("Locked").withStyle(ChatFormatting.RED));
                }
                return lines;
            }
            case ComparatorBlock _ -> {
                List<Component> lines = new ArrayList<>(2);
                int outputSignal = 0;
                net.minecraft.world.level.block.entity.BlockEntity be = resolveAuthoritativeBlockEntity(level, pos);
                if (be instanceof net.minecraft.world.level.block.entity.ComparatorBlockEntity compBe) {
                    outputSignal = compBe.getOutputSignal();
                }
                lines.add(Component.literal("Output: " + outputSignal)
                        .withStyle(outputSignal != 0 ? ChatFormatting.GREEN : ChatFormatting.GRAY));
                if (state.hasProperty(ComparatorBlock.MODE)) {
                    String modeName = RenderUtils.toTitleCase(state.getValue(ComparatorBlock.MODE).getSerializedName());
                    lines.add(Component.literal("Mode: " + modeName).withStyle(ChatFormatting.AQUA));
                }
                return lines;
            }
            case NoteBlock _ -> {
                if (state.hasProperty(NoteBlock.NOTE) && state.hasProperty(NoteBlock.INSTRUMENT)) {
                    int note = state.getValue(NoteBlock.NOTE);
                    String inst = RenderUtils.toTitleCase(state.getValue(NoteBlock.INSTRUMENT).getSerializedName());
                    return List.of(Component.literal("Note: " + note + " (" + inst + ")").withStyle(ChatFormatting.AQUA));
                }
                return List.of();
            }
            case CopperBulbBlock _ -> {
                boolean lit = state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT);
                return List.of(Component.literal(lit ? "Lit" : "Unlit")
                        .withStyle(lit ? ChatFormatting.GOLD : ChatFormatting.GRAY));
            }
            case net.minecraft.world.level.block.TrialSpawnerBlock _ -> {
                return getTrialSpawnerDetails(level, pos, state);
            }
            case net.minecraft.world.level.block.SpawnerBlock _ -> {
                net.minecraft.world.level.block.entity.BlockEntity be = resolveAuthoritativeBlockEntity(level, pos);
                if (be instanceof net.minecraft.world.level.block.entity.SpawnerBlockEntity spawnerBe) {
                    Entity displayEntity = spawnerBe.getSpawner().getOrCreateDisplayEntity(level, pos);
                    if (displayEntity != null) {
                        String mobName = RenderUtils.resolveCleanEntityName(displayEntity);
                        return List.of(Component.literal("Spawns: ").withStyle(ChatFormatting.GRAY)
                                .append(Component.literal(mobName).withStyle(ChatFormatting.YELLOW)));
                    }
                }
                return List.of();
            }
            case net.minecraft.world.level.block.CommandBlock _ -> {
                net.minecraft.world.level.block.entity.BlockEntity be = resolveAuthoritativeBlockEntity(level, pos);
                if (be instanceof net.minecraft.world.level.block.entity.CommandBlockEntity cmdBe) {
                    String cmd = cmdBe.getCommandBlock().getCommand();
                    if (!cmd.isEmpty()) {
                        String shown = cmd.length() > 34 ? (cmd.substring(0, 31) + "...") : cmd;
                        return List.of(Component.literal(shown).withStyle(ChatFormatting.AQUA));
                    }
                }
                return List.of();
            }
            default -> {
            }
        }
        if (state.hasProperty(BlockStateProperties.POWER)) {
            int pwr = state.getValue(BlockStateProperties.POWER);
            return List.of(Component.literal("Redstone Power: " + pwr)
                    .withStyle(pwr != 0 ? ChatFormatting.RED : ChatFormatting.GRAY));
        }
        if (state.hasProperty(BlockStateProperties.LEVEL_HONEY)) {
            int honeyLevel = state.getValue(BlockStateProperties.LEVEL_HONEY);
            List<Component> lines = new ArrayList<>(2);
            net.minecraft.world.level.block.entity.BlockEntity be = resolveAuthoritativeBlockEntity(level, pos);
            if (be instanceof net.minecraft.world.level.block.entity.BeehiveBlockEntity beehive) {
                int bees = beehive.getOccupantCount();
                lines.add(Component.literal("Bees: " + bees + "/" + net.minecraft.world.level.block.entity.BeehiveBlockEntity.MAX_OCCUPANTS)
                        .withStyle(ChatFormatting.YELLOW));
            }
            lines.add(Component.literal("Honey: " + honeyLevel + "/5")
                    .withStyle(ChatFormatting.GOLD));
            return lines;
        }
        if (state.hasProperty(BlockStateProperties.LEVEL_COMPOSTER)) {
            return List.of(Component.literal("Compost Level: " + state.getValue(BlockStateProperties.LEVEL_COMPOSTER) + "/8")
                    .withStyle(ChatFormatting.GRAY));
        }
        if (block instanceof LiquidBlock && !state.getFluidState().isEmpty()) {
            var fluidState = state.getFluidState();
            if (fluidState.isSource()) {
                return List.of(Component.literal("Source").withStyle(ChatFormatting.AQUA));
            }
            return List.of(Component.literal("Flowing (Level " + fluidState.getAmount() + "/8)").withStyle(ChatFormatting.GRAY));
        }
        return List.of();
    }

    private static void drawTinyCornerNumber(GuiGraphicsExtractor graphics, int rightX, int topY, int value, float scale) {
        graphics.pose().pushMatrix();
        graphics.pose().translate((float) rightX, (float) topY);
        graphics.pose().scale(scale, scale);
        NumberRenderer.drawTinyNumberRightAligned(graphics, 0, 0, value, 0xFFFFFFFF);
        graphics.pose().popMatrix();
    }

    private static ItemStack getBlockBadgeIcon(ClientLevel level, BlockPos pos, BlockState state, Identifier blockId) {
        if (blockId.getPath().startsWith("waxed_")) {
            return new ItemStack(Items.HONEYCOMB);
        }
        net.minecraft.world.level.block.entity.BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof net.minecraft.world.level.block.entity.SignBlockEntity signBe) {
            if (signBe.isWaxed()) {
                return new ItemStack(Items.HONEYCOMB);
            }
        }
        if (state.hasProperty(BlockStateProperties.LEVEL_HONEY) && state.getValue(BlockStateProperties.LEVEL_HONEY) >= 5) {
            return new ItemStack(Items.HONEY_BOTTLE);
        }
        if (!(state.getBlock() instanceof ObserverBlock)) {
            if ((state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT))
                    || (state.hasProperty(BlockStateProperties.POWERED) && state.getValue(BlockStateProperties.POWERED))
                    || (state.hasProperty(BlockStateProperties.TRIGGERED) && state.getValue(BlockStateProperties.TRIGGERED))
                    || (state.hasProperty(BlockStateProperties.EXTENDED) && state.getValue(BlockStateProperties.EXTENDED))) {
                return new ItemStack(Items.REDSTONE_TORCH);
            }
        }
        return ItemStack.EMPTY;
    }

    private static net.minecraft.world.level.block.entity.BlockEntity resolveAuthoritativeBlockEntity(ClientLevel level, BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getSingleplayerServer() != null && level != null) {
            var serverLevel = mc.getSingleplayerServer().getLevel(level.dimension());
            if (serverLevel != null && serverLevel.isLoaded(pos)) {
                net.minecraft.world.level.block.entity.BlockEntity serverBe = serverLevel.getChunkAt(pos).getBlockEntity(pos);
                if (serverBe != null) {
                    return serverBe;
                }
            }
        }
        return level != null ? level.getBlockEntity(pos) : null;
    }

    // =========================================================================
    // ENTITY INSPECTION & LIVE PORTRAIT + HEALTH BAR / HEARTS CARD
    // =========================================================================
    private static void renderEntityCard(GuiGraphicsExtractor graphics, Font font, Entity entity, HudConfig cfg) {
        if (entity instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragonPart part) {
            entity = part.parentMob;
        }
        Identifier entityId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        String entityName = RenderUtils.resolveCleanEntityName(entity);
        String modName = formatNamespace(entityId.getNamespace());
        if (!(entity instanceof LivingEntity living)) {
            List<Component> lines = new ArrayList<>();
            lines.add(Component.literal(entityName).withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD));
            switch (entity) {
                case net.minecraft.world.entity.decoration.ItemFrame frame -> {
                    ItemStack framed = frame.getItem();
                    if (!framed.isEmpty()) {
                        String prefix = framed.getCount() > 1 ? (framed.getCount() + "x ") : "";
                        lines.add(Component.literal(prefix + framed.getHoverName().getString()).withStyle(ChatFormatting.GOLD));
                    }
                }
                case net.minecraft.world.entity.decoration.painting.Painting painting -> {
                    var variantHolder = painting.getVariant();
                    if (variantHolder.isBound()) {
                        variantHolder.value().title().ifPresent(title -> lines.add(title.copy().withStyle(ChatFormatting.GOLD)));
                        variantHolder.value().author().ifPresent(author -> lines.add(author.copy().withStyle(ChatFormatting.GRAY)));
                    }
                }
                case net.minecraft.world.entity.item.PrimedTnt tnt -> {
                    int fuse = tnt.getFuse();
                    if (fuse > 0) {
                        lines.add(Component.literal(String.format("Fuse: %.1fs", fuse / 20.0f)).withStyle(ChatFormatting.RED));
                    }
                }
                default -> {
                }
            }
            if (cfg.targetShowModName) {
                lines.add(Component.literal(modName).withStyle(ChatFormatting.BLUE, ChatFormatting.ITALIC));
            }
            int pad = 6;
            int maxW = 0;
            for (Component c : lines) {
                maxW = Math.max(maxW, font.width(c));
            }
            int targetW = Math.max(88, pad * 2 + maxW);
            int targetH = pad * 2 + lines.size() * 10 - 1;
            int panelW = morphWidth(targetW);
            int panelH = morphHeight(targetH);
            currentRenderedHeight = panelH;
            int x = cfg.targetInfoAnchor.resolveX(graphics.guiWidth(), panelW, cfg.targetInfoOffsetX);
            int y = morphY(resolveTargetInfoY(cfg, graphics.guiHeight(), panelH));
            RenderUtils.drawCardBackground(graphics, x, y, panelW, panelH);
            for (int i = 0; i < lines.size(); i++) {
                graphics.text(font, lines.get(i), x + pad, y + pad + i * 10, 0xFFFFFFFF, true);
            }
            return;
        }
        float hp = Math.max(0.0f, living.getHealth());
        float maxHp = Math.max(1.0f, living.getMaxHealth());
        float absorption = Math.max(0.0f, living.getAbsorptionAmount());
        int armor = living.getArmorValue();
        int currentHostility = RenderUtils.getEntityHostility(living);
        long nowMs = System.currentTimeMillis();
        if (living.getId() != lastTrackedEntityId) {
            lastTrackedEntityId = living.getId();
            lastTrackedHostility = currentHostility;
            aggroTransitionUntilMs = 0L;
            aggroShouldShake = false;
            trailingHealth = hp;
        } else {
            if (lastTrackedHostility == 1 && currentHostility == 2) {
                aggroFromRgb = cfg.targetNeutralBarColor;
                aggroTransitionDurationMs = 450L;
                aggroTransitionUntilMs = nowMs + aggroTransitionDurationMs;
                aggroShouldShake = true;
            } else if (lastTrackedHostility == 2 && currentHostility == 1) {
                aggroFromRgb = cfg.targetHostileBarColor;
                aggroTransitionDurationMs = 350L;
                aggroTransitionUntilMs = nowMs + aggroTransitionDurationMs;
                aggroShouldShake = false;
            }
            lastTrackedHostility = currentHostility;
            if (trailingHealth > hp) {
                trailingHealth = Mth.lerp(0.15f, trailingHealth, hp);
                if (trailingHealth - hp < 0.05f) {
                    trailingHealth = hp;
                }
            } else {
                trailingHealth = hp;
            }
        }
        Component ownerLine = getPetOwnerLine(living);
        List<Component> animalStatusLines = getAnimalStatusLines(living);
        List<MobEffectInstance> visibleEffects = new ArrayList<>();
        for (MobEffectInstance inst : living.getActiveEffects()) {
            if (inst.showIcon()) {
                visibleEffects.add(inst);
            }
        }
        int displayHp = Mth.ceil(hp + absorption);
        int displayMaxHp = Mth.ceil(maxHp);
        String numStr = String.valueOf(displayHp);
        String denStr = String.valueOf(displayMaxHp);
        int fracW = (numStr.length() + 1 + denStr.length()) * 4 - 1;
        int pad = 6;
        int portraitSize = 36;
        int portraitGap = 6;
        int barW = 112;
        int barH = 9;
        int heartsDisplayCount = Math.clamp(Mth.ceil(maxHp / 2.0f), 1, 10);
        int regularHp = Math.max(0, displayHp - Mth.ceil(absorption));
        int multExtraW = (regularHp > 20) ? 18 : 0;
        int heartsRowW = (heartsDisplayCount * 8 + 1) + multExtraW;
        String armorText = armor > 0 ? String.valueOf(armor) : "";
        int armorExtraW = armor > 0 ? (11 + font.width(armorText) + 6) : 0;
        int headerFracExtraW = cfg.targetEntityUseHearts ? (4 + fracW) : 0;
        int maxEntityNameW = Math.max(96, 145 - armorExtraW - headerFracExtraW);
        Component entityTitleComp = Component.literal(entityName).withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD);
        List<net.minecraft.util.FormattedCharSequence> wrappedEntityTitle = font.split(entityTitleComp, maxEntityNameW);
        int maxNameLineW = 0;
        for (net.minecraft.util.FormattedCharSequence seq : wrappedEntityTitle) {
            maxNameLineW = Math.max(maxNameLineW, font.width(seq));
        }
        int headerW = maxNameLineW + headerFracExtraW + armorExtraW;
        int ownerW = ownerLine != null ? font.width(ownerLine) : 0;
        int animalW = 0;
        for (Component line : animalStatusLines) {
            animalW = Math.max(animalW, font.width(line));
        }
        int effectsW = !visibleEffects.isEmpty() ? (Math.min(6, visibleEffects.size()) * 20 - 2) : 0;
        int healthSectionW = cfg.targetEntityUseHearts ? heartsRowW : barW;
        int rightContentW = Math.max(healthSectionW, Math.max(headerW, Math.max(ownerW, Math.max(animalW, effectsW))));
        int titleBlockH = wrappedEntityTitle.size() * 11 - 1;
        int rightContentH = titleBlockH + 2 + barH;
        if (ownerLine != null) {
            rightContentH += 11;
        }
        if (!animalStatusLines.isEmpty()) {
            rightContentH += animalStatusLines.size() * 11;
        }
        if (!visibleEffects.isEmpty()) {
            rightContentH += 22;
        }
        if (cfg.targetShowModName) {
            rightContentH += 11;
        }
        int targetW = pad * 2 + portraitSize + portraitGap + rightContentW;
        int targetH = pad * 2 + Math.max(portraitSize, rightContentH);
        int[] cardBounds = prepareTargetCard(graphics, cfg, targetW, targetH);
        int x = cardBounds[0];
        int y = cardBounds[1];
        int panelW = cardBounds[2];
        int panelH = cardBounds[3];
        int portX = x + pad;
        int portY = y + (panelH - portraitSize) / 2;
        renderEntityPortraitBox(graphics, portX, portY, portraitSize, living);
        int rightColX = portX + portraitSize + portraitGap;
        int cursorY = y + (panelH - rightContentH) / 2;
        if (cfg.targetEntityUseHearts) {
            int headerFracX = rightColX + maxNameLineW + 4;
            NumberRenderer.drawTinyFraction(
                    graphics,
                    headerFracX + fracW,
                    cursorY,
                    displayHp,
                    displayMaxHp,
                    0xFFFFFFFF
            );
        }
        if (armor > 0) {
            int armorTextW = font.width(armorText);
            int armorRightX = x + panelW - pad;
            graphics.text(font, armorText, armorRightX - armorTextW, cursorY, 0xFFE2E8F0, true);
            Identifier armorTex = RenderUtils.getDominantArmorTexture(living);
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, armorTex, armorRightX - armorTextW - 11, cursorY - 1, 9, 9);
        }
        for (net.minecraft.util.FormattedCharSequence seq : wrappedEntityTitle) {
            graphics.text(font, seq, rightColX, cursorY, 0xFFFFFFFF, true);
            cursorY += 11;
        }
        cursorY += 1;
        if (cfg.targetEntityUseHearts) {
            renderEntityHeartsRow(graphics, rightColX, cursorY, displayHp, Mth.ceil(absorption), heartsDisplayCount);
        } else {
            renderEntityHealthBar(graphics, living, rightColX, cursorY, rightContentW, barH, hp, maxHp, absorption, displayHp, displayMaxHp, fracW);
        }
        cursorY += barH + 3;
        if (ownerLine != null) {
            graphics.text(font, ownerLine, rightColX, cursorY, 0xFFFFFFFF, true);
            cursorY += 11;
        }
        for (Component statusLine : animalStatusLines) {
            graphics.text(font, statusLine, rightColX, cursorY, 0xFFFFFFFF, true);
            cursorY += 11;
        }
        if (!visibleEffects.isEmpty()) {
            int slotW = 20;
            int count = Math.min(6, visibleEffects.size());
            for (int i = 0; i < count; i++) {
                MobEffectInstance inst = visibleEffects.get(i);
                int slotX = rightColX + i * slotW;
                Identifier iconSprite = Hud.getMobEffectSprite(inst.getEffect());
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, iconSprite, slotX + 3, cursorY, 12, 12);
                String timer = inst.isInfiniteDuration() ? "∞" : formatEffectTicks(inst.getDuration());
                graphics.pose().pushMatrix();
                graphics.pose().translate((float) (slotX + 9), (float) (cursorY + 13));
                graphics.pose().scale(0.65f, 0.65f);
                int tw = font.width(timer);
                graphics.text(font, timer, -tw / 2, 0, 0xFFE2E8F0, true);
                graphics.pose().popMatrix();
            }
            cursorY += 22;
        }
        if (cfg.targetShowModName) {
            graphics.text(font, Component.literal(modName).withStyle(ChatFormatting.BLUE, ChatFormatting.ITALIC), rightColX, cursorY, 0xFF5599FF, true);
        }
    }

    private static List<Component> getTrialSpawnerDetails(ClientLevel level, BlockPos pos, BlockState state) {
        List<Component> lines = new ArrayList<>(2);
        String key = level.dimension().identifier() + "|" + pos.asLong();

        boolean isOminous = state.hasProperty(net.minecraft.world.level.block.TrialSpawnerBlock.OMINOUS)
                && state.getValue(net.minecraft.world.level.block.TrialSpawnerBlock.OMINOUS);
        if (isOminous) {
            lines.add(Component.literal("Ominous Trial").withStyle(ChatFormatting.DARK_AQUA));
        }

        String stateRaw = state.hasProperty(net.minecraft.world.level.block.TrialSpawnerBlock.STATE)
                ? state.getValue(net.minecraft.world.level.block.TrialSpawnerBlock.STATE).getSerializedName()
                : "inactive";

        if (!"cooldown".equals(stateRaw)) {
            TRIAL_SPAWNER_COOLDOWN_START_MS.remove(key);
            ChatFormatting color = switch (stateRaw) {
                case "active" -> ChatFormatting.RED;
                case "waiting_for_players" -> ChatFormatting.YELLOW;
                case "waiting_for_reward_ejection", "ejecting_reward" -> ChatFormatting.GREEN;
                default -> ChatFormatting.GRAY;
            };
            lines.add(Component.literal("State: " + RenderUtils.toTitleCase(stateRaw)).withStyle(color));
            return lines;
        }

        // Trial Spawner is in COOLDOWN (36,000 ticks = 30:00 default)
        long remainingTicks = -1L;
        net.minecraft.world.level.block.entity.BlockEntity authBe = resolveAuthoritativeBlockEntity(level, pos);
        if (authBe instanceof net.minecraft.world.level.block.entity.TrialSpawnerBlockEntity spawnerBe) {
            try {
                var spawner = spawnerBe.getTrialSpawner();
                var data = spawner.getStateData();
                java.lang.reflect.Field f = data.getClass().getDeclaredField("cooldownEndsAt");
                f.setAccessible(true);
                long endsAt = f.getLong(data);
                if (endsAt > level.getGameTime()) {
                    remainingTicks = endsAt - level.getGameTime();
                }
            } catch (Throwable ignored) {
            }
        }

        if (remainingTicks > 0L) {
            lines.add(Component.literal("Cooldown: " + formatEffectTicks((int) Math.min(Integer.MAX_VALUE, remainingTicks)))
                    .withStyle(ChatFormatting.GOLD));
        } else {
            long now = System.currentTimeMillis();
            long started = TRIAL_SPAWNER_COOLDOWN_START_MS.computeIfAbsent(key, _ -> now);
            int elapsedTicks = (int) ((now - started) / 50L);
            int estRemaining = Math.max(0, 36000 - elapsedTicks);
            lines.add(Component.literal("Cooldown: " + formatEffectTicks(estRemaining))
                    .withStyle(ChatFormatting.GOLD));
        }
        return lines;
    }

    private static int resolveTargetInfoY(HudConfig cfg, int screenHeight, int panelHeight) {
        int baseY = HudLayoutManager.resolveStackedY(
                HudLayoutManager.Module.TARGET_INFO,
                cfg.targetInfoAnchor,
                screenHeight,
                panelHeight,
                cfg.targetInfoOffsetY
        );
        if (cfg.targetInfoAnchor == ScreenAnchor.TOP_CENTER) {
            Minecraft mc = Minecraft.getInstance();
            net.minecraft.client.Camera mainCamera = resolveMainCamera(mc);
            if (mainCamera != null && mainCamera.isInitialized() && mainCamera.isDetached()) {
                return baseY;
            }
            int resolvedY = baseY;
            if (activeBossBarBottomY > 0) {
                resolvedY = Math.max(resolvedY, activeBossBarBottomY + 4);
            }
            Object tabOverlay = getPlayerTabOverlay(mc);
            boolean tabShown = mc.options.keyPlayerList.isDown() || isTabOverlayVisible(tabOverlay);
            if (tabShown && mc.getConnection() != null) {
                int playerCount = Math.clamp(mc.getConnection().getListedOnlinePlayers().size(), 1, 80);
                int rows = Math.min(20, playerCount);
                int headerFooterH = measureTabHeaderFooterHeight(mc, tabOverlay);
                int screenTabBottomY = 10 + rows * 9 + headerFooterH + 8;
                float effectiveScale = 0.75f * Mth.clamp(cfg.targetInfoScale / 100.0f, 0.5f, 2.0f);
                int scaledTabBottomY = Mth.ceil(screenTabBottomY / Math.max(0.1f, effectiveScale));
                resolvedY = Math.max(resolvedY, scaledTabBottomY);
            }
            return resolvedY;
        }
        return baseY;
    }

    private static boolean isHeldItemMatchingTool(ItemStack held, BlockState state, String toolType) {
        if (held.isEmpty()) return false;
        if ("Shears".equals(toolType)) {
            return held.is(Items.SHEARS);
        }
        if (toolType == null) return held.isCorrectToolForDrops(state);
        String path = BuiltInRegistries.ITEM.getKey(held.getItem()).getPath().toLowerCase(Locale.ROOT);
        boolean matchesName = switch (toolType) {
            case "Pickaxe" -> path.contains("pickaxe");
            case "Axe" -> path.contains("axe") && !path.contains("pickaxe");
            case "Shovel" -> path.contains("shovel");
            case "Hoe" -> path.contains("hoe");
            case "Sword" -> path.contains("sword");
            default -> false;
        };
        return matchesName || held.isCorrectToolForDrops(state);
    }

    private static ItemStack getRequiredToolIcon(String toolType, int tierLevel) {
        if (toolType == null) return ItemStack.EMPTY;
        return switch (toolType) {
            case "Shears" -> new ItemStack(Items.SHEARS);
            case "Pickaxe" ->
                    new ItemStack(tierLevel >= 3 ? Items.DIAMOND_PICKAXE : tierLevel == 2 ? Items.IRON_PICKAXE : tierLevel == 1 ? Items.STONE_PICKAXE : Items.WOODEN_PICKAXE);
            case "Axe" ->
                    new ItemStack(tierLevel >= 3 ? Items.DIAMOND_AXE : tierLevel == 2 ? Items.IRON_AXE : tierLevel == 1 ? Items.STONE_AXE : Items.WOODEN_AXE);
            case "Shovel" ->
                    new ItemStack(tierLevel >= 3 ? Items.DIAMOND_SHOVEL : tierLevel == 2 ? Items.IRON_SHOVEL : tierLevel == 1 ? Items.STONE_SHOVEL : Items.WOODEN_SHOVEL);
            case "Hoe" ->
                    new ItemStack(tierLevel >= 3 ? Items.DIAMOND_HOE : tierLevel == 2 ? Items.IRON_HOE : tierLevel == 1 ? Items.STONE_HOE : Items.WOODEN_HOE);
            default -> ItemStack.EMPTY;
        };
    }

    private static Component getPetOwnerLine(LivingEntity living) {
        Entity serverEntity = resolveServerEntityIfIntegrated(living);
        LivingEntity authoritative = (serverEntity instanceof LivingEntity le) ? le : living;

        java.util.UUID ownerUuid = null;
        LivingEntity directOwner = null;

        if (authoritative instanceof net.minecraft.world.entity.OwnableEntity ownable) {
            directOwner = ownable.getOwner();
            if (directOwner != null) {
                ownerUuid = directOwner.getUUID();
            } else {
                var ref = ownable.getOwnerReference();
                if (ref != null) {
                    ownerUuid = ref.getUUID();
                }
            }
        }
        if (ownerUuid == null && living instanceof net.minecraft.world.entity.OwnableEntity clientOwnable) {
            directOwner = clientOwnable.getOwner();
            if (directOwner != null) {
                ownerUuid = directOwner.getUUID();
            } else {
                var ref = clientOwnable.getOwnerReference();
                if (ref != null) {
                    ownerUuid = ref.getUUID();
                }
            }
        }
        if (ownerUuid == null) {
            return null;
        }

        Minecraft mc = Minecraft.getInstance();
        String resolvedName = OWNER_NAME_CACHE.get(ownerUuid);
        if (resolvedName == null) {
            if (directOwner != null) {
                resolvedName = directOwner.getName().getString();
            } else if (mc.player != null && mc.player.getUUID().equals(ownerUuid)) {
                resolvedName = mc.player.getName().getString();
            } else if (mc.getConnection() != null) {
                var playerInfo = mc.getConnection().getPlayerInfo(ownerUuid);
                if (playerInfo != null) {
                    resolvedName = playerInfo.getProfile().name();
                }
            }
            if (resolvedName == null && mc.getSingleplayerServer() != null) {
                var serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(ownerUuid);
                if (serverPlayer != null) {
                    resolvedName = serverPlayer.getName().getString();
                } else {
                    var profileOpt = mc.getSingleplayerServer().services().nameToIdCache().get(ownerUuid);
                    if (profileOpt.isPresent()) {
                        resolvedName = profileOpt.get().name();
                    }
                }
            }
            if (resolvedName != null && !resolvedName.isEmpty()) {
                OWNER_NAME_CACHE.put(ownerUuid, resolvedName);
            } else {
                resolvedName = "Unknown";
            }
        }

        return Component.literal("Owner: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(resolvedName).withStyle(ChatFormatting.YELLOW));
    }

    private record ChiseledShelfInfo(List<ItemStack> slots, int hoveredSlot) {
    }
    private static HarvestInfo getHarvestInfo(BlockState state, LocalPlayer player) {
        float destroySpeed = state.getBlock().defaultDestroyTime();
        if (destroySpeed <= -1.0f) {
            return new HarvestInfo(
                    List.of(new ItemStack(Items.BEDROCK)),
                    Component.literal("✖ Unbreakable").withStyle(ChatFormatting.RED)
            );
        }
        if (state.is(BlockTags.LEAVES)) {
            List<ItemStack> icons = List.of(
                    new ItemStack(Items.SHEARS),
                    new ItemStack(Items.WOODEN_HOE),
                    new ItemStack(Items.WOODEN_SWORD)
            );
            ItemStack held = player.getMainHandItem();
            boolean ok = isHeldToolAny(held, state, "Shears", "Hoe", "Sword");
            Component label = Component.literal(ok ? "✔" : "✖")
                    .withStyle(ok ? ChatFormatting.GREEN : ChatFormatting.RED);
            return new HarvestInfo(icons, label);
        }
        if (state.is(Blocks.COBWEB)) {
            List<ItemStack> icons = List.of(
                    new ItemStack(Items.SHEARS),
                    new ItemStack(Items.WOODEN_SWORD)
            );
            ItemStack held = player.getMainHandItem();
            boolean ok = isHeldToolAny(held, state, "Shears", "Sword");
            Component label = Component.literal(ok ? "✔" : "✖")
                    .withStyle(ok ? ChatFormatting.GREEN : ChatFormatting.RED);
            return new HarvestInfo(icons, label);
        }
        if (state.is(Blocks.BAMBOO) || state.is(Blocks.BAMBOO_SAPLING)) {
            List<ItemStack> icons = List.of(
                    new ItemStack(Items.WOODEN_SWORD),
                    new ItemStack(Items.WOODEN_AXE)
            );
            ItemStack held = player.getMainHandItem();
            boolean ok = isHeldToolAny(held, state, "Sword", "Axe");
            Component label = Component.literal(ok ? "✔" : "✖")
                    .withStyle(ok ? ChatFormatting.GREEN : ChatFormatting.RED);
            return new HarvestInfo(icons, label);
        }
        String toolType = null;
        if (state.is(BlockTags.MINEABLE_WITH_PICKAXE)) {
            toolType = "Pickaxe";
        } else if (state.is(BlockTags.MINEABLE_WITH_AXE)) {
            toolType = "Axe";
        } else if (state.is(BlockTags.MINEABLE_WITH_SHOVEL)) {
            toolType = "Shovel";
        } else if (state.is(BlockTags.MINEABLE_WITH_HOE)) {
            toolType = "Hoe";
        } else if (state.is(BlockTags.WOOL)) {
            toolType = "Shears";
        }
        int tierLevel = 0;
        if (state.is(BlockTags.NEEDS_DIAMOND_TOOL)) {
            tierLevel = 3;
        } else if (state.is(BlockTags.NEEDS_IRON_TOOL)) {
            tierLevel = 2;
        } else if (state.is(BlockTags.NEEDS_STONE_TOOL)) {
            tierLevel = 1;
        }
        if (toolType == null && !state.requiresCorrectToolForDrops()) {
            return null;
        }
        ItemStack held = player.getMainHandItem();
        boolean hasDrops = !state.requiresCorrectToolForDrops() || player.hasCorrectToolForDrops(state);
        boolean isCorrectToolCategory = (toolType == null) || isHeldItemMatchingTool(held, state, toolType);
        boolean canHarvestProperly = hasDrops && isCorrectToolCategory;
        ItemStack requiredIcon = getRequiredToolIcon(toolType, tierLevel);
        List<ItemStack> icons = requiredIcon.isEmpty() ? List.of() : List.of(requiredIcon);
        Component label = Component.literal(canHarvestProperly ? "✔" : "✖")
                .withStyle(canHarvestProperly ? ChatFormatting.GREEN : ChatFormatting.RED);
        return new HarvestInfo(icons, label);
    }
    private static boolean isHeldToolAny(ItemStack held, BlockState state, String... toolTypes) {
        if (held.isEmpty()) return false;
        for (String toolType : toolTypes) {
            if (isHeldItemMatchingTool(held, state, toolType)) {
                return true;
            }
        }
        return false;
    }

    private record ContentEntry(ItemStack stack, int totalCount, int occupiedStacks, boolean locked) {
        ContentEntry(ItemStack stack, int totalCount, int occupiedStacks) {
            this(stack, totalCount, occupiedStacks, false);
        }
    }

    private static List<Component> getAnimalStatusLines(LivingEntity living) {
        Entity serverEntity = resolveServerEntityIfIntegrated(living);
        LivingEntity authoritative = (serverEntity instanceof LivingEntity) ? (LivingEntity) serverEntity : living;
        if (living instanceof net.minecraft.world.entity.monster.zombie.ZombieVillager zv) {
            if (!zv.isConverting()) {
                CLIENT_CURING_START_MS.remove(living.getUUID());
                return List.of();
            }
            int remainingTicks = -1;
            if (authoritative instanceof net.minecraft.world.entity.monster.zombie.ZombieVillager serverZv) {
                try {
                    java.lang.reflect.Field f = net.minecraft.world.entity.monster.zombie.ZombieVillager.class.getDeclaredField("villagerConversionTime");
                    f.setAccessible(true);
                    remainingTicks = f.getInt(serverZv);
                } catch (Throwable ignored) {
                }
            }
            if (remainingTicks > 0) {
                return List.of(Component.literal("Curing: " + formatEffectTicks(remainingTicks))
                        .withStyle(ChatFormatting.GOLD));
            }
            long now = System.currentTimeMillis();
            long started = CLIENT_CURING_START_MS.computeIfAbsent(living.getUUID(), _ -> now);
            int elapsedTicks = (int) ((now - started) / 50L);
            int estRemaining = Math.max(0, 4800 - elapsedTicks);
            return List.of(Component.literal("Curing: " + formatEffectTicks(estRemaining))
                    .withStyle(ChatFormatting.GOLD));
        }
        List<Component> lines = new ArrayList<>(3);
        if (authoritative instanceof Animal animal) {
            if (animal.isInLove()) {
                int loveTicks = animal.getInLoveTime();
                String timer = loveTicks > 0 ? (" (" + formatEffectTicks(loveTicks) + ")") : "";
                lines.add(Component.literal("♥ In Love" + timer).withStyle(ChatFormatting.LIGHT_PURPLE));
            } else {
                int age = animal.getAge();
                if (age >= 20) {
                    lines.add(Component.literal("Breeding Cooldown: " + formatEffectTicks(age))
                            .withStyle(ChatFormatting.GRAY));
                }
            }
        }
        if (authoritative instanceof net.minecraft.world.entity.AgeableMob ageable) {
            if (ageable.isBaby() && isBabyGrowthPaused(ageable, living)) {
                CLIENT_BABY_SEEN_MS.remove(living.getUUID());
                lines.add(Component.literal("Baby Growth: Paused")
                        .withStyle(ChatFormatting.GOLD));
            } else {
                int age = ageable.getAge();
                if (age <= -20) {
                    CLIENT_BABY_SEEN_MS.remove(living.getUUID());
                    int pct = Mth.clamp(Math.round((1.0f + (age / 24000.0f)) * 100.0f), 0, 99);
                    lines.add(Component.literal("Baby Growth: " + pct + "% (" + formatEffectTicks(-age) + ")")
                            .withStyle(ChatFormatting.AQUA));
                } else if (ageable.isBaby()) {
                    long now = System.currentTimeMillis();
                    long seenAt = CLIENT_BABY_SEEN_MS.computeIfAbsent(living.getUUID(), _ -> now);
                    int elapsedTicks = (int) ((now - seenAt) / 50L);
                    int estRemaining = Math.max(0, 24000 - elapsedTicks);
                    int pct = Mth.clamp(Math.round((elapsedTicks / 24000.0f) * 100.0f), 0, 99);
                    lines.add(Component.literal("Baby Growth: " + pct + "% (" + formatEffectTicks(estRemaining) + ")")
                            .withStyle(ChatFormatting.AQUA));
                } else {
                    CLIENT_BABY_SEEN_MS.remove(living.getUUID());
                }
            }
        }
        if (authoritative instanceof net.minecraft.world.entity.animal.equine.AbstractHorse horse) {
            double speedBlocksPerSec = horse.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) * 42.15778758471;
            double jumpStrength = horse.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.JUMP_STRENGTH);
            double jumpHeight = -0.1817584952 * Math.pow(jumpStrength, 3) + 3.689713992 * Math.pow(jumpStrength, 2) + 2.128599134 * jumpStrength - 0.343930367;
            lines.add(Component.literal(String.format("Speed: %.1f m/s", speedBlocksPerSec))
                    .withStyle(ChatFormatting.AQUA));
            lines.add(Component.literal(String.format("Jump: %.1fm", Math.max(0.0, jumpHeight)))
                    .withStyle(ChatFormatting.AQUA));
            if (horse instanceof net.minecraft.world.entity.animal.equine.Llama llama) {
                lines.add(Component.literal("Slots: " + (llama.getStrength() * 3))
                        .withStyle(ChatFormatting.GRAY));
            }
        }
        if (authoritative instanceof net.minecraft.world.entity.npc.villager.Villager villager) {
            var data = villager.getVillagerData();
            String profKey = data.profession().unwrapKey()
                    .map(k -> k.identifier().getPath())
                    .orElse("none");
            if (!"none".equals(profKey) && !"nitwit".equals(profKey)) {
                String tierName = switch (data.level()) {
                    case 1 -> "Novice";
                    case 2 -> "Apprentice";
                    case 3 -> "Journeyman";
                    case 4 -> "Expert";
                    default -> "Master";
                };
                lines.add(Component.literal(tierName + " " + RenderUtils.toTitleCase(profKey))
                        .withStyle(ChatFormatting.GREEN));
            } else if ("nitwit".equals(profKey)) {
                lines.add(Component.literal("Nitwit").withStyle(ChatFormatting.GRAY));
            }
        }
        if (living instanceof net.minecraft.world.entity.monster.Creeper creeper && creeper.getSwellDir() > 0) {
            lines.add(Component.literal("Ignited!").withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
        }
        return lines;
    }

    // =========================================================================
// SHARED TOOLTIP & BAR RENDER HELPERS
// =========================================================================
    private static int morphWidth(int targetW) {
        long now = System.currentTimeMillis();
        float dt = (lastFrameMs == 0L) ? 0.016f : Mth.clamp((now - lastFrameMs) / 1000.0f, 0.001f, 0.1f);
        lastFrameMs = now;
        lastFrameDt = dt;
        if (smoothedPanelW <= 1.0f) {
            smoothedPanelW = targetW;
        } else {
            float blend = 1.0f - (float) Math.exp(-22.0f * dt);
            smoothedPanelW = Mth.lerp(blend, smoothedPanelW, (float) targetW);
            if (Math.abs(targetW - smoothedPanelW) < 0.5f) {
                smoothedPanelW = targetW;
            }
        }
        return Math.round(smoothedPanelW);
    }
    public static void renderEntityPortraitBox(GuiGraphicsExtractor graphics, int x, int y, int size, LivingEntity living) {
        renderEntityPortraitBox(graphics, x, y, size, living, null);
    }
    public static void renderEntityPortraitBox(GuiGraphicsExtractor graphics, int x, int y, int size, LivingEntity living, String explicitKey) {
        drawPortraitFrame(graphics, x, y, size, size);
        HudConfig cfg = HudConfig.INSTANCE;
        float effectiveScale = 0.75f * (Mth.clamp(cfg.targetInfoScale, 50, 200) / 100.0f);
        int screenW = graphics.guiWidth();
        int screenH = graphics.guiHeight();
        String anchorName = cfg.targetInfoAnchor.name();
        float pivotX = anchorName.contains("RIGHT") ? (float) screenW : (anchorName.contains("CENTER") ? screenW / 2.0f : 0.0f);
        float pivotY = anchorName.contains("BOTTOM") ? (float) screenH : (anchorName.startsWith("MIDDLE") ? screenH / 2.0f : 0.0f);
        int screenBoxX1 = Math.round(pivotX + ((x + 2) - pivotX) * effectiveScale);
        int screenBoxY1 = Math.round(pivotY + ((y + 2) - pivotY) * effectiveScale);
        int screenBoxX2 = Math.round(pivotX + ((x + size - 2) - pivotX) * effectiveScale);
        int screenBoxY2 = Math.round(pivotY + ((y + size - 2) - pivotY) * effectiveScale);
        boolean isDragon = living instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon;
        LivingEntity renderEntity = isDragon ? getStationaryPortraitDummy(living) : living;
        if (renderEntity instanceof net.minecraft.world.entity.monster.cubemob.AbstractCubeMob cubeMob) {
            if (cubeMob.getSize() <= 0) {
                cubeMob.setSize(1, true);
            }
            cubeMob.squish = 0.0f;
            cubeMob.oSquish = 0.0f;
        }
        String resolvedKey = (explicitKey != null) ? explicitKey : EntityPortraitConfig.getKey(renderEntity);
        boolean isBabyKey = resolvedKey.endsWith(":baby");
        float bbHeight = Math.max(0.4f, renderEntity.getBbHeight());
        float bbWidth = Math.max(0.4f, renderEntity.getBbWidth());
        float eyeHeight = Math.max(0.25f, renderEntity.getEyeHeight());
        float widthFactor = Mth.clamp(bbWidth, 0.6f, 4.5f);
        float rawBaseScale;
        if (renderEntity instanceof net.minecraft.world.entity.monster.cubemob.AbstractCubeMob cubeMob) {
            int cubeSize = Math.max(1, cubeMob.getSize());
            if (!isBabyKey && cubeSize == 1) {
                rawBaseScale = 30.0f;
            } else {
                rawBaseScale = (cubeSize == 1) ? 22.0f : (30.0f / cubeSize);
            }
        } else if (isDragon) {
            rawBaseScale = 8.5f;
        } else if (bbHeight < 1.05f && widthFactor <= 1.15f) {
            rawBaseScale = 36.0f;
        } else if (bbHeight < 1.05f) {
            rawBaseScale = 32.0f;
        } else if (widthFactor > 1.2f) {
            rawBaseScale = 28.0f / widthFactor;
        } else {
            rawBaseScale = 26.0f;
        }
        if (!isDragon && !(renderEntity instanceof net.minecraft.world.entity.monster.cubemob.AbstractCubeMob) && bbHeight > 2.5f && widthFactor > 1.05f) {
            rawBaseScale = Math.min(rawBaseScale, 42.0f / Math.max(bbHeight, widthFactor));
        }
        float scaledEntityFloat = Mth.clamp(rawBaseScale, 6.5f, 49.0f) * effectiveScale;
        int renderShiftX = 0;
        int renderShiftY = 0;
        int extraBottomDrop;
        boolean isLargeFlyer = !isDragon && bbWidth >= 2.5f && bbHeight >= 2.5f;
        if (isDragon) {
            renderShiftX = Math.round(9.0f * effectiveScale);
            renderShiftY = Math.round(effectiveScale);
            extraBottomDrop = Math.round(4.0f * effectiveScale);
        } else if (renderEntity instanceof net.minecraft.world.entity.monster.cubemob.AbstractCubeMob) {
            extraBottomDrop = Math.round(2.0f * effectiveScale);
        } else if (isLargeFlyer) {
            scaledEntityFloat *= 0.76f;
            extraBottomDrop = Math.round(12.0f * effectiveScale);
        } else if (isPortraitEntityUpsideDown(renderEntity)) {
            extraBottomDrop = Math.round(2.0f * effectiveScale);
            renderShiftY -= Math.round(scaledEntityFloat * 0.55f);
        } else if (bbHeight < 1.05f && widthFactor <= 1.15f) {
            extraBottomDrop = Math.round(2.0f * effectiveScale);
        } else {
            int rawDrop = Math.max(Math.round(3.0f * effectiveScale), Math.round((eyeHeight - 0.65f) * scaledEntityFloat * 1.18f));
            extraBottomDrop = Math.min(rawDrop, Math.round(36.0f * effectiveScale));
        }
        if (renderEntity.isPassenger()) {
            renderShiftY -= Math.round(scaledEntityFloat * 0.55f);
        }
        EntityPortraitConfig.PortraitOverride custom =
                EntityPortraitConfig.getOverrideByKey(resolvedKey);
        if (custom != null) {
            scaledEntityFloat *= custom.scale;
            renderShiftX += Math.round(custom.shiftX * effectiveScale);
            renderShiftY += Math.round(custom.shiftY * effectiveScale);
            extraBottomDrop += Math.round(custom.bottomDrop * effectiveScale);
        }
        int entityScale = Math.max(1, Math.round(scaledEntityFloat));
        int boxCenterY = (screenBoxY1 + screenBoxY2) / 2;
        float fixedLookX = ((screenBoxX1 + screenBoxX2) / 2.0f) - (10.0f * effectiveScale);
        float fixedLookY = (float) boxCenterY;
        if (custom != null) {
            fixedLookX += custom.lookX * effectiveScale;
            fixedLookY += custom.lookY * effectiveScale;
        }
        graphics.pose().pushMatrix();
        graphics.pose().identity();
        graphics.enableScissor(screenBoxX1, screenBoxY1, screenBoxX2, screenBoxY2);
        float savedBodyRot = renderEntity.yBodyRot;
        float savedBodyRotO = renderEntity.yBodyRotO;
        float savedYRot = renderEntity.getYRot();
        float savedYRotO = renderEntity.yRotO;
        float savedHeadRot = renderEntity.yHeadRot;
        float savedHeadRotO = renderEntity.yHeadRotO;
        float savedXRot = renderEntity.getXRot();
        float savedXRotO = renderEntity.xRotO;
        if (isDragon) {
            float dragonLookYaw = 5.0f + (custom != null ? custom.lookX : 0.0f);
            renderEntity.yBodyRot = dragonLookYaw;
            renderEntity.yBodyRotO = dragonLookYaw;
            renderEntity.setYRot(dragonLookYaw);
            renderEntity.yRotO = dragonLookYaw;
            renderEntity.yHeadRot = dragonLookYaw;
            renderEntity.yHeadRotO = dragonLookYaw;
            renderEntity.setXRot(0.0f);
            renderEntity.xRotO = 0.0f;
            fixedLookX = ((screenBoxX1 + screenBoxX2) / 2.0f) + (custom != null ? custom.lookX * effectiveScale : 0.0f);
            fixedLookY = screenBoxY1 - (65.0f * effectiveScale) + (custom != null ? custom.lookY * effectiveScale : 0.0f);
        }
        try {
            InventoryScreen.extractEntityInInventoryFollowsMouse(
                    graphics,
                    screenBoxX1 + (isDragon ? 0 : renderShiftX),
                    screenBoxY1 + renderShiftY,
                    screenBoxX2 + (isDragon ? (renderShiftX * 2) : renderShiftX),
                    screenBoxY2 + renderShiftY + extraBottomDrop,
                    entityScale,
                    (isDragon || isLargeFlyer) ? -1.2f : 0.0625f,
                    fixedLookX,
                    fixedLookY,
                    renderEntity
            );
        } finally {
            if (isDragon) {
                renderEntity.yBodyRot = savedBodyRot;
                renderEntity.yBodyRotO = savedBodyRotO;
                renderEntity.setYRot(savedYRot);
                renderEntity.yRotO = savedYRotO;
                renderEntity.yHeadRot = savedHeadRot;
                renderEntity.yHeadRotO = savedHeadRotO;
                renderEntity.setXRot(savedXRot);
                renderEntity.xRotO = savedXRotO;
            }
        }
        graphics.disableScissor();
        graphics.pose().popMatrix();
        if (living instanceof net.minecraft.world.entity.AgeableMob clientAgeable && clientAgeable.isBaby()) {
            Entity serverEnt = resolveServerEntityIfIntegrated(living);
            net.minecraft.world.entity.AgeableMob authAgeable = (serverEnt instanceof net.minecraft.world.entity.AgeableMob sa) ? sa : clientAgeable;
            if (isBabyGrowthPaused(authAgeable, living)) {
                ItemStack badge = getGoldenDandelionIcon();
                float badgePx = (float) Math.sqrt((size * size) / 8.0);
                float badgeScale = badgePx / 16.0f;
                int offset = Math.round(badgePx) + 1;
                drawScaledItem(graphics, badge, x + size - offset, y + size - offset, badgeScale);
            }
        }
    }

    private static boolean isPortraitEntityUpsideDown(LivingEntity entity) {
        if (!entity.hasCustomName() && !(entity instanceof net.minecraft.world.entity.player.Player)) {
            return false;
        }
        String stripped = ChatFormatting.stripFormatting(entity.getName().getString());
        if (!"Dinnerbone".equals(stripped) && !"Grumm".equals(stripped)) {
            return false;
        }
        if (entity instanceof net.minecraft.world.entity.player.Player player) {
            return player.isModelPartShown(net.minecraft.world.entity.player.PlayerModelPart.CAPE);
        }
        return true;
    }

    private static final Map<EntityType<?>, LivingEntity> PORTRAIT_DUMMY_CACHE = new HashMap<>();
    private static ClientLevel lastDummyLevel = null;
    private static LivingEntity getStationaryPortraitDummy(LivingEntity source) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return source;
        }
        if (lastDummyLevel != level) {
            PORTRAIT_DUMMY_CACHE.clear();
            lastDummyLevel = level;
        }
        LivingEntity dummy = PORTRAIT_DUMMY_CACHE.get(source.getType());
        if (dummy == null) {
            try {
                Entity created = source.getType().create(level, net.minecraft.world.entity.EntitySpawnReason.LOAD);
                if (created instanceof LivingEntity le) {
                    le.setId(-1000 - PORTRAIT_DUMMY_CACHE.size());
                    if (le instanceof net.minecraft.world.entity.Mob mob) {
                        mob.setNoAi(true);
                    }
                    dummy = le;
                    PORTRAIT_DUMMY_CACHE.put(source.getType(), dummy);
                }
            } catch (Throwable ignored) {
            }
        }
        if (dummy == null) {
            return source;
        }
        dummy.tickCount = (int) (System.currentTimeMillis() / 50L);
        if (dummy instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon dragon) {
            if (source instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon liveDragon) {
                dragon.oFlapTime = liveDragon.oFlapTime;
                dragon.flapTime = liveDragon.flapTime;
                dragon.tickCount = liveDragon.tickCount;
                try {
                    java.lang.reflect.Field growlField = net.minecraft.world.entity.boss.enderdragon.EnderDragon.class.getDeclaredField("growlTime");
                    growlField.setAccessible(true);
                    growlField.setInt(dragon, growlField.getInt(liveDragon));
                } catch (Throwable ignored) {
                }
            }
            EntityPortraitConfig.PortraitOverride dragonOverride =
                    EntityPortraitConfig.getOverride(dragon);
            applyDragonFlightHistory(dragon, dragonOverride);
        }
        if (dummy instanceof net.minecraft.world.entity.AgeableMob dummyAge && source instanceof net.minecraft.world.entity.AgeableMob srcAge) {
            dummyAge.setBaby(srcAge.isBaby());
        }
        return dummy;
    }

    public static void applyDragonFlightHistory(
            net.minecraft.world.entity.boss.enderdragon.EnderDragon dragon,
            EntityPortraitConfig.PortraitOverride override
    ) {
        float yaw = 25.0f + (override != null ? override.lookX * 0.5f : 0.0f);
        float pitch = 0.12f + (override != null ? override.lookY * 0.01f : 0.0f);
        for (int i = 0; i < 64; i++) {
            dragon.flightHistory.record(i * pitch, yaw);
        }
    }
    private static void renderEntityHeartsRow(
            GuiGraphicsExtractor graphics,
            int startX,
            int y,
            int totalHp,
            int absorption,
            int heartContainers
    ) {
        int regularHp = Math.max(0, totalHp - absorption);
        int activeTier = Math.max(1, (int) Math.ceil(regularHp / 20.0));
        int tierHp = regularHp - (activeTier - 1) * 20;
        for (int i = 0; i < heartContainers; i++) {
            int hx = startX + i * 8;
            int heartStart = i * 2;
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_CONTAINER, hx, y, 9, 9);
            if (activeTier > 1) {
                drawTierHeart(graphics, hx, y, activeTier - 1, false);
            }
            if (heartStart + 1 < tierHp) {
                drawTierHeart(graphics, hx, y, activeTier, false);
            } else if (heartStart < tierHp) {
                drawTierHeart(graphics, hx, y, activeTier, true);
            }
            if (absorption > 0 && heartStart < absorption) {
                Identifier absSprite = (heartStart + 1 < absorption) ? HEART_ABSORBING_FULL : HEART_ABSORBING_HALF;
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, absSprite, hx, y, 9, 9);
            }
        }
        int heartsW = heartContainers * 8 + 1;
        if (regularHp > 20) {
            NumberRenderer.drawMultiplier(graphics, startX + heartsW + 1, y, regularHp, false, 0xFFFFFFFF);
        }
    }
    private static void drawTierHeart(GuiGraphicsExtractor graphics, int x, int y, int tier, boolean half) {
        if (tier <= 1) {
            Identifier sprite = half ? HEART_HALF : HEART_FULL;
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, y, 9, 9);
            return;
        }
        int color = RenderUtils.getHeartLayerColor(tier);
        Identifier tex = RenderUtils.getOrCreateRecoloredHeart(half, color);
        if (tex != null) {
            graphics.blit(RenderPipelines.GUI_TEXTURED, tex, x, y, 0, 0, 9, 9, 9, 9);
        } else {
            Identifier sprite = half ? HEART_HALF : HEART_FULL;
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, y, 9, 9);
        }
    }

    private static void renderEntityHealthBar(
            GuiGraphicsExtractor graphics,
            LivingEntity living,
            int barX,
            int cursorY,
            int innerBarW,
            int barH,
            float hp,
            float maxHp,
            float absorption,
            int displayHp,
            int displayMaxHp,
            int fracW
    ) {
        long now = System.currentTimeMillis();
        int shakeX = 0;
        int shakeY = 0;
        float aggroBlend = 1.0f;
        if (aggroTransitionUntilMs > now && aggroTransitionDurationMs > 0L) {
            float remaining = (float) (aggroTransitionUntilMs - now) / (float) aggroTransitionDurationMs;
            aggroBlend = 1.0f - remaining;
            if (aggroShouldShake) {
                double phase = (aggroTransitionDurationMs - (aggroTransitionUntilMs - now)) * 0.065;
                shakeX = Math.round((float) Math.sin(phase) * 2.2f * remaining);
                shakeY = Math.round((float) Math.cos(phase * 1.4) * 1.1f * remaining);
            }
        }
        int drawBarX = barX + shakeX;
        int drawBarY = cursorY + shakeY;
        RenderUtils.drawChamferedBarFrame(graphics, drawBarX, drawBarY, innerBarW, barH);
        float trailPct = Mth.clamp(trailingHealth / maxHp, 0.0f, 1.0f);
        float hpPct = Mth.clamp(hp / maxHp, 0.0f, 1.0f);
        int targetRgb = resolveHealthBarBaseRgb(living, hpPct);
        int baseRgb = (aggroBlend < 1.0f && HudConfig.INSTANCE.targetHostilityBarColors)
                ? RenderUtils.lerpRgb(aggroFromRgb, targetRgb, aggroBlend)
                : targetRgb;
        int trackW = innerBarW - 2;
        int trailFillW = Math.round(trackW * trailPct);
        int hpFillW = Math.round(trackW * hpPct);
        if (trailFillW > hpFillW) {
            graphics.fill(drawBarX + 1, drawBarY + 1, drawBarX + 1 + trailFillW, drawBarY + barH - 1, 0xFFFFE082);
        }
        if (hpFillW > 0) {
            int fillLeft = drawBarX + 1;
            int fillRight = drawBarX + 1 + hpFillW;
            graphics.fill(fillLeft, drawBarY + 1, fillRight, drawBarY + barH - 1, 0xFF000000 | (baseRgb & 0xFFFFFF));
            graphics.fill(fillLeft, drawBarY + 1, fillRight, drawBarY + 3, RenderUtils.shadeRgb(baseRgb, 1.28f));
            graphics.fill(fillLeft, drawBarY + barH - 3, fillRight, drawBarY + barH - 1, RenderUtils.shadeRgb(baseRgb, 0.72f));
        }
        RenderUtils.drawBarDividers(graphics, drawBarX, drawBarY, trackW, barH, HudConfig.INSTANCE.targetHealthDividerPercent);
        if (absorption > 0.0f) {
            float absPct = Mth.clamp(absorption / maxHp, 0.0f, 1.0f);
            int absW = Math.max(2, Math.round(trackW * absPct));
            graphics.fill(drawBarX + 1, drawBarY + barH - 2, drawBarX + 1 + absW, drawBarY + barH - 1, 0xFFFFD54F);
        }
        NumberRenderer.drawTinyFraction(
                graphics,
                drawBarX + (innerBarW + fracW) / 2,
                drawBarY + 3,
                displayHp,
                displayMaxHp,
                0xFFFFFFFF
        );
    }

    private static Object getPlayerTabOverlay(Minecraft mc) {
        try {
            for (java.lang.reflect.Field gf : mc.gui.getClass().getDeclaredFields()) {
                if (net.minecraft.client.gui.components.PlayerTabOverlay.class.isAssignableFrom(gf.getType())) {
                    gf.setAccessible(true);
                    return gf.get(mc.gui);
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }
    private static final Map<java.util.UUID, Long> CLIENT_CURING_START_MS = new HashMap<>();
    private static final Map<java.util.UUID, Long> CLIENT_BABY_SEEN_MS = new HashMap<>();

    private static boolean isTabOverlayVisible(Object tabList) {
        if (tabList == null) return false;
        try {
            for (java.lang.reflect.Field f : tabList.getClass().getDeclaredFields()) {
                if (f.getType() == boolean.class) {
                    f.setAccessible(true);
                    if (f.getBoolean(tabList)) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }
    private static Entity resolveServerEntityIfIntegrated(Entity clientEntity) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getSingleplayerServer() == null || mc.level == null || clientEntity == null) {
            return null;
        }
        var serverLevel = mc.getSingleplayerServer().getLevel(mc.level.dimension());
        if (serverLevel == null) {
            return null;
        }
        return serverLevel.getEntity(clientEntity.getUUID());
    }

    private static int measureTabHeaderFooterHeight(Minecraft mc, Object tabList) {
        if (tabList == null) return 0;
        int extraH = 0;
        try {
            int maxWidth = Math.max(100, mc.getWindow().getGuiScaledWidth() - 50);
            for (java.lang.reflect.Field f : tabList.getClass().getDeclaredFields()) {
                if (Component.class.isAssignableFrom(f.getType())) {
                    try {
                        f.setAccessible(true);
                        Object val = f.get(tabList);
                        if (val instanceof Component comp && !comp.getString().isEmpty()) {
                            int lines = mc.font.split(comp, maxWidth).size();
                            if (lines > 0) {
                                extraH += lines * 9 + 4;
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return extraH;
    }
    private static boolean isBabyGrowthPaused(net.minecraft.world.entity.AgeableMob authoritative, LivingEntity clientEntity) {
        for (net.minecraft.world.entity.AgeableMob target : new net.minecraft.world.entity.AgeableMob[]{
                authoritative,
                (clientEntity instanceof net.minecraft.world.entity.AgeableMob c) ? c : null
        }) {
            if (target == null) continue;
            for (String methodName : new String[]{"isAgeLocked", "ageLocked", "isGrowthPaused"}) {
                try {
                    java.lang.reflect.Method m = net.minecraft.world.entity.AgeableMob.class.getMethod(methodName);
                    Object res = m.invoke(target);
                    if (res instanceof Boolean b && b) return true;
                } catch (Throwable ignored) {
                }
            }
            for (String fieldName : new String[]{"ageLocked", "forcedAge"}) {
                try {
                    java.lang.reflect.Field f = net.minecraft.world.entity.AgeableMob.class.getDeclaredField(fieldName);
                    f.setAccessible(true);
                    Object val = f.get(target);
                    if (val instanceof Boolean b && b) return true;
                } catch (Throwable ignored) {
                }
            }
        }
        return false;
    }
    private static ItemStack getGoldenDandelionIcon() {
        var opt = BuiltInRegistries.ITEM.getOptional(Identifier.withDefaultNamespace("golden_dandelion"));
        return opt.map(ItemStack::new).orElseGet(() -> new ItemStack(Items.DANDELION));
    }
    private static String formatEffectTicks(int ticks) {
        int totalSeconds = Math.max(0, ticks / 20);
        int minutes = totalSeconds / 60;
        int seconds = totalSeconds % 60;
        return String.format("%d:%02d", minutes, seconds);
    }

    private static int morphHeight(int targetH) {
        if (smoothedPanelH <= 1.0f) {
            smoothedPanelH = targetH;
        } else {
            float blend = 1.0f - (float) Math.exp(-22.0f * lastFrameDt);
            smoothedPanelH = Mth.lerp(blend, smoothedPanelH, (float) targetH);
            if (Math.abs(targetH - smoothedPanelH) < 0.5f) {
                smoothedPanelH = targetH;
            }
        }
        return Math.round(smoothedPanelH);
    }

    private static int morphY(int targetY) {
        if (Float.isNaN(smoothedPanelY)) {
            smoothedPanelY = (float) targetY;
        } else {
            float blend = 1.0f - (float) Math.exp(-20.0f * lastFrameDt);
            smoothedPanelY = Mth.lerp(blend, smoothedPanelY, (float) targetY);
            if (Math.abs(targetY - smoothedPanelY) < 0.5f) {
                smoothedPanelY = (float) targetY;
            }
        }
        return Math.round(smoothedPanelY);
    }

    private static int[] prepareTargetCard(GuiGraphicsExtractor graphics, HudConfig cfg, int targetW, int targetH) {
        int panelW = morphWidth(targetW);
        int panelH = morphHeight(targetH);
        float effectiveScale = 0.75f * Mth.clamp(cfg.targetInfoScale / 100.0f, 0.5f, 2.0f);
        currentRenderedHeight = Math.round(panelH * effectiveScale);
        int x = cfg.targetInfoAnchor.resolveX(graphics.guiWidth(), panelW, cfg.targetInfoOffsetX);
        int y = morphY(resolveTargetInfoY(cfg, graphics.guiHeight(), panelH));
        RenderUtils.drawCardBackground(graphics, x, y, panelW, panelH);
        return new int[]{x, y, panelW, panelH};
    }
    public static int activeBossBarBottomY = 0;
    private enum ContainerGuiLayout {
        GENERIC,
        FURNACE,
        ALLOY_SMELTER,
        BREWING_STAND,
        HOPPER,
        CAMPFIRE,
        GRID_3X3,
        DYNAMIC_GUI
    }

    private record DynamicSlotPos(int x, int y) {
    }

    private record DynamicGuiBlueprint(int width, int height, List<DynamicSlotPos> slots) {
    }

    private record BlockContentsInfo(
            ContainerGuiLayout layout,
            List<ContentEntry> entries,
            List<Component> labels,
            float fuelPct,
            float progressPct,
            boolean hasOverflow,
            DynamicGuiBlueprint dynamicBlueprint
    ) {
        BlockContentsInfo(List<ContentEntry> entries, Component label) {
            this(ContainerGuiLayout.GENERIC, entries, label != null ? List.of(label) : List.of(), 0.0f, 0.0f, false, null);
        }

        BlockContentsInfo(ContainerGuiLayout layout, List<ContentEntry> entries, Component label, float fuelPct, float progressPct) {
            this(layout, entries, label != null ? List.of(label) : List.of(), fuelPct, progressPct, false, null);
        }

        BlockContentsInfo(ContainerGuiLayout layout, List<ContentEntry> entries, List<Component> labels, float fuelPct, float progressPct, boolean hasOverflow) {
            this(layout, entries, labels, fuelPct, progressPct, hasOverflow, null);
        }
    }

    private static void drawScaledItem(GuiGraphicsExtractor graphics, ItemStack stack, int x, int y, float scale) {
        if (stack.isEmpty()) return;
        if (Math.abs(scale - 1.0f) <= 0.001f) {
            graphics.item(stack, x, y);
            return;
        }
        graphics.pose().pushMatrix();
        graphics.pose().translate((float) x, (float) y);
        graphics.pose().scale(scale, scale);
        graphics.item(stack, 0, 0);
        graphics.pose().popMatrix();
    }

    private record BrewingProgressData(int remainingTicks, long updatedAtMs) {
    }

    public static void drawChamferedBorder(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int topLeftEdge, int bottomRightEdge) {
        RenderUtils.drawChamferedBorder(graphics, x, y, width, height, topLeftEdge, bottomRightEdge);
    }

    private static void drawPortraitFrame(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        RenderUtils.drawChamferedBox(graphics, x, y, width, height, 0x6664728C, 0x99A3B3CC, 0x99A3B3CC);
        graphics.fill(x + 1, y + 1, x + width - 1, y + height / 2, 0x26CBD5E1);
    }

    private static int resolveHealthBarBaseRgb(LivingEntity living, float hpPct) {
        HudConfig cfg = HudConfig.INSTANCE;
        if (!cfg.targetHostilityBarColors) {
            if (hpPct > 0.55f) return 0x3EC954;
            if (hpPct > 0.25f) return 0xF2B029;
            return 0xE03834;
        }
        int hostility = RenderUtils.getEntityHostility(living);
        if (hostility == 0) return cfg.targetFriendlyBarColor;
        if (hostility == 1) return cfg.targetNeutralBarColor;
        return cfg.targetHostileBarColor;
    }
    private static String formatNamespace(String namespace) {
        if (namespace == null || namespace.isEmpty()) {
            return "Minecraft";
        }
        return RenderUtils.toTitleCase(namespace);
    }

    private record HarvestInfo(List<ItemStack> toolIcons, Component label) {}
}