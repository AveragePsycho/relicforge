package com.jams.relicforge.secret;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A service lift (secrets step 5): doors with no buttons, only a dial in the House Script, set into a wall that never
 * moves. Down to the Off-Plan floors from the Lobby or the Research Floor's testing wing ({@link OffPlan}); on a floor,
 * back up or on down. A Staff Lift's doors and marker block entity, its own ride.
 */
public class ServiceLiftBlock extends StaffLiftBlock {
    public ServiceLiftBlock(Properties p) {
        super(p);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        OffPlan.use(sp, state.getValue(HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos);
        return InteractionResult.CONSUME;
    }
}
