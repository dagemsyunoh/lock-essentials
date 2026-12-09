package com.lockjinns.hud.client.hud;

import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.util.*;

@NullMarked
public final class JadeCompat {
    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("lock-hud-jade");
    private static final boolean NATIVE_JADE_LOADED = FabricLoader.getInstance().isModLoaded("jade");
    private static final String PROTOCOL_VERSION = "9";

    private static final Set<String> WANTED_PROVIDER_PATHS = Set.of(
            "item_storage",
            "furnace",
            "brewing_stand",
            "campfire",
            "chiseled_bookshelf",
            "lectern",
            "jukebox",
            "shelf",
            "beehive",
            "comparator",
            "command_block",
            "mob_spawner",
            "trial_spawner"
    );
    private static final StreamCodec<ByteBuf, Object> JADE_PRIMITIVE_CODEC = new StreamCodec<>() {
        @Override
        public Object decode(ByteBuf buf) {
            byte tag = buf.readByte();
            return switch (tag) {
                case 0 -> false;
                case 1 -> true;
                case 2 -> ByteBufCodecs.VAR_INT.decode(buf);
                case 3 -> ByteBufCodecs.FLOAT.decode(buf);
                case 4 -> ByteBufCodecs.STRING_UTF8.decode(buf);
                default -> 0;
            };
        }

        @Override
        public void encode(ByteBuf buf, Object value) {
            if (value instanceof Boolean b) {
                buf.writeByte(b ? 1 : 0);
            } else if (value instanceof Float || value instanceof Double) {
                buf.writeByte(3);
                ByteBufCodecs.FLOAT.encode(buf, ((Number) value).floatValue());
            } else if (value instanceof Number n) {
                buf.writeByte(2);
                ByteBufCodecs.VAR_INT.encode(buf, n.intValue());
            } else {
                buf.writeByte(4);
                ByteBufCodecs.STRING_UTF8.encode(buf, String.valueOf(value));
            }
        }
    };
    private static boolean serverConnected = false;
    private static int handshakeAttempts = 0;
    private static long lastHandshakeAttemptMs = 0L;
    private static List<Integer> activeBlockProviderIds = List.of();
    private static @Nullable BlockPos lastRequestedPos = null;
    private static @Nullable BlockPos lastNonNullRequestedPos = null;
    private static @Nullable BlockPos lastBackgroundRequestedPos = null;
    private static long lastRequestTimeMs = 0L;
    private static final Set<Long> RECEIVED_POSITIONS = new HashSet<>();
    private static final Map<Long, Long> NEARBY_SYNCED_AT_MS = new HashMap<>();
    private static int nearbyScanCursor = 0;
    private static long lastBackgroundSyncMs = 0L;

    private JadeCompat() {
    }

    public static boolean isServerConnected() {
        return serverConnected;
    }

    public static boolean isAwaitingInitialData(BlockPos pos) {
        if (!serverConnected) return false;
        return !RECEIVED_POSITIONS.contains(pos.asLong())
                && Objects.equals(pos, lastRequestedPos)
                && (System.currentTimeMillis() - lastRequestTimeMs) < 400L;
    }

    public static void invalidateBlock(BlockPos pos) {
        long packed = pos.asLong();
        RECEIVED_POSITIONS.remove(packed);
        NEARBY_SYNCED_AT_MS.remove(packed);
        if (Objects.equals(pos, lastRequestedPos)) {
            lastRequestedPos = null;
            lastRequestTimeMs = 0L;
        }
    }

