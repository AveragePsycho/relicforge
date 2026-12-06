package com.jams.relicforge.blight.block;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.blight.Tenders;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * A sleeping Tender (rf211; part 4 step 3): a plating panel with its seams lit as a star of its Hive's symmetry, the
 * creature folded flat in the wall. When there's work it splits along the seams and walks out (blight/Tenders); broken
 * out of the wall while it sleeps, it dies in it and leaves nothing. Out of the wall (rf222) it leaves its panel behind
 * as an empty socket ({@link #EMPTY}), and comes back to fold into it again when its work is done.
 */
public class BlightSleeperBlock extends BlightLitBlock {
    /** Its arms: its Hive's symmetry order. */
    public static final IntegerProperty ARMS = IntegerProperty.create("arms", 3, 7);
    /** Its Tender is out: the panel is a hollow socket waiting for it (rf222). */
    public static final net.minecraft.world.level.block.state.properties.BooleanProperty EMPTY =
            net.minecraft.world.level.block.state.properties.BooleanProperty.create("empty");

    public BlightSleeperBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(BlightBlocks.ASPECT, 0).setValue(ARMS, 6).setValue(EMPTY, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlightBlocks.ASPECT, ARMS, EMPTY);
    }

    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (level instanceof ServerLevel sl && !state.getValue(EMPTY)) {
            // It dies in the wall: a click, its light going out.
            sl.playSound(null, pos, SoundEvents.SCULK_SHRIEKER_BREAK, SoundSource.HOSTILE, 0.8f, 1.6f);
            SceneFx.play(sl, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5), 0.45f, 1); // was SCULK_SOUL
        }
        super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
        if (!now.is(this) && level instanceof ServerLevel sl) Tenders.sleeperGone(sl, pos);
        super.onRemove(state, level, pos, now, moved);
    }
}
