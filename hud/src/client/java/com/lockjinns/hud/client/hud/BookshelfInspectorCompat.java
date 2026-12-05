package com.lockjinns.hud.client.hud;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChiseledBookShelfBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.ShelfBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChiseledBookShelfBlockEntity;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.block.entity.ShelfBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.NullMarked;

import java.util.OptionalInt;

public final class BookshelfInspectorCompat {
    private static final boolean NATIVE_MOD_LOADED = FabricLoader.getInstance().isModLoaded("bookshelfinspector");

    private static boolean serverSupported = false;
    private static BlockPos lastPos = null;
    private static int lastSlot = -2;
    private static boolean requestSent = false;

    private BookshelfInspectorCompat() {
    }

    public static boolean isServerSupported() {
        return serverSupported;
    }

    public static void registerPayloads() {
        if (NATIVE_MOD_LOADED) {
            return;
        }
        try {
            PayloadTypeRegistry.serverboundPlay().register(BookShelfRequestPayload.TYPE, BookShelfRequestPayload.CODEC);
            PayloadTypeRegistry.serverboundPlay().register(LecternRequestPayload.TYPE, LecternRequestPayload.CODEC);
            PayloadTypeRegistry.serverboundPlay().register(ShelfRequestPayload.TYPE, ShelfRequestPayload.CODEC);

            PayloadTypeRegistry.clientboundPlay().register(ModCheckPayload.TYPE, ModCheckPayload.CODEC);
            PayloadTypeRegistry.clientboundPlay().register(BookShelfInventoryPayload.TYPE, BookShelfInventoryPayload.CODEC);

            ClientPlayNetworking.registerGlobalReceiver(ModCheckPayload.TYPE, (payload, _) ->
                    Minecraft.getInstance().execute(() -> serverSupported = payload.modActivated())
            );

            ClientPlayNetworking.registerGlobalReceiver(BookShelfInventoryPayload.TYPE, (payload, _) ->
                    Minecraft.getInstance().execute(() -> applyReceivedItem(Minecraft.getInstance(), payload.pos(), payload.slotNum(), payload.itemStack()))
            );
        } catch (Throwable ignored) {
            // Another mod already registered these payload channels
        }
    }

    public static void onDisconnect() {
        serverSupported = false;
        lastPos = null;
        lastSlot = -2;
        requestSent = false;
    }

    public static void tick(Minecraft mc) {
        if (NATIVE_MOD_LOADED || mc.player == null || mc.level == null) {
            return;
        }
        if (!serverSupported && !ClientPlayNetworking.canSend(BookShelfRequestPayload.TYPE)) {
            return;
        }
        Entity camera = mc.getCameraEntity();
        if (camera == null) {
            return;
        }
        HitResult hit = camera.pick(5.0, 0.0f, false);
        if (hit.getType() != HitResult.Type.BLOCK || !(hit instanceof BlockHitResult blockHit)) {
            lastPos = null;
            lastSlot = -2;
            requestSent = false;
            return;
        }

        BlockPos pos = blockHit.getBlockPos();
        if (!pos.equals(lastPos)) {
            lastPos = pos;
            lastSlot = -2;
            requestSent = false;
        }

        BlockState state = mc.level.getBlockState(pos);
        if (state.getBlock() instanceof ChiseledBookShelfBlock shelfBlock) {
            OptionalInt hitSlot = shelfBlock.getHitSlot(blockHit, state.getValue(ChiseledBookShelfBlock.FACING));
            requestSlottedBlock(hitSlot.orElse(-1), BookShelfRequestPayload.TYPE, slot -> new BookShelfRequestPayload(pos, slot));
        } else if (state.getBlock() instanceof LecternBlock) {
            if (!requestSent && ClientPlayNetworking.canSend(LecternRequestPayload.TYPE)) {
                requestSent = true;
                ClientPlayNetworking.send(new LecternRequestPayload(pos));
            }
        } else if (state.getBlock() instanceof ShelfBlock shelfBlock) {
            OptionalInt hitSlot = shelfBlock.getHitSlot(blockHit, state.getValue(ShelfBlock.FACING));
            requestSlottedBlock(hitSlot.orElse(-1), ShelfRequestPayload.TYPE, slot -> new ShelfRequestPayload(pos, slot));
        }
    }

