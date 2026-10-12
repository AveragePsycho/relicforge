package com.jams.relicforge.backrooms;

import com.jams.relicforge.core.backrooms.Tile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * The Mall's fittings (rf161): mannequins, arcade cabinets, food-court tables and chairs, clothes rails, glass
 * counters, carousel horses and payphones. Mannequins turn to face you while you aren't looking at them; now
 * and then a payphone rings, and a carousel plays a few notes of something.
 */
public class MallFixtureBlock extends BackroomsFurnitureBlock {
    public MallFixtureBlock(Properties properties) {
        super(properties, new int[] {0, 0, 0, 7, 0, 0, 0, 0, 0, 0},
                Block.box(4, 0, 5, 12, 16, 11), // mannequin legs on a stand
                Block.box(3, 0, 5, 13, 14, 11), // mannequin torso and head
                Block.box(1, 0, 2, 15, 16, 15), // arcade cabinet
                Block.box(1, 0, 4, 15, 14, 15), // its screen and marquee
                Block.box(1, 0, 1, 15, 12, 15), // table
                Block.box(3, 0, 3, 13, 9, 13), // chair
                Block.box(0, 0, 6, 16, 16, 10), // clothes rail
                Block.box(0, 0, 2, 16, 15, 14), // glass counter
                Block.box(3, 0, 2, 13, 16, 14), // carousel horse
                Block.box(4, 2, 12, 12, 15, 16)); // payphone
    }

    @Override
    public boolean isRandomlyTicking(BlockState state) {
        return piece(state) == Tile.FIX_MANNEQUIN;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!level.getBlockTicks().hasScheduledTick(pos, this)) level.scheduleTick(pos, this, 20);
    }

    /** A mannequin: if someone is near and not looking its way, it turns to face them. Checks again while anyone is near. */
    @Override
    @SuppressWarnings("deprecation")
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (piece(state) != Tile.FIX_MANNEQUIN) return;
        // rf290: a lent mannequin (a Window Display's, a Floorwalker's Clearance) stays as lent, so it goes back; turned,
        // it would no longer match what was lent and stay for good. It stops checking: nothing reschedules it.
        com.jams.relicforge.effect.LentBlocks lent = com.jams.relicforge.effect.LentBlocks.get(level);
        if (lent.lent(pos) || lent.lent(pos.above())) return;
        Vec3 c = Vec3.atCenterOf(pos).add(0, 0.5, 0);
        Player p = level.getNearestPlayer(c.x, c.y, c.z, 24, false);
        if (p == null) return;
        Vec3 to = c.subtract(p.getEyePosition());
        boolean watched = p.getViewVector(1).dot(to.normalize()) > 0.35;
        if (!watched && random.nextInt(3) == 0) {
            Direction face = Direction.getNearest(-to.x, 0, -to.z);
            if (face.getAxis().isHorizontal() && face != state.getValue(FACING)) {
                level.setBlock(pos, state.setValue(FACING, face), Block.UPDATE_CLIENTS);
                BlockState top = level.getBlockState(pos.above());
                if (top.is(this) && piece(top) == Tile.FIX_MANNEQUIN_TOP) level.setBlock(pos.above(), top.setValue(FACING, face), Block.UPDATE_CLIENTS);
            }
        }
        level.scheduleTick(pos, this, 20 + random.nextInt(40));
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        Vec3 c = Vec3.atCenterOf(pos);
        if (piece(state) == Tile.FIX_PAYPHONE && random.nextInt(900) == 0) {
            for (int ring = 0; ring < 2; ring++) {
                level.playLocalSound(c.x, c.y, c.z, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.BLOCKS, 0.8f, 1.9f - ring * 0.1f, false);
            }
        } else if (piece(state) == Tile.FIX_HORSE && random.nextInt(600) == 0) {
            level.playLocalSound(c.x, c.y, c.z, SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.BLOCKS, 0.5f, 0.5f + random.nextInt(6) * 0.1f, false);
        } else if (piece(state) == Tile.FIX_ARCADE_TOP && random.nextInt(400) == 0) {
            level.playLocalSound(c.x, c.y, c.z, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 0.3f, 0.5f + random.nextFloat(), false);
        }
    }
}
