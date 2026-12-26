package com.pixelphysics.client;

import com.pixelphysics.core.GreedyMesher;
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
        /** null = precisa refazer. */
        public List<GreedyMesher.Quad> mesh;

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
        version++;
        BlockPos pos = BlockPos.of(key);
        if (packed.length == 0) {
            CELLS.remove(key);
        } else {
            CELLS.put(key, new Cell(pos, Rle.decode(packed)));
        }
        for (Direction d : Direction.values()) {
            Cell n = CELLS.get(pos.relative(d).asLong());
            if (n != null) n.mesh = null;
        }
    }

    public static void clear() {
        version++;
        CELLS.clear();
    }
}
