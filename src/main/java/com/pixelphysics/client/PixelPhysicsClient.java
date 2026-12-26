package com.pixelphysics.client;

import com.pixelphysics.net.Payloads;
import com.pixelphysics.registry.ModBlocks;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;

public class PixelPhysicsClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(Payloads.CellData.TYPE,
                (payload, context) -> ClientCells.update(payload.pos(), payload.data()));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.Reset.TYPE,
                (payload, context) -> ClientCells.clear());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ClientCells.clear());

        ClientMovement.register();
        ClientTickEvents.END_CLIENT_TICK.register(JellyRenderer::tick);
        ClientTickEvents.END_CLIENT_TICK.register(ClientMovement::tick);
        WorldRenderEvents.AFTER_ENTITIES.register(MicroRenderer::render);
        BlockEntityRenderers.register(ModBlocks.PISTON_ENTITY, context -> new StretchPistonRenderer());
    }
}
