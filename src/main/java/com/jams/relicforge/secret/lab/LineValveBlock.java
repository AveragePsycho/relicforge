package com.jams.relicforge.secret.lab;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A production line's power valve (Jams 2026-11-02, the alien lab step 4): lit while the line runs; turned, the line
 * winds down and stays down till the floor re-files (secret.ProductionLines). The House notices.
 */
public class LineValveBlock extends LabBlock {
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    public LineValveBlock(Properties p) {
        super(p, 3, 0, 3, 13, 16, 16);
        registerDefaultState(defaultBlockState().setValue(LIT, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        super.createBlockStateDefinition(b);
        b.add(LIT);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (level instanceof ServerLevel server) com.jams.relicforge.secret.ProductionLines.turn(server, pos, player);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
