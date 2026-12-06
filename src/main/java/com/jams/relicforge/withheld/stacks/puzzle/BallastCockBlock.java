package com.jams.relicforge.withheld.stacks.puzzle;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.withheld.stacks.Rooms;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A ballast cock (V5's wing, the Compartments): turned, it floods its compartment up to just under itself, or blows
 * it dry again. Every cock in the room turns together. Some compartments are only crossed afloat.
 */
public class BallastCockBlock extends PlateBlock {
    public static final BooleanProperty FLOODED = BooleanProperty.create("flooded");

    public BallastCockBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(FLOODED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, FLOODED);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel sl)) return InteractionResult.SUCCESS;
        boolean flood = !state.getValue(FLOODED);
        int[] b = Rooms.box(level, pos);
        // The highest cock in the room sets the waterline: it floods to the row under that cock.
        int line = pos.getY() - 1;
        for (BlockPos q : Rooms.find(level, pos, s -> s.getBlock() instanceof BallastCockBlock)) {
            line = Math.max(line, q.getY() - 1);
            level.setBlock(q, level.getBlockState(q).setValue(FLOODED, flood), Block.UPDATE_ALL);
        }
        BlockState water = Blocks.WATER.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
        for (BlockPos q : BlockPos.betweenClosed(b[0] + 1, b[1] + 1, b[2] + 1, b[3] - 1, Math.min(line, b[4] - 1), b[5] - 1)) {
            BlockState s = level.getBlockState(q);
            if (flood ? s.isAir() : s.is(Blocks.WATER)) sl.setBlock(q, flood ? water : air, Block.UPDATE_CLIENTS);
        }
        level.playSound(null, pos, flood ? SoundEvents.BUCKET_EMPTY : SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, SoundSource.BLOCKS, 1.2f, 0.5f);
        level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.8f, 0.5f);
        SceneFx.play(sl, SceneVerb.BURST, SceneLook.BRINE, new Vec3((b[0] + b[3]) / 2.0, b[1] + 2, (b[2] + b[5]) / 2.0), (float) Math.max(0.2, Math.max((b[3] - b[0]) / 3.0, (b[5] - b[2]) / 3.0) * 1.5), 15); // was flood ? SPLASH : BUBBLE_POP
        return InteractionResult.CONSUME;
    }
}
