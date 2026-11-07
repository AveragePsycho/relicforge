package com.jams.relicforge.withheld.rigging.loft;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;

/**
 * A pin rail on a Fly Loft catwalk (Vault dungeons step 5): pull its pin and the nearest sandbag still hanging lets go
 * and drops. Once pulled it stays pulled until the wing grows again.
 */
public class PinRailBlock extends HorizontalDirectionalBlock {
    public static final BooleanProperty PULLED = BlockStateProperties.TRIGGERED;
    /** How far it reaches for a sandbag: across and up or down. */
    static final int REACH = 10, REACH_UP = 12;
    private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 10, 15);

    public PinRailBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PULLED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, PULLED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (state.getValue(PULLED)) {
            level.playSound(null, pos, SoundEvents.WOODEN_BUTTON_CLICK_OFF, SoundSource.BLOCKS, 0.6f, 0.6f);
            return InteractionResult.CONSUME;
        }
        level.setBlock(pos, state.setValue(PULLED, true), Block.UPDATE_ALL);
        level.playSound(null, pos, SoundEvents.WOODEN_TRAPDOOR_OPEN, SoundSource.BLOCKS, 1f, 0.5f);
        BlockPos bag = hanging(level, pos);
        if (bag != null) {
            level.playSound(null, bag, SoundEvents.LEASH_KNOT_BREAK, SoundSource.BLOCKS, 1f, 0.7f);
            FallingBlockEntity.fall(level, bag, level.getBlockState(bag));
        }
        return InteractionResult.CONSUME;
    }

    /** The nearest sandbag hanging free (on a chain, nothing under it) within reach, or null. */
    @Nullable
    static BlockPos hanging(Level level, BlockPos from) {
        BlockPos best = null;
        double near = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(from.offset(-REACH, -REACH_UP, -REACH), from.offset(REACH, REACH_UP, REACH))) {
            if (!(level.getBlockState(p).getBlock() instanceof SandbagBlock)) continue;
            if (!level.getBlockState(p.above()).is(Blocks.CHAIN) || !level.getBlockState(p.below()).isAir()) continue;
            double d = p.distSqr(from);
            if (d < near) {
                near = d;
                best = p.immutable();
            }
        }
        return best;
    }
}
