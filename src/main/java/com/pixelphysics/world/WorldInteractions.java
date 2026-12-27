package com.pixelphysics.world;

import com.pixelphysics.core.Mat;
import com.pixelphysics.registry.ModBlocks;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Intercepta baldes e blocos granulares. Agachado (shift) tudo volta ao normal do jogo. */
public final class WorldInteractions {
    private WorldInteractions() {}

    public static void register() {
        UseItemCallback.EVENT.register(WorldInteractions::useBucket);
        UseBlockCallback.EVENT.register(WorldInteractions::placeGranular);
    }

    private static InteractionResultHolder<ItemStack> useBucket(Player player, Level level, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        Byte endless = ModBlocks.INFINITE.get(stack.getItem());
        boolean infinite = endless != null;
        byte mat = infinite ? endless
                : stack.is(Items.WATER_BUCKET) ? Mat.WATER : stack.is(Items.LAVA_BUCKET) ? Mat.LAVA : Mat.AIR;
        if (mat == Mat.AIR || player.isShiftKeyDown() || player.isSpectator()) return InteractionResultHolder.pass(stack);

        HitResult hit = player.pick(player.blockInteractionRange(), 1.0f, false);
        if (!(hit instanceof BlockHitResult block) || hit.getType() != HitResult.Type.BLOCK) {
            return InteractionResultHolder.pass(stack);
        }
        BlockPos target = target(level, block);
        if (!level.mayInteract(player, target)) return InteractionResultHolder.fail(stack);

        if (level instanceof ServerLevel server) {
            boolean ok = infinite && mat != Mat.SLIME ? MicroWorld.get(server).toggleSource(target, mat) : MicroWorld.get(server).pour(target, mat);
            if (!ok) return InteractionResultHolder.fail(stack);
            sound(level, target, mat == Mat.LAVA ? SoundEvents.BUCKET_EMPTY_LAVA : SoundEvents.BUCKET_EMPTY);
            if (!infinite) player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, new ItemStack(Items.BUCKET)));
            return InteractionResultHolder.consume(player.getItemInHand(hand));
        }
        return InteractionResultHolder.success(stack);
    }

    private static InteractionResult placeGranular(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
        ItemStack stack = player.getItemInHand(hand);
        byte mat = material(stack.getItem());
        if (mat == Mat.AIR || player.isShiftKeyDown() || player.isSpectator() || !player.mayBuild()) {
            return InteractionResult.PASS;
        }
        // Baús, fornalhas etc. continuam abrindo normalmente.
        BlockState clicked = level.getBlockState(hit.getBlockPos());
        if (clicked.getMenuProvider(level, hit.getBlockPos()) != null) return InteractionResult.PASS;

        BlockPos target = target(level, hit);
        if (!level.mayInteract(player, target)) return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!MicroWorld.get(server).pour(target, mat)) return InteractionResult.FAIL;
            sound(level, target, mat == Mat.SNOW ? SoundEvents.SNOW_PLACE : SoundEvents.SAND_PLACE);
            if (!player.getAbilities().instabuild) stack.shrink(1);
            return InteractionResult.CONSUME;
        }
        return InteractionResult.SUCCESS;
    }

    private static byte material(Item item) {
        if (item == Items.SAND) return Mat.SAND;
        if (item == Items.GRAVEL) return Mat.GRAVEL;
        if (item == Items.SNOW_BLOCK) return Mat.SNOW;
        if (item == Items.SLIME_BLOCK) return Mat.SLIME;
        return Mat.AIR;
    }

    private static BlockPos target(Level level, BlockHitResult hit) {
        BlockPos p = hit.getBlockPos();
        return level.getBlockState(p).canBeReplaced() ? p : p.relative(hit.getDirection());
    }

    private static void sound(Level level, BlockPos pos, SoundEvent event) {
        level.playSound(null, pos, event, SoundSource.BLOCKS, 1.0f, 1.0f);
    }
}
