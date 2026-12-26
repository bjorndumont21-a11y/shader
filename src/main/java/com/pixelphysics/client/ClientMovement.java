package com.pixelphysics.client;

import com.pixelphysics.collision.Collisions;
import com.pixelphysics.core.Mat;
import com.pixelphysics.core.VoxelGrid;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** O movimento do jogador é calculado no cliente: nadar e quicar ficam aqui. */
public final class ClientMovement {
    private static double lastY;

    private ClientMovement() {}

    public static void register() {
        Collisions.clientLookup = level -> ClientCells.CELLS.isEmpty() ? null : ClientMovement::get;
    }

    private static byte get(int x, int y, int z) {
        ClientCells.Cell c = ClientCells.CELLS.get(VoxelGrid.key(x >> 4, y >> 4, z >> 4));
        return c == null ? Mat.AIR : c.data[VoxelGrid.index(x & 15, y & 15, z & 15)];
    }

    public static void tick(Minecraft client) {
        LocalPlayer p = client.player;
        if (p == null || client.isPaused() || p.getAbilities().flying || p.isSpectator()) return;
        AABB box = p.getBoundingBox();
        Vec3 v = p.getDeltaMovement();
        // Nadar: a partir de uns 6 pixels de fundura. Afunda devagar, pulo sobe, Shift desce.
        if (Collisions.count(p.level(), box, Mat.WATER) > 600) {
            double up = v.y * 0.5 + 0.02;
            if (client.options.keyJump.isDown()) up += 0.07; // sobe a cerca de 2 m/s
            if (client.options.keyShift.isDown()) up -= 0.06;
            v = new Vec3(v.x * 0.85, up, v.z * 0.85);
            p.setDeltaMovement(v);
            p.resetFallDistance();
        }
        AABB feet = new AABB(box.minX, box.minY - 0.15, box.minZ, box.maxX, box.minY, box.maxZ);
        if (p.onGround() && lastY < -0.25 && !p.isShiftKeyDown()
                && Collisions.count(p.level(), feet, Mat.SLIME) > 0) {
            p.setDeltaMovement(v.x, -lastY * 0.85, v.z); // quica no slime
        }
        lastY = p.getDeltaMovement().y;
    }
}
