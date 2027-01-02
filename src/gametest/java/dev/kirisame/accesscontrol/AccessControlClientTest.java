package dev.kirisame.accesscontrol;

import dev.kirisame.accesscontrol.client.ReaderConfigScreen;
import dev.kirisame.accesscontrol.client.SlidingDoorRenderer;
import dev.kirisame.accesscontrol.client.BiometricConfigScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.block.*;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.client.gui.screen.world.WorldCreator;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/** Boots the real client, renders both doors, and round-trips configuration packets. */
public final class AccessControlClientTest implements FabricClientGameTest {
    @Override public void runTest(ClientGameTestContext context) {
        try (var game = context.worldBuilder().adjustSettings(creator -> creator.setGameMode(WorldCreator.Mode.CREATIVE)).create()) {
            var server = game.getServer();
            server.runCommand("fill -8 90 -12 12 90 12 minecraft:smooth_stone");
            server.runCommand("time set noon");
            server.runCommand("weather clear");
            server.runCommand("tp @a 2.5 91 8.5 180 0");
            server.runCommand("give @a accesscontrol:access_card_1");
            server.runCommand("give @a accesscontrol:access_card_2");
            server.runCommand("give @a accesscontrol:access_card_3");
            server.runCommand("give @a accesscontrol:access_card_4");
            server.runCommand("give @a accesscontrol:access_card_master");
            BlockPos reader = new BlockPos(9, 92, 1);
            server.runOnServer(s -> {
                var world = s.getOverworld();
                MetalDoorBlock[] doors = {AccessControl.IRON_DOOR, AccessControl.IRON_WINDOW_DOOR,
                        AccessControl.TECH_DOOR, AccessControl.TECH_WINDOW_DOOR};
                for (int i = 0; i < doors.length; i++) {
                    BlockPos pos = new BlockPos(-3 + i * 3, 91, 1);
                    BlockState state = doors[i].getDefaultState().with(DoorBlock.FACING, Direction.SOUTH);
                    world.setBlockState(pos, state.with(DoorBlock.HALF, DoubleBlockHalf.LOWER));
                    world.setBlockState(pos.up(), state.with(DoorBlock.HALF, DoubleBlockHalf.UPPER));
                }
                world.setBlockState(reader.north(), Blocks.IRON_BLOCK.getDefaultState());
                world.setBlockState(reader, AccessControl.READER.getDefaultState().with(ReaderBlock.FACING, Direction.SOUTH));
            });
            context.waitTicks(30);
            game.getClientWorld().waitForChunksRender();
            context.runOnClient(client -> client.inGameHud.getChatHud().clear(false));
            context.takeScreenshot("accesscontrol_doors_closed");
            server.runCommand("setblock 4 91 1 minecraft:redstone_block");
            server.runCommand("setblock 7 91 1 minecraft:redstone_block");
            context.waitTicks(5);
            context.runOnClient(client -> client.inGameHud.getChatHud().clear(false));
            context.takeScreenshot("accesscontrol_doors_moving");
            context.waitTicks(15);
            context.takeScreenshot("accesscontrol_doors_open");
            server.runCommand("setblock 4 91 1 minecraft:air");
            server.runCommand("setblock 7 91 1 minecraft:air");
            context.waitTicks(20);
            server.runCommand("tp @a 9.5 91 4.5 180 0");
            context.waitTicks(5);
            // Use real input: sneak-use must work while a card is held.
            context.getInput().holdKey(options -> options.sneakKey);
            context.waitTick();
            context.getInput().pressKey(options -> options.useKey);
            context.getInput().releaseKey(options -> options.sneakKey);
            context.waitForScreen(ReaderConfigScreen.class);
            context.takeScreenshot("accesscontrol_reader_config");
            context.clickScreenButton("L4");
            context.clickScreenButton("Goodbye");
            context.takeScreenshot("accesscontrol_reader_voice");
            context.clickScreenButton("screen.accesscontrol.save");
            context.waitFor(client -> client.world.getBlockState(reader).get(ReaderBlock.REQUIRED_LEVEL) == 4);
            context.runOnClient(client -> ClientPlayNetworking.send(
                    new ReaderNetworking.SetLevel(reader, client.world.getRegistryKey().getValue(), 99, 0)));
            context.waitTicks(5);
            server.runOnServer(s -> {
                if (s.getOverworld().getBlockState(reader).get(ReaderBlock.REQUIRED_LEVEL) != 4)
                    throw new AssertionError("Invalid clearance packet changed the reader");
            });
            context.setScreen(() -> null);
            context.waitTicks(5);
            context.waitTicks(AccessRules.COOLDOWN_TICKS);
            context.getInput().pressKey(options -> options.useKey);
            context.waitFor(client -> client.world.getBlockState(reader).get(ReaderBlock.STATUS) == 2);
            server.runOnServer(s -> {
                if (s.getOverworld().getBlockState(reader).get(ReaderBlock.POWERED))
                    throw new AssertionError("L1 card powered an L4 reader");
            });
            context.takeScreenshot("accesscontrol_denied");
            context.runOnClient(client -> client.player.getInventory().setSelectedSlot(3));
            context.waitTicks(5);
            context.waitTicks(AccessRules.COOLDOWN_TICKS);
            context.getInput().pressKey(options -> options.useKey);
            context.waitFor(client -> client.world.getBlockState(reader).get(ReaderBlock.POWERED));
            context.takeScreenshot("accesscontrol_granted");

            // Expanded scene: glass, industrial wall pocket, and the subway flap lane.
            BlockPos pocket = new BlockPos(0, 91, -7);
            BlockPos gate = new BlockPos(5, 91, -7);
            server.runOnServer(s -> {
                var world = s.getOverworld();
                for (int i = 0; i < 2; i++) {
                    BlockPos pos = i == 0 ? new BlockPos(-3, 91, -7) : pocket;
                    BlockState state = (i == 0 ? AccessControl.GLASS_DOOR : AccessControl.INDUSTRIAL_DOOR)
                            .getDefaultState().with(DoorBlock.FACING, Direction.SOUTH);
                    world.setBlockState(pos, state.with(DoorBlock.HALF, DoubleBlockHalf.LOWER));
                    world.setBlockState(pos.up(), state.with(DoorBlock.HALF, DoubleBlockHalf.UPPER));
                }
                world.setBlockState(pocket.east(), Blocks.SMOOTH_STONE.getDefaultState());
                world.setBlockState(pocket.east().up(), Blocks.SMOOTH_STONE.getDefaultState());
                var state = AccessControl.SUBWAY_GATE.getDefaultState().with(DoorBlock.FACING, Direction.SOUTH);
                world.setBlockState(gate, state);
                AccessControl.SUBWAY_GATE.onPlaced(world, gate, state, null, new net.minecraft.item.ItemStack(AccessControl.SUBWAY_GATE));
            });
            server.runCommand("fill -4 91 -9 -2 93 -9 minecraft:orange_concrete");
            server.runCommand("tp @a 1.5 91 0.5 180 2");
            context.waitTicks(20);
            game.getClientWorld().waitForChunksRender();
            context.runOnClient(client -> client.inGameHud.getChatHud().clear(false));
            context.takeScreenshot("expansion_closed");
            server.runCommand("setblock 0 91 -6 minecraft:redstone_block");
            context.waitTicks(15);
            context.runOnClient(client -> {
                for (int y = 0; y < 2; y++) {
                    var entity = client.world.getBlockEntity(pocket.up(y));
                    var state = (SlidingDoorRenderer.State) client.getBlockEntityRenderDispatcher().getRenderState(entity, 1, null);
                    if (!state.faces().isEmpty()) throw new AssertionError("Door still draws geometry inside a full wall");
                }
                client.inGameHud.getChatHud().clear(false);
            });
            context.takeScreenshot("door_hidden_inside_wall");
            server.runCommand("setblock 1 91 -7 minecraft:stone_slab[type=bottom]");
            context.waitTicks(5);
            context.runOnClient(client -> {
                var state = (SlidingDoorRenderer.State) client.getBlockEntityRenderDispatcher()
                        .getRenderState(client.world.getBlockEntity(pocket), 1, null);
                if (state.faces().isEmpty()) throw new AssertionError("Slab incorrectly hides the entire panel");
                for (var face : state.faces()) for (var vertex : face.vertices())
                    if (vertex.y() < .5f) throw new AssertionError("Door intersects the pocket slab");
                client.inGameHud.getChatHud().clear(false);
            });
            context.takeScreenshot("door_partially_hidden_by_slab");
            server.runCommand("tp @a 4.75 91 -3.5 180 12");
            context.waitTicks(5);
            context.getInput().holdKey(options -> options.sneakKey);
            context.waitTick();
            context.getInput().pressKey(options -> options.useKey);
            context.getInput().releaseKey(options -> options.sneakKey);
            context.waitForScreen(ReaderConfigScreen.class);
            context.clickScreenButton("L3");
            context.clickScreenButton("screen.accesscontrol.save");
            context.waitFor(client -> client.world.getBlockState(gate).get(ReaderBlock.REQUIRED_LEVEL) == 3);
            context.waitTicks(5);
            context.waitTicks(AccessRules.COOLDOWN_TICKS);
            context.getInput().pressKey(options -> options.useKey);
            context.waitFor(client -> client.world.getBlockState(gate).get(DoorBlock.OPEN));
            context.waitTicks(12);
            context.runOnClient(client -> {
                var state = (SlidingDoorRenderer.State) client.getBlockEntityRenderDispatcher()
                        .getRenderState(client.world.getBlockEntity(gate), 1, null);
                if (!state.faces().isEmpty()) throw new AssertionError("Retracted wings should be hidden by the cabinets");
                client.inGameHud.getChatHud().clear(false);
            });
            context.takeScreenshot("subway_gate_card_open");
            context.waitTicks(AccessRules.COOLDOWN_TICKS);
            // Real empty-handed click: the gate answers instead of ignoring the player.
            context.runOnClient(client -> {
                client.player.getInventory().setSelectedSlot(8);
                client.inGameHud.setOverlayMessage(net.minecraft.text.Text.empty(), false);
            });
            context.waitTicks(5);
            context.getInput().pressKey(options -> options.useKey);
            context.waitTicks(5);
            context.takeScreenshot("subway_gate_empty_hand");
            context.waitTicks(AccessRules.COOLDOWN_TICKS);
            // A card in the off hand must work while the main hand is empty.
            server.runOnServer(s -> s.getPlayerManager().getPlayerList().getFirst().setStackInHand(
                    net.minecraft.util.Hand.OFF_HAND, new net.minecraft.item.ItemStack(AccessControl.CARDS.getLast())));
            context.waitTicks(5);
            context.getInput().pressKey(options -> options.useKey);
            context.waitFor(client -> client.world.getBlockState(gate).get(DoorBlock.OPEN));
            server.runOnServer(s -> s.getPlayerManager().getPlayerList().getFirst().setStackInHand(
                    net.minecraft.util.Hand.OFF_HAND, net.minecraft.item.ItemStack.EMPTY));
            context.runOnClient(client -> client.player.getInventory().setSelectedSlot(3));
            context.waitTicks(25);
            BlockPos adjacent = gate.east(3);
            int before = context.computeOnClient(client -> ((SlidingDoorRenderer.State) client.getBlockEntityRenderDispatcher()
                    .getRenderState(client.world.getBlockEntity(gate.east()), 1, null)).faces().size());
            server.runOnServer(s -> {
                var state = AccessControl.SUBWAY_GATE.getDefaultState().with(DoorBlock.FACING, Direction.SOUTH);
                s.getOverworld().setBlockState(adjacent, state);
                AccessControl.SUBWAY_GATE.onPlaced(s.getOverworld(), adjacent, state, null,
                        new net.minecraft.item.ItemStack(AccessControl.SUBWAY_GATE));
            });
            context.waitTicks(10);
            context.runOnClient(client -> {
                var cabinet = gate.east();
                if (!SubwayGateBlock.connectsOutward(client.world.getBlockState(cabinet), client.world, cabinet))
                    throw new AssertionError("Client did not detect neighboring lane");
                var state = (SlidingDoorRenderer.State) client.getBlockEntityRenderDispatcher()
                        .getRenderState(client.world.getBlockEntity(cabinet), 1, null);
                if (state.faces().size() <= before) throw new AssertionError("Connector has collision but no visible model");
            });
            server.runCommand("tp @a 6.5 91 -1.5 180 6");
            context.waitTicks(5);
            context.runOnClient(client -> client.inGameHud.getChatHud().clear(false));
            context.takeScreenshot("adjacent_gates_connected");
            server.runCommand("tp @a 6.0 92.2 -5.0 200 35");
            context.waitTicks(5);
            context.takeScreenshot("adjacent_gates_railing");
            // A pair of glass leaves must read as one clear pane without a middle seam.
            server.runOnServer(s -> {
                var world = s.getOverworld();
                for (int i = 0; i < 2; i++) {
                    BlockPos pos = new BlockPos(-3 + i, 91, -7);
                    BlockState state = AccessControl.GLASS_DOOR.getDefaultState().with(DoorBlock.FACING, Direction.SOUTH)
                            .with(DoorBlock.HINGE, i == 0 ? net.minecraft.block.enums.DoorHinge.RIGHT : net.minecraft.block.enums.DoorHinge.LEFT);
                    world.setBlockState(pos, state.with(DoorBlock.HALF, DoubleBlockHalf.LOWER));
                    world.setBlockState(pos.up(), state.with(DoorBlock.HALF, DoubleBlockHalf.UPPER));
                }
            });
            server.runCommand("fill -4 91 -9 -1 93 -9 minecraft:air");
            server.runCommand("tp @a -1.2 91 -4.2 160 12");
            context.waitTicks(10);
            context.runOnClient(client -> client.inGameHud.getChatHud().clear(false));
            context.takeScreenshot("glass_double_door");
            server.runOnServer(s -> s.getOverworld().breakBlock(adjacent, false));
            context.waitTicks(5);
            context.runOnClient(client -> {
                var state = (SlidingDoorRenderer.State) client.getBlockEntityRenderDispatcher()
                        .getRenderState(client.world.getBlockEntity(gate.east()), 1, null);
                if (state.faces().size() != before) throw new AssertionError("Connector did not disappear when adjacent gate was removed");
            });

            BlockPos biometric = new BlockPos(10, 92, 1);
            server.runOnServer(s -> {
                s.getOverworld().setBlockState(biometric.north(), Blocks.IRON_BLOCK.getDefaultState());
                s.getOverworld().setBlockState(biometric, AccessControl.BIOMETRIC_READER.getDefaultState().with(ReaderBlock.FACING, Direction.SOUTH));
            });
            server.runCommand("tp @a 10.5 91 4.5 180 0");
            context.runOnClient(client -> client.player.getInventory().setSelectedSlot(8));
            context.waitTicks(5);
            context.waitTicks(AccessRules.COOLDOWN_TICKS);
            context.getInput().pressKey(options -> options.useKey);
            context.waitFor(client -> client.world.getBlockState(biometric).get(ReaderBlock.STATUS) == 2);
            context.runOnClient(client -> {
                if (client.world.getBlockState(biometric).get(ReaderBlock.POWERED)) throw new AssertionError("Empty whitelist grants access");
                client.inGameHud.getChatHud().clear(false);
            });
            context.takeScreenshot("biometric_denied");
            context.getInput().holdKey(options -> options.sneakKey);
            context.waitTick();
            context.getInput().pressKey(options -> options.useKey);
            context.getInput().releaseKey(options -> options.sneakKey);
            context.waitForScreen(BiometricConfigScreen.class);
            String name = context.computeOnClient(client -> client.player.getName().getString());
            context.clickScreenButton("[ ] " + name);
            java.util.UUID offline = java.util.UUID.fromString("a0b1c2d3-0000-4000-8000-000000000001");
            context.runOnClient(client -> {
                for (var widget : client.currentScreen.children()) if (widget instanceof TextFieldWidget field) field.setText(offline.toString());
            });
            context.clickScreenButton("screen.accesscontrol.add");
            context.takeScreenshot("biometric_whitelist_config");
            context.clickScreenButton("screen.accesscontrol.save");
            context.waitTicks(5);
            server.runOnServer(s -> {
                var entity = (BiometricReaderBlockEntity) s.getOverworld().getBlockEntity(biometric);
                if (entity.players().size() != 2 || !entity.allows(offline)
                        || !entity.allows(s.getPlayerManager().getPlayerList().getFirst().getUuid()))
                    throw new AssertionError("Whitelist screen failed to save both online player and offline UUID");
            });
            context.waitTicks(AccessRules.COOLDOWN_TICKS);
            context.getInput().pressKey(options -> options.useKey);
            context.waitFor(client -> client.world.getBlockState(biometric).get(ReaderBlock.POWERED));
            context.takeScreenshot("biometric_granted");
            context.waitTicks(25);

            // Open as creative OP, then switch mode before clicking Save.
            context.getInput().holdKey(options -> options.sneakKey);
            context.waitTick();
            context.getInput().pressKey(options -> options.useKey);
            context.getInput().releaseKey(options -> options.sneakKey);
            context.waitForScreen(BiometricConfigScreen.class);
            server.runCommand("gamemode survival @a");
            context.waitTicks(3);
            context.clickScreenButton("[+] " + name);
            context.clickScreenButton("screen.accesscontrol.save");
            context.runOnClient(client -> ClientPlayNetworking.send(new ReaderNetworking.SetLevel(reader,
                    client.world.getRegistryKey().getValue(), 1, 0)));
            context.waitTicks(5);
            server.runOnServer(s -> {
                var entity = (BiometricReaderBlockEntity) s.getOverworld().getBlockEntity(biometric);
                if (entity.players().size() != 2) throw new AssertionError("Survival OP changed whitelist from an already-open screen");
                if (s.getOverworld().getBlockState(reader).get(ReaderBlock.REQUIRED_LEVEL) != 4)
                    throw new AssertionError("Survival OP forged a card-reader clearance update");
            });
            context.getInput().holdKey(options -> options.sneakKey);
            context.waitTick();
            context.getInput().pressKey(options -> options.useKey);
            context.getInput().releaseKey(options -> options.sneakKey);
            context.waitTicks(5);
            context.runOnClient(client -> {
                if (client.currentScreen != null) throw new AssertionError("Survival OP opened configuration");
            });

            server.runCommand("team add bio_staff");
            server.runCommand("gamemode creative @a");
            context.waitTicks(5);
            context.getInput().holdKey(options -> options.sneakKey);
            context.waitTick();
            context.getInput().pressKey(options -> options.useKey);
            context.getInput().releaseKey(options -> options.sneakKey);
            context.waitForScreen(BiometricConfigScreen.class);
            context.clickScreenButton("screen.accesscontrol.teams_tab");
            context.clickScreenButton("[ ] bio_staff");
            context.takeScreenshot("biometric_team_whitelist");
            context.clickScreenButton("screen.accesscontrol.players_tab");
            context.clickScreenButton("[+] " + name);
            context.clickScreenButton("screen.accesscontrol.save");
            context.waitTicks(5);
            server.runOnServer(s -> {
                var entity = (BiometricReaderBlockEntity) s.getOverworld().getBlockEntity(biometric);
                var player = s.getPlayerManager().getPlayerList().getFirst();
                if (!entity.teams().contains("bio_staff") || entity.allows(player.getUuid()))
                    throw new AssertionError("Team tab did not save independently of player whitelist");
            });
            server.runCommand("team join bio_staff @a");
            server.runCommand("gamemode survival @a");
            context.waitTicks(5);
            context.waitTicks(AccessRules.COOLDOWN_TICKS);
            context.getInput().pressKey(options -> options.useKey);
            context.waitFor(client -> client.world.getBlockState(biometric).get(ReaderBlock.POWERED));
            context.takeScreenshot("biometric_team_granted");
            context.waitTicks(25);
            server.runCommand("team leave @a");
            context.waitTicks(3);
            context.waitTicks(AccessRules.COOLDOWN_TICKS);
            context.getInput().pressKey(options -> options.useKey);
            context.waitFor(client -> client.world.getBlockState(biometric).get(ReaderBlock.STATUS) == 2);
            context.runOnClient(client -> {
                if (client.world.getBlockState(biometric).get(ReaderBlock.POWERED))
                    throw new AssertionError("Player retained team authorization after leaving");
            });

            server.runOnServer(s -> {
                var player = s.getPlayerManager().getPlayerList().getFirst();
                var mask = new net.minecraft.item.ItemStack(AccessControl.SILICONE_MASK);
                mask.set(net.minecraft.component.DataComponentTypes.CUSTOM_NAME, net.minecraft.text.Text.literal("Renamed silicone mask"));
                mask.set(net.minecraft.component.DataComponentTypes.LORE, new net.minecraft.component.type.LoreComponent(
                        java.util.List.of(net.minecraft.text.Text.literal("User-added tooltip"))));
                var custom = new net.minecraft.nbt.NbtCompound(); custom.putString("custom_tag", "ignored by identity check");
                mask.set(net.minecraft.component.DataComponentTypes.CUSTOM_DATA, net.minecraft.component.type.NbtComponent.of(custom));
                player.setStackInHand(net.minecraft.util.Hand.MAIN_HAND, mask);
            });
            // Look into empty sky so normal right-click uses the equippable item.
            server.runCommand("tp @a 10.5 91 4.5 90 -45");
            context.waitFor(client -> client.player.getMainHandStack().isOf(AccessControl.SILICONE_MASK));
            context.waitTicks(5);
            context.getInput().pressKey(options -> options.useKey);
            context.waitFor(client -> client.player.getEquippedStack(net.minecraft.entity.EquipmentSlot.HEAD).isOf(AccessControl.SILICONE_MASK));
            context.getInput().pressKey(options -> options.inventoryKey);
            context.waitTicks(3);
            context.takeScreenshot("silicone_mask_equipped");
            context.setScreen(() -> null);
            server.runCommand("tp @a 10.5 91 4.5 180 0");
            context.waitTicks(5);
            context.waitTicks(AccessRules.COOLDOWN_TICKS);
            context.getInput().pressKey(options -> options.useKey);
            context.waitFor(client -> client.world.getBlockState(biometric).get(ReaderBlock.POWERED));
            server.runOnServer(s -> {
                var player = s.getPlayerManager().getPlayerList().getFirst();
                var readerEntity = (BiometricReaderBlockEntity) s.getOverworld().getBlockEntity(biometric);
                if (readerEntity.allows(player) || player.getScoreboardTeam() != null)
                    throw new AssertionError("Mask test accidentally depends on whitelist/team membership");
                if (player.getEquippedStack(net.minecraft.entity.EquipmentSlot.HEAD).get(net.minecraft.component.DataComponentTypes.LORE) == null)
                    throw new AssertionError("Modified mask lost its custom tooltip while equipping");
            });
            context.takeScreenshot("biometric_modified_mask_granted");
            server.runOnServer(s -> s.getPlayerManager().getPlayerList().getFirst()
                    .equipStack(net.minecraft.entity.EquipmentSlot.HEAD, net.minecraft.item.ItemStack.EMPTY));
            context.waitTicks(25);
            context.waitTicks(AccessRules.COOLDOWN_TICKS);
            context.getInput().pressKey(options -> options.useKey);
            context.waitFor(client -> client.world.getBlockState(biometric).get(ReaderBlock.STATUS) == 2);
            context.runOnClient(client -> {
                if (client.world.getBlockState(biometric).get(ReaderBlock.POWERED))
                    throw new AssertionError("Mask bypass remained after removing head equipment");
            });

            // Clearance tab: level choice and mask option round-trip, and the scanner changes its look.
            server.runCommand("gamemode creative @a");
            context.waitTicks(25);
            context.getInput().holdKey(options -> options.sneakKey);
            context.waitTick();
            context.getInput().pressKey(options -> options.useKey);
            context.getInput().releaseKey(options -> options.sneakKey);
            context.waitForScreen(BiometricConfigScreen.class);
            context.clickScreenButton("screen.accesscontrol.rules_tab");
            context.clickScreenButton("L3");
            context.clickScreenButton("Access allowed");
            // The test API only finds plain buttons, so click the checkbox with the real cursor.
            double[] cursor = context.computeOnClient(client -> {
                for (var widget : client.currentScreen.children())
                    if (widget instanceof net.minecraft.client.gui.widget.CheckboxWidget box) {
                        double scale = client.getWindow().getScaleFactor();
                        return new double[]{(box.getX() + 8) * scale, (box.getY() + 8) * scale};
                    }
                throw new AssertionError("Mask checkbox missing");
            });
            context.getInput().setCursorPos(cursor[0], cursor[1]);
            context.getInput().pressMouse(0);
            context.runOnClient(client -> client.getLanguageManager().setLanguage("zh_cn"));
            context.runOnClient(client -> client.reloadResources());
            context.waitTicks(100);
            context.waitFor(client -> client.getOverlay() == null);
            context.takeScreenshot("biometric_clearance_config");
            context.clickScreenButton("screen.accesscontrol.save");
            context.waitFor(client -> client.world.getBlockState(biometric).get(BiometricReaderBlock.CLEARANCE) == 3);
            server.runOnServer(s -> {
                var world = s.getOverworld();
                var entity = (BiometricReaderBlockEntity) world.getBlockEntity(biometric);
                if (entity.maskBypass()) throw new AssertionError("Mask checkbox was not saved");
                if (entity.voice() != VoiceLine.ACCESS_ALLOWED) throw new AssertionError("Biometric voice was not saved");
                if (((ReaderBlockEntity) world.getBlockEntity(reader)).voice() != VoiceLine.GOODBYE)
                    throw new AssertionError("Card reader voice was not saved");
                entity.setPlayers(java.util.Map.of(s.getPlayerManager().getPlayerList().getFirst().getUuid(), "tester"));
            });
            context.waitTicks(5);
            context.waitTicks(AccessRules.COOLDOWN_TICKS);
            context.getInput().pressKey(options -> options.useKey);
            context.waitFor(client -> client.world.getBlockState(biometric).get(ReaderBlock.STATUS) == 2);
            context.runOnClient(client -> client.inGameHud.getChatHud().clear(false));
            context.takeScreenshot("biometric_clearance_denied");
            server.runOnServer(s -> {
                var world = s.getOverworld();
                for (int level = 0; level <= 4; level++) {
                    BlockPos pos = new BlockPos(8 + level, 94, 1);
                    world.setBlockState(pos.north(), Blocks.IRON_BLOCK.getDefaultState());
                    world.setBlockState(pos, AccessControl.BIOMETRIC_READER.getDefaultState()
                            .with(ReaderBlock.FACING, Direction.SOUTH).with(BiometricReaderBlock.CLEARANCE, level));
                }
            });
            server.runCommand("setblock 10 92 3 minecraft:barrier");
            server.runCommand("tp @a 10.5 93 3.5 180 0");
            context.waitTicks(10);
            context.runOnClient(client -> client.inGameHud.getChatHud().clear(false));
            context.takeScreenshot("biometric_clearance_levels");

            hotel(context, game);
        }
    }
    /** Room setup, binding by sneak-use and both hotel doors, all through real input. */
    private static void hotel(ClientGameTestContext context, net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext game) {
        var server = game.getServer();
        BlockPos reader = new BlockPos(103, 92, 1);
        server.runCommand("gamemode creative @a");
        server.runCommand("fill 92 90 -6 110 90 8 minecraft:smooth_stone");
        server.runCommand("fill 96 91 0 108 94 0 minecraft:light_gray_concrete");
        server.runCommand("fill 98 91 0 98 92 0 minecraft:air");
        server.runCommand("fill 101 91 0 102 92 0 minecraft:air");
        server.runCommand("fill 105 91 0 106 92 0 minecraft:air");
        server.runOnServer(s -> {
            var world = s.getOverworld();
            // Seen from the south: an ivory single, a walnut pair beside the reader, an ivory pair.
            record Leaf(int x, MetalDoorBlock block, net.minecraft.block.enums.DoorHinge hinge) { }
            var left = net.minecraft.block.enums.DoorHinge.LEFT; var right = net.minecraft.block.enums.DoorHinge.RIGHT;
            for (Leaf leaf : new Leaf[]{new Leaf(98, AccessControl.IVORY_DOOR, left), new Leaf(101, AccessControl.WALNUT_DOOR, left),
                    new Leaf(102, AccessControl.WALNUT_DOOR, right), new Leaf(105, AccessControl.IVORY_DOOR, left), new Leaf(106, AccessControl.IVORY_DOOR, right)}) {
                var state = leaf.block().getDefaultState().with(DoorBlock.FACING, Direction.NORTH).with(DoorBlock.HINGE, leaf.hinge());
                BlockPos pos = new BlockPos(leaf.x(), 91, 0);
                world.setBlockState(pos, state.with(DoorBlock.HALF, DoubleBlockHalf.LOWER), Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
                world.setBlockState(pos.up(), state.with(DoorBlock.HALF, DoubleBlockHalf.UPPER), Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
            }
            world.setBlockState(reader, AccessControl.ROOM_READER.getDefaultState().with(ReaderBlock.FACING, Direction.SOUTH));
            world.setBlockState(reader.east(), AccessControl.READER.getDefaultState().with(ReaderBlock.FACING, Direction.SOUTH));
            s.getPlayerManager().getPlayerList().getFirst().getInventory().clear();
        });
        server.runCommand("tp @a 103.5 91 3.5 180 -1.5");
        context.runOnClient(client -> client.player.getInventory().setSelectedSlot(0));
        context.waitTicks(20);
        game.getClientWorld().waitForChunksRender();
        sneakUse(context);
        context.waitForScreen(dev.kirisame.accesscontrol.client.RoomConfigScreen.class);
        context.getInput().typeChars("3x0-6");
        context.clickScreenButton("Goodbye");
        context.takeScreenshot("hotel_room_config");
        context.clickScreenButton("screen.accesscontrol.save");
        context.waitTicks(5);
        server.runOnServer(s -> {
            var entity = (RoomReaderBlockEntity) s.getOverworld().getBlockEntity(reader);
            if (!entity.room().equals("306") || entity.voice() != VoiceLine.GOODBYE) throw new AssertionError("Room screen saved " + entity.room());
            var inventory = s.getPlayerManager().getPlayerList().getFirst().getInventory();
            inventory.setStack(0, new net.minecraft.item.ItemStack(AccessControl.ROOM_CARD, 4));
            inventory.setStack(2, RoomCardItem.bound("1204"));
        });
        context.waitTicks(5);
        sneakUse(context);
        context.waitFor(client -> RoomCardItem.room(client.player.getInventory().getStack(1)).equals("306"));
        context.runOnClient(client -> client.player.getInventory().setSelectedSlot(2));
        context.waitTicks(5);
        context.getInput().pressKey(options -> options.useKey);
        context.waitFor(client -> client.world.getBlockState(reader).get(ReaderBlock.STATUS) == 2);
        context.runOnClient(client -> client.inGameHud.getChatHud().clear(false));
        context.takeScreenshot("hotel_wrong_room");
        context.runOnClient(client -> client.player.getInventory().setSelectedSlot(1));
        context.waitTicks(AccessRules.COOLDOWN_TICKS);
        context.getInput().pressKey(options -> options.useKey);
        // The reader touches only the right leaf's wall: the whole pair must swing open.
        context.waitFor(client -> client.world.getBlockState(new BlockPos(101, 91, 0)).get(DoorBlock.OPEN)
                && client.world.getBlockState(new BlockPos(102, 91, 0)).get(DoorBlock.OPEN));
        context.takeScreenshot("hotel_pair_open");
        context.waitFor(client -> !client.world.getBlockState(new BlockPos(101, 91, 0)).get(DoorBlock.OPEN)
                && !client.world.getBlockState(new BlockPos(102, 91, 0)).get(DoorBlock.OPEN));
        server.runCommand("tp @a 102.5 91 5.5 180 4");
        context.waitTicks(45);
        context.runOnClient(client -> client.inGameHud.getChatHud().clear(false));
        context.takeScreenshot("hotel_overview");
        server.runCommand("tp @a 102.5 91 -5.5 0 4");
        context.waitTicks(10);
        context.runOnClient(client -> client.inGameHud.getChatHud().clear(false));
        context.takeScreenshot("hotel_overview_inside");
    }
    private static void sneakUse(ClientGameTestContext context) {
        context.getInput().holdKey(options -> options.sneakKey);
        context.waitTick();
        context.getInput().pressKey(options -> options.useKey);
        context.getInput().releaseKey(options -> options.sneakKey);
        context.waitTicks(3);
    }
}
