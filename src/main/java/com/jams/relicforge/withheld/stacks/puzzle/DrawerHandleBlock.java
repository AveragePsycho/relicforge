package com.jams.relicforge.withheld.stacks.puzzle;

import com.jams.relicforge.withheld.rigging.loft.DeckBlock;
import com.jams.relicforge.withheld.rigging.loft.FlownDecks;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A drawer's handle (V8's wing): it faces out of its drawer; a pull slides the drawer out, the next back in. */
public class DrawerHandleBlock extends PlateBlock implements DeckBlock.Haul {
    /** Whether its drawer is out (so the next pull pushes it back in). */
    public static final BooleanProperty OUT = BooleanProperty.create("out");

    public DrawerHandleBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(OUT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, OUT);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getCollisionShape(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return Shapes.empty();
    }

    @Override
    public BlockPos onto(BlockState state, BlockPos pos) {
        return pos.relative(state.getValue(FACING).getOpposite());
    }

    @Override
    public Direction way(BlockState state) {
        return state.getValue(OUT) ? state.getValue(FACING).getOpposite() : state.getValue(FACING);
    }

    @Override
    public BlockState turned(BlockState state) {
        return state.cycle(OUT);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel sl)) return InteractionResult.SUCCESS;
        if (!FlownDecks.haul(sl, pos, state, this)) level.playSound(null, pos, SoundEvents.CHISELED_BOOKSHELF_PICKUP, SoundSource.BLOCKS, 0.6f, 0.5f);
        return InteractionResult.CONSUME;
    }
}
