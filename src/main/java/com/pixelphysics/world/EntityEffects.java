package com.pixelphysics.world;

import com.pixelphysics.collision.Collisions;
import com.pixelphysics.core.Mat;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;

/** Lava queima, água apaga fogo e amortece, slime evita dano de queda. */
public final class EntityEffects {
    private EntityEffects() {}

    public static void tick(ServerLevel level, MicroWorld world) {
        if (world.grid.cells.isEmpty() || level.getGameTime() % 5 != 0) return;
        for (Entity e : level.getAllEntities()) {
            if (!(e instanceof LivingEntity living) || living.isSpectator()) continue;
            AABB box = living.getBoundingBox();
            if (Collisions.count(level, box, Mat.LAVA) > 20 && !living.fireImmune()) {
                living.igniteForSeconds(4);
                living.hurt(level.damageSources().lava(), 4);
            }
            if (Collisions.count(level, box, Mat.WATER) > 100) {
                living.resetFallDistance();
                living.clearFire();
            }
            AABB below = new AABB(box.minX, box.minY - 2, box.minZ, box.maxX, box.minY + 0.1, box.maxZ);
            if (living.getDeltaMovement().y < 0 && Collisions.count(level, below, Mat.SLIME) > 0) {
                living.resetFallDistance();
            }
        }
    }
}
