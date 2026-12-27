package aguareal.mixin;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Correnteza mais forte: arrasta itens, bichos e jogadores. */
@Mixin(Entity.class)
public abstract class CurrentMixin {
    @ModifyConstant(method = "updateInWaterStateAndDoWaterCurrentPushing", constant = @Constant(doubleValue = 0.014D))
    private double aguareal$push(double original) {
        return 0.045D;
    }
}
