package dev.kirisame.accesscontrol;

import java.util.List;
import net.fabricmc.api.ModInitializer;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.TallBlockItem;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.component.ComponentType;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.EquippableComponent;
import net.minecraft.item.equipment.EquipmentAssetKeys;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.Rarity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

public final class AccessControl implements ModInitializer {
    public static final String MOD_ID = "accesscontrol";
    public static Identifier id(String path) { return Identifier.of(MOD_ID, path); }

    private static AbstractBlock.Settings settings(String name) {
        return AbstractBlock.Settings.copy(Blocks.IRON_BLOCK)
                .registryKey(RegistryKey.of(RegistryKeys.BLOCK, id(name)))
                .strength(5, 6).nonOpaque().sounds(BlockSoundGroup.METAL);
    }

    public static final ReaderBlock READER = registerBlock("card_reader", new ReaderBlock(
            settings("card_reader").strength(3).luminance(state -> state.get(ReaderBlock.STATUS) == 0 ? 0 : 10)));
    public static final BiometricReaderBlock BIOMETRIC_READER = registerBlock("biometric_reader", new BiometricReaderBlock(
            settings("biometric_reader").strength(3).luminance(state -> state.get(ReaderBlock.STATUS) == 0 ? 0 : 10)));
    public static final MetalDoorBlock IRON_DOOR = registerBlock("sealed_iron_door", new MetalDoorBlock(settings("sealed_iron_door")));
    public static final MetalDoorBlock IRON_WINDOW_DOOR = registerBlock("windowed_iron_door", new MetalDoorBlock(settings("windowed_iron_door")));
    public static final SlidingDoorBlock TECH_DOOR = registerBlock("sliding_tech_door", new SlidingDoorBlock(settings("sliding_tech_door")));
    public static final SlidingDoorBlock TECH_WINDOW_DOOR = registerBlock("windowed_sliding_tech_door", new SlidingDoorBlock(settings("windowed_sliding_tech_door")));
    public static final SlidingDoorBlock GLASS_DOOR = registerBlock("glass_sliding_tech_door", new SlidingDoorBlock(settings("glass_sliding_tech_door")));
    public static final SlidingDoorBlock INDUSTRIAL_DOOR = registerBlock("industrial_sliding_door", new SlidingDoorBlock(settings("industrial_sliding_door")));
    public static final SubwayGateBlock SUBWAY_GATE = registerBlock("subway_gate", new SubwayGateBlock(settings("subway_gate").dynamicBounds()));
    public static final RoomReaderBlock ROOM_READER = registerBlock("room_reader", new RoomReaderBlock(
            settings("room_reader").strength(3).luminance(state -> state.get(ReaderBlock.STATUS) == 0 ? 0 : 10)));
    public static final HotelDoorBlock IVORY_DOOR = registerBlock("ivory_hotel_door",
            new HotelDoorBlock(settings("ivory_hotel_door").sounds(BlockSoundGroup.WOOD)));
    public static final HotelDoorBlock WALNUT_DOOR = registerBlock("walnut_hotel_door",
            new HotelDoorBlock(settings("walnut_hotel_door").sounds(BlockSoundGroup.WOOD)));
    // Render-only states: no item, recipe or world placement. A visible model lets the BER
    // submit the moving panel without recursively drawing an invisible door block.
    public static final DoorPanelBlock TECH_PANEL = registerBlock("tech_panel", new DoorPanelBlock(settings("tech_panel")));
    public static final DoorPanelBlock TECH_WINDOW_PANEL = registerBlock("tech_window_panel", new DoorPanelBlock(settings("tech_window_panel")));
    public static final DoorPanelBlock GLASS_PANEL = registerBlock("glass_tech_panel", new DoorPanelBlock(settings("glass_tech_panel")));
    public static final DoorPanelBlock GLASS_PANEL_RIGHT = registerBlock("glass_tech_panel_right", new DoorPanelBlock(settings("glass_tech_panel_right")));
    public static final DoorPanelBlock INDUSTRIAL_PANEL = registerBlock("industrial_panel", new DoorPanelBlock(settings("industrial_panel")));
    public static final DoorPanelBlock GATE_LEFT_POST = registerBlock("gate_left_post", new DoorPanelBlock(settings("gate_left_post")));
    public static final DoorPanelBlock GATE_RIGHT_POST = registerBlock("gate_right_post", new DoorPanelBlock(settings("gate_right_post")));
    public static final DoorPanelBlock GATE_LEFT_LINK = registerBlock("gate_left_link", new DoorPanelBlock(settings("gate_left_link")));
    public static final DoorPanelBlock GATE_RIGHT_LINK = registerBlock("gate_right_link", new DoorPanelBlock(settings("gate_right_link")));
    public static final DoorPanelBlock GATE_LEFT_WING = registerBlock("gate_left_wing", new DoorPanelBlock(settings("gate_left_wing")));
    public static final DoorPanelBlock GATE_RIGHT_WING = registerBlock("gate_right_wing", new DoorPanelBlock(settings("gate_right_wing")));

