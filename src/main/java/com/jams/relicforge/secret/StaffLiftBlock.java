package com.jams.relicforge.secret;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A Staff Lift (secrets step 4): steel doors set into a border wall of the Lobby (borders never move, so neither does
 * it), two blocks tall. While the world's Research seal is shut it's a dead lift: a press gets a dull knock and nothing
 * more. Once it's open, the doors take you down to the Research Floor; the one on the floor takes you back up. It keeps
 * a block entity only so the Backrooms' rebuilds and shifts step round it.
 */
public class StaffLiftBlock extends BaseEntityBlock {

    // Plan 07 (block feel): turns with a structure or schematic (block.Turn).
    @Override
    @SuppressWarnings("deprecation")
    public net.minecraft.world.level.block.state.BlockState rotate(net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.block.Rotation rotation) {
        return com.jams.relicforge.block.Turn.rotate(state, rotation);
    }

    @Override
    @SuppressWarnings("deprecation")
    public net.minecraft.world.level.block.state.BlockState mirror(net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.block.Mirror mirror) {
        return com.jams.relicforge.block.Turn.mirror(state, mirror);
    }
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;

    public StaffLiftBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(HALF, DoubleBlockHalf.LOWER));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, HALF);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        BlockPos lower = state.getValue(HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
        if (Sampler.is(level)) {
            Seals.panel(sp, lower, com.jams.relicforge.core.secret.SealRules.Site.STAFF_LIFT);   // a Sampler station (rf675)
        } else if (ResearchFloor.is(level)) {
            ResearchFloor.leave(sp);
            level.playSound(null, pos, com.jams.relicforge.secret.BuildingSounds.CHIME, SoundSource.BLOCKS, 0.6f, 1.2f);
        } else if (ResearchFloor.reachable(sp.server)) {
            ResearchFloor.enter(sp, lower);
        } else {
            // Step 6: the shut lift is the Research seal's site: its House Script panel.
            Seals.panel(sp, lower, com.jams.relicforge.core.secret.SealRules.Site.STAFF_LIFT);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new StaffLiftBlockEntity(pos, state);
    }
}
