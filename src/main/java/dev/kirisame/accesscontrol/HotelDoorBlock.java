package dev.kirisame.accesscontrol;

import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.object.builder.v1.block.type.BlockSetTypeBuilder;
import net.minecraft.block.BlockSetType;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.sound.SoundEvents;

/** Swings like an iron door and needs redstone, but sounds like solid timber. */
public final class HotelDoorBlock extends MetalDoorBlock {
    private static final BlockSetType TYPE = BlockSetTypeBuilder.copyOf(BlockSetType.IRON).soundGroup(BlockSoundGroup.WOOD)
            .doorOpenSound(SoundEvents.BLOCK_WOODEN_DOOR_OPEN).doorCloseSound(SoundEvents.BLOCK_WOODEN_DOOR_CLOSE)
            .register(AccessControl.id("hotel"));
    public static final MapCodec<HotelDoorBlock> CODEC = createCodec(HotelDoorBlock::new);
    public HotelDoorBlock(Settings settings) { super(TYPE, settings); }
    @Override public MapCodec<HotelDoorBlock> getCodec() { return CODEC; }
}
