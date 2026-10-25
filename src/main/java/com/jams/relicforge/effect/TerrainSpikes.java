package com.jams.relicforge.effect;

import com.jams.relicforge.block.RelicSpikeBlock;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.ElementStyle;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.visual.ConjureMotion;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import com.jams.relicforge.registry.ModEffects;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Places and tracks conjured spikes: rebar torn up out of the ground (rf70). Enemies in reach are
 * skewered first, a spike run up through each ({@link #skewer}); the rest scatter round the point.
 * Which relic made each spike is remembered in memory only,
 * so after a restart permanent spikes stay but no longer shatter into a blast.
 */
public final class TerrainSpikes {
    private TerrainSpikes() {}

    public static final int TEMPORARY_TICKS = com.jams.relicforge.core.cast.DeliveryRules.TERRAIN_TICKS;

    private record SpikeOwner(UUID caster, RelicGenome genome) {}

    private static final Map<ResourceKey<Level>, Map<Long, SpikeOwner>> OWNERS = new HashMap<>();
    private static boolean melting;
    /** Removing without the crumble (a domain's shell falls with its own visual, rf91). */
    private static boolean silent;
    /** ...and it was never cracked, so there are no cracks to clear (a packet saved per block). */
    private static boolean uncracked;

    /**
     * Raises spikes around {@code center}: first one through each enemy in reach (nearest first), then
     * the rest in a rough circle, never in a column someone stands in. With {@code avoidCenter} (the
     * caster is standing there) the scattered ones ring the centre instead of trapping whoever is on it.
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
        // Enemies first: each one in reach gets a spike through it.
        double reach = radius + com.jams.relicforge.core.cast.DeliveryRules.SKEWER_REACH;
        List<LivingEntity> foes = new ArrayList<>(com.jams.relicforge.cast.Targeting.around(ctx, center, reach));
        foes.removeIf(e -> !enemy(ctx, e) || (avoidCenter && e.position().distanceToSqr(center) < 1));
        foes.sort(Comparator.comparingDouble(e -> e.position().distanceToSqr(center)));
        for (LivingEntity foe : foes) {
            if (placed >= count) break;
            if (skewer(ctx, owners, state, foe)) placed++;
        }
        for (int i = 0; i < count * 3 && placed < count; i++) {
            double angle = level.random.nextDouble() * Math.PI * 2;
            double dist = avoidCenter ? 1.5 + level.random.nextDouble() * Math.max(0.5, radius - 1.5)
                    : i == 0 ? 0 : Math.sqrt(level.random.nextDouble()) * radius;
            BlockPos pos = groundAt(level, BlockPos.containing(center.x + Math.cos(angle) * dist, center.y, center.z + Math.sin(angle) * dist));
            if (pos == null || occupied(level, pos)) continue;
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
            RelicSounds.play(level, center.x, center.y, center.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.35f, 1.7f);
            RelicSounds.play(level, center.x, center.y, center.z, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.PLAYERS, 1f, 0.7f);
        }
    }

    /**
     * Who the spikes go for: monsters, anything after the caster, and for a monster's relic, players.
     * Passive creatures are only ever hit by chance, by a spike they happen to be beside.
     */
    private static boolean enemy(CastContext ctx, LivingEntity e) {
        LivingEntity caster = ctx.caster();
        if (e instanceof net.minecraft.world.entity.monster.Enemy) return !(caster instanceof net.minecraft.world.entity.monster.Enemy);
        if (e instanceof net.minecraft.world.entity.Mob m && m.getTarget() == caster) return true;
        return caster instanceof net.minecraft.world.entity.Mob && e instanceof net.minecraft.world.entity.player.Player;
    }

    /** Whether a living creature stands in the two-block column at {@code pos}. */
    private static boolean occupied(ServerLevel level, BlockPos pos) {
        return !level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(pos).expandTowards(0, 1, 0),
                LivingEntity::isAlive).isEmpty();
    }

    /**
     * Runs a spike up through {@code foe} where it stands: it takes a share of a hit and is held there
     * (rooted) until the spike melts; a skewering spike has no collision, so it holds without trapping.
     * Bosses take the hit but aren't held. Nothing happens to a creature off the ground (flying,
     * swimming): there's nothing to erupt from under it.
     *
     * @return whether a spike went up
     */
    private static boolean skewer(CastContext ctx, Map<Long, SpikeOwner> owners, BlockState state, LivingEntity foe) {
        ServerLevel level = ctx.level();
        if (!foe.onGround()) return false;
        BlockPos pos = groundAt(level, foe.blockPosition());
        if (pos == null || Math.abs(pos.getY() - foe.getY()) > 1.5) return false;
        int ticks = com.jams.relicforge.core.cast.DeliveryRules.SKEWER_TICKS;
        BlockState skewer = state.setValue(RelicSpikeBlock.SKEWER, true).setValue(RelicSpikeBlock.PERMANENT, false);
        BlockState overhead = level.getBlockState(pos.above());
        if (overhead.canBeReplaced() && overhead.getFluidState().isEmpty()) {
            place(level, owners, ctx, pos, skewer.setValue(RelicSpikeBlock.TIP, false), false, ticks);
            place(level, owners, ctx, pos.above(), skewer.setValue(RelicSpikeBlock.TIP, true), false, ticks);
        } else {
            place(level, owners, ctx, pos, skewer.setValue(RelicSpikeBlock.TIP, true), false, ticks);
        }
        AfflictionService.damage(ctx, foe, ctx.profile().damage() * com.jams.relicforge.core.cast.DeliveryRules.SKEWER_SHARE);
        if (foe.isAlive()) {
            // Held on the rods: no knockback off them, and no walking away until they melt.
            foe.setDeltaMovement(0, Math.min(0, foe.getDeltaMovement().y), 0);
            foe.hurtMarked = true;
            if (!com.jams.relicforge.cast.EffectPrimitives.boss(foe)) {
                foe.addEffect(new MobEffectInstance(ModEffects.ROOTED.get(),
                        com.jams.relicforge.stats.StatEffects.statusTicks(foe, ModEffects.ROOTED.get(), ticks), 0, false, true), ctx.caster());
            }
        }
        Vec3 body = foe.getBoundingBox().getCenter();
        Visuals.send(level, com.jams.relicforge.network.VfxPacket.Kind.IMPACT, ctx.genome(), body, new Vec3(0, 0.6, 0), 0, 1);
        RelicSounds.play(level, body.x, body.y, body.z, SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 0.9f, 0.7f);
        return true;
    }

    /**
     * Places one conjured block (spike or wall) owned by this cast: remembered for on-shatter,
     * and scheduled to melt after {@code ticks} unless permanent.
     */
    public static void conjure(CastContext ctx, BlockPos pos, BlockState state, boolean permanent, int ticks) {
        ServerLevel level = ctx.level();
        if (!(state.getBlock() instanceof com.jams.relicforge.block.RelicSpikeBlock)) {
            // P7b: a real block a form raises (the Roller Shutter's shutters) is only lent: it can't melt by itself, never
            // stays (permanent or not) and drops nothing (effect.LentBlocks).
            LentBlocks.get(level).lend(level, pos, state, level.getGameTime() + ticks + level.random.nextInt(20));
            return;
        }
        level.setBlock(pos, state, Block.UPDATE_ALL);
        OWNERS.computeIfAbsent(level.dimension(), k -> new HashMap<>()).put(pos.asLong(), new SpikeOwner(ctx.caster().getUUID(), ctx.genome()));
        if (!permanent) {
            int melt = ticks + level.random.nextInt(20);
            level.scheduleTick(pos, state.getBlock(), melt);
            crack(level, pos, state, melt);
        }
    }

    /**
     * A conjured block that travels into place first (rf82): clients draw it pushing up out of the
     * ground, sliding out along {@code from} (an offset from its place, in blocks) or, with {@code from}
     * zero, growing in place, starting {@code delay} ticks from now. The real block goes in when it has
     * arrived ({@link ConjureMotion#placeDelay}), if the space is still free; it melts {@code ticks}
     * after that.
     */
    public static void conjureRising(CastContext ctx, BlockPos pos, BlockState state, boolean permanent, int ticks, Vec3 from, int delay) {
        ServerLevel level = ctx.level();
        Visuals.send(level, com.jams.relicforge.network.VfxPacket.Kind.CONJURE_RISE, ctx.genome(), Vec3.atLowerCornerOf(pos), from,
                delay, Block.getId(state));
        RelicScheduler.later(ConjureMotion.placeDelay(delay), () -> {
            if (ctx.caster().isRemoved() || !level.isLoaded(pos)) return;
            BlockState here = level.getBlockState(pos);
            if (!here.canBeReplaced() || !here.getFluidState().isEmpty()) return;
            if (!level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(pos), LivingEntity::isAlive).isEmpty()) return;
            // rf295: a wall or rampart is a placed block like any other, so claims and spawn protection may refuse it.
            if (!com.jams.relicforge.cast.Casters.mayEdit(ctx, pos, state)) return;
            conjure(ctx, pos, state, permanent, ticks);
        });
    }

    /**
     * Shows the vanilla crack overlay on a temporary conjured block over its last
     * {@link ConjureMotion#CRACK_TICKS}, deepening to the moment it melts at {@code melt} ticks from now.
     */
    static void crack(ServerLevel level, BlockPos pos, BlockState state, int melt) {
        if (melt <= ConjureMotion.CRACK_TICKS) return; // too short-lived to bother
        int start = melt - ConjureMotion.CRACK_TICKS;
        int every = 6;
        RelicScheduler.repeat(start, ConjureMotion.CRACK_TICKS / every, every, i -> {
            if (level.getBlockState(pos) != state) return;
            int stage = ConjureMotion.crackStage(ConjureMotion.CRACK_TICKS - 1 - i * every);
            if (stage >= 0) level.destroyBlockProgress(breakerId(pos), pos, stage);
        });
    }

    /** The crack overlay is keyed by a breaker id; conjured blocks use a negative one per position (never an entity's). */
    public static int breakerId(BlockPos pos) {
        long l = pos.asLong();
        return (int) (l ^ (l >>> 32)) | 0x80000000;
    }

    private static void place(ServerLevel level, Map<Long, SpikeOwner> owners, CastContext ctx, BlockPos pos, BlockState state,
                              boolean permanent, int meltTicks) {
        if (!com.jams.relicforge.cast.Casters.mayEdit(ctx, pos, state)) return; // rf295: claims and spawn protection
        level.setBlock(pos, state, Block.UPDATE_ALL);
        owners.put(pos.asLong(), new SpikeOwner(ctx.caster().getUUID(), ctx.genome()));
        if (!permanent) {
            level.scheduleTick(pos, state.getBlock(), meltTicks);
            crack(level, pos, state, meltTicks);
        }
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

    /**
     * Removes a conjured block quietly and without its crumble (rf91): an established domain's shell
     * comes down by the thousand, and its clients draw the fall from one packet instead.
     */
    public static void vanish(ServerLevel level, BlockPos pos, boolean cracked) {
        silent = true;
        uncracked = !cracked;
        try {
            melt(level, pos);
        } finally {
            silent = false;
            uncracked = false;
        }
    }

    /**
     * Called whenever a conjured block (spike, wall, rampart) disappears: it crumbles (rf82) and its
     * cracks are cleared. Breaking (not melting) triggers on-shatter.
     */
    public static void onRemoved(ServerLevel level, BlockPos pos, BlockState state) {
        if (!uncracked) level.destroyBlockProgress(breakerId(pos), pos, -1);
        if (!silent) Visuals.crumble(level, pos, state);
        Map<Long, SpikeOwner> owners = OWNERS.get(level.dimension());
        SpikeOwner owner = owners == null ? null : owners.remove(pos.asLong());
        if (owner == null || melting) return;
        if (!(level.getEntity(owner.caster()) instanceof LivingEntity caster) || !caster.isAlive()) return;
        CastContext ctx = CastContext.of(caster, owner.genome(), 1.0);
        if (ctx.effects().shatter()) MotifEffects.shatter(ctx, Vec3.atCenterOf(pos), 3.0, null);
    }
}
