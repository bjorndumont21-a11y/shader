package com.pixelphysics.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Não desenha o que está escondido atrás de blocos. Só afeta o desenho: a hitbox continua existindo. */
final class Visibility {
    private Visibility() {}

    /** Algum dos 15 pontos do bloco (centro, cantos, faces) tem linha livre até a câmera? */
    static boolean visible(ClientLevel level, BlockPos cell, Vec3 camera) {
        if (camera.distanceToSqr(cell.getX() + 0.5, cell.getY() + 0.5, cell.getZ() + 0.5) < 36) return true;
        double[] t = {0.02, 0.98};
        if (clear(level, cell, camera, 0.5, 0.5, 0.5)) return true;
        for (double x : t)
            for (double y : t)
                for (double z : t)
                    if (clear(level, cell, camera, x, y, z)) return true;
        for (double v : t) {
            if (clear(level, cell, camera, v, 0.5, 0.5) || clear(level, cell, camera, 0.5, v, 0.5)
                    || clear(level, cell, camera, 0.5, 0.5, v)) return true;
        }
        return false;
    }

    private static boolean clear(ClientLevel level, BlockPos cell, Vec3 camera, double ox, double oy, double oz) {
        double x = cell.getX() + ox, y = cell.getY() + oy, z = cell.getZ() + oz;
        double dx = camera.x - x, dy = camera.y - y, dz = camera.z - z;
        int steps = (int) Math.ceil(Math.sqrt(dx * dx + dy * dy + dz * dz) * 3);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int i = 1; i < steps; i++) {
            double k = (double) i / steps;
            p.set((int) Math.floor(x + dx * k), (int) Math.floor(y + dy * k), (int) Math.floor(z + dz * k));
            if (!p.equals(cell) && level.getBlockState(p).isSolidRender(level, p)) return false;
        }
        return true;
    }
}