    public static void registerPayloads() {
        if (NATIVE_JADE_LOADED) {
            return;
        }
        try {
            PayloadTypeRegistry.serverboundPlay().register(ClientHandshakePayload.TYPE, ClientHandshakePayload.CODEC);
            PayloadTypeRegistry.serverboundPlay().register(RequestBlockPayload.TYPE, RequestBlockPayload.CODEC);

            PayloadTypeRegistry.clientboundPlay().register(ServerHandshakePayload.TYPE, ServerHandshakePayload.CODEC);
            PayloadTypeRegistry.clientboundPlay().register(ReceiveDataPayload.TYPE, ReceiveDataPayload.CODEC);
            PayloadTypeRegistry.clientboundPlay().register(ShowOverlayPayload.TYPE, ShowOverlayPayload.CODEC);

            ClientPlayNetworking.registerGlobalReceiver(ServerHandshakePayload.TYPE, (payload, _) ->
                    Minecraft.getInstance().execute(() -> {
                        serverConnected = true;
                        List<Integer> matched = new ArrayList<>();
                        List<Identifier> ids = payload.blockProviderIds();
                        for (int i = 0; i < ids.size(); i++) {
                            if (WANTED_PROVIDER_PATHS.contains(ids.get(i).getPath())) {
                                matched.add(i);
                            }
                        }
                        activeBlockProviderIds = matched;
                        LOGGER.info("[LockHUD] Connected to Jade server ({} total block providers, {} matched)", ids.size(), matched.size());
                    })
            );

            ClientPlayNetworking.registerGlobalReceiver(ReceiveDataPayload.TYPE, (payload, _) ->
                    Minecraft.getInstance().execute(() -> {
                        Minecraft mc = Minecraft.getInstance();
                        ClientLevel level = mc.level;
                        CompoundTag tag = payload.tag();
                        if (level == null || tag.isEmpty()) return;
                        BlockPos pos = (lastRequestedPos != null)
                                ? lastRequestedPos
                                : (lastBackgroundRequestedPos != null ? lastBackgroundRequestedPos : lastNonNullRequestedPos);
                        if (tag.contains("x") && tag.contains("y") && tag.contains("z")) {
                            pos = new BlockPos(tag.getIntOr("x", 0), tag.getIntOr("y", 0), tag.getIntOr("z", 0));
                        }
                        if (pos != null) {
                            RECEIVED_POSITIONS.add(pos.asLong());
                            NEARBY_SYNCED_AT_MS.put(pos.asLong(), System.currentTimeMillis());
                            TargetInfoHud.applyJadeServerBlockData(level, pos, tag);
                        }
                    })
            );

            ClientPlayNetworking.registerGlobalReceiver(ShowOverlayPayload.TYPE, (_, _) -> {
            });

            net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.JOIN.register((_, _, _) -> {
                if (!serverConnected && ClientPlayNetworking.canSend(ClientHandshakePayload.TYPE)) {
                    handshakeAttempts = 1;
                    lastHandshakeAttemptMs = System.currentTimeMillis();
                    ClientPlayNetworking.send(new ClientHandshakePayload(PROTOCOL_VERSION));
                }
            });
        } catch (Throwable t) {
            LOGGER.warn("[LockHUD] Failed to register Jade compatibility payloads", t);
        }
    }

    public static void onDisconnect() {
        serverConnected = false;
        handshakeAttempts = 0;
        lastHandshakeAttemptMs = 0L;
        activeBlockProviderIds = List.of();
        lastRequestedPos = null;
        lastNonNullRequestedPos = null;
        lastBackgroundRequestedPos = null;
        lastRequestTimeMs = 0L;
        RECEIVED_POSITIONS.clear();
        NEARBY_SYNCED_AT_MS.clear();
        nearbyScanCursor = 0;
        lastBackgroundSyncMs = 0L;
    }

