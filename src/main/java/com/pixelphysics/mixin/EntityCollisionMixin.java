package com.pixelphysics.mixin;

import com.pixelphysics.collision.Collisions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

/** Soma os micro-pixels sólidos às colisões normais das entidades. */
@Mixin(Entity.class)
public abstract class EntityCollisionMixin {
    @Inject(method = "collectColliders", at = @At("RETURN"), cancellable = true)
    private static void pixelphysics$addPixels(Entity entity, Level level, List<VoxelShape> collisions, AABB box,
                                               CallbackInfoReturnable<List<VoxelShape>> cir) {
        List<VoxelShape> pixels = Collisions.shapes(level, box);
        if (pixels.isEmpty()) return;
        List<VoxelShape> all = new ArrayList<>(cir.getReturnValue());
        all.addAll(pixels);
        cir.setReturnValue(all);
    }
}
