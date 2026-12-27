package aguareal.mixin;

import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.material.WaterFluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Água mais ligeira: um passo a cada 2 ticks em vez de 5. */
@Mixin(WaterFluid.class)
public abstract class WaterFluidMixin {
    @Inject(method = "getTickDelay", at = @At("HEAD"), cancellable = true)
    private void aguareal$delay(LevelReader level, CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(2);
    }
}
