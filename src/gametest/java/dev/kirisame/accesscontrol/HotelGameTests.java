package dev.kirisame.accesscontrol;

import java.util.*;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.block.*;
import net.minecraft.block.enums.DoorHinge;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.PlayerConfigEntry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.storage.NbtReadView;
import net.minecraft.test.TestContext;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.*;
import net.minecraft.world.GameMode;

public final class HotelGameTests {
    private void check(TestContext context, boolean value, String message) { context.assertTrue(value, Text.literal(message)); }
    private RoomReaderBlockEntity reader(TestContext context, int x) {
        BlockPos pos = context.getAbsolutePos(new BlockPos(x, 2, 1));
        context.getWorld().setBlockState(pos.south(), Blocks.IRON_BLOCK.getDefaultState());
        context.getWorld().setBlockState(pos, AccessControl.ROOM_READER.getDefaultState());
        return (RoomReaderBlockEntity) context.getWorld().getBlockEntity(pos);
    }
    /** A fresh visitor taps with the given hands; returns whether the reader emits power afterwards. */
    private boolean tap(TestContext context, RoomReaderBlockEntity reader, ItemStack main, ItemStack off) {
        var world = context.getWorld();
        BlockPos pos = reader.getPos();
        world.setBlockState(pos, world.getBlockState(pos).with(ReaderBlock.POWERED, false));
        PlayerEntity player = context.createMockPlayer(GameMode.SURVIVAL);
        player.setUuid(UUID.randomUUID());
        player.setStackInHand(Hand.MAIN_HAND, main);
        player.setStackInHand(Hand.OFF_HAND, off);
        AccessControl.ROOM_READER.onUseWithItem(main, world.getBlockState(pos), world, pos, player, Hand.MAIN_HAND,
                new BlockHitResult(pos.toCenterPos(), Direction.NORTH, pos, false));
        return world.getBlockState(pos).get(ReaderBlock.POWERED);
    }
    @GameTest public void roomCardsWorkAsChannels(TestContext context) {
        var blank = new ItemStack(AccessControl.ROOM_CARD);
        var first = reader(context, 1);
        check(context, !tap(context, first, blank, ItemStack.EMPTY), "Blank card opened a reader without a room");
        check(context, !tap(context, first, RoomCardItem.bound("101"), ItemStack.EMPTY), "Unset reader accepted a card");
        first.setRoom("101");
        check(context, tap(context, first, RoomCardItem.bound("101"), ItemStack.EMPTY), "Matching card rejected");
        check(context, tap(context, first, new ItemStack(Blocks.STONE), RoomCardItem.bound("101")), "Off-hand card rejected");
        check(context, tap(context, first, new ItemStack(AccessControl.MASTER_CARD), ItemStack.EMPTY), "Master card rejected");
        var renamed = RoomCardItem.bound("102");
        renamed.set(DataComponentTypes.CUSTOM_NAME, Text.literal("101"));
        for (ItemStack wrong : List.of(ItemStack.EMPTY, blank, renamed, RoomCardItem.bound("0101"), RoomCardItem.bound("10"),
                new ItemStack(AccessControl.CARDS.getLast())))
            check(context, !tap(context, first, wrong, ItemStack.EMPTY), "Opened with " + wrong + " " + RoomCardItem.room(wrong));
        // The reader is torn out and another one elsewhere takes over its number.
        var card = RoomCardItem.bound("101");
        context.getWorld().breakBlock(first.getPos(), false);
        var second = reader(context, 5);
        second.setRoom("101");
        check(context, tap(context, second, card, ItemStack.EMPTY), "Card did not follow the room number to a new reader");
        context.complete();
    }
    @GameTest public void roomCardsOfDifferentRoomsNeverStack(TestContext context) {
        var blank = new ItemStack(AccessControl.ROOM_CARD);
        check(context, !ItemStack.areItemsAndComponentsEqual(blank, RoomCardItem.bound("101")), "Bound card stacks with blank");
        check(context, !ItemStack.areItemsAndComponentsEqual(RoomCardItem.bound("102"), RoomCardItem.bound("101")), "Rooms stack together");
        check(context, !RoomCardItem.bound("101").getName().equals(blank.getName()), "Bound card was not renamed");
        check(context, !RoomCardItem.bound("101").getName().equals(RoomCardItem.bound("102").getName()), "Names do not show the room");
        for (String bad : List.of("", "123456", "12a", "-1", " 1", "１２")) check(context, !RoomCardItem.validRoom(bad), "Accepted room " + bad);
        for (String good : List.of("1", "007", "99999")) check(context, RoomCardItem.validRoom(good), "Rejected room " + good);
        context.complete();
    }
    @GameTest public void bindingAndRoomSetupRequireCreativeOperator(TestContext context) {
        var reader = reader(context, 1);
        var world = context.getWorld();
        BlockPos pos = reader.getPos();
        ServerPlayerEntity player = context.createMockCreativeServerPlayerInWorld();
        player.changeGameMode(GameMode.CREATIVE);
        player.setPosition(pos.toCenterPos());
        var dimension = world.getRegistryKey().getValue();
        var profile = new PlayerConfigEntry(player.getGameProfile());
        RoomNetworking.configure(player, new RoomNetworking.SetRoom(pos, dimension, "101", 0));
        check(context, reader.room().isEmpty(), "Non-operator set a room");
        world.getServer().getPlayerManager().addToOperators(profile, Optional.of(1), Optional.of(false));
        try {
            player.setStackInHand(Hand.MAIN_HAND, new ItemStack(AccessControl.ROOM_CARD, 3));
            ReaderNetworking.open(player, pos);
            check(context, RoomCardItem.room(player.getMainHandStack()).isEmpty() && player.getMainHandStack().getCount() == 3, "Bound to an unset reader");
            RoomNetworking.configure(player, new RoomNetworking.SetRoom(pos, dimension, "2077", 1));
            check(context, reader.room().equals("2077") && reader.voice() == VoiceLine.GOODBYE, "Room settings not saved");
            for (String bad : List.of("", "12a45", "-1")) RoomNetworking.configure(player, new RoomNetworking.SetRoom(pos, dimension, bad, 0));
            RoomNetworking.configure(player, new RoomNetworking.SetRoom(pos, dimension, "5", 3));
            check(context, reader.room().equals("2077") && reader.voice() == VoiceLine.GOODBYE, "Invalid request changed the reader");
            ReaderNetworking.open(player, pos);
            check(context, player.getMainHandStack().getCount() == 2 && RoomCardItem.room(player.getMainHandStack()).isEmpty(), "Binding consumed the wrong amount");
            check(context, player.getInventory().contains(stack -> RoomCardItem.room(stack).equals("2077") && stack.getCount() == 1), "Bound card missing");
            player.setStackInHand(Hand.MAIN_HAND, new ItemStack(AccessControl.ROOM_CARD));
            ReaderNetworking.open(player, pos);
            check(context, RoomCardItem.room(player.getMainHandStack()).equals("2077"), "Single card not bound in hand");
            RoomNetworking.configure(player, new RoomNetworking.SetRoom(pos, dimension, "9", 0));
            ReaderNetworking.open(player, pos);
            check(context, RoomCardItem.room(player.getMainHandStack()).equals("2077"), "Bound card was overwritten");
            player.changeGameMode(GameMode.SURVIVAL);
            player.setStackInHand(Hand.MAIN_HAND, new ItemStack(AccessControl.ROOM_CARD));
            ReaderNetworking.open(player, pos);
            check(context, RoomCardItem.room(player.getMainHandStack()).isEmpty(), "Survival player bound a card");
            var copy = new RoomReaderBlockEntity(pos, world.getBlockState(pos));
            copy.read(NbtReadView.create(ErrorReporter.EMPTY, world.getRegistryManager(), reader.createNbt(world.getRegistryManager())));
            check(context, copy.room().equals("9"), "Room lost during save/load");
        } finally { world.getServer().getPlayerManager().removeFromOperators(profile); }
        context.complete();
    }

