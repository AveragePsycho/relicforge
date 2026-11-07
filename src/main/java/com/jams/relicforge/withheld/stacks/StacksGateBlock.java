package com.jams.relicforge.withheld.stacks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A locked gate in a Vault's wing (Vault dungeons step 4): a lattice of House alloy across a doorway, numbered for
 * its key ({@link #KEY}, 0 to 3). A hand holding that key opens the whole gate; nothing else does, and it can't be
 * broken.
 */
public class StacksGateBlock extends Block {
    public static final IntegerProperty KEY = IntegerProperty.create("key", 0, 3);

    public StacksGateBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(KEY, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(KEY);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        Stacks.gate(sp, pos, state.getValue(KEY));
        return InteractionResult.CONSUME;
    }

    /** Every gate block joined to {@code pos} (the whole doorway), at most 64. */
    static java.util.List<BlockPos> whole(Level level, BlockPos pos) {
        java.util.List<BlockPos> out = new java.util.ArrayList<>();
        java.util.Deque<BlockPos> open = new java.util.ArrayDeque<>(java.util.List.of(pos));
        java.util.Set<BlockPos> seen = new java.util.HashSet<>(java.util.List.of(pos));
        while (!open.isEmpty() && out.size() < 64) {
            BlockPos p = open.poll();
            if (!(level.getBlockState(p).getBlock() instanceof StacksGateBlock)) continue;
            out.add(p);
            for (Direction d : Direction.values()) if (seen.add(p.relative(d))) open.add(p.relative(d));
        }
        return out;
    }
}
