package com.jams.relicforge.withheld.rigging.loft;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A counterweight arbor in the Fly Loft (Vault dungeons step 5): a cradle on the floor joined to every flown door in
 * its room. When the sandbags resting on it (on any arbor block it's joined to) reach its {@link #NEED}, the doors fly
 * out. Every bag that lands short of it makes the doors shudder.
 */
public class ArborBlock extends Block {
    /** Sandbags it needs (across the whole joined cradle). */
    public static final IntegerProperty NEED = IntegerProperty.create("need", 1, 4);

    public ArborBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(NEED, 2));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(NEED);
    }

    /** Weighs the cradle {@code pos} belongs to; opens its doors once it holds enough. */
    static void weigh(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel sl)) return;
        List<BlockPos> cradle = cradle(level, pos);
        int need = 1, bags = 0;
        for (BlockPos c : cradle) {
            need = Math.max(need, level.getBlockState(c).getValue(NEED));
            BlockPos up = c.above();
            while (level.getBlockState(up).getBlock() instanceof SandbagBlock && up.getY() - c.getY() <= 8) {
                bags++;
                up = up.above();
            }
        }
        BlockPos mid = cradle.get(0);
        sl.playSound(null, mid, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 1f, 0.5f + 0.15f * bags);
        if (bags < need) {
            com.jams.relicforge.withheld.stacks.Rooms.shudder(sl, mid, SoundEvents.WOOD_HIT);
            return;
        }
        if (com.jams.relicforge.withheld.stacks.Rooms.open(sl, mid, SoundEvents.PISTON_EXTEND))
            sl.playSound(null, mid, SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 1f, 0.6f);
    }

    /** Every arbor block joined to {@code pos} (at most 16). */
    static List<BlockPos> cradle(Level level, BlockPos pos) {
        List<BlockPos> out = new ArrayList<>();
        Deque<BlockPos> open = new ArrayDeque<>(List.of(pos));
        Set<BlockPos> seen = new HashSet<>(List.of(pos));
        while (!open.isEmpty() && out.size() < 16) {
            BlockPos p = open.poll();
            if (!(level.getBlockState(p).getBlock() instanceof ArborBlock)) continue;
            out.add(p);
            for (Direction d : Direction.Plane.HORIZONTAL) if (seen.add(p.relative(d))) open.add(p.relative(d));
        }
        return out;
    }
}
