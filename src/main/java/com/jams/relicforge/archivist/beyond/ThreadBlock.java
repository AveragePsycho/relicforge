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
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import org.joml.Vector3f;

/**
 * A thread in the dark between (Act 2): a cable of the Blight's light from an anchor to a limb of the Archivist, and the
 * web between anchors. Walkable, unbreakable; it goes dark when its anchor is cut ({@link #LIT} false). {@link #ANCHOR}
 * is the anchor whose cutting kills it; {@link #OWN} is the Archivist's own pale thread to the Font, which never dies.
 */
public class ThreadBlock extends Block {
    public static final int OWN = BeyondMap.ANCHORS;
    public static final IntegerProperty ANCHOR = IntegerProperty.create("anchor", 0, OWN);
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    public ThreadBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(ANCHOR, 0).setValue(LIT, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(ANCHOR, LIT);
    }

    public static int light(BlockState s) {
        return s.getValue(ANCHOR) == OWN ? 13 : s.getValue(LIT) ? 9 : 0;
    }

    /** A thread whose anchor was cut while its chunk was away goes dark the next time it's looked at. */
    @Override
    public boolean isRandomlyTicking(BlockState state) {
        return state.getValue(LIT) && state.getValue(ANCHOR) != OWN;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (BeyondState.cutNow(state.getValue(ANCHOR))) level.setBlock(pos, state.setValue(LIT, false), 2);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!state.getValue(LIT) || random.nextInt(14) != 0) return;
        boolean own = state.getValue(ANCHOR) == OWN;
        Vector3f c = own ? new Vector3f(1f, 0.95f, 0.8f) : new Vector3f(0.18f, 0.6f, 1f);
        level.addParticle(new DustParticleOptions(c, 0.7f), pos.getX() + random.nextDouble(), pos.getY() + 1.05,
                pos.getZ() + random.nextDouble(), 0, 0.02, 0);
    }
}
