package com.jams.relicforge.withheld.stacks;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.core.withheld.Suite;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * The room a block stands in, in a wing (Vault dungeons step 5), for puzzle pieces that act on their own room: its
 * box from the wing's record, or (outside the Stacks, set by hand) a box round the block.
 */
public final class Rooms {
    private Rooms() {}

    /** Outside the Stacks a piece acts this far round itself: across and up/down. */
    public static final int ACROSS = 6, UP = 8;

    /** {min x, y, z, max x, y, z} of the room {@code pos} is in. */
    public static int[] box(Level level, BlockPos pos) {
        if (level instanceof ServerLevel sl && Stacks.is(level)) {
            Suite s = Stacks.suiteAt(pos);
            StacksData.Wing w = s == null ? null : StacksData.of(sl.getServer()).wings.get(s);
            if (w != null) {
                int[] best = null;
                long size = Long.MAX_VALUE;
                for (int[] r : w.rooms) {
                    if (pos.getX() < r[0] || pos.getX() > r[3] || pos.getY() < r[1] || pos.getY() > r[4] || pos.getZ() < r[2] || pos.getZ() > r[5]) continue;
                    long v = (long) (r[3] - r[0] + 1) * (r[4] - r[1] + 1) * (r[5] - r[2] + 1);
                    if (v < size) {
                        size = v;
                        best = r;
                    }
                }
                if (best != null) return best;
            }
        }
        return new int[] {pos.getX() - ACROSS, pos.getY() - UP, pos.getZ() - ACROSS, pos.getX() + ACROSS, pos.getY() + UP, pos.getZ() + ACROSS};
    }

    /** Every block in {@code pos}'s room that matches. */
    public static List<BlockPos> find(Level level, BlockPos pos, Predicate<BlockState> match) {
        int[] b = box(level, pos);
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(b[0], b[1], b[2], b[3], b[4], b[5]))
            if (match.test(level.getBlockState(p))) out.add(p.immutable());
        return out;
    }

    /** Takes away every shutter in {@code pos}'s room, with {@code sound}; whether there were any. */
    public static boolean open(ServerLevel level, BlockPos pos, @Nullable SoundEvent sound) {
        List<BlockPos> shut = find(level, pos, s -> s.getBlock() instanceof ShutterBlock);
        for (BlockPos d : shut) {
            level.setBlock(d, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            SceneFx.play(level, SceneVerb.PUFF, SceneLook.HOUSE_INK, new Vec3(d.getX() + 0.5, d.getY() + 0.5, d.getZ() + 0.5), 0.45f, 1); // was CLOUD
        }
        if (!shut.isEmpty() && sound != null) level.playSound(null, shut.get(0), sound, SoundSource.BLOCKS, 1f, 0.6f);
        return !shut.isEmpty();
    }

    /** The shutters in {@code pos}'s room shudder: the puzzle isn't done. */
    public static void shudder(ServerLevel level, BlockPos pos, SoundEvent sound) {
        List<BlockPos> shut = find(level, pos, s -> s.getBlock() instanceof ShutterBlock);
        for (BlockPos d : shut) SceneFx.play(level, SceneVerb.PUFF, SceneLook.HOUSE_INK, new Vec3(d.getX() + 0.5, d.getY() + 0.5, d.getZ() + 0.5), 0.45f, 1); // was POOF
        if (!shut.isEmpty()) level.playSound(null, shut.get(0), sound, SoundSource.BLOCKS, 0.8f, 0.6f);
    }
}