    private static <T extends CustomPacketPayload> void requestSlottedBlock(
            int slot,
            CustomPacketPayload.Type<T> type,
            java.util.function.IntFunction<T> factory
    ) {
        if (slot < 0) {
            lastSlot = -2;
            requestSent = false;
            return;
        }
        if (slot != lastSlot) {
            lastSlot = slot;
            requestSent = false;
        }
        if (!requestSent && ClientPlayNetworking.canSend(type)) {
            requestSent = true;
            ClientPlayNetworking.send(factory.apply(slot));
        }
    }

    private static void applyReceivedItem(Minecraft mc, BlockPos pos, int slotNum, ItemStack stack) {
        ClientLevel level = mc.level;
        if (level == null) {
            return;
        }
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof ChiseledBookShelfBlockEntity shelfBe) {
            if (slotNum >= 0 && slotNum < 6) {
                shelfBe.setItem(slotNum, stack);
                TargetInfoHud.cacheSingleSlot(level, pos, 6, slotNum, stack);
            }
        } else if (be instanceof LecternBlockEntity lecternBe) {
            lecternBe.setBook(stack);
            TargetInfoHud.cacheSingleSlot(level, pos, 1, 0, stack);
        } else if (be instanceof ShelfBlockEntity shelfBlockBe) {
            if (slotNum >= 0 && slotNum < 3) {
                shelfBlockBe.setItem(slotNum, stack);
                TargetInfoHud.cacheSingleSlot(level, pos, 3, slotNum, stack);
            }
        }
    }

    @NullMarked
    private record ModCheckPayload(boolean modActivated) implements CustomPacketPayload {
        static final Type<ModCheckPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("bookshelfinspector", "mod_check"));
        static final StreamCodec<RegistryFriendlyByteBuf, ModCheckPayload> CODEC =
                StreamCodec.composite(ByteBufCodecs.BOOL, ModCheckPayload::modActivated, ModCheckPayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    @NullMarked
    private record BookShelfRequestPayload(BlockPos pos, int slotNum) implements CustomPacketPayload {
        static final Type<BookShelfRequestPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("bookshelfinspector", "book_shelf_inventory_request"));
        static final StreamCodec<RegistryFriendlyByteBuf, BookShelfRequestPayload> CODEC =
                StreamCodec.composite(
                        BlockPos.STREAM_CODEC, BookShelfRequestPayload::pos,
                        ByteBufCodecs.INT, BookShelfRequestPayload::slotNum,
                        BookShelfRequestPayload::new
                );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    @NullMarked
    private record LecternRequestPayload(BlockPos pos) implements CustomPacketPayload {
        static final Type<LecternRequestPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("bookshelfinspector", "lectern_inventory_request"));
        static final StreamCodec<RegistryFriendlyByteBuf, LecternRequestPayload> CODEC =
                StreamCodec.composite(BlockPos.STREAM_CODEC, LecternRequestPayload::pos, LecternRequestPayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    @NullMarked
    private record ShelfRequestPayload(BlockPos pos, int slotNum) implements CustomPacketPayload {
        static final Type<ShelfRequestPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("bookshelfinspector", "shelf_inventory_request"));
        static final StreamCodec<RegistryFriendlyByteBuf, ShelfRequestPayload> CODEC =
                StreamCodec.composite(
                        BlockPos.STREAM_CODEC, ShelfRequestPayload::pos,
                        ByteBufCodecs.INT, ShelfRequestPayload::slotNum,
                        ShelfRequestPayload::new
                );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    @NullMarked
    private record BookShelfInventoryPayload(ItemStack itemStack, BlockPos pos,
                                             int slotNum) implements CustomPacketPayload {
        static final Type<BookShelfInventoryPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("bookshelfinspector", "book_shelf_inventory"));
        static final StreamCodec<RegistryFriendlyByteBuf, BookShelfInventoryPayload> CODEC =
                StreamCodec.composite(
                        ItemStack.OPTIONAL_STREAM_CODEC, BookShelfInventoryPayload::itemStack,
                        BlockPos.STREAM_CODEC, BookShelfInventoryPayload::pos,
                        ByteBufCodecs.INT, BookShelfInventoryPayload::slotNum,
                        BookShelfInventoryPayload::new
                );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}