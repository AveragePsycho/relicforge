package com.jams.relicforge.secret.lab;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A wing's mains valve (Jams 2026-11-04, "a working lab" step 1), set in a pipe gallery's wall where the wing's branch
 * rises: lit while the branch carries Mana; turned, the wing goes without till the floor re-files (secret.FloorMains).
 */
public class MainValveBlock extends LineValveBlock {
    public MainValveBlock(Properties p) {
        super(p);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (level instanceof ServerLevel server) com.jams.relicforge.secret.FloorMains.turn(server, pos, player);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
