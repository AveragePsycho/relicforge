package com.jams.relicforge.blight.block;

import com.jams.relicforge.blight.Holds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

/**
 * A Knot (part 2): a core bound in threads at the far end of a Hold's floor. Strike it and the floor turns on you; cut
 * it and the floor's seals open ({@link Holds#knotCut}).
 */
public class BlightKnotBlock extends Block {
    public BlightKnotBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(BlightBlocks.ASPECT, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlightBlocks.ASPECT);
    }

    @Override
    public void attack(BlockState state, Level level, BlockPos pos, Player player) {
        if (level instanceof ServerLevel server) Holds.knotStruck(server, pos, player);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (level instanceof ServerLevel server && !next.is(this)) {
            Holds.knotCut(server, pos);
            com.jams.relicforge.blight.Crucibles.conduitCut(server, pos); // a Crucible conduit's valve (rf263)
        }
        super.onRemove(state, level, pos, next, moved);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        for (int i = 0; i < 2; i++) BlightBlocks.flake(state, level, pos, random, 0.5 + random.nextDouble() * 0.8);
    }
}
