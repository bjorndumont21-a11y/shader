package com.pixelphysics.world;

import com.pixelphysics.core.Rle;
import com.pixelphysics.core.VoxelGrid;
import com.pixelphysics.net.Payloads;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Envia aos jogadores só os blocos com micro-voxels que mudaram ou que entraram no alcance. */
public final class MicroSync {
    private static final int RANGE = 5 * 16;
    private static final int BUDGET = 64;

    private static final class View {
        ServerLevel level;
        /** chave -> posição dos blocos que o cliente já tem. */
        final Set<Long> known = new HashSet<>();
    }

    private static final Map<UUID, View> VIEWS = new HashMap<>();

    private MicroSync() {}

    public static void register() {
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> VIEWS.remove(handler.player.getUUID()));
    }

    public static void sync(ServerLevel level, MicroWorld world) {
        if (level.getGameTime() % 2 != 0) return;
        VoxelGrid grid = world.grid;
        for (ServerPlayer player : level.players()) {
            View view = VIEWS.computeIfAbsent(player.getUUID(), id -> new View());
            if (view.level != level) { // entrou ou trocou de dimensão
                view.level = level;
                view.known.clear();
                ServerPlayNetworking.send(player, new Payloads.Reset(0));
            }
            // Blocos que sumiram: manda vazio.
            for (Iterator<Long> it = view.known.iterator(); it.hasNext(); ) {
                long k = it.next();
                if (!grid.cells.containsKey(k)) {
                    ServerPlayNetworking.send(player, new Payloads.CellData(k, new byte[0]));
                    it.remove();
                }
            }
            view.known.removeAll(grid.dirty);

            int sent = 0;
            for (Map.Entry<Long, VoxelGrid.Cell> e : grid.cells.entrySet()) {
                if (sent >= BUDGET) break;
                VoxelGrid.Cell c = e.getValue();
                if (view.known.contains(e.getKey())) continue;
                if (player.distanceToSqr(c.x + 0.5, c.y + 0.5, c.z + 0.5) > (double) RANGE * RANGE) continue;
                ServerPlayNetworking.send(player, new Payloads.CellData(e.getKey(), Rle.encode(c.v)));
                view.known.add(e.getKey());
                sent++;
            }
        }
        grid.dirty.clear();
    }
}
