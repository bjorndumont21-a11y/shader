package com.pixelphysics.piston;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Bloco invisível que dá colisão à haste e impede que coloquem blocos dentro dela. */
public class PistonFillerBlock extends Block {
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final BooleanProperty HEAD = BooleanProperty.create("head");

    public PistonFillerBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.UP).setValue(HEAD, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, HEAD);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction f = state.getValue(FACING);
        VoxelShape rod = switch (f.getAxis()) {
            case X -> Block.box(0, 6, 6, 16, 10, 10);
            case Y -> Block.box(6, 0, 6, 10, 16, 10);
            case Z -> Block.box(6, 6, 0, 10, 10, 16);
        };
        if (!state.getValue(HEAD)) return rod;
        VoxelShape plate = switch (f) {
            case DOWN -> Block.box(0, 0, 0, 16, 4, 16);
            case UP -> Block.box(0, 12, 0, 16, 16, 16);
            case NORTH -> Block.box(0, 0, 0, 16, 16, 4);
            case SOUTH -> Block.box(0, 0, 12, 16, 16, 16);
            case WEST -> Block.box(0, 0, 0, 4, 16, 16);
            case EAST -> Block.box(12, 0, 0, 16, 16, 16);
        };
        return Shapes.or(rod, plate);
    }
}
