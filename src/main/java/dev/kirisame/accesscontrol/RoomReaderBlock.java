package dev.kirisame.accesscontrol;

import com.mojang.serialization.MapCodec;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

/** Compact hotel-style reader: a room number instead of a clearance level. */
public final class RoomReaderBlock extends ReaderBlock {
    public static final MapCodec<RoomReaderBlock> CODEC = createCodec(RoomReaderBlock::new);
    public RoomReaderBlock(Settings settings) { super(settings); }
    @Override public MapCodec<RoomReaderBlock> getCodec() { return CODEC; }
    @Override public BlockEntity createBlockEntity(BlockPos pos, BlockState state) { return new RoomReaderBlockEntity(pos, state); }
    @Override protected VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return switch (state.get(FACING)) {
            case NORTH -> Block.createCuboidShape(5.5, 4.5, 14.5, 10.5, 11.5, 16);
            case SOUTH -> Block.createCuboidShape(5.5, 4.5, 0, 10.5, 11.5, 1.5);
            case EAST -> Block.createCuboidShape(0, 4.5, 5.5, 1.5, 11.5, 10.5);
            case WEST -> Block.createCuboidShape(14.5, 4.5, 5.5, 16, 11.5, 10.5);
            default -> throw new IllegalStateException("Non-horizontal facing");
        };
    }
    @Override protected ActionResult onUseWithItem(ItemStack stack, BlockState state, World world, BlockPos pos,
            PlayerEntity player, Hand hand, BlockHitResult hit) { return tap(state, world, pos, player); }
    @Override protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
        return tap(state, world, pos, player);
    }
    private ActionResult tap(BlockState state, World world, BlockPos pos, PlayerEntity player) {
        if (player.isSpectator()) return ActionResult.PASS;
        if (world.isClient()) return ActionResult.SUCCESS;
        if (!(world.getBlockEntity(pos) instanceof RoomReaderBlockEntity reader)) return ActionResult.FAIL;
        // Either hand counts, so a card in the off hand works whatever the main hand holds.
        ItemStack main = player.getMainHandStack(), off = player.getOffHandStack();
        boolean master = main.isOf(AccessControl.MASTER_CARD) || off.isOf(AccessControl.MASTER_CARD);
        boolean allowed = master || RoomCardItem.opens(main, reader.room()) || RoomCardItem.opens(off, reader.room());
        return feedback(allowed, state, world, pos, player, Text.translatable("message.accesscontrol."
                + (master ? "master_granted" : allowed ? "room_granted" : reader.room().isEmpty() ? "room_unset" : "room_denied")));
    }
}
