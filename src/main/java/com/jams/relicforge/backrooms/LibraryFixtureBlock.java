package com.jams.relicforge.backrooms;

import com.jams.relicforge.core.backrooms.Tile;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The Library's furniture (polish pass), the {@code LIB_} parts of {@link Tile}. A card catalogue's drawer slides out and
 * back; the dictionary's pages turn; a globe turns under your hand; the circulation desk's stamp comes down on nothing. The
 * ladder against the stacks is climbed; the piles of books are walked through.
 */
public class LibraryFixtureBlock extends BackroomsFurnitureBlock {
    public LibraryFixtureBlock(Properties properties) {
        super(properties, null,
                Shapes.or(Block.box(0, 14, 0, 16, 16, 16), Block.box(1, 0, 1, 3, 14, 3), Block.box(13, 0, 1, 15, 14, 3),
                        Block.box(1, 0, 13, 3, 14, 15), Block.box(13, 0, 13, 15, 14, 15)), // table
                Shapes.or(Block.box(3, 0, 3, 13, 9, 13), Block.box(3, 9, 11, 13, 19, 13)), // chair
                Block.box(0, 0, 1, 16, 16, 16), // card catalogue
                Block.box(3, 0, 3, 13, 16, 13), // globe
                Block.box(1, 0, 3, 15, 14, 13), // trolley
                Block.box(0, 0, 1, 16, 16, 16), // circulation desk
                Block.box(3, 0, 3, 13, 7, 13), // a pile of books
                Block.box(1, 0, 1, 15, 16, 15), // wing chair
                Block.box(3, 0, 3, 13, 16, 13), // lectern
                Block.box(1, 0, 11, 15, 16, 16)); // ladder
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int piece = piece(state);
        if (piece == Tile.LIB_PILE) return Shapes.empty();
        if (piece == Tile.LIB_LADDER) return turn(Block.box(0, 0, 14, 16, 16, 16), state.getValue(FACING));
        return super.getCollisionShape(state, level, pos, context);
    }

    @Override
    public boolean isLadder(BlockState state, LevelReader level, BlockPos pos, LivingEntity entity) {
        return piece(state) == Tile.LIB_LADDER;
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        int piece = piece(state);
        if (piece != Tile.LIB_CATALOGUE && piece != Tile.LIB_LECTERN && piece != Tile.LIB_GLOBE && piece != Tile.LIB_DESK) return InteractionResult.PASS;
        if (!level.isClientSide) {
            float p = 0.9f + level.random.nextFloat() * 0.2f;
            switch (piece) {
                case Tile.LIB_CATALOGUE -> {
                    level.playSound(null, pos, SoundEvents.CHISELED_BOOKSHELF_PICKUP, SoundSource.BLOCKS, 0.6f, 0.7f * p);
                    level.playSound(null, pos, SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 0.5f, p);
                }
                case Tile.LIB_LECTERN -> level.playSound(null, pos, SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 0.7f, 0.8f * p);
                case Tile.LIB_GLOBE -> level.playSound(null, pos, SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundSource.BLOCKS, 0.4f, 0.7f * p);
                default -> level.playSound(null, pos, SoundEvents.BOOK_PUT, SoundSource.BLOCKS, 0.8f, 0.6f * p);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
