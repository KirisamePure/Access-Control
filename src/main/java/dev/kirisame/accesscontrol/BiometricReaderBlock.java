package dev.kirisame.accesscontrol;

import com.mojang.serialization.MapCodec;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.IntProperty;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

public final class BiometricReaderBlock extends ReaderBlock {
    public static final MapCodec<BiometricReaderBlock> CODEC = createCodec(BiometricReaderBlock::new);
    /** Card level needed on top of a whitelisted identity; 0 asks for no card. */
    public static final IntProperty CLEARANCE = IntProperty.of("clearance", 0, 4);
    public BiometricReaderBlock(Settings settings) {
        super(settings);
        setDefaultState(getDefaultState().with(CLEARANCE, 0));
    }
    @Override public MapCodec<BiometricReaderBlock> getCodec() { return CODEC; }
    @Override public BlockEntity createBlockEntity(BlockPos pos, BlockState state) { return new BiometricReaderBlockEntity(pos, state); }
    @Override protected ActionResult onUseWithItem(ItemStack stack, BlockState state, World world, BlockPos pos,
            PlayerEntity player, Hand hand, BlockHitResult hit) { return scan(state, world, pos, player); }
    @Override protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
        return scan(state, world, pos, player);
    }
    @Override protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        super.appendProperties(builder);
        builder.add(CLEARANCE);
    }
    private ActionResult scan(BlockState state, World world, BlockPos pos, PlayerEntity player) {
        if (player.isSpectator()) return ActionResult.PASS;
        if (world.isClient()) return ActionResult.SUCCESS;
        int clearance = state.get(CLEARANCE);
        // With a clearance set the player must hold a card, so only plain scanners need empty hands.
        boolean master = holdsMaster(player);
        if (!master && clearance == 0 && (!player.getMainHandStack().isEmpty() || !player.getOffHandStack().isEmpty())) {
            player.sendMessage(Text.translatable("message.accesscontrol.empty_hands").formatted(Formatting.GRAY), true);
            return ActionResult.SUCCESS;
        }
        if (!(world.getBlockEntity(pos) instanceof BiometricReaderBlockEntity reader)) return ActionResult.FAIL;
        Verdict verdict = judge(reader, clearance, player);
        return feedback(verdict == Verdict.GRANTED, state, world, pos, player, switch (verdict) {
            case GRANTED -> Text.translatable(master ? "message.accesscontrol.master_granted" : "message.accesscontrol.bio_granted");
            case UNKNOWN_IDENTITY -> Text.translatable("message.accesscontrol.bio_denied");
            case NEEDS_CLEARANCE -> Text.translatable("message.accesscontrol.bio_clearance", clearance);
        });
    }
    enum Verdict { GRANTED, UNKNOWN_IDENTITY, NEEDS_CLEARANCE }
    static Verdict judge(BiometricReaderBlockEntity reader, int clearance, PlayerEntity player) {
        if (holdsMaster(player)) return Verdict.GRANTED;
        // Compare the registry item only. Names, lore and all other stack data are irrelevant.
        // A mask fakes the identity; it never replaces the access card.
        boolean identity = reader.allows(player) || reader.maskBypass()
                && player.getEquippedStack(EquipmentSlot.HEAD).isOf(AccessControl.SILICONE_MASK);
        if (!identity) return Verdict.UNKNOWN_IDENTITY;
        if (clearance == 0 || holdsCard(player.getMainHandStack(), clearance) || holdsCard(player.getOffHandStack(), clearance))
            return Verdict.GRANTED;
        return Verdict.NEEDS_CLEARANCE;
    }
    private static boolean holdsCard(ItemStack stack, int clearance) {
        return stack.getItem() instanceof AccessCardItem card && card.grants(clearance);
    }
    private static boolean holdsMaster(PlayerEntity player) {
        return player.getMainHandStack().isOf(AccessControl.MASTER_CARD) || player.getOffHandStack().isOf(AccessControl.MASTER_CARD);
    }
}
