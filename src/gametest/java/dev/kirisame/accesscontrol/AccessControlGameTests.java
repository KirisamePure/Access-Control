package dev.kirisame.accesscontrol;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.block.*;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.test.TestContext;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.*;
import net.minecraft.world.GameMode;

public final class AccessControlGameTests {
    private BlockPos reader(TestContext context, int required) {
        BlockPos pos = context.getAbsolutePos(new BlockPos(2, 2, 2));
        context.getWorld().setBlockState(pos.south(), Blocks.IRON_BLOCK.getDefaultState());
        context.getWorld().setBlockState(pos, Blocks.AIR.getDefaultState());
        context.getWorld().setBlockState(pos, AccessControl.READER.getDefaultState().with(ReaderBlock.REQUIRED_LEVEL, required));
        return pos;
    }
    private void swipe(TestContext context, BlockPos pos, int level) {
        PlayerEntity player = context.createMockPlayer(GameMode.SURVIVAL);
        player.setUuid(java.util.UUID.randomUUID()); // Each swipe is a different person, so no cooldown applies.
        AccessControl.READER.onUseWithItem(new ItemStack(AccessControl.CARDS.get(level - 1)),
                context.getWorld().getBlockState(pos), context.getWorld(), pos, player, Hand.MAIN_HAND,
                new BlockHitResult(pos.toCenterPos(), Direction.NORTH, pos, false));
    }
    private void check(TestContext context, boolean condition, String message) {
        context.assertTrue(condition, Text.literal(message));
    }

    @GameTest public void allCardClearances(TestContext context) {
        for (int required = 1; required <= 4; required++) {
            for (int card = 1; card <= 4; card++) {
                BlockPos pos = reader(context, required);
                swipe(context, pos, card);
                BlockState state = context.getWorld().getBlockState(pos);
                boolean expected = card >= required;
                check(context, state.get(ReaderBlock.POWERED) == expected, "Incorrect power for card " + card + "/reader " + required);
                check(context, state.get(ReaderBlock.STATUS) == (expected ? 1 : 2), "Incorrect visual feedback");
                check(context, state.getWeakRedstonePower(context.getWorld(), pos, Direction.NORTH) == (expected ? 15 : 0), "Incorrect redstone output");
            }
        }
        context.complete();
    }

    @GameTest public void emptyHandIsDenied(TestContext context) {
        BlockPos pos = reader(context, 1);
        AccessControl.READER.onUse(context.getWorld().getBlockState(pos), context.getWorld(), pos,
                context.createMockPlayer(GameMode.SURVIVAL), new BlockHitResult(pos.toCenterPos(), Direction.NORTH, pos, false));
        BlockState state = context.getWorld().getBlockState(pos);
        check(context, state.get(ReaderBlock.STATUS) == 2, "Empty hand got no denial feedback");
        check(context, !state.get(ReaderBlock.POWERED), "Empty hand powered the reader");
        context.complete();
    }