    public static final List<AccessCardItem> CARDS = List.of(card(1), card(2), card(3), card(4));
    public static final AccessCardItem MASTER_CARD = Registry.register(Registries.ITEM, id("access_card_master"),
            new AccessCardItem(4, true, itemSettings("access_card_master").rarity(Rarity.EPIC)));
    /** Room number of a bound room card; absent on blank ones. */
    public static final ComponentType<String> ROOM = Registry.register(Registries.DATA_COMPONENT_TYPE, id("room"),
            ComponentType.<String>builder().codec(Codec.STRING.validate(room -> RoomCardItem.validRoom(room) ? DataResult.success(room)
                            : DataResult.error(() -> "Room must be 1-5 digits: " + room)))
                    .packetCodec(PacketCodecs.string(RoomCardItem.MAX_DIGITS)).build());
    public static final RoomCardItem ROOM_CARD = Registry.register(Registries.ITEM, id("room_card"), new RoomCardItem(itemSettings("room_card")));
    public static final Item SILICONE_MASK = Registry.register(Registries.ITEM, id("silicone_mask"), new Item(
            itemSettings("silicone_mask").maxCount(1).component(DataComponentTypes.EQUIPPABLE,
                    EquippableComponent.builder(EquipmentSlot.HEAD)
                            .model(RegistryKey.of(EquipmentAssetKeys.REGISTRY_KEY, id("silicone_mask")))
                            .damageOnHurt(false).build())));
    public static final BlockEntityType<SlidingDoorBlockEntity> SLIDING_ENTITY = Registry.register(
            Registries.BLOCK_ENTITY_TYPE, id("sliding_door"),
            FabricBlockEntityTypeBuilder.create(SlidingDoorBlockEntity::new, TECH_DOOR, TECH_WINDOW_DOOR,
                    GLASS_DOOR, INDUSTRIAL_DOOR, SUBWAY_GATE).build());
    public static final BlockEntityType<ReaderBlockEntity> READER_ENTITY = Registry.register(
            Registries.BLOCK_ENTITY_TYPE, id("card_reader"),
            FabricBlockEntityTypeBuilder.create(ReaderBlockEntity::new, READER).build());
    public static final BlockEntityType<BiometricReaderBlockEntity> BIOMETRIC_ENTITY = Registry.register(
            Registries.BLOCK_ENTITY_TYPE, id("biometric_reader"),
            FabricBlockEntityTypeBuilder.create(BiometricReaderBlockEntity::new, BIOMETRIC_READER).build());
    public static final BlockEntityType<RoomReaderBlockEntity> ROOM_ENTITY = Registry.register(
            Registries.BLOCK_ENTITY_TYPE, id("room_reader"),
            FabricBlockEntityTypeBuilder.create(RoomReaderBlockEntity::new, ROOM_READER).build());
    public static final SoundEvent GRANTED = sound("reader_granted");
    public static final SoundEvent DENIED = sound("reader_denied");
    public static final SoundEvent VOICE_WELCOME = sound("voice_welcome");
    public static final SoundEvent VOICE_GOODBYE = sound("voice_goodbye");
    public static final SoundEvent VOICE_ALLOWED = sound("voice_allowed");
    public static final SoundEvent VOICE_DENIED = sound("voice_denied");
    public static final SoundEvent PNEUMATIC_OPEN = sound("pneumatic_open");
    public static final SoundEvent PNEUMATIC_CLOSE = sound("pneumatic_close");

