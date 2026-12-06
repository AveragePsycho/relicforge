package com.jams.relicforge.backrooms;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.core.backrooms.Tile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A hotel room's furniture (rf161): a double bed in four blocks, a nightstand, a wingback armchair, a wardrobe
 * two blocks tall, a writing desk, and a marble fireplace with a fire still going in it (nobody lit it).
 */
public class HotelFurnitureBlock extends BackroomsFurnitureBlock {
    private static final VoxelShape BED = Block.box(0, 0, 0, 16, 9, 16);
    private static final VoxelShape BED_HEAD = Shapes.or(BED, Block.box(0, 0, 14, 16, 16, 16));

    public HotelFurnitureBlock(Properties properties) {
        super(properties, new int[] {0, 0, 0, 0, 0, 0, 0, 0, 0, 13},
                BED_HEAD, BED_HEAD, BED, BED,
                Block.box(1, 0, 1, 15, 12, 15),
                Shapes.or(Block.box(1, 0, 1, 15, 8, 15), Block.box(1, 0, 12, 15, 20, 16)),
                Block.box(0, 0, 2, 16, 16, 16), Block.box(0, 0, 2, 16, 14, 16),
                Block.box(0, 0, 4, 16, 13, 16),
                Block.box(0, 0, 6, 16, 16, 16));
    }

    /** One of a double bed's four blocks. */
    public static boolean bed(BlockState state) {
        return piece(state) <= Tile.FURN_BED_FOOT_R;
    }

    /** The way a bed's head points: its headboard is at the back, away from the way it faces. */
    public static Direction head(BlockState state) {
        return state.getValue(FACING).getOpposite();
    }

    /** A bed here can be lain in (rf674, Acts): the sleeper stays down and lies head to the headboard. */
    @Override
    public boolean isBed(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos, @javax.annotation.Nullable net.minecraft.world.entity.Entity sleeper) {
        return bed(state);
    }

    @Override
    public Direction getBedDirection(BlockState state, net.minecraft.world.level.LevelReader level, BlockPos pos) {
        return head(state);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (piece(state) != Tile.FURN_FIREPLACE) return;
        Direction d = state.getValue(FACING);
        double x = pos.getX() + 0.5 + d.getStepX() * 0.1 + (random.nextDouble() - 0.5) * 0.4;
        double z = pos.getZ() + 0.5 + d.getStepZ() * 0.1 + (random.nextDouble() - 0.5) * 0.4;
        if (random.nextInt(3) == 0) com.jams.relicforge.client.vfx.SceneVfx.local(level, SceneVerb.RISE, SceneLook.VELVET, new Vec3(x, pos.getY() + 0.25, z), new Vec3(x, pos.getY() + 0.25, z).add((0) * 12, (0.01) * 12, (0) * 12), 0.3f, 1); // was SMALL_FLAME
        if (random.nextInt(8) == 0) com.jams.relicforge.client.vfx.SceneVfx.local(level, SceneVerb.PUFF, SceneLook.VELVET, new Vec3(x, pos.getY() + 0.5, z), new Vec3(x, pos.getY() + 0.5, z).add((0) * 12, (0.02) * 12, (0) * 12), 0.3f, 1); // was SMOKE
        if (random.nextInt(12) == 0) {
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.CAMPFIRE_CRACKLE, SoundSource.BLOCKS,
                    0.7f + random.nextFloat() * 0.3f, 0.8f + random.nextFloat() * 0.3f, false);
        }
    }
}
