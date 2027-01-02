package dev.kirisame.accesscontrol;

import com.mojang.serialization.MapCodec;
import net.minecraft.block.*;
import net.minecraft.block.entity.*;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

public class SlidingDoorBlock extends MetalDoorBlock implements BlockEntityProvider {
    public static final MapCodec<SlidingDoorBlock> CODEC = createCodec(SlidingDoorBlock::new);
    public SlidingDoorBlock(Settings settings) { super(settings); }
    @Override public MapCodec<? extends SlidingDoorBlock> getCodec() { return CODEC; }
    @Override public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
        return new SlidingDoorBlockEntity(pos, state);
    }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(World world, BlockState state, BlockEntityType<T> type) {
        if (!world.isClient() || type != AccessControl.SLIDING_ENTITY) return null;
        return (w, p, s, entity) -> ((SlidingDoorBlockEntity) entity).clientTick(s);
    }
    @Override protected BlockRenderType getRenderType(BlockState state) { return BlockRenderType.INVISIBLE; }

    @Override protected VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        // Never inherit the iron door's 90-degree rotated open outline.
        return super.getOutlineShape(state.with(OPEN, false), world, pos, context);
    }
    @Override protected VoxelShape getCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return state.get(OPEN) ? VoxelShapes.empty() : getOutlineShape(state, world, pos, context);
    }

    @Override protected void playMoveSound(World world, BlockPos pos, boolean open) {
        world.playSound(null, pos, open ? AccessControl.PNEUMATIC_OPEN : AccessControl.PNEUMATIC_CLOSE, SoundCategory.BLOCKS, 0.7f, 1);
    }
}
