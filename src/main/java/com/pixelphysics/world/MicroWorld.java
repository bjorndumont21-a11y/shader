package com.pixelphysics.world;

import com.pixelphysics.core.Mat;
import com.pixelphysics.core.VoxelGrid;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Os micro-voxels de uma dimensão, salvos junto com o mundo. */
public class MicroWorld extends SavedData {
    public static boolean paused = false;

    public final VoxelGrid grid = new VoxelGrid();

    private static final SavedData.Factory<MicroWorld> FACTORY =
            new SavedData.Factory<>(MicroWorld::new, MicroWorld::load, null);

    public static MicroWorld get(ServerLevel level) {
        MicroWorld world = level.getDataStorage().computeIfAbsent(FACTORY, "pixelphysics_voxels");
        world.bind(level);
        return world;
    }

    private void bind(ServerLevel level) {
        grid.solid = new VoxelGrid.Solid() {
            @Override
            public boolean isSolid(int x, int y, int z) {
                BlockPos p = new BlockPos(x, y, z);
                if (!level.isInWorldBounds(p) || !level.hasChunkAt(p)) return true;
                BlockState s = level.getBlockState(p);
                return !s.getFluidState().isEmpty() || Block.isShapeFullBlock(s.getCollisionShape(level, p));
            }

            @Override
            public long[] partial(int x, int y, int z) {
                BlockPos p = new BlockPos(x, y, z);
                if (!level.isInWorldBounds(p) || !level.hasChunkAt(p)) return null;
                BlockState s = level.getBlockState(p);
                VoxelShape shape = s.getCollisionShape(level, p);
                if (shape.isEmpty() || Block.isShapeFullBlock(shape)) return null;
                return SHAPES.computeIfAbsent(s, k -> pixels(shape));
            }
        };
    }

    private static final Map<BlockState, long[]> SHAPES = new ConcurrentHashMap<>();

    /** Converte a forma de colisão de um bloco em pixels ocupados. */
    private static long[] pixels(VoxelShape shape) {
        long[] bits = new long[64];
        for (AABB box : shape.toAabbs()) {
            for (int y = 0; y < 16; y++)
                for (int z = 0; z < 16; z++)
                    for (int x = 0; x < 16; x++) {
                        if (box.contains((x + 0.5) / 16, (y + 0.5) / 16, (z + 0.5) / 16)) {
                            int i = VoxelGrid.index(x, y, z);
                            bits[i >> 6] |= 1L << (i & 63);
                        }
                    }
        }
        return bits;
    }

    public void tick(ServerLevel level) {
        if (paused || (grid.cells.isEmpty() && grid.sources.isEmpty())) return;
        NaturalBlocks.drain(level, this);
        grid.budgetNanos = 8_000_000; // no máximo ~8 ms por tick, para não roubar FPS
        grid.tick(level.getGameTime());
        for (double[] p : grid.splashes) {
            level.sendParticles(p[3] == Mat.LAVA ? ParticleTypes.LAVA : ParticleTypes.SPLASH,
                    p[0], p[1] + 0.05, p[2], 1, 0.08, 0.02, 0.08, 0.1);
        }
        if (!grid.dirty.isEmpty()) setDirty();
    }

    public boolean pour(BlockPos p, byte mat) {
        boolean ok = grid.pour(p.getX(), p.getY(), p.getZ(), mat, 4096);
        if (ok) setDirty();
        return ok;
    }

    public boolean toggleSource(BlockPos p, byte mat) {
        boolean ok = grid.toggleSource(p.getX(), p.getY(), p.getZ(), mat);
        if (ok) setDirty();
        return ok;
    }

    public boolean displace(BlockPos p, Set<Long> blocked) {
        grid.flushChanges();
        boolean ok = grid.displace(p.getX(), p.getY(), p.getZ(), blocked);
        grid.flushChanges();
        setDirty();
        return ok;
    }

    public int clear(BlockPos p, int radius) {
        int n = grid.clear(p.getX(), p.getY(), p.getZ(), radius);
        setDirty();
        return n;
    }

    private static MicroWorld load(CompoundTag tag, HolderLookup.Provider registries) {
        MicroWorld world = new MicroWorld();
        ListTag list = tag.getList("cells", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag c = list.getCompound(i);
            world.grid.load(c.getInt("x"), c.getInt("y"), c.getInt("z"), c.getByteArray("data"));
        }
        for (int[] s : tag.getIntArray("sources").length == 0 ? new int[0][] : split(tag.getIntArray("sources"))) {
            world.grid.sources.put(VoxelGrid.key(s[0], s[1], s[2]), s);
        }
        return world;
    }

    private static int[][] split(int[] flat) {
        int[][] out = new int[flat.length / 4][4];
        for (int i = 0; i < out.length * 4; i++) out[i / 4][i % 4] = flat[i];
        return out;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (VoxelGrid.Cell cell : grid.cells.values()) {
            CompoundTag c = new CompoundTag();
            c.putInt("x", cell.x);
            c.putInt("y", cell.y);
            c.putInt("z", cell.z);
            c.putByteArray("data", cell.v.clone());
            list.add(c);
        }
        tag.put("cells", list);
        tag.putIntArray("sources", grid.sources.values().stream().flatMapToInt(java.util.Arrays::stream).toArray());
        return tag;
    }
}
