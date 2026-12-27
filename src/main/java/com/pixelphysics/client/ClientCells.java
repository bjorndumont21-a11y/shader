package com.pixelphysics.client;

import com.pixelphysics.core.GreedyMesher;
import com.pixelphysics.core.Mat;
import com.pixelphysics.core.VoxelGrid;
import com.pixelphysics.core.Rle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Cópia no cliente dos blocos subdivididos, com a malha em cache. */
public final class ClientCells {
    public static final class Cell {
        public final BlockPos pos;
        public byte[] data;
        /** Malha atual; continua sendo desenhada enquanto a nova não fica pronta. */
        public List<GreedyMesher.Quad> mesh;
        public boolean stale = true;
        public boolean visible = true;
        public long checkedAt = Long.MIN_VALUE;

        Cell(BlockPos pos, byte[] data) {
            this.pos = pos;
            this.data = data;
        }
    }

    public static final Map<Long, Cell> CELLS = new HashMap<>();

    /** Muda a cada atualização, para recalcular os corpos de geleia. */
    public static int version;

    private ClientCells() {}

    /** A chave do servidor usa o mesmo formato de BlockPos.asLong(). */
    public static void update(long key, byte[] packed) {
        BlockPos pos = BlockPos.of(key);
        Cell old = CELLS.get(key);
        byte[] before = old == null ? new byte[4096] : old.data;
        byte[] after = packed.length == 0 ? new byte[4096] : Rle.decode(packed);
        if (packed.length == 0) {
            CELLS.remove(key);
        } else {
            Cell cell = new Cell(pos, after);
            if (old != null) {
                cell.mesh = old.mesh;
                cell.visible = old.visible;
                cell.checkedAt = old.checkedAt;
            }
            CELLS.put(key, cell);
        }
        // A geleia só é recalculada se o slime mudou.
        for (int i = 0; i < 4096; i++) {
            if ((before[i] == Mat.SLIME) != (after[i] == Mat.SLIME)) {
                version++;
                break;
            }
        }
        // Um vizinho só precisa ser refeito se a camada encostada nele mudou.
        for (Direction d : Direction.values()) {
            Cell n = CELLS.get(pos.relative(d).asLong());
            if (n != null && borderChanged(before, after, d)) n.stale = true;
        }
    }

    private static boolean borderChanged(byte[] a, byte[] b, Direction d) {
        int axis = d.getAxis() == Direction.Axis.X ? 0 : d.getAxis() == Direction.Axis.Y ? 1 : 2;
        int at = d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 15 : 0;
        for (int u = 0; u < 16; u++) {
            for (int v = 0; v < 16; v++) {
                int i = axis == 0 ? VoxelGrid.index(at, u, v)
                        : axis == 1 ? VoxelGrid.index(u, at, v) : VoxelGrid.index(u, v, at);
                if (a[i] != b[i]) return true;
            }
        }
        return false;
    }

    public static void clear() {
        version++;
        CELLS.clear();
    }
}
