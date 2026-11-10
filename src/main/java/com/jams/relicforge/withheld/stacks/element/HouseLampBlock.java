package com.jams.relicforge.withheld.stacks.element;

import com.jams.relicforge.withheld.stacks.Rooms;
import com.jams.relicforge.withheld.stacks.puzzle.PlateBlock;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

import java.util.Comparator;
import java.util.List;

/**
 * A House lamp on a wall (rf797, every wing's lamp room). A room's lamps are wired in a ring by their {@link #NUMBER}:
 * a hand on one turns it and the lamp either side of it over. All lit, the room's shutters lift. With five on the ring
 * every start can be solved.
 */
public class HouseLampBlock extends PlateBlock {
    public static final BooleanProperty LIT = BooleanProperty.create("lit");
    public static final IntegerProperty NUMBER = IntegerProperty.create("number", 0, 7);

    public HouseLampBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(LIT, false).setValue(NUMBER, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, LIT, NUMBER);
    }

    /** The room's lamps in ring order. */
    public static List<BlockPos> ring(Level level, BlockPos pos) {
        List<BlockPos> lamps = Rooms.find(level, pos, s -> s.getBlock() instanceof HouseLampBlock);
        lamps.sort(Comparator.comparingInt((BlockPos q) -> level.getBlockState(q).getValue(NUMBER)).thenComparingLong(BlockPos::asLong));
        return lamps;
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel sl)) return InteractionResult.SUCCESS;
        List<BlockPos> ring = ring(level, pos);
        int at = ring.indexOf(pos), n = ring.size();
        for (int d = -1; d <= 1; d++) {
            if (n < 3 && d != 0) continue;
            BlockPos q = ring.get(Math.floorMod(at + d, n));
            level.setBlock(q, level.getBlockState(q).cycle(LIT), Block.UPDATE_ALL);
        }
        level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.7f, state.getValue(LIT) ? 0.5f : 0.7f);
        for (BlockPos q : ring) if (!level.getBlockState(q).getValue(LIT)) return InteractionResult.CONSUME;
        level.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.7f, 1.4f);
        Rooms.open(sl, pos, SoundEvents.IRON_DOOR_OPEN);
        return InteractionResult.CONSUME;
    }
}