    @GameTest(maxTicks = 60) public void spammingOneReaderIsThrottled(TestContext context) {
        BlockPos pos = reader(context, 1);
        var world = context.getWorld();
        var player = context.createMockPlayer(GameMode.SURVIVAL);
        player.setUuid(java.util.UUID.randomUUID());
        Runnable use = () -> AccessControl.READER.onUseWithItem(new ItemStack(AccessControl.CARDS.getFirst()), world.getBlockState(pos),
                world, pos, player, Hand.MAIN_HAND, new BlockHitResult(pos.toCenterPos(), Direction.NORTH, pos, false));
        use.run();
        for (int tick = 1; tick <= 38; tick++) context.runAtTick(tick, use);
        context.runAtTick(25, () -> check(context, !world.getBlockState(pos).get(ReaderBlock.POWERED), "Spamming held the door open"));
        context.runAtTick(39, () -> check(context, !world.getBlockState(pos).get(ReaderBlock.POWERED), "Cooldown ended early"));
        context.runAtTick(43, () -> {
            use.run();
            check(context, world.getBlockState(pos).get(ReaderBlock.POWERED), "Cooldown never ended");
            context.complete();
        });
    }
    @GameTest public void readerVoiceIsConfiguredAndSaved(TestContext context) {
        BlockPos pos = reader(context, 1);
        var world = context.getWorld();
        var entity = (ReaderBlockEntity) world.getBlockEntity(pos);
        check(context, entity.voice() == VoiceLine.WELCOME, "Unexpected default voice");
        var player = context.createMockCreativeServerPlayerInWorld();
        player.changeGameMode(GameMode.CREATIVE);
        player.setPosition(pos.toCenterPos());
        var profile = new net.minecraft.server.PlayerConfigEntry(player.getGameProfile());
        var dimension = world.getRegistryKey().getValue();
        world.getServer().getPlayerManager().addToOperators(profile, java.util.Optional.of(1), java.util.Optional.of(false));
        try {
            for (VoiceLine line : VoiceLine.values()) {
                ReaderNetworking.configure(player, new ReaderNetworking.SetLevel(pos, dimension, 2, line.ordinal()));
                check(context, entity.voice() == line, "Voice not saved: " + line);
                var registries = world.getRegistryManager();
                var copy = new ReaderBlockEntity(pos, world.getBlockState(pos));
                copy.read(net.minecraft.storage.NbtReadView.create(net.minecraft.util.ErrorReporter.EMPTY, registries, entity.createNbt(registries)));
                check(context, copy.voice() == line, "Voice lost during save/load: " + line);
            }
            for (int invalid : new int[]{-1, 3}) ReaderNetworking.configure(player, new ReaderNetworking.SetLevel(pos, dimension, 4, invalid));
            check(context, world.getBlockState(pos).get(ReaderBlock.REQUIRED_LEVEL) == 2, "Invalid voice partially changed the reader");
        } finally { world.getServer().getPlayerManager().removeFromOperators(profile); }
        context.complete();
    }
    @GameTest public void gateDeniesEmptyHandButAllowsBuilding(TestContext context) {
        BlockPos center = gate(context);
        var world = context.getWorld();
        var player = context.createMockPlayer(GameMode.SURVIVAL);
        var hit = new BlockHitResult(center.toCenterPos(), Direction.NORTH, center, false);
        var state = world.getBlockState(center);
        check(context, AccessControl.SUBWAY_GATE.onUseWithItem(new ItemStack(Blocks.STONE), state, world, center, player, Hand.MAIN_HAND, hit)
                == net.minecraft.util.ActionResult.PASS, "Blocks can no longer be placed against a gate");
        check(context, AccessControl.SUBWAY_GATE.onUseWithItem(ItemStack.EMPTY, state, world, center, player, Hand.MAIN_HAND, hit)
                == net.minecraft.util.ActionResult.SUCCESS, "Empty hand got no reaction");
        checkGate(context, center, false);
        player.setStackInHand(Hand.OFF_HAND, new ItemStack(AccessControl.CARDS.getFirst()));
        check(context, AccessControl.SUBWAY_GATE.onUseWithItem(ItemStack.EMPTY, state, world, center, player, Hand.MAIN_HAND, hit)
                == net.minecraft.util.ActionResult.PASS, "Off-hand card never gets its turn");
        context.complete();
    }
    @GameTest public void masterCardOpensReaderAndGate(TestContext context) {
        BlockPos pos = reader(context, 4);
        var world = context.getWorld();
        var player = context.createMockPlayer(GameMode.SURVIVAL);
        AccessControl.READER.onUseWithItem(new ItemStack(AccessControl.MASTER_CARD), world.getBlockState(pos), world, pos, player,
                Hand.MAIN_HAND, new BlockHitResult(pos.toCenterPos(), Direction.NORTH, pos, false));
        check(context, world.getBlockState(pos).get(ReaderBlock.POWERED), "Master card rejected by reader");
        world.setBlockState(pos, Blocks.AIR.getDefaultState());
        BlockPos center = gate(context);
        AccessControl.SUBWAY_GATE.configure(world, center, 4);
        AccessControl.SUBWAY_GATE.onUseWithItem(new ItemStack(AccessControl.MASTER_CARD), world.getBlockState(center), world, center, player,
                Hand.MAIN_HAND, new BlockHitResult(center.toCenterPos(), Direction.NORTH, center, false));
        checkGate(context, center, true);
        context.complete();
    }

