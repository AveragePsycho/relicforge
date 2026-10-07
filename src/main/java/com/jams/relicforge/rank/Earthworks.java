package com.jams.relicforge.rank;

import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.network.VfxPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.BlockEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Real ground taken out by a rank power and given back (rf124: Starfall's crater, the Fault line's chasm,
 * the blocks a Singularity tears loose). Only a player who may build there takes blocks, never one with a
 * block entity, a fluid or an unbreakable hardness, and every block goes through the break event so claims
 * and protections hold. What is taken grows back bottom up as a conjured copy rising into place, never over
 * anything put there since or anyone standing in it.
 */
public final class Earthworks {
    private Earthworks() {}

    public record Taken(BlockPos pos, BlockState state) {}

    /** Whether {@code pos} could be taken by this cast. */
    public static boolean takeable(CastContext ctx, BlockPos pos) {
        ServerLevel level = ctx.level();
        ServerPlayer p = ctx.player();
        if (p == null || !p.mayBuild()) return false;
        BlockState s = level.getBlockState(pos);
        if (s.isAir() || !s.getFluidState().isEmpty() || level.getBlockEntity(pos) != null) return false;
        float hardness = s.getDestroySpeed(level, pos);
        if (hardness < 0 || hardness >= 50 || !level.mayInteract(p, pos)) return false;
        return !MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, s, p));
    }

    /** Takes every takeable block among {@code candidates} out of the world (silently: no drops, no particles). */
    public static List<Taken> take(CastContext ctx, Iterable<BlockPos> candidates) {
        List<Taken> out = new ArrayList<>();
        if (ctx.player() == null) return out;
        for (BlockPos pos : candidates) {
            if (!takeable(ctx, pos)) continue;
            out.add(new Taken(pos.immutable(), ctx.level().getBlockState(pos)));
        }
        for (Taken t : out) ctx.level().setBlock(t.pos(), Blocks.AIR.defaultBlockState(), 2 | 16);
        return out;
    }

    /** Whether the relic keeps what it reshapes (the permanent_terrain modifier). */
    public static boolean keeps(CastContext ctx) {
        return ctx.genome().activeModifiers().contains("permanent_terrain");
    }

    /**
     * Grows {@code taken} back bottom up, starting {@code delay} ticks from now, a batch a tick: a conjured
     * copy pushes up out of the ground first and the real block goes in when it arrives.
     */
    public static void regrow(CastContext ctx, List<Taken> taken, int delay) {
        if (taken.isEmpty()) return;
        ServerLevel level = ctx.level();
        List<Taken> order = new ArrayList<>(taken);
        order.sort(Comparator.comparingInt(t -> t.pos().getY()));
        int step = Math.max(1, order.size() / 60 + 1);
        for (int k = 0; k < order.size(); k += step) {
            List<Taken> batch = order.subList(k, Math.min(order.size(), k + step));
            RelicScheduler.later(delay + k / step, () -> {
                List<Taken> rising = new ArrayList<>();
                for (Taken t : batch) {
                    if (!free(level, t.pos())) continue;
                    rising.add(t);
                    Visuals.send(level, VfxPacket.Kind.CONJURE_RISE, ctx.genome(), Vec3.atLowerCornerOf(t.pos()), new Vec3(0, -1, 0), 0,
                            Block.getId(t.state()));
                }
                RelicScheduler.later(com.jams.relicforge.core.visual.ConjureMotion.placeDelay(0), () -> {
                    for (Taken t : rising) if (free(level, t.pos())) level.setBlock(t.pos(), t.state(), 3);
                });
            });
        }
    }

    /** Puts {@code taken} straight back where nothing else has gone since (creatures in the way are the caller's). */
    public static void restore(ServerLevel level, List<Taken> taken) {
        for (Taken t : taken) {
            BlockState now = level.getBlockState(t.pos());
            if (now.isAir() || now.is(Blocks.FIRE)) {
                level.setBlock(t.pos(), t.state(), 3);
            }
        }
    }

    /** Nothing has been put where a block was taken, and nobody stands in it. */
    public static boolean free(ServerLevel level, BlockPos pos) {
        BlockState now = level.getBlockState(pos);
        return (now.isAir() || now.is(Blocks.FIRE)) && level.getEntitiesOfClass(LivingEntity.class, new AABB(pos)).isEmpty();
    }
}
