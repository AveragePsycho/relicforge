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

/** The Staff Lounge's door: no handle, set into a Lobby border wall ({@link Lounge}). A Staff Lift's marker, its own way in. */
public class LoungeDoorBlock extends StaffLiftBlock {
    public LoungeDoorBlock(Properties p) {
        super(p);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        Lounge.use(sp, state.getValue(HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos);
        return InteractionResult.CONSUME;
    }
}