    @GameTest(maxTicks = 60) public void renewedPulseSurvivesOldTimer(TestContext context) {
        BlockPos pos = reader(context, 3);
        swipe(context, pos, 4);
        context.runAtTick(5, () -> {
            swipe(context, pos, 1);
            check(context, context.getWorld().getBlockState(pos).get(ReaderBlock.POWERED), "Denied swipe interrupted authorized pulse");
        });
        context.runAtTick(19, () -> swipe(context, pos, 3));
        context.runAtTick(22, () -> check(context, context.getWorld().getBlockState(pos).get(ReaderBlock.POWERED), "Old timer truncated renewed pulse"));
        context.runAtTick(42, () -> {
            BlockState state = context.getWorld().getBlockState(pos);
            check(context, !state.get(ReaderBlock.POWERED), "Pulse did not switch off");
            check(context, state.get(ReaderBlock.STATUS) == 0, "Reader did not return to idle");
            context.complete();
        });
    }

    @GameTest public void configurationPreservesPulse(TestContext context) {
        BlockPos pos = reader(context, 1);
        swipe(context, pos, 1);
        var world = context.getWorld();
        world.setBlockState(pos, world.getBlockState(pos).with(ReaderBlock.REQUIRED_LEVEL, 4));
        check(context, world.getBlockState(pos).get(ReaderBlock.POWERED), "Config change interrupted pulse");
        check(context, world.getBlockState(pos).get(ReaderBlock.REQUIRED_LEVEL) == 4, "Config was not stored");
        context.complete();
    }

    @GameTest public void nonOperatorCannotForgeConfiguration(TestContext context) {
        BlockPos pos = reader(context, 4);
        var player = context.createMockCreativeServerPlayerInWorld();
        check(context, !player.hasPermissionLevel(1), "Mock player unexpectedly has OP");
        ReaderNetworking.configure(player, new ReaderNetworking.SetLevel(pos,
                context.getWorld().getRegistryKey().getValue(), 1, 0));
        check(context, context.getWorld().getBlockState(pos).get(ReaderBlock.REQUIRED_LEVEL) == 4,
                "Non-operator packet lowered clearance");
        context.complete();
    }

    @GameTest(maxTicks = 30) public void allDoorsRequireRedstoneAndSyncHalves(TestContext context) {
        MetalDoorBlock[] doors = {AccessControl.IRON_DOOR, AccessControl.IRON_WINDOW_DOOR,
                AccessControl.TECH_DOOR, AccessControl.TECH_WINDOW_DOOR,
                AccessControl.GLASS_DOOR, AccessControl.INDUSTRIAL_DOOR};
        var world = context.getWorld();
        BlockPos[] positions = new BlockPos[doors.length];
        for (int i = 0; i < doors.length; i++) {
            BlockPos pos = positions[i] = context.getAbsolutePos(new BlockPos(1 + i % 2 * 4, 2, 1 + i / 2 * 2));
            world.setBlockState(pos.down(), Blocks.IRON_BLOCK.getDefaultState());
            world.setBlockState(pos, doors[i].getDefaultState().with(DoorBlock.HALF, DoubleBlockHalf.LOWER));
            world.setBlockState(pos.up(), doors[i].getDefaultState().with(DoorBlock.HALF, DoubleBlockHalf.UPPER));
            doors[i].onUse(world.getBlockState(pos), world, pos, context.createMockPlayer(GameMode.SURVIVAL),
                    new BlockHitResult(pos.toCenterPos(), Direction.NORTH, pos, false));
            check(context, !world.getBlockState(pos).get(DoorBlock.OPEN), "Door opened by hand");
            world.setBlockState(pos.east(), Blocks.REDSTONE_BLOCK.getDefaultState());
        }
        context.runAtTick(3, () -> {
            for (BlockPos pos : positions) {
                check(context, world.getBlockState(pos).get(DoorBlock.OPEN), "Powered lower door stayed closed");
                check(context, world.getBlockState(pos.up()).get(DoorBlock.OPEN), "Upper half did not follow lower");
                world.setBlockState(pos.east(), Blocks.AIR.getDefaultState());
            }
        });
        context.runAtTick(6, () -> {
            for (BlockPos pos : positions) {
                check(context, !world.getBlockState(pos).get(DoorBlock.OPEN), "Door did not close after power loss");
                check(context, !world.getBlockState(pos.up()).get(DoorBlock.OPEN), "Upper door stayed open");
            }
            context.complete();
        });
    }

