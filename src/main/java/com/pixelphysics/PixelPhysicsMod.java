package com.pixelphysics;

import com.pixelphysics.net.Payloads;
import com.pixelphysics.registry.ModBlocks;
import com.pixelphysics.world.FluidCommands;
import com.pixelphysics.world.MicroSync;
import com.pixelphysics.world.MicroWorld;
import com.pixelphysics.world.WorldInteractions;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.ResourceLocation;

public class PixelPhysicsMod implements ModInitializer {
    public static final String MOD_ID = "pixelphysics";

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        ModBlocks.register();
        Payloads.register();
        WorldInteractions.register();
        FluidCommands.register();
        com.pixelphysics.world.NaturalBlocks.register();
        ServerTickEvents.END_WORLD_TICK.register(level -> {
            MicroWorld world = MicroWorld.get(level);
            world.tick(level);
            com.pixelphysics.world.EntityEffects.tick(level, world);
            MicroSync.sync(level, world);
        });
        MicroSync.register();
    }
}
