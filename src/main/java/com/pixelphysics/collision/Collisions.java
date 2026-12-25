package com.pixelphysics.collision;

import com.pixelphysics.core.Mat;
import com.pixelphysics.world.MicroWorld;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Hitbox e contato pixel a pixel, no servidor e no cliente. */
public final class Collisions {
    public interface Lookup {
        byte get(int x, int y, int z);
    }

    /** O cliente registra aqui como ler os seus micro-pixels. */
    public static Function<Level, Lookup> clientLookup = level -> null;

    private Collisions() {}

    private static Lookup lookup(Level level) {
        if (level instanceof ServerLevel server) {
            MicroWorld world = MicroWorld.get(server);
            return world.grid.cells.isEmpty() ? null : world.grid::get;
        }
        return level.isClientSide ? clientLookup.apply(level) : null;
    }

    private static int lo(double v) {
        return (int) Math.floor(v * 16);
    }

    private static int hi(double v) {
        return (int) Math.ceil(v * 16);
    }

    /** Caixas dos micro-pixels sólidos na área. Líquidos não entram (senão daria para andar na água). */
    public static List<VoxelShape> shapes(Level level, AABB area) {
        List<VoxelShape> out = new ArrayList<>();
        Lookup l = lookup(level);
        if (l == null || area.getXsize() > 8 || area.getYsize() > 8 || area.getZsize() > 8) return out;
        int x1 = hi(area.maxX);
        for (int y = lo(area.minY); y < hi(area.maxY); y++) {
            for (int z = lo(area.minZ); z < hi(area.maxZ); z++) {
                int start = 0;
                boolean run = false;
                for (int x = lo(area.minX); x <= x1; x++) {
                    byte m = x < x1 ? l.get(x, y, z) : Mat.AIR;
                    boolean solid = m != Mat.AIR && !Mat.isLiquid(m);
                    if (solid && !run) {
                        start = x;
                        run = true;
                    } else if (!solid && run) {
                        out.add(Shapes.create(new AABB(start / 16.0, y / 16.0, z / 16.0,
                                x / 16.0, (y + 1) / 16.0, (z + 1) / 16.0)));
                        run = false;
                    }
                }
            }
        }
        return out;
    }

    /** Quantos micro-pixels de um material estão dentro da caixa. */
    public static int count(Level level, AABB box, byte mat) {
        Lookup l = lookup(level);
        if (l == null) return 0;
        int n = 0;
        for (int y = lo(box.minY); y < hi(box.maxY); y++)
            for (int z = lo(box.minZ); z < hi(box.maxZ); z++)
                for (int x = lo(box.minX); x < hi(box.maxX); x++)
                    if (l.get(x, y, z) == mat) n++;
        return n;
    }
}