    private BlockPos gate(TestContext context) {
        var world = context.getWorld();
        BlockPos center = context.getAbsolutePos(new BlockPos(3, 2, 3));
        for (int x = -1; x <= 1; x++) world.setBlockState(center.add(x, -1, 0), Blocks.IRON_BLOCK.getDefaultState());
        BlockState state = AccessControl.SUBWAY_GATE.getDefaultState();
        world.setBlockState(center, state);
        AccessControl.SUBWAY_GATE.onPlaced(world, center, state, null, new ItemStack(AccessControl.SUBWAY_GATE));
        return center;
    }
    private void checkGate(TestContext context, BlockPos center, boolean open) {
        var world = context.getWorld();
        for (int x = -1; x <= 1; x++) for (int y = 0; y < 2; y++) {
            BlockState state = world.getBlockState(center.add(x, y, 0));
            check(context, state.isOf(AccessControl.SUBWAY_GATE), "Incomplete gate structure");
            check(context, state.get(DoorBlock.OPEN) == open, "Gate parts disagree about open state");
        }
    }
    @GameTest(maxTicks = 30) public void subwayGateRespondsToPowerOnEitherCabinet(TestContext context) {
        BlockPos center = gate(context);
        checkGate(context, center, false);
        context.getWorld().setBlockState(center.east().up().south(), Blocks.REDSTONE_BLOCK.getDefaultState());
        context.runAtTick(3, () -> {
            checkGate(context, center, true);
            check(context, context.getWorld().getBlockState(center).getCollisionShape(context.getWorld(), center).isEmpty(), "Open gate still blocks passage");
            context.getWorld().setBlockState(center.east().up().south(), Blocks.AIR.getDefaultState());
        });
        context.runAtTick(6, () -> { checkGate(context, center, false); context.complete(); });
    }
    @GameTest(maxTicks = 50) public void subwayGateCardsAndConfiguration(TestContext context) {
        BlockPos center = gate(context);
        var world = context.getWorld();
        AccessControl.SUBWAY_GATE.configure(world, center, 4);
        var player = context.createMockPlayer(GameMode.SURVIVAL);
        BlockPos post = center.west();
        var hit = new BlockHitResult(post.toCenterPos(), Direction.NORTH, post, false);
        AccessControl.SUBWAY_GATE.onUseWithItem(new ItemStack(AccessControl.CARDS.getFirst()), world.getBlockState(post), world, post, player, Hand.MAIN_HAND, hit);
        checkGate(context, center, false);
        // Same player, other cabinet: still cooling down.
        BlockPos other = center.east();
        AccessControl.SUBWAY_GATE.onUseWithItem(new ItemStack(AccessControl.CARDS.getLast()), world.getBlockState(other), world, other, player, Hand.MAIN_HAND, hit);
        checkGate(context, center, false);
        player.setUuid(java.util.UUID.randomUUID());
        AccessControl.SUBWAY_GATE.onUseWithItem(new ItemStack(AccessControl.CARDS.getLast()), world.getBlockState(post), world, post, player, Hand.MAIN_HAND, hit);
        checkGate(context, center, true);
        for (int x = -1; x <= 1; x++) for (int y = 0; y < 2; y++)
            check(context, world.getBlockState(center.add(x, y, 0)).get(ReaderBlock.REQUIRED_LEVEL) == 4, "Gate clearance did not sync");
        context.runAtTick(23, () -> { checkGate(context, center, false); context.complete(); });
    }
    @GameTest public void destroyingGateCabinetRemovesEntireLane(TestContext context) {
        BlockPos center = gate(context);
        context.getWorld().breakBlock(center.west(), true);
        for (int x = -1; x <= 1; x++) for (int y = 0; y < 2; y++)
            check(context, !context.getWorld().getBlockState(center.add(x, y, 0)).isOf(AccessControl.SUBWAY_GATE), "Orphan gate part after break");
        int dropped = context.getWorld().getEntitiesByClass(ItemEntity.class, new Box(center).expand(4),
                entity -> entity.getStack().isOf(AccessControl.SUBWAY_GATE.asItem())).stream().mapToInt(entity -> entity.getStack().getCount()).sum();
        check(context, dropped == 1, "Breaking a cabinet must drop exactly one gate, got " + dropped);
        context.complete();
    }
    @GameTest public void gateItemPlacesCompleteStructure(TestContext context) {
        for (int x = 2; x <= 4; x++) context.setBlockState(x, 1, 3, Blocks.IRON_BLOCK);
        context.useStackOnBlock(context.createMockPlayer(GameMode.SURVIVAL), new ItemStack(AccessControl.SUBWAY_GATE),
                new BlockPos(3, 1, 3), Direction.UP);
        checkGate(context, context.getAbsolutePos(new BlockPos(3, 2, 3)), false);
        context.complete();
    }
    @GameTest public void gatePlacementDoesNotOverwriteSideObstruction(TestContext context) {
        for (int x = 2; x <= 4; x++) context.setBlockState(x, 1, 3, Blocks.IRON_BLOCK);
        context.setBlockState(2, 3, 3, Blocks.DIAMOND_BLOCK);
        context.useStackOnBlock(context.createMockPlayer(GameMode.SURVIVAL), new ItemStack(AccessControl.SUBWAY_GATE),
                new BlockPos(3, 1, 3), Direction.UP);
        check(context, context.getWorld().getBlockState(context.getAbsolutePos(new BlockPos(3, 2, 3))).isAir(), "Partially placed a blocked gate");
        check(context, context.getWorld().getBlockState(context.getAbsolutePos(new BlockPos(2, 3, 3))).isOf(Blocks.DIAMOND_BLOCK), "Overwrote side obstruction");
        context.complete();
    }

