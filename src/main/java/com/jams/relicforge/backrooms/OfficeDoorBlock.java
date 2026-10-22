package com.jams.relicforge.backrooms;

import com.jams.relicforge.dimension.DimensionTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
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
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * An office door set flush in a Backrooms wall. Nearly all of them are locked; now and then one
 * isn't, and it opens onto where you came from ({@link #EXIT}), or onto another level of the
 * Backrooms ({@link #PASSAGE}, rf150). They look the same: you have to try them. The deeper levels
 * hang their own doors (a stairwell's, a boiler room's, a changing room's) on this same block.
 */
public class OfficeDoorBlock extends Block {
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
    /** The side the door is on; from behind it's just wallpaper ({@link #PATTERN}). */
    public static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty EXIT = BooleanProperty.create("exit");
    public static final net.minecraft.world.level.block.state.properties.IntegerProperty PATTERN = WallpaperBlock.PATTERN;
    /** Hung upside down (the upside-down room). */
    public static final BooleanProperty FLIPPED = BooleanProperty.create("flipped");
    /** Opens onto another level (see {@link BackroomsPassages}). */
    public static final BooleanProperty PASSAGE = BooleanProperty.create("passage");

    public OfficeDoorBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(HALF, DoubleBlockHalf.LOWER)
                .setValue(FACING, net.minecraft.core.Direction.SOUTH).setValue(EXIT, false)
                .setValue(PATTERN, 0).setValue(FLIPPED, false).setValue(PASSAGE, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HALF, FACING, EXIT, PATTERN, FLIPPED, PASSAGE);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        if (state.getValue(EXIT)) {
            // Asks Leave / Stay first; the answer comes back as a packet, well clear of this click.
            LeaveConfirm.ask(sp, pos, () -> {
                if (!level.getBlockState(pos).is(this) || !level.getBlockState(pos).getValue(EXIT)) return;
                level.playSound(null, pos, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 0.8f, 0.8f);
                sp.displayClientMessage(Component.translatable("message.relicforge.backrooms.exit"), true);
                com.jams.relicforge.blight.LedgerErrands.escaped(sp); // rf234
                DimensionTravel.returnHome(sp);
            });
        } else if (state.getValue(PASSAGE) && level instanceof net.minecraft.server.level.ServerLevel sl) {
            BlockPos lower = state.getValue(HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
            // A door in a seep (rf153), out in the world: it opens onto the Lobby.
            Runnable go = Backrooms.inside(sl) ? () -> BackroomsPassages.through(sp, sl, lower) : () -> Backrooms.drop(sp, Backrooms.Cause.SEEPAGE);
            sp.server.tell(new net.minecraft.server.TickTask(sp.server.getTickCount() + 1, go));
        } else {
            level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.5f, 0.6f + level.random.nextFloat() * 0.2f);
            sp.displayClientMessage(Component.translatable("message.relicforge.backrooms.locked"), true);
        }
        return InteractionResult.CONSUME;
    }
}
