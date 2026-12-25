package com.pixelphysics.piston;

import com.pixelphysics.core.Easing;
import com.pixelphysics.core.VoxelGrid;
import com.pixelphysics.registry.ModBlocks;
import com.pixelphysics.world.MicroWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.HashSet;

public class StretchPistonBlockEntity extends BlockEntity {
    private static final int MAX_PUSH = 12;

    private float from, to;
    private int elapsed, duration;
    /** Quantos blocos à frente estão ocupados pela haste. */
    private int occupied;
    /** Sinal com o qual a haste travou; só tenta de novo se o sinal mudar. */
    private int blockedSignal = -1;
    /** Distância até o bloco de slime preso entre dois pistões grudentos (0 = nenhum). */
    private int goo;

    public int goo() {
        return goo;
    }

    public StretchPistonBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.PISTON_ENTITY, pos, state);
    }

    public float visualLength(float partialTick) {
        float t = elapsed >= duration ? duration : elapsed + partialTick;
        return Easing.visualLength(from, to, t, duration);
    }

    public static void clientTick(Level level, BlockPos pos, BlockState state, StretchPistonBlockEntity be) {
        if (be.elapsed < be.duration) be.elapsed++;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, StretchPistonBlockEntity be) {
        be.tickServer((ServerLevel) level, pos, state);
    }

    private void tickServer(ServerLevel level, BlockPos pos, BlockState state) {
        Direction facing = state.getValue(StretchPistonBlock.FACING);
        boolean sticky = ((StretchPistonBlock) state.getBlock()).sticky;

        if (elapsed < duration) {
            elapsed++;
            float length = Easing.length(from, to, elapsed, duration);
            int needed = (int) Math.ceil(length - 0.001f);
            while (occupied < needed) {
                if (!extendInto(level, pos, facing, occupied + 1)) {
                    blockedSignal = level.getBestNeighborSignal(pos);
                    stopHere();
                    return;
                }
                occupied++;
            }
            while (occupied > needed) {
                retractFrom(level, pos, facing, occupied, sticky);
                occupied--;
            }
            if (elapsed >= duration) stopHere();
            setChanged();
            return;
        }

        int signal = level.getBestNeighborSignal(pos);
        if (signal == blockedSignal) return;
        blockedSignal = -1;
        int target = signal >= 15 ? 16 : signal;
        if (target != occupied) {
            from = occupied;
            to = target;
            elapsed = 0;
            duration = Math.max(8, Math.abs(target - occupied) * 3);
            level.playSound(null, pos, target > occupied ? SoundEvents.PISTON_EXTEND : SoundEvents.PISTON_CONTRACT,
                    SoundSource.BLOCKS, 0.5f, 0.8f);
            sync();
        }
    }

    private void stopHere() {
        from = to = occupied;
        elapsed = duration = 0;
        sync();
    }

    private static boolean movable(Level level, BlockPos pos, BlockState state) {
        if (state.getDestroySpeed(level, pos) < 0 || state.hasBlockEntity()) return false;
        if (state.is(Blocks.OBSIDIAN) || state.is(Blocks.CRYING_OBSIDIAN) || state.is(Blocks.RESPAWN_ANCHOR)) return false;
        PushReaction r = state.getPistonPushReaction();
        return r == PushReaction.NORMAL || r == PushReaction.PUSH_ONLY;
    }

    private static boolean usable(ServerLevel level, BlockPos pos) {
        return level.isInWorldBounds(pos) && level.hasChunkAt(pos);
    }

    private static long key(BlockPos p) {
        return VoxelGrid.key(p.getX(), p.getY(), p.getZ());
    }

    /** Prepara o bloco k à frente: empurra blocos, micro-pixels e entidades, depois ocupa. */
    private boolean extendInto(ServerLevel level, BlockPos base, Direction facing, int k) {
        if (goo > 0 && k >= goo) goo = 0;
        BlockPos p = base.relative(facing, k);
        if (!usable(level, p)) return false;
        MicroWorld micro = MicroWorld.get(level);
        BlockState state = level.getBlockState(p);
        if (!state.canBeReplaced() && !pushChain(level, micro, p, facing)) return false;
        if (!micro.displace(p, Set.of())) return false;

        for (Entity e : level.getEntities((Entity) null, new AABB(p), e -> !e.isSpectator())) {
            e.teleportTo(e.getX() + facing.getStepX(), e.getY() + facing.getStepY(), e.getZ() + facing.getStepZ());
        }

        if (k > 1) setHead(level, base.relative(facing, k - 1), false);
        level.setBlock(p, ModBlocks.PISTON_FILLER.defaultBlockState()
                .setValue(PistonFillerBlock.FACING, facing)
                .setValue(PistonFillerBlock.HEAD, true), Block.UPDATE_ALL);
        return true;
    }

    private boolean pushChain(ServerLevel level, MicroWorld micro, BlockPos start, Direction facing) {
        List<BlockPos> chain = new ArrayList<>();
        BlockPos p = start;
        while (true) {
            if (!usable(level, p)) return false;
            BlockState s = level.getBlockState(p);
            if (s.canBeReplaced()) break;
            if (s.getPistonPushReaction() == PushReaction.DESTROY) {
                level.destroyBlock(p, true);
                break;
            }
            if (!movable(level, p, s) || chain.size() >= MAX_PUSH) return false;
            chain.add(p);
            p = p.relative(facing);
        }
        Set<Long> blocked = new HashSet<>();
        for (BlockPos c : chain) blocked.add(key(c));
        if (!chain.isEmpty() && !micro.displace(p, blocked)) return false;

        // Do mais distante para o mais próximo, para não duplicar blocos.
        for (int i = chain.size() - 1; i >= 0; i--) {
            BlockPos src = chain.get(i);
            level.setBlock(src.relative(facing), level.getBlockState(src), Block.UPDATE_ALL);
        }
        if (!chain.isEmpty()) level.setBlock(start, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        return true;
    }

    private void retractFrom(ServerLevel level, BlockPos base, Direction facing, int k, boolean sticky) {
        BlockPos p = base.relative(facing, k);
        if (level.getBlockState(p).is(ModBlocks.PISTON_FILLER)) level.removeBlock(p, false);
        if (k > 1) setHead(level, base.relative(facing, k - 1), true);
        if (!sticky) return;

        BlockPos q = base.relative(facing, k + 1);
        if (!usable(level, q)) return;
        BlockState s = level.getBlockState(q);
        if (s.is(Blocks.SLIME_BLOCK) && hasPartner(level, q, facing)) {
            goo = k + 1; // o slime fica no lugar e estica
            return;
        }
        if (s.canBeReplaced() || !movable(level, q, s) || s.getPistonPushReaction() != PushReaction.NORMAL) return;
        if (!MicroWorld.get(level).displace(p, Set.of())) return;
        level.setBlock(p, s, Block.UPDATE_ALL);
        level.removeBlock(q, false);
    }

    /** Há outro pistão grudento do lado oposto do slime, apontando para cá? */
    private static boolean hasPartner(ServerLevel level, BlockPos slime, Direction facing) {
        for (int i = 1; i <= 17; i++) {
            BlockPos p = slime.relative(facing, i);
            if (!usable(level, p)) return false;
            BlockState s = level.getBlockState(p);
            if (s.is(ModBlocks.STICKY_STRETCH_PISTON)) {
                return s.getValue(StretchPistonBlock.FACING) == facing.getOpposite();
            }
        }
        return false;
    }

    private static void setHead(Level level, BlockPos pos, boolean head) {
        BlockState s = level.getBlockState(pos);
        if (s.is(ModBlocks.PISTON_FILLER)) {
            level.setBlock(pos, s.setValue(PistonFillerBlock.HEAD, head), Block.UPDATE_ALL);
        }
    }

    void removeFillers(Level level, Direction facing) {
        if (level.isClientSide) return;
        for (int k = 1; k <= occupied; k++) {
            BlockPos p = worldPosition.relative(facing, k);
            if (level.getBlockState(p).is(ModBlocks.PISTON_FILLER)) level.removeBlock(p, false);
        }
        occupied = 0;
    }

    private void sync() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putFloat("from", from);
        tag.putFloat("to", to);
        tag.putInt("elapsed", elapsed);
        tag.putInt("duration", duration);
        tag.putInt("occupied", occupied);
        tag.putInt("goo", goo);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        from = tag.getFloat("from");
        to = tag.getFloat("to");
        elapsed = tag.getInt("elapsed");
        duration = tag.getInt("duration");
        occupied = tag.getInt("occupied");
        goo = tag.getInt("goo");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
