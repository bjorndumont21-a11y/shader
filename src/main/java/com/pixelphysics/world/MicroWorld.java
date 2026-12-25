package com.pixelphysics.world;

import com.pixelphysics.core.VoxelGrid;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Set;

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
        grid.solid = (x, y, z) -> {
            BlockPos p = new BlockPos(x, y, z);
            if (!level.isInWorldBounds(p) || !level.hasChunkAt(p)) return true;
            BlockState s = level.getBlockState(p);
            return !s.getCollisionShape(level, p).isEmpty() || !s.getFluidState().isEmpty();
        };
    }

    public void tick(ServerLevel level) {
        if (paused || grid.cells.isEmpty()) return;
        grid.tick(level.getGameTime());
        if (!grid.dirty.isEmpty()) setDirty();
    }

    public boolean pour(BlockPos p, byte mat) {
        boolean ok = grid.pour(p.getX(), p.getY(), p.getZ(), mat, 4096);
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
        return world;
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
        return tag;
    }
}