    private static <T extends Block> T registerBlock(String name, T block) {
        return Registry.register(Registries.BLOCK, id(name), block);
    }
    private static Item.Settings itemSettings(String name) {
        return new Item.Settings().registryKey(RegistryKey.of(RegistryKeys.ITEM, id(name)));
    }
    private static AccessCardItem card(int level) {
        String name = "access_card_" + level;
        return Registry.register(Registries.ITEM, id(name), new AccessCardItem(level, false, itemSettings(name)));
    }
    private static SoundEvent sound(String name) {
        return Registry.register(Registries.SOUND_EVENT, id(name), SoundEvent.of(id(name)));
    }

    /** Beep plus spoken result; the voice clips start with a short pause so the two do not overlap. */
    static void playVerdict(World world, BlockPos pos, boolean allowed, VoiceLine line) {
        world.playSound(null, pos, allowed ? GRANTED : DENIED, SoundCategory.BLOCKS, 0.65f, 1);
        world.playSound(null, pos, allowed ? line.sound() : VOICE_DENIED, SoundCategory.BLOCKS, 0.8f, 1);
    }

    @Override
    public void onInitialize() {
        List<Block> blocks = List.of(READER, BIOMETRIC_READER, ROOM_READER, IRON_DOOR, IRON_WINDOW_DOOR, TECH_DOOR, TECH_WINDOW_DOOR,
                GLASS_DOOR, INDUSTRIAL_DOOR, IVORY_DOOR, WALNUT_DOOR, SUBWAY_GATE);
        for (Block block : blocks) {
            Identifier id = Registries.BLOCK.getId(block);
            var itemSettings = itemSettings(id.getPath()).useBlockPrefixedTranslationKey();
            Registry.register(Registries.ITEM, id, block instanceof MetalDoorBlock
                    ? new TallBlockItem(block, itemSettings) : new BlockItem(block, itemSettings));
        }
        Registry.register(Registries.ITEM_GROUP, id("equipment"), FabricItemGroup.builder()
                .displayName(Text.translatable("itemGroup.accesscontrol"))
                .icon(() -> new ItemStack(CARDS.get(3)))
                .entries((context, entries) -> {
                    CARDS.forEach(entries::add);
                    entries.add(MASTER_CARD);
                    entries.add(ROOM_CARD);
                    entries.add(SILICONE_MASK);
                    blocks.forEach(entries::add);
                }).build());
        ReaderNetworking.register();
        // The callback runs before vanilla's sneak bypass, including while holding a block.
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            var state = world.getBlockState(hit.getBlockPos());
            if (player.isSpectator() || !player.isSneaking()
                    || !(state.isOf(READER) || state.isOf(SUBWAY_GATE) || state.isOf(BIOMETRIC_READER) || state.isOf(ROOM_READER))) return ActionResult.PASS;
            if (hand == Hand.MAIN_HAND && player instanceof ServerPlayerEntity serverPlayer) {
                ReaderNetworking.open(serverPlayer, state.isOf(SUBWAY_GATE)
                        ? SubwayGateBlock.center(state, hit.getBlockPos()) : hit.getBlockPos());
            }
            return ActionResult.SUCCESS;
        });
    }
}
