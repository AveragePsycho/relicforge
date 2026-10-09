package com.jams.relicforge.backrooms;

import com.jams.relicforge.core.backrooms.Tile;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The Mall's public furniture (the polish pass): slatted benches, litter bins, directories whose map glows (and
 * shows you in more than one place), plastic palms, skylights of a daylight from nowhere, banners hung in the
 * atriums, wet-floor signs. A palm's fronds, the banners and the wet-floor signs are walked through.
 */
public class MallDecorBlock extends BackroomsFurnitureBlock {
    public MallDecorBlock(Properties properties) {
        super(properties, new int[] {0, 0, 0, 6, 0, 0, 15, 0, 0, 0},
                Block.box(0, 0, 3, 16, 15, 13), // bench
                Block.box(4, 0, 4, 12, 14, 12), // bin
                Block.box(3, 0, 6, 13, 16, 10), // directory plinth
                Block.box(2.5, 0, 5.5, 13.5, 14, 10.5), // its map
                Block.box(3, 0, 3, 13, 16, 13), // palm pot and trunk
                Block.box(0, 0, 0, 16, 14, 16), // fronds (outline only)
                Shapes.block(), // skylight
                Block.box(1, 0, 7, 15, 16, 9), // banner rod and cloth
                Block.box(2, 0, 7, 14, 16, 9), // banner tail
                Block.box(4, 0, 5, 12, 12, 11)); // wet-floor sign
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int p = piece(state);
        if (p == Tile.DECOR_PALM_TOP || p == Tile.DECOR_BANNER_TOP || p == Tile.DECOR_BANNER || p == Tile.DECOR_WET_FLOOR) return Shapes.empty();
        return super.getCollisionShape(state, level, pos, context);
    }

    /** A directory's map hums now and then, the way old backlit signs do. */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (piece(state) == Tile.DECOR_DIRECTORY_TOP && random.nextInt(500) == 0) {
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 0.15f, 1.6f, false);
        }
    }
}
