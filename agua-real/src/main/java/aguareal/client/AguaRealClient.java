package aguareal.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderHandlerRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;

public final class AguaRealClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        FluidRenderHandlerRegistry.INSTANCE.register(Fluids.WATER, Fluids.FLOWING_WATER, new SmoothWater());
        ClientTickEvents.END_CLIENT_TICK.register(AguaRealClient::splashes);
    }

    /** Respingos onde a água cai e marolas em volta de quem se mexe dentro dela. */
    private static void splashes(Minecraft mc) {
        ClientLevel level = mc.level;
        if (level == null || mc.player == null || mc.isPaused()) return;
        RandomSource random = level.random;
        for (Entity e : level.entitiesForRendering()) {
            if (!e.isInWater() || e.isUnderWater() || e.distanceToSqr(mc.player) > 24 * 24) continue;
            Vec3 speed = new Vec3(e.getX() - e.xOld, e.getY() - e.yOld, e.getZ() - e.zOld);
            double s = speed.length();
            if (s < 0.03) continue;
            double y = e.getY() + e.getFluidHeight(net.minecraft.tags.FluidTags.WATER);
            int count = Math.min(10, (int) (s * 30) + 1);
            for (int i = 0; i < count; i++) {
                double angle = random.nextDouble() * Math.PI * 2, r = e.getBbWidth() * 0.7;
                double dx = Math.cos(angle), dz = Math.sin(angle);
                level.addParticle(ParticleTypes.FISHING, e.getX() + dx * r, y, e.getZ() + dz * r, dx * 0.04, 0, dz * 0.04);
                if (s > 0.15) level.addParticle(ParticleTypes.SPLASH, e.getX() + dx * r, y + 0.1, e.getZ() + dz * r, dx, 0.3, dz);
            }
        }
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 80; i++) {
            p.set(mc.player.getBlockX() + random.nextInt(21) - 10, mc.player.getBlockY() + random.nextInt(11) - 6,
                    mc.player.getBlockZ() + random.nextInt(21) - 10);
            if (!level.getFluidState(p).getType().isSame(Fluids.WATER) || !level.getBlockState(p.below()).isAir()) continue;
            for (int k = 0; k < 6; k++) {
                level.addParticle(ParticleTypes.SPLASH, p.getX() + random.nextDouble(), p.getY(),
                        p.getZ() + random.nextDouble(), 0, 0, 0);
            }
        }
    }
}
