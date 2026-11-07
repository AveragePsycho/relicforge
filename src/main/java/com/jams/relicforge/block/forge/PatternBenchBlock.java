package com.jams.relicforge.block.forge;

import com.jams.relicforge.workshop.Patterns;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * rf750: the Pattern Bench. Use it to press a mold from clay balls: any plain artifact mold, a blueprint's base mold
 * (the blueprint is pressed into it and spent), or a pattern the bench has learned ({@link Patterns}). Use it holding a
 * found pattern to teach it to the bench.
 */
public class PatternBenchBlock extends ForgePartBlock implements EntityBlock {
    public PatternBenchBlock(Properties properties, double[][] boxes) {
        super(properties, boxes);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PatternBenchBlockEntity(pos, state);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!level.isClientSide() && player instanceof ServerPlayer sp) Patterns.use(sp, pos);
        return InteractionResult.sidedSuccess(level.isClientSide());
    }
}