    public static void tick(Minecraft mc) {
        if (NATIVE_JADE_LOADED || mc.player == null || mc.level == null) {
            return;
        }
        if (!serverConnected && handshakeAttempts < 20) {
            long nowMs = System.currentTimeMillis();
            if (nowMs - lastHandshakeAttemptMs >= 500L) {
                lastHandshakeAttemptMs = nowMs;
                handshakeAttempts++;
                boolean canSend = ClientPlayNetworking.canSend(ClientHandshakePayload.TYPE);
                if (handshakeAttempts == 1 || handshakeAttempts == 5) {
                    List<Identifier> jadeChannels = ClientPlayNetworking.getSendable().stream()
                            .filter(id -> id.getNamespace().contains("jade"))
                            .toList();
                    LOGGER.info("[LockHUD] Jade handshake check #{}: canSend={}, jadeChannels={}", handshakeAttempts, canSend, jadeChannels);
                }
                if (canSend) {
                    ClientPlayNetworking.send(new ClientHandshakePayload(PROTOCOL_VERSION));
                }
            }
            return;
        }
        if (!serverConnected || activeBlockProviderIds.isEmpty() || !ClientPlayNetworking.canSend(RequestBlockPayload.TYPE)) {
            return;
        }
        if (mc.gui.screen() != null) {
            lastRequestedPos = null;
            return;
        }

        Entity camera = mc.getCameraEntity();
        if (camera == null) {
            return;
        }
        HitResult hit = camera.pick(mc.player.blockInteractionRange(), 1.0f, com.lockjinns.hud.client.config.HudConfig.INSTANCE.targetShowLiquids);
        if (hit.getType() != HitResult.Type.BLOCK || !(hit instanceof BlockHitResult blockHit)) {
            lastRequestedPos = null;
            tickNearbyPreSync(mc);
            return;
        }

        BlockPos pos = blockHit.getBlockPos();
        BlockEntity be = mc.level.getBlockEntity(pos);
        if (be == null) {
            lastRequestedPos = null;
            tickNearbyPreSync(mc);
            return;
        }

        requestBlockIfNeeded(mc.level, blockHit);
        tickNearbyPreSync(mc);
    }

