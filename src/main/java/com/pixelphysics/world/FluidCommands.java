package com.pixelphysics.world;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public final class FluidCommands {
    private FluidCommands() {}

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(Commands.literal("pixelfluid")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.literal("clear")
                                .then(Commands.argument("raio", IntegerArgumentType.integer(1, 128))
                                        .executes(ctx -> {
                                            int radius = IntegerArgumentType.getInteger(ctx, "raio");
                                            BlockPos at = BlockPos.containing(ctx.getSource().getPosition());
                                            int n = MicroWorld.get(ctx.getSource().getLevel()).clear(at, radius);
                                            ctx.getSource().sendSuccess(
                                                    () -> Component.translatable("commands.pixelphysics.clear", n), true);
                                            return n;
                                        })))
                        .then(Commands.literal("natural")
                                .executes(ctx -> {
                                    NaturalBlocks.enabled = !NaturalBlocks.enabled;
                                    String key = NaturalBlocks.enabled
                                            ? "commands.pixelphysics.natural_on" : "commands.pixelphysics.natural_off";
                                    ctx.getSource().sendSuccess(() -> Component.translatable(key), true);
                                    return 1;
                                }))
                        .then(Commands.literal("toggle")
                                .executes(ctx -> {
                                    MicroWorld.paused = !MicroWorld.paused;
                                    String key = MicroWorld.paused
                                            ? "commands.pixelphysics.paused" : "commands.pixelphysics.resumed";
                                    ctx.getSource().sendSuccess(() -> Component.translatable(key), true);
                                    return 1;
                                }))));
    }
}
