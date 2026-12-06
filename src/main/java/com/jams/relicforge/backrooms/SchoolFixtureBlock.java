package com.jams.relicforge.backrooms;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.core.backrooms.Tile;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The School's fittings (polish pass), the {@code SCH_} parts of {@link Tile}. The lesson bells ring now and then for a
 * lesson that never starts (and when you hit one); a drinking fountain runs when you press it; the clocks tick if you
 * stand close. The clock, the noticeboard, the hoop and the bell hang on the wall and are nothing to bump into.
 */
public class SchoolFixtureBlock extends BackroomsFurnitureBlock {
    public SchoolFixtureBlock(Properties properties) {
        super(properties, null,
                Block.box(1, 0, 1, 15, 13, 15), // pupil's desk
                Block.box(0, 0, 1, 16, 13, 15), // teacher's desk
                Block.box(2, 2, 14, 14, 14, 16), // clock
                Block.box(1, 2, 15, 15, 14, 16), // noticeboard
                Block.box(3, 0, 7, 13, 14, 16), // fountain
                Block.box(0, 0, 4, 16, 16, 16), // trophy case
                Block.box(0, 0, 4, 16, 16, 16), // its glass top
                Block.box(0, 0, 0, 16, 12, 16), // canteen table and benches
                Block.box(2, 0, 2, 14, 16, 16), // hoop
                Block.box(5, 4, 12, 11, 12, 16)); // bell
    }

    static boolean onWall(int piece) {
        return piece == Tile.SCH_CLOCK || piece == Tile.SCH_NOTICES || piece == Tile.SCH_HOOP || piece == Tile.SCH_BELL;
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return onWall(piece(state)) ? Shapes.empty() : super.getCollisionShape(state, level, pos, context);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        int piece = piece(state);
        if (piece == Tile.SCH_BELL) {
            if (!level.isClientSide) ring((ServerLevel) level, pos, level.random);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (piece == Tile.SCH_FOUNTAIN) {
            if (!level.isClientSide) {
                level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.35f, 1.6f + level.random.nextFloat() * 0.2f);
            } else {
                for (int i = 0; i < 6; i++) {
                    com.jams.relicforge.client.vfx.SceneVfx.local(level, SceneVerb.RING, SceneLook.POOL_WATER, new Vec3(pos.getX() + 0.5, pos.getY() + 0.85, pos.getZ() + 0.5), new Vec3(pos.getX() + 0.5, pos.getY() + 0.85, pos.getZ() + 0.5).add((0) * 12, (0.05) * 12, (0) * 12), 0.3f, 1); // was SPLASH
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }

    /** The bell: a long electric ring, a hammer on a gong. */
    private static void ring(ServerLevel level, BlockPos pos, RandomSource random) {
        level.playSound(null, pos, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 0.9f, 1.9f);
        level.playSound(null, pos, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.BLOCKS, 0.6f, 1.4f + random.nextFloat() * 0.05f);
    }

    @Override
    public boolean isRandomlyTicking(BlockState state) {
        return piece(state) == Tile.SCH_BELL;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        // Rarely: the change of lessons, for nobody.
        if (random.nextInt(60) == 0) ring(level, pos, random);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (piece(state) == Tile.SCH_CLOCK && random.nextInt(6) == 0) {
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.BLOCKS,
                    0.08f, 1.8f, false);
        }
    }
}
