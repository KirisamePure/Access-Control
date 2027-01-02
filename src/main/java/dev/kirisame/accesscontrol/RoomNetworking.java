package dev.kirisame.accesscontrol;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.item.ItemStack;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

/** Room number setup and card binding. Callers of open() have already checked canConfigure. */
public final class RoomNetworking {
    private RoomNetworking() { }
    public record OpenConfig(BlockPos pos, Identifier dimension, String room, int voice) implements CustomPayload {
        public static final Id<OpenConfig> ID = new Id<>(AccessControl.id("open_room"));
        public static final PacketCodec<RegistryByteBuf, OpenConfig> CODEC = PacketCodec.tuple(
                BlockPos.PACKET_CODEC, OpenConfig::pos, Identifier.PACKET_CODEC, OpenConfig::dimension,
                PacketCodecs.string(RoomCardItem.MAX_DIGITS), OpenConfig::room, PacketCodecs.VAR_INT, OpenConfig::voice, OpenConfig::new);
        @Override public Id<? extends CustomPayload> getId() { return ID; }
    }
    public record SetRoom(BlockPos pos, Identifier dimension, String room, int voice) implements CustomPayload {
        public static final Id<SetRoom> ID = new Id<>(AccessControl.id("set_room"));
        public static final PacketCodec<RegistryByteBuf, SetRoom> CODEC = PacketCodec.tuple(
                BlockPos.PACKET_CODEC, SetRoom::pos, Identifier.PACKET_CODEC, SetRoom::dimension,
                PacketCodecs.string(RoomCardItem.MAX_DIGITS), SetRoom::room, PacketCodecs.VAR_INT, SetRoom::voice, SetRoom::new);
        @Override public Id<? extends CustomPayload> getId() { return ID; }
    }
    static void register() {
        PayloadTypeRegistry.playS2C().register(OpenConfig.ID, OpenConfig.CODEC);
        PayloadTypeRegistry.playC2S().register(SetRoom.ID, SetRoom.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(SetRoom.ID, (payload, context) -> configure(context.player(), payload));
    }
    static void open(ServerPlayerEntity player, BlockPos pos) {
        var world = player.getEntityWorld();
        if (!(world.getBlockEntity(pos) instanceof RoomReaderBlockEntity reader)) return;
        if (player.getMainHandStack().isOf(AccessControl.ROOM_CARD)) bind(player, reader.room());
        else ServerPlayNetworking.send(player, new OpenConfig(pos, world.getRegistryKey().getValue(), reader.room(), reader.voice().ordinal()));
    }
    /** Turns one blank card of the held stack into a card for this room. */
    private static void bind(ServerPlayerEntity player, String room) {
        ItemStack held = player.getMainHandStack();
        String current = RoomCardItem.room(held);
        if (!current.isEmpty()) { tell(player, Formatting.RED, "room_card_used", current); return; }
        if (room.isEmpty()) { tell(player, Formatting.RED, "room_set_first"); return; }
        ItemStack card = RoomCardItem.bound(room);
        if (held.getCount() == 1) player.setStackInHand(Hand.MAIN_HAND, card);
        else {
            held.decrement(1);
            var inventory = player.getInventory();
            // insertStack silently deletes overflow in creative mode, so drop the card when there is no room.
            if (inventory.getEmptySlot() < 0 && inventory.getOccupiedSlotWithRoomForStack(card) < 0) player.dropItem(card, false);
            else inventory.insertStack(card);
        }
        tell(player, Formatting.GREEN, "room_bound", room);
    }
    static void configure(ServerPlayerEntity player, SetRoom payload) {
        var world = player.getEntityWorld();
        if (!ReaderNetworking.canConfigure(player) || !RoomCardItem.validRoom(payload.room()) || !VoiceLine.valid(payload.voice())
                || !world.getRegistryKey().getValue().equals(payload.dimension())
                || !world.isInBuildLimit(payload.pos()) || !world.isChunkLoaded(payload.pos())
                || player.squaredDistanceTo(payload.pos().toCenterPos()) > 64
                || !(world.getBlockEntity(payload.pos()) instanceof RoomReaderBlockEntity reader)) {
            tell(player, Formatting.RED, "config_rejected");
            return;
        }
        reader.setRoom(payload.room());
        reader.setVoice(VoiceLine.values()[payload.voice()]);
        tell(player, Formatting.GREEN, "room_saved", payload.room());
    }
    private static void tell(ServerPlayerEntity player, Formatting color, String key, Object... args) {
        player.sendMessage(Text.translatable("message.accesscontrol." + key, args).formatted(color), true);
    }
}
