package com.jams.relicforge.effect;

import com.jams.relicforge.block.QuicksandBlockEntity;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.core.control.QuicksandRules;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * The quicksand primitive (rf97d; numbers in core.control.QuicksandRules): the ground within the
 * radius of where the power landed turns loose, the middle first, layer by layer down to its depth.
 * Only plain natural-feeling ground turns: full blocks, softer than obsidian, holding nothing, with no
 * liquid in them. Each loose block remembers what it was and sets back on its own (block.QuicksandBlockEntity).
 */
public final class Quicksand {
    private Quicksand() {}

    public static void open(CastContext ctx, Vec3 point, double radius, int ticks) {
        ServerLevel level = ctx.level();
        boolean deep = ctx.genome().activeMotifs().contains("deep");
        int depth = QuicksandRules.depth(deep);
        long now = level.getGameTime();
        int r = (int) Math.ceil(radius);
        BlockPos centre = BlockPos.containing(point);
        level.playSound(null, point.x, point.y, point.z, SoundEvents.MUD_BREAK, SoundSource.BLOCKS, 1.4f, 0.5f);
        level.playSound(null, point.x, point.y, point.z, SoundEvents.SAND_BREAK, SoundSource.BLOCKS, 1.2f, 0.6f);
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                double dist = Math.sqrt(dx * dx + dz * dz);
                if (dist > radius) continue;
                BlockPos surface = surface(level, centre.offset(dx, 0, dz));
                if (surface == null) continue;
                int delay = QuicksandRules.turnDelay(dist);
                long until = now + delay + ticks;
                for (int layer = 0; layer < depth; layer++) {
                    BlockPos pos = surface.below(layer);
                    if (!loosen(level, pos, delay, until, ctx, deep)) break;
                }
            }
        }
    }

    /** The top solid block of this column near the power's height (with open space above it), or null. */
    private static BlockPos surface(ServerLevel level, BlockPos near) {
        for (int dy = 2; dy >= -3; dy--) {
            BlockPos p = near.offset(0, dy, 0);
            BlockState s = level.getBlockState(p), above = level.getBlockState(p.above());
            boolean solid = s.isCollisionShapeFullBlock(level, p) || s.is(ModBlocks.QUICKSAND.get());
            if (solid && above.getCollisionShape(level, p.above()).isEmpty()) return p;
        }
        return null;
    }

    private static boolean loosen(ServerLevel level, BlockPos pos, int delay, long until, CastContext ctx, boolean deep) {
        BlockState state = level.getBlockState(pos);
        if (state.is(ModBlocks.QUICKSAND.get())) {
            if (level.getBlockEntity(pos) instanceof QuicksandBlockEntity q) q.extend(until);
            return true;
        }
        // rf295: each block asks the claims and spawn protection a shovel would (mobGriefing for a mob's power).
        if (!turnable(level, pos, state) || !com.jams.relicforge.cast.Casters.mayEdit(ctx, pos, null)) return false;
        RelicScheduler.later(Math.max(1, delay), () -> {
            // Someone may have built or broken here meanwhile.
            if (level.getBlockState(pos) != state) return;
            level.setBlock(pos, ModBlocks.QUICKSAND.get().defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            if (level.getBlockEntity(pos) instanceof QuicksandBlockEntity q) {
                q.setup(state, level.getGameTime(), until, ctx.caster().getUUID(), deep,
                        ctx.player() != null && !com.jams.relicforge.pvp.PvpZones.pvpIn(level));
            }
        });
        return true;
    }

    static boolean turnable(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.isAir() || !state.isCollisionShapeFullBlock(level, pos) || level.getBlockEntity(pos) != null) return false;
        if (!state.getFluidState().isEmpty()) return false;
        float hardness = state.getDestroySpeed(level, pos);
        return hardness >= 0 && hardness < QuicksandRules.MAX_HARDNESS;
    }

    /** Each creature's one roll against Might (rf81) while it's in sand: until when, and whether it shrugged it. */
    private static final java.util.Map<java.util.UUID, long[]> ROLLED = new java.util.HashMap<>();

    /**
     * Does this creature keep its footing on quicksand (ControlResistance, ROOT)? Rolled once at first
     * contact and kept for as long as sand lasts, so walking from block to block can't reroll it. Players
     * are left out: their own client moves them through the sand, and Might already hauls them out faster.
     */
    public static boolean resists(net.minecraft.world.entity.LivingEntity e) {
        if (e.level().isClientSide() || e instanceof net.minecraft.world.entity.player.Player) return false;
        long now = e.level().getGameTime();
        long[] r = ROLLED.get(e.getUUID());
        if (r == null || r[0] < now) {
            if (ROLLED.size() > 512) ROLLED.values().removeIf(v -> v[0] < now);
            int ticks = QuicksandRules.ticks(6);
            boolean shrugs = ControlResistance.tryResist(e, com.jams.relicforge.core.stats.ControlResist.Control.ROOT, ticks);
            r = new long[]{now + ticks, shrugs ? 1 : 0};
            ROLLED.put(e.getUUID(), r);
        }
        return r[1] == 1;
    }
}
