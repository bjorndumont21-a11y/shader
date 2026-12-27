package aguareal.mixin;

import aguareal.core.Flow;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Troca o escoamento do jogo (que cria líquido do nada) por um de volume finito. */
@Mixin(FlowingFluid.class)
public abstract class FlowingFluidMixin {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void aguareal$tick(Level level, BlockPos pos, FluidState state, CallbackInfo ci) {
        // Blocos encharcados, algas etc. continuam como no jogo normal.
        if (!(level.getBlockState(pos).getBlock() instanceof LiquidBlock)) return;
        ci.cancel();
        FlowingFluid fluid = (FlowingFluid) (Object) this;
        boolean lava = fluid.isSame(Fluids.LAVA);

        // Lava caindo na água vira pedra (os outros encontros o próprio jogo já resolve).
        if (lava && level.getFluidState(pos.below()).getType().isSame(Fluids.WATER)
                && level.getBlockState(pos.below()).getBlock() instanceof LiquidBlock) {
            level.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), 3);
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            level.levelEvent(1501, pos.below(), 0);
            return;
        }

        Flow.Space space = new Flow.Space() {
            @Override
            public int amount(int x, int y, int z) {
                BlockPos p = new BlockPos(x, y, z);
                if (!level.isInWorldBounds(p) || !level.hasChunkAt(p)) return -1;
                BlockState s = level.getBlockState(p);
                FluidState f = s.getFluidState();
                if (s.getBlock() instanceof LiquidBlock) return f.getType().isSame(fluid) ? f.getAmount() : -1;
                if (!f.isEmpty()) return -1;
                if (s.isAir()) return 0;
                Block b = s.getBlock();
                if (b instanceof DoorBlock || b instanceof SignBlock || b instanceof LadderBlock
                        || s.is(Blocks.SUGAR_CANE)) return -1;
                return s.canBeReplaced(fluid) ? 0 : -1;
            }

            @Override
            public void set(int x, int y, int z, int amount) {
                BlockPos p = new BlockPos(x, y, z);
                if (amount == 0) {
                    level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
                    return;
                }
                BlockState old = level.getBlockState(p);
                // Plantas e tochas levadas pela água viram item.
                if (!old.isAir() && !(old.getBlock() instanceof LiquidBlock)) level.destroyBlock(p, true);
                FluidState next = amount >= Flow.FULL ? fluid.getSource(false) : fluid.getFlowing(amount, false);
                level.setBlock(p, next.createLegacyBlock(), 3);
                level.scheduleTick(p, next.getType(), fluid.getTickDelay(level));
            }
        };
        Flow.step(space, pos.getX(), pos.getY(), pos.getZ(), lava ? 2 : 1, level.getRandom().nextInt(4));
    }
}
