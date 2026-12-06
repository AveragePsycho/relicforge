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
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

import java.util.List;

/**
 * A valve wheel on a pipe (V3's wing, the Crawlspace). Each one is either right or wrong for the pressure to go round
 * (its hidden {@link #WANT}); a wrong one hisses steam. Turn them till none hiss and the grates lift.
 */
public class ValveBlock extends PlateBlock {
    public static final BooleanProperty OPEN = BooleanProperty.create("open");
    public static final BooleanProperty WANT = BooleanProperty.create("want");
    /** Ticks between hisses. */
    static final int HISS = 30;

    public ValveBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(OPEN, false).setValue(WANT, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, OPEN, WANT);
    }

    static boolean right(BlockState s) {
        return s.getValue(OPEN) == s.getValue(WANT);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (!level.isClientSide && !old.is(this)) level.scheduleTick(pos, this, HISS + level.random.nextInt(HISS));
    }

    @Override
    @SuppressWarnings("deprecation")
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!right(state)) {
            Direction f = state.getValue(FACING);
            SceneFx.play(level, SceneVerb.PUFF, SceneLook.PIPE_HEAT, new Vec3(pos.getX() + 0.5 + f.getStepX() * 0.4, pos.getY() + 0.7, pos.getZ() + 0.5 + f.getStepZ() * 0.4), 0.225f, 2); // was CLOUD
            level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.4f, 1.6f);
        }
        level.scheduleTick(pos, this, HISS + random.nextInt(10));
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel sl)) return InteractionResult.SUCCESS;
        BlockState turned = state.cycle(OPEN);
        level.setBlock(pos, turned, Block.UPDATE_ALL);
        level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.8f, 0.6f);
        List<BlockPos> valves = Rooms.find(level, pos, s -> s.getBlock() instanceof ValveBlock);
        for (BlockPos q : valves) if (!right(level.getBlockState(q))) return InteractionResult.CONSUME;
        level.playSound(null, pos, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 1f, 0.5f);
        Rooms.open(sl, pos, SoundEvents.IRON_DOOR_OPEN);
        return InteractionResult.CONSUME;
    }
}