    public static void requestBlockIfNeeded(ClientLevel level, BlockHitResult blockHit) {
        if (NATIVE_JADE_LOADED || !serverConnected || activeBlockProviderIds.isEmpty() || !ClientPlayNetworking.canSend(RequestBlockPayload.TYPE)) {
            return;
        }
        BlockPos pos = blockHit.getBlockPos();
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) {
            lastRequestedPos = null;
            return;
        }
        long now = System.currentTimeMillis();
        boolean isNewBlock = !Objects.equals(pos, lastRequestedPos);
        if (isNewBlock || (now - lastRequestTimeMs) >= 100L) {
            lastRequestedPos = pos;
            lastNonNullRequestedPos = pos;
            lastRequestTimeMs = now;
            BlockSyncData syncData = new BlockSyncData(true, blockHit, ItemStack.EMPTY, new CompoundTag());
            ClientPlayNetworking.send(new RequestBlockPayload(syncData, activeBlockProviderIds));
        }
    }

    private static void tickNearbyPreSync(Minecraft mc) {
        int radius = Math.clamp(com.lockjinns.hud.client.config.HudConfig.INSTANCE.targetPresyncRadius, 0, 10);
        if (radius <= 0) return;
        if (mc.player == null || mc.level == null) return;
        long now = System.currentTimeMillis();
        if (now - lastBackgroundSyncMs < 50L) return;

        BlockPos center = mc.player.blockPosition();
        int diameter = radius * 2 + 1;
        int totalPositions = diameter * diameter * diameter;
        int sentCount = 0;

        for (int step = 0; step < 128 && sentCount < 3; step++) {
            int idx = Math.floorMod(nearbyScanCursor++, totalPositions);
            int dx = (idx % diameter) - radius;
            int dy = ((idx / diameter) % diameter) - radius;
            int dz = (idx / (diameter * diameter)) - radius;
            BlockPos candidate = center.offset(dx, dy, dz);
            if (Objects.equals(candidate, lastRequestedPos)) continue;

            BlockEntity be = mc.level.getBlockEntity(candidate);
            if (be == null) continue;

            long packed = candidate.asLong();
            Long prev = NEARBY_SYNCED_AT_MS.get(packed);
            long refreshIntervalMs = RECEIVED_POSITIONS.contains(packed) ? 5000L : 800L;
            if (prev != null && (now - prev) < refreshIntervalMs) continue;

            NEARBY_SYNCED_AT_MS.put(packed, now);
            lastBackgroundSyncMs = now;
            lastBackgroundRequestedPos = candidate.immutable();
            BlockHitResult syntheticHit = new BlockHitResult(
                    net.minecraft.world.phys.Vec3.atCenterOf(candidate),
                    net.minecraft.core.Direction.UP,
                    candidate,
                    false
            );
            BlockSyncData syncData = new BlockSyncData(true, syntheticHit, ItemStack.EMPTY, new CompoundTag());
            ClientPlayNetworking.send(new RequestBlockPayload(syncData, activeBlockProviderIds));
            sentCount++;
        }
    }

    @NullMarked
    private record ClientHandshakePayload(String protocolVersion) implements CustomPacketPayload {
        static final Type<ClientHandshakePayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("jade", "client_handshake"));
        static final StreamCodec<RegistryFriendlyByteBuf, ClientHandshakePayload> CODEC =
                StreamCodec.composite(ByteBufCodecs.STRING_UTF8, ClientHandshakePayload::protocolVersion, ClientHandshakePayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    @NullMarked
    private record ServerHandshakePayload(
            Map<Identifier, Object> serverConfig,
            List<Block> shearableBlocks,
            List<Identifier> blockProviderIds,
            List<Identifier> entityProviderIds
    ) implements CustomPacketPayload {
        static final Type<ServerHandshakePayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("jade", "server_handshake"));
        static final StreamCodec<RegistryFriendlyByteBuf, ServerHandshakePayload> CODEC = StreamCodec.composite(
                ByteBufCodecs.map(HashMap::new, Identifier.STREAM_CODEC, JADE_PRIMITIVE_CODEC), ServerHandshakePayload::serverConfig,
                ByteBufCodecs.registry(Registries.BLOCK).apply(ByteBufCodecs.list()), ServerHandshakePayload::shearableBlocks,
                Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()), ServerHandshakePayload::blockProviderIds,
                Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()), ServerHandshakePayload::entityProviderIds,
                ServerHandshakePayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    @NullMarked
    private record BlockSyncData(
            boolean showDetails,
            BlockHitResult hit,
            ItemStack serversideRep,
            CompoundTag data
    ) {
        static final StreamCodec<RegistryFriendlyByteBuf, BlockSyncData> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, BlockSyncData::showDetails,
                BlockHitResult.STREAM_CODEC, BlockSyncData::hit,
                ItemStack.OPTIONAL_STREAM_CODEC, BlockSyncData::serversideRep,
                ByteBufCodecs.COMPOUND_TAG, BlockSyncData::data,
                BlockSyncData::new
        );
    }

    @NullMarked
    private record RequestBlockPayload(
            BlockSyncData data,
            List<Integer> dataProviders
    ) implements CustomPacketPayload {
        static final Type<RequestBlockPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("jade", "request_block"));
        static final StreamCodec<RegistryFriendlyByteBuf, RequestBlockPayload> CODEC = StreamCodec.composite(
                BlockSyncData.STREAM_CODEC, RequestBlockPayload::data,
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), RequestBlockPayload::dataProviders,
                RequestBlockPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    @NullMarked
    private record ReceiveDataPayload(CompoundTag tag) implements CustomPacketPayload {
        static final Type<ReceiveDataPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("jade", "receive_data"));
        static final StreamCodec<RegistryFriendlyByteBuf, ReceiveDataPayload> CODEC = StreamCodec.composite(
                ByteBufCodecs.COMPOUND_TAG, ReceiveDataPayload::tag,
                ReceiveDataPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    @NullMarked
    private record ShowOverlayPayload(boolean show) implements CustomPacketPayload {
        static final Type<ShowOverlayPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("jade", "show_overlay"));
        static final StreamCodec<RegistryFriendlyByteBuf, ShowOverlayPayload> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, ShowOverlayPayload::show,
                ShowOverlayPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}