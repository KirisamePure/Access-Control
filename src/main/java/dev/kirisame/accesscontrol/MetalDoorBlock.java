package dev.kirisame.accesscontrol;

import com.mojang.serialization.MapCodec;
import net.minecraft.block.Block;
import net.minecraft.block.BlockSetType;
import net.minecraft.block.BlockState;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.enums.DoorHinge;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;
import net.minecraft.world.block.WireOrientation;
import net.minecraft.world.event.GameEvent;

/** Iron semantics preserve two-block placement, support, hinges, loot and redstone. */
public class MetalDoorBlock extends DoorBlock {
    public static final MapCodec<MetalDoorBlock> CODEC = createCodec(MetalDoorBlock::new);
    public MetalDoorBlock(Settings settings) { this(BlockSetType.IRON, settings); }
    protected MetalDoorBlock(BlockSetType type, Settings settings) { super(type, settings); }
    @Override public MapCodec<? extends DoorBlock> getCodec() { return CODEC; }
    @Override protected ActionResult onUse(BlockState state, World world, BlockPos pos,
            PlayerEntity player, BlockHitResult hit) { return ActionResult.PASS; }
    @Override protected ActionResult onUseWithItem(ItemStack stack, BlockState state, World world,
            BlockPos pos, PlayerEntity player, Hand hand, BlockHitResult hit) { return ActionResult.PASS; }

    /** Side-by-side leaves form one double door: power on either opens both, and both close together. */
    @Override protected void neighborUpdate(BlockState state, World world, BlockPos pos, Block source,
            WireOrientation orientation, boolean notify) {
        if (world.isClient()) return;
        BlockPos partner = partner(world, pos, state);
        boolean powered = receivesPower(world, pos, state)
                || partner != null && receivesPower(world, partner, world.getBlockState(partner));
        boolean sounded = setPowered(world, pos, state, powered, true);
        if (partner != null) {
            BlockState other = world.getBlockState(partner);
            // Two identical leaves moving together make one sound.
            setPowered(world, partner, other, powered, !sounded || !other.isOf(state.getBlock()));
        }
    }
    private static boolean receivesPower(World world, BlockPos pos, BlockState state) {
        return world.isReceivingRedstonePower(pos)
                || world.isReceivingRedstonePower(state.get(HALF) == DoubleBlockHalf.LOWER ? pos.up() : pos.down());
    }
    /** The other half of the door follows through DoorBlock's shape update. Returns whether the door moved. */
    private static boolean setPowered(World world, BlockPos pos, BlockState state, boolean powered, boolean sound) {
        if (powered == state.get(POWERED) && powered == state.get(OPEN)) return false;
        world.setBlockState(pos, state.with(POWERED, powered).with(OPEN, powered), Block.NOTIFY_LISTENERS);
        if (powered == state.get(OPEN)) return false;
        BlockPos lower = state.get(HALF) == DoubleBlockHalf.LOWER ? pos : pos.down();
        if (sound) ((MetalDoorBlock) state.getBlock()).playMoveSound(world, lower, powered);
        world.emitGameEvent(null, powered ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, lower);
        return true;
    }
    protected void playMoveSound(World world, BlockPos pos, boolean open) {
        world.playSound(null, pos, open ? getBlockSetType().doorOpen() : getBlockSetType().doorClose(),
                SoundCategory.BLOCKS, 1, world.getRandom().nextFloat() * .1f + .9f);
    }

    /** The adjacent leaf of the same double door, or null. Always mutual, never more than two leaves. */
    public static BlockPos partner(BlockView world, BlockPos pos, BlockState state) {
        BlockPos mirrored = mirrored(world, pos, state);
        if (mirrored != null) return mirrored;
        // Leaves placed with the same hinge side still count, unless one already has a proper partner.
        BlockPos loose = loose(world, pos, state);
        return loose != null && pos.equals(loose(world, loose, world.getBlockState(loose))) ? loose : null;
    }
    private static BlockPos mirrored(BlockView world, BlockPos pos, BlockState state) {
        Direction right = state.get(FACING).rotateYClockwise();
        BlockPos target = pos.offset(state.get(HINGE) == DoorHinge.LEFT ? right : right.getOpposite());
        BlockState other = world.getBlockState(target);
        return inLine(state, other) && other.get(HINGE) != state.get(HINGE) ? target : null;
    }
    private static BlockPos loose(BlockView world, BlockPos pos, BlockState state) {
        Direction right = state.get(FACING).rotateYClockwise();
        for (Direction side : new Direction[]{right, right.getOpposite()}) {
            BlockPos target = pos.offset(side);
            BlockState other = world.getBlockState(target);
            if (inLine(state, other) && mirrored(world, target, other) == null) return target;
        }
        return null;
    }
    private static boolean inLine(BlockState state, BlockState other) {
        return other.getBlock() instanceof MetalDoorBlock && !(other.getBlock() instanceof SubwayGateBlock)
                && other.get(FACING) == state.get(FACING) && other.get(HALF) == state.get(HALF);
    }
}
