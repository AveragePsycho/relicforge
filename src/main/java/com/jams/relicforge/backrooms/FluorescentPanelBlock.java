package com.jams.relicforge.backrooms;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;

/**
 * A fluorescent panel, set in a ceiling, a floor or a wall and facing out of it. Lit, dead, or
 * flickering: once a random tick wakes a flickering one, it keeps cutting out for a few ticks every
 * so often, sometimes twice in a row, with a faint electric fizz (heard client-side, rf318).
 *
 * <p>rf497: only near a player. Every cut is a light update and a chunk rebuild on every client, and a woken panel used
 * to flicker for good, so a lobby walked for a few minutes had hundreds of far-off panels relighting at once (Jams's
 * client Spark profile, 2026-10-22). A panel with nobody within {@link #FLICKER_RANGE} settles lit until a random
 * tick finds someone near again.
 */
public class FluorescentPanelBlock extends Block implements net.minecraft.world.level.block.SimpleWaterloggedBlock {

    // Plan 07 (block feel): turns with a structure or schematic (block.Turn).
    @Override
    @SuppressWarnings("deprecation")
    public net.minecraft.world.level.block.state.BlockState rotate(net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.block.Rotation rotation) {
        return com.jams.relicforge.block.Turn.rotate(state, rotation);
    }

    @Override
    @SuppressWarnings("deprecation")
    public net.minecraft.world.level.block.state.BlockState mirror(net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.block.Mirror mirror) {
        return com.jams.relicforge.block.Turn.mirror(state, mirror);
    }
    public static final net.minecraft.world.level.block.state.properties.BooleanProperty WATERLOGGED =
            net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED;
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    public static final BooleanProperty FLICKERS = BooleanProperty.create("flickers");
    /** The wallpaper on a wall panel's back (ceiling panels ignore it). */
    public static final net.minecraft.world.level.block.state.properties.IntegerProperty PATTERN = WallpaperBlock.PATTERN;
    /** rf497: how near a player has to be for a flickering panel to flicker (blocks). */
    static final double FLICKER_RANGE = 32;

    public FluorescentPanelBlock(Properties properties) {
        this(properties, 15);
    }

    /** A lamp of another kind that flickers the same way (rf150: sodium lamps, caged bulbs, pool lights). */
    public FluorescentPanelBlock(Properties properties, int light) {
        super(properties.lightLevel(s -> s.getValue(LIT) ? light : 0));
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.DOWN).setValue(LIT, true).setValue(FLICKERS, false).setValue(PATTERN, 0).setValue(WATERLOGGED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT, FLICKERS, PATTERN, WATERLOGGED);
    }

    /** Abyss step 2: it can stand in water (a sunken floor's furniture, a lamp hung in the Abyss). */
    @Override
    @SuppressWarnings("deprecation")
    public net.minecraft.world.level.material.FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? net.minecraft.world.level.material.Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState updateShape(BlockState state, Direction dir, BlockState other, net.minecraft.world.level.LevelAccessor level,
                                  BlockPos pos, BlockPos otherPos) {
        if (state.getValue(WATERLOGGED)) level.scheduleTick(pos, net.minecraft.world.level.material.Fluids.WATER,
                net.minecraft.world.level.material.Fluids.WATER.getTickDelay(level));
        return super.updateShape(state, dir, other, level, pos, otherPos);
    }

    @Override
    public boolean isRandomlyTicking(BlockState state) {
        return state.getValue(FLICKERS);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(LIT) && watched(level, pos)) cut(state, level, pos, random);
    }

    private static boolean watched(ServerLevel level, BlockPos pos) {
        return level.hasNearbyAlivePlayer(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, FLICKER_RANGE);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!state.getValue(FLICKERS)) {
            // rf473: a steady one put out by a player's Overtime (only that schedules a tick on one) comes back on.
            if (!state.getValue(LIT)) level.setBlock(pos, state.setValue(LIT, true), Block.UPDATE_CLIENTS);
            return;
        }
        if (state.getValue(LIT)) {
            if (watched(level, pos)) cut(state, level, pos, random);
        } else {
            level.setBlock(pos, state.setValue(LIT, true), Block.UPDATE_CLIENTS);
            if (!watched(level, pos)) return; // rf497: nobody near, it settles lit
            // Half the time it stutters again straight away; otherwise it holds a while, then cuts out again.
            level.scheduleTick(pos, this, random.nextBoolean() ? 1 + random.nextInt(5) : 20 + random.nextInt(280));
        }
    }

    /**
     * rf473: out for {@code ticks}, then back on (a steady panel as it was, a flickering one back to its flickering): the
     * lights round a player dying as their Overtime runs on (backrooms.OvertimeClock). No fizz for a steady one.
     */
    public static void blackout(ServerLevel level, BlockPos pos, BlockState state, int ticks) {
        if (!(state.getBlock() instanceof FluorescentPanelBlock panel) || !state.getValue(LIT)) return;
        level.setBlock(pos, state.setValue(LIT, false), Block.UPDATE_CLIENTS);
        level.scheduleTick(pos, panel, Math.max(1, ticks));
    }

    private void cut(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        level.setBlock(pos, state.setValue(LIT, false), Block.UPDATE_CLIENTS);
        level.scheduleTick(pos, this, 2 + random.nextInt(8));
    }

    /**
     * The fizz as it cuts out, played by each client that sees the light go (rf318), rather than a sound packet
     * from the server for every flicker of every panel. Forge calls this on both sides when the state changes.
     */
    @Override
    public void onBlockStateChange(LevelReader reader, BlockPos pos, BlockState oldState, BlockState newState) {
        if (!(reader instanceof Level level) || !level.isClientSide) return;
        if (oldState.getBlock() != this || !oldState.getValue(LIT) || newState.getValue(LIT) || !newState.getValue(FLICKERS)) return;
        net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                () -> () -> com.jams.relicforge.client.backrooms.PanelFizz.play(level, pos));
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        // The hum, close up: a faint buzz from a lit panel now and then.
        if (state.getValue(LIT) && random.nextInt(state.getValue(FLICKERS) ? 40 : 400) == 0) {
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.BEE_LOOP,
                    SoundSource.BLOCKS, 0.05f, 0.5f, false);
        }
    }
}
