package com.jams.relicforge.effect;

import com.jams.relicforge.block.RelicSpikeBlock;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.ElementStyle;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Places and tracks conjured spikes. Which relic made each spike is remembered in memory only,
 * so after a restart permanent spikes stay but no longer shatter into a blast.
 */
public final class TerrainSpikes {
    private TerrainSpikes() {}

    public static final int TEMPORARY_TICKS = com.jams.relicforge.core.cast.DeliveryRules.TERRAIN_TICKS;

    private record SpikeOwner(UUID caster, RelicGenome genome) {}

    private static final Map<ResourceKey<Level>, Map<Long, SpikeOwner>> OWNERS = new HashMap<>();
    private static boolean melting;

    /**
     * Raises spikes in a rough circle around {@code center}. With {@code avoidCenter} (the caster
     * is standing there) they ring the centre instead of trapping whoever is on it.
     */
    public static void erupt(CastContext ctx, Vec3 center, boolean avoidCenter) {
        if (!com.jams.relicforge.cast.Casters.mayAlterTerrain(ctx)) return;
        ServerLevel level = ctx.level();
        int count = ctx.effects().spikeCount();
        double radius = Math.min(3.0, ctx.profile().radius());
        boolean permanent = ctx.effects().permanentTerrain() && ctx.player() != null; // a mob's spikes always melt
        BlockState state = ModBlocks.RELIC_SPIKE.get().defaultBlockState()
                .setValue(RelicSpikeBlock.ELEMENT, ElementStyle.index(ctx.genome().elements().isEmpty() ? "" : ctx.genome().elements().get(0)))
                .setValue(RelicSpikeBlock.PERMANENT, permanent);
        Map<Long, SpikeOwner> owners = OWNERS.computeIfAbsent(level.dimension(), k -> new HashMap<>());

        int placed = 0;
        for (int i = 0; i < count * 3 && placed < count; i++) {
            double angle = level.random.nextDouble() * Math.PI * 2;
            double dist = avoidCenter ? 1.5 + level.random.nextDouble() * Math.max(0.5, radius - 1.5)
                    : i == 0 ? 0 : Math.sqrt(level.random.nextDouble()) * radius;
            BlockPos pos = groundAt(level, BlockPos.containing(center.x + Math.cos(angle) * dist, center.y, center.z + Math.sin(angle) * dist));
            if (pos == null) continue;
            int melt = TEMPORARY_TICKS + level.random.nextInt(40);
            BlockPos above = pos.above();
            BlockState overhead = level.getBlockState(above);
            if (overhead.canBeReplaced() && overhead.getFluidState().isEmpty()) {
                // Two blocks tall: a thick base with the tip on top, melting together.
                place(level, owners, ctx, pos, state.setValue(RelicSpikeBlock.TIP, false), permanent, melt);
                place(level, owners, ctx, above, state.setValue(RelicSpikeBlock.TIP, true), permanent, melt);
            } else {
                // No headroom: a short spike, just the tip.
                place(level, owners, ctx, pos, state.setValue(RelicSpikeBlock.TIP, true), permanent, melt);
            }
            placed++;
        }
        if (placed > 0) {
            Visuals.eruption(ctx, center, radius);
            level.playSound(null, center.x, center.y, center.z, SoundEvents.POINTED_DRIPSTONE_LAND, SoundSource.PLAYERS, 1f, 0.8f);
        }
    }

    /**
     * Places one conjured block (spike or wall) owned by this cast: remembered for on-shatter,
     * and scheduled to melt after {@code ticks} unless permanent.
     */
    public static void conjure(CastContext ctx, BlockPos pos, BlockState state, boolean permanent, int ticks) {
        ServerLevel level = ctx.level();
        level.setBlock(pos, state, Block.UPDATE_ALL);
        OWNERS.computeIfAbsent(level.dimension(), k -> new HashMap<>()).put(pos.asLong(), new SpikeOwner(ctx.caster().getUUID(), ctx.genome()));
        if (!permanent) level.scheduleTick(pos, state.getBlock(), ticks + level.random.nextInt(20));
    }

    private static void place(ServerLevel level, Map<Long, SpikeOwner> owners, CastContext ctx, BlockPos pos, BlockState state,
                              boolean permanent, int meltTicks) {
        level.setBlock(pos, state, Block.UPDATE_ALL);
        owners.put(pos.asLong(), new SpikeOwner(ctx.caster().getUUID(), ctx.genome()));
        if (!permanent) level.scheduleTick(pos, state.getBlock(), meltTicks);
    }

    /** The first replaceable space with solid ground under it, searching a few blocks up and down. */
    public static BlockPos groundAt(ServerLevel level, BlockPos start) {
        for (int dy = 2; dy >= -4; dy--) {
            BlockPos pos = start.offset(0, dy, 0);
            BlockState here = level.getBlockState(pos);
            BlockPos below = pos.below();
            if (here.canBeReplaced() && here.getFluidState().isEmpty()
                    && level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) {
                return pos;
            }
        }
        return null;
    }

    public static void clear() {
        OWNERS.clear();
    }

    /** Scheduled melt of a temporary spike: removed quietly, no shatter. */
    public static void melt(ServerLevel level, BlockPos pos) {
        melting = true;
        try {
            // A melting base takes its tip with it, quietly, rather than leaving it to shatter.
            BlockPos above = pos.above();
            BlockState up = level.getBlockState(above);
            if (up.getBlock() instanceof RelicSpikeBlock && up.hasProperty(RelicSpikeBlock.TIP) && up.getValue(RelicSpikeBlock.TIP)) {
                level.removeBlock(above, false);
            }
            level.removeBlock(pos, false);
        } finally {
            melting = false;
        }
    }

    /** Called whenever a spike block disappears. Breaking (not melting) triggers on-shatter. */
    public static void onRemoved(ServerLevel level, BlockPos pos) {
        Map<Long, SpikeOwner> owners = OWNERS.get(level.dimension());
        SpikeOwner owner = owners == null ? null : owners.remove(pos.asLong());
        if (owner == null || melting) return;
        if (!(level.getEntity(owner.caster()) instanceof LivingEntity caster) || !caster.isAlive()) return;
        CastContext ctx = CastContext.of(caster, owner.genome(), 1.0);
        if (ctx.effects().shatter()) MotifEffects.shatter(ctx, Vec3.atCenterOf(pos), 3.0, null);
    }
}
