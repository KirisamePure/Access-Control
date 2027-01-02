package dev.kirisame.accesscontrol.client;

import dev.kirisame.accesscontrol.AccessControl;
import dev.kirisame.accesscontrol.ReaderNetworking;
import dev.kirisame.accesscontrol.BiometricNetworking;
import dev.kirisame.accesscontrol.RoomNetworking;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactories;
import net.fabricmc.fabric.api.client.rendering.v1.BlockRenderLayerMap;
import net.minecraft.client.render.BlockRenderLayer;

public final class AccessControlClient implements ClientModInitializer {
    @Override public void onInitializeClient() {
        BlockRenderLayerMap.putBlocks(BlockRenderLayer.CUTOUT,
                AccessControl.IRON_WINDOW_DOOR, AccessControl.TECH_WINDOW_PANEL,
                AccessControl.GATE_LEFT_WING, AccessControl.GATE_RIGHT_WING);
        BlockRenderLayerMap.putBlocks(BlockRenderLayer.TRANSLUCENT, AccessControl.GLASS_PANEL, AccessControl.GLASS_PANEL_RIGHT);
        BlockEntityRendererFactories.register(AccessControl.SLIDING_ENTITY, SlidingDoorRenderer::new);
        ClientPlayNetworking.registerGlobalReceiver(ReaderNetworking.OpenConfig.ID, (payload, context) ->
                context.client().setScreen(new ReaderConfigScreen(payload)));
        ClientPlayNetworking.registerGlobalReceiver(BiometricNetworking.OpenConfig.ID, (payload, context) ->
                context.client().setScreen(new BiometricConfigScreen(payload)));
        ClientPlayNetworking.registerGlobalReceiver(RoomNetworking.OpenConfig.ID, (payload, context) ->
                context.client().setScreen(new RoomConfigScreen(payload)));
    }
}
