package com.pixelphysics.mixin;

import com.pixelphysics.world.NaturalBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Quando a água ou a lava do mundo iam escorrer, viram micro-pixels. */
@Mixin(FlowingFluid.class)
public abstract class FlowingFluidMixin {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void pixelphysics$convert(Level level, BlockPos pos, FluidState state, CallbackInfo ci) {
        if (level instanceof ServerLevel server && NaturalBlocks.tryConvert(server, pos)) ci.cancel();
    }
}
