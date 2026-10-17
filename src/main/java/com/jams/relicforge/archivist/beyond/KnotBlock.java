package com.jams.relicforge.archivist.beyond;

import com.jams.relicforge.core.archivist.beyond.BeyondMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import org.joml.Vector3f;

/**
 * One of an anchor's knots (Act 2, W1): where the threads are tied. Break every knot of an anchor and it's cut, and
 * its limb is the Blight's no longer; thread-tenders come to tie a broken one back. However it goes (a pick, a blast,
 * a power), {@link Beyond#knotBroken} hears of it.
 */
public class KnotBlock extends Block {
    public static final IntegerProperty ANCHOR = IntegerProperty.create("anchor", 0, BeyondMap.ANCHORS - 1);
    public static final IntegerProperty KNOT = IntegerProperty.create("knot", 0, BeyondMap.KNOTS - 1);

    public KnotBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(ANCHOR, 0).setValue(KNOT, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(ANCHOR, KNOT);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (level instanceof ServerLevel server && !next.is(this))
            Beyond.knotBroken(server, state.getValue(ANCHOR), state.getValue(KNOT), pos);
        super.onRemove(state, level, pos, next, moved);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(4) != 0) return;
        level.addParticle(new DustParticleOptions(new Vector3f(0.18f, 0.6f, 1f), 1.0f), pos.getX() + random.nextDouble(),
                pos.getY() + random.nextDouble(), pos.getZ() + random.nextDouble(), 0, 0, 0);
    }
}