    @GameTest public void adjacentGatesCloseBypassAndRemainIndependent(TestContext context) {
        var world = context.getWorld();
        for (Direction facing : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
            for (boolean reversed : new boolean[]{false, true}) {
                BlockPos a = context.getAbsolutePos(switch (facing) {
                    case SOUTH -> new BlockPos(5, 2, 2);
                    case WEST -> new BlockPos(2, 2, 5);
                    default -> new BlockPos(2, 2, 2);
                });
                Direction right = facing.rotateYClockwise();
                BlockPos b = a.offset(right, 3);
                BlockPos cabinet = a.offset(right);
                var gap = cabinet.toCenterPos().add(right.getOffsetX() * .5, 0, right.getOffsetZ() * .5);
                Box player = new Box(gap.x - .3, a.getY(), gap.z - .3, gap.x + .3, a.getY() + 1.8, gap.z + .3);
                placeGate(context, a, facing);
                check(context, world.isSpaceEmpty(null, player), "Standalone cabinet unexpectedly fills outside space");
                placeGate(context, b, reversed ? facing.getOpposite() : facing);
                check(context, SubwayGateBlock.connectsOutward(world.getBlockState(cabinet), world, cabinet), "Cabinets did not connect");
                check(context, !world.isSpaceEmpty(null, player), "Player can bypass adjacent gates: " + facing + "/" + reversed);
                world.setBlockState(a.offset(facing), Blocks.REDSTONE_BLOCK.getDefaultState());
                check(context, world.getBlockState(a).get(DoorBlock.OPEN), "Powered lane failed to open");
                check(context, !world.getBlockState(b).get(DoorBlock.OPEN), "Connection opened the neighboring lane");
                check(context, !world.isSpaceEmpty(null, player), "Opening a lane removed the bypass barrier");
                world.setBlockState(a.offset(facing), Blocks.AIR.getDefaultState());
                world.breakBlock(b, false);
                check(context, world.getBlockState(a).isOf(AccessControl.SUBWAY_GATE), "Removing a lane destroyed its neighbor");
                check(context, !SubwayGateBlock.connectsOutward(world.getBlockState(cabinet), world, cabinet), "Connector remained after removal");
                check(context, world.isSpaceEmpty(null, player), "Stale invisible collision after removal");
                world.breakBlock(a, false);
            }
        }
        context.complete();
    }
    private void placeGate(TestContext context, BlockPos center, Direction facing) {
        var world = context.getWorld();
        for (int i = -1; i <= 1; i++) world.setBlockState(center.offset(facing.rotateYClockwise(), i).down(), Blocks.IRON_BLOCK.getDefaultState());
        var state = AccessControl.SUBWAY_GATE.getDefaultState().with(DoorBlock.FACING, facing);
        world.setBlockState(center, state);
        AccessControl.SUBWAY_GATE.onPlaced(world, center, state, null, new ItemStack(AccessControl.SUBWAY_GATE));
    }
}