    private void door(TestContext context, BlockPos pos, MetalDoorBlock block, DoorHinge hinge, Direction facing) {
        var world = context.getWorld();
        world.setBlockState(pos.down(), Blocks.IRON_BLOCK.getDefaultState());
        var state = block.getDefaultState().with(DoorBlock.HINGE, hinge).with(DoorBlock.FACING, facing);
        // Both halves first, then shape updates, as an item placement leaves them.
        world.setBlockState(pos, state.with(DoorBlock.HALF, DoubleBlockHalf.LOWER), Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
        world.setBlockState(pos.up(), state.with(DoorBlock.HALF, DoubleBlockHalf.UPPER), Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
    }
    private boolean open(TestContext context, BlockPos pos, boolean expected) {
        var world = context.getWorld();
        return world.getBlockState(pos).get(DoorBlock.OPEN) == expected && world.getBlockState(pos.up()).get(DoorBlock.OPEN) == expected;
    }
    @GameTest public void everyDoorTypeOpensAsAPair(TestContext context) {
        var world = context.getWorld();
        BlockPos left = context.getAbsolutePos(new BlockPos(3, 2, 3)), right = left.east();
        for (MetalDoorBlock block : List.of(AccessControl.IRON_DOOR, AccessControl.IRON_WINDOW_DOOR, AccessControl.TECH_DOOR,
                AccessControl.TECH_WINDOW_DOOR, AccessControl.GLASS_DOOR, AccessControl.INDUSTRIAL_DOOR,
                AccessControl.IVORY_DOOR, AccessControl.WALNUT_DOOR)) {
            for (Direction facing : List.of(Direction.NORTH, Direction.SOUTH)) for (DoorHinge a : DoorHinge.values()) for (DoorHinge b : DoorHinge.values()) {
                String name = block + " " + facing + " " + a + "/" + b;
                door(context, left, block, a, facing);
                door(context, right, block, b, facing);
                check(context, open(context, left, false) && open(context, right, false), "Initially open: " + name);
                // Power next to the far side of one leaf only, at the lower and then the upper half.
                for (BlockPos source : List.of(left.west(), right.east(), left.west().up(), right.up(2))) {
                    world.setBlockState(source, Blocks.REDSTONE_BLOCK.getDefaultState());
                    check(context, open(context, left, true) && open(context, right, true), "Pair did not open: " + name);
                    world.setBlockState(source, Blocks.AIR.getDefaultState());
                    check(context, open(context, left, false) && open(context, right, false), "Pair did not close: " + name);
                }
                world.setBlockState(left.west(), Blocks.REDSTONE_BLOCK.getDefaultState());
                world.setBlockState(right.east(), Blocks.REDSTONE_BLOCK.getDefaultState());
                world.setBlockState(left.west(), Blocks.AIR.getDefaultState());
                check(context, open(context, left, true) && open(context, right, true), "Closed while one side is still powered: " + name);
                world.breakBlock(right, false);
                check(context, open(context, left, false), "Leaf stayed open after its powered partner was removed: " + name);
                world.setBlockState(right.east(), Blocks.AIR.getDefaultState());
                world.breakBlock(left, false);
            }
        }
        context.complete();
    }
    @GameTest public void onlyTwoLeavesShareOneSignal(TestContext context) {
        var world = context.getWorld();
        BlockPos start = context.getAbsolutePos(new BlockPos(1, 2, 3));
        // Facing north, west is the left side: two double doors in a row, L R L R.
        for (int i = 0; i < 4; i++) door(context, start.east(i), AccessControl.IVORY_DOOR, i % 2 == 0 ? DoorHinge.LEFT : DoorHinge.RIGHT, Direction.NORTH);
        world.setBlockState(start.north(), Blocks.REDSTONE_BLOCK.getDefaultState());
        for (int i = 0; i < 4; i++) check(context, open(context, start.east(i), i < 2), "Wrong state for leaf " + i);
        world.setBlockState(start.north(), Blocks.AIR.getDefaultState());
        // A door facing another way next to it is not part of the pair.
        BlockPos lone = context.getAbsolutePos(new BlockPos(2, 2, 6));
        door(context, lone, AccessControl.WALNUT_DOOR, DoorHinge.LEFT, Direction.NORTH);
        door(context, lone.east(), AccessControl.WALNUT_DOOR, DoorHinge.RIGHT, Direction.EAST);
        world.setBlockState(lone.west(), Blocks.REDSTONE_BLOCK.getDefaultState());
        check(context, open(context, lone, true) && open(context, lone.east(), false), "Perpendicular doors were linked");
        context.complete();
    }
}
