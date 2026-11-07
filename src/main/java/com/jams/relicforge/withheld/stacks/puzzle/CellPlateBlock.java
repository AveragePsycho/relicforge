package com.jams.relicforge.withheld.stacks.puzzle;

import com.jams.relicforge.withheld.stacks.Rooms;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
 * A cell plate (V7's wing, Off the Plan): a cell number by a door that isn't one. Press any plate and you're filed
 * somewhere else in the room; only the cell numbered as many as there are plates (one more than you'd counted, its
 * plate hidden) lets the shutters up.
 */
public class CellPlateBlock extends PlateBlock {
    public static final IntegerProperty NUMBER = IntegerProperty.create("number", 1, 6);

    public CellPlateBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(NUMBER, 1));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, NUMBER);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        int plates = Rooms.find(level, pos, s -> s.getBlock() instanceof CellPlateBlock).size();
        level.playSound(null, pos, SoundEvents.STONE_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.8f, 0.6f);
        if (state.getValue(NUMBER) == plates) {
            Rooms.open(sl, pos, SoundEvents.CHISELED_BOOKSHELF_INSERT);
            return InteractionResult.CONSUME;
        }
        // Re-filed: somewhere else on the room's floor.
        int[] b = Rooms.box(level, pos);
        for (int i = 0; i < 16; i++) {
            BlockPos q = new BlockPos(b[0] + 1 + sl.random.nextInt(Math.max(1, b[3] - b[0] - 1)), b[1] + 1,
                    b[2] + 1 + sl.random.nextInt(Math.max(1, b[5] - b[2] - 1)));
            if (!level.getBlockState(q).isAir() || !level.getBlockState(q.above()).isAir()) continue;
            level.playSound(null, sp.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 1f, 0.6f);
            sp.teleportTo(q.getX() + 0.5, q.getY(), q.getZ() + 0.5);
            level.playSound(null, q, SoundEvents.BOOK_PUT, SoundSource.BLOCKS, 1f, 0.6f);
            break;
        }
        Rooms.shudder(sl, pos, SoundEvents.CHISELED_BOOKSHELF_PICKUP);
        return InteractionResult.CONSUME;
    }
}
