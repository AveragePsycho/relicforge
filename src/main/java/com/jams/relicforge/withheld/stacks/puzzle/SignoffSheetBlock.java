package com.jams.relicforge.withheld.stacks.puzzle;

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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

import java.util.List;

/**
 * A works sign-off sheet (V2's wing, the Works in Progress): its number in tally marks. Signed in order, every sheet in
 * the room, the sheeting comes down; one out of order and the Clerk's rule tears every signature off again.
 */
public class SignoffSheetBlock extends PlateBlock {
    public static final IntegerProperty NUMBER = IntegerProperty.create("number", 1, 4);
    public static final BooleanProperty SIGNED = BooleanProperty.create("signed");

    public SignoffSheetBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(NUMBER, 1).setValue(SIGNED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, NUMBER, SIGNED);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel sl)) return InteractionResult.SUCCESS;
        if (state.getValue(SIGNED)) return InteractionResult.CONSUME;
        List<BlockPos> sheets = Rooms.find(level, pos, s -> s.getBlock() instanceof SignoffSheetBlock);
        int signed = 0;
        for (BlockPos q : sheets) if (level.getBlockState(q).getValue(SIGNED)) signed++;
        if (state.getValue(NUMBER) != signed + 1) {
            for (BlockPos q : sheets) level.setBlock(q, level.getBlockState(q).setValue(SIGNED, false), Block.UPDATE_ALL);
            level.playSound(null, pos, SoundEvents.BOOK_PUT, SoundSource.BLOCKS, 1f, 0.5f);
            level.playSound(null, pos, SoundEvents.WOOL_BREAK, SoundSource.BLOCKS, 0.8f, 1.4f);
            Rooms.shudder(sl, pos, SoundEvents.WOOL_HIT);
            return InteractionResult.CONSUME;
        }
        level.setBlock(pos, state.setValue(SIGNED, true), Block.UPDATE_ALL);
        level.playSound(null, pos, SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 1f, 0.9f + 0.1f * signed);
        if (signed + 1 >= sheets.size()) Rooms.open(sl, pos, SoundEvents.WOOL_BREAK);
        return InteractionResult.CONSUME;
    }
}
