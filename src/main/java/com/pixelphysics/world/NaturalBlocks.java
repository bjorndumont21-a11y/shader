package com.pixelphysics.world;

import com.pixelphysics.core.Mat;
import com.pixelphysics.core.VoxelGrid;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Água, lava, areia, cascalho e neve que já estão no mundo viram micro-pixels quando algo os perturba. */
public final class NaturalBlocks {
    /** Limite de blocos subdivididos por dimensão, para um oceano não travar o jogo. */
    private static final int MAX_CELLS = 600;
    public static boolean enabled = true;

    private NaturalBlocks() {}

    public static void register() {
        // A neve não cai sozinha no jogo: converte quando tiram o apoio.
        PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
            if (level instanceof ServerLevel server && server.getBlockState(pos.above()).is(Blocks.SNOW_BLOCK)) {
                tryConvert(server, pos.above());
            }
        });
    }

    private static byte material(BlockState s) {
        // Só fontes e blocos puros; nada de blocos encharcados.
        if (s.is(Blocks.WATER) && s.getFluidState().isSource()) return Mat.WATER;
        if (s.is(Blocks.LAVA) && s.getFluidState().isSource()) return Mat.LAVA;
        if (s.is(Blocks.SAND)) return Mat.SAND;
        if (s.is(Blocks.RED_SAND)) return Mat.RED_SAND;
        if (s.is(Blocks.GRAVEL)) return Mat.GRAVEL;
        if (s.is(Blocks.SNOW_BLOCK)) return Mat.SNOW;
        return Mat.AIR;
    }

    private static boolean room(ServerLevel level, MicroWorld world, BlockPos p) {
        if (!level.isInWorldBounds(p) || !level.hasChunkAt(p)) return false;
        BlockState s = level.getBlockState(p);
        if (!s.getFluidState().isEmpty() || !s.getCollisionShape(level, p).isEmpty()) return false;
        VoxelGrid.Cell c = world.grid.cell(p.getX(), p.getY(), p.getZ());
        return c == null || c.count < 2048;
    }

    /** Converte o bloco se ele puder realmente se mover. Retorna true se converteu. */
    public static boolean tryConvert(ServerLevel level, BlockPos pos) {
        if (!enabled || MicroWorld.paused) return false;
        BlockState state = level.getBlockState(pos);
        byte mat = material(state);
        if (mat == Mat.AIR) return false;
        MicroWorld world = MicroWorld.get(level);
        if (world.grid.cells.size() >= MAX_CELLS || world.grid.cell(pos.getX(), pos.getY(), pos.getZ()) != null) {
            return false;
        }
        boolean open = room(level, world, pos.below());
        if (Mat.isLiquid(mat)) {
            for (Direction d : Direction.Plane.HORIZONTAL) open |= room(level, world, pos.relative(d));
        }
        if (!open) return false;
        BlockPos p = pos.immutable();
        level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        if (!world.pour(p, mat)) {
            level.setBlock(p, state, Block.UPDATE_ALL);
            return false;
        }
        return true;
    }

    /** Conforme um bloco convertido esvazia, o que está encostado nele começa a descer também. */
    static void drain(ServerLevel level, MicroWorld world) {
        if (!enabled || level.getGameTime() % 10 != 0 || world.grid.cells.size() >= MAX_CELLS) return;
        java.util.List<BlockPos> wake = new java.util.ArrayList<>();
        for (VoxelGrid.Cell c : world.grid.cells.values()) {
            if (c.count >= 2048) continue;
            BlockPos p = new BlockPos(c.x, c.y, c.z);
            for (Direction d : Direction.values()) {
                if (d != Direction.DOWN) wake.add(p.relative(d));
            }
        }
        int converted = 0;
        for (BlockPos p : wake) {
            if (converted >= 4) break;
            if (level.isInWorldBounds(p) && level.hasChunkAt(p) && tryConvert(level, p)) converted++;
        }
    }
}
