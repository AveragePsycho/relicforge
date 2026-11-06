package com.jams.relicforge.withheld.rigging;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.core.withheld.RiggingRules;
import com.jams.relicforge.effect.RelicSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Rigging suite in the world (Withheld Index S1): the lines that hang creatures from the sky or the roof, the legs
 * tangled, the hauls along an overhead track, the dead weights. Every line is drawn as a dark rope from where it hangs,
 * so a hanging creature always shows what holds it.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class RiggingFx {
    private RiggingFx() {}

    /** A rope's dark hemp. */
    static final DustParticleOptions ROPE = new DustParticleOptions(new Vector3f(0.24f, 0.19f, 0.12f), 0.9f);

    /** A creature on a line: held at {@code holdY} under {@code anchor} until {@code until}, and whose line it is. */
    static final class Line {
        final LivingEntity load;
        final Vec3 anchor;
        final double holdY;
        long until;
        @Nullable final UUID owner;
        /** A rite line (it counts against its owner's lines and lets go on a sneak-cast) rather than a payload's. */
        final boolean rite;

        Line(LivingEntity load, Vec3 anchor, double holdY, long until, @Nullable UUID owner, boolean rite) {
            this.load = load;
            this.anchor = anchor;
            this.holdY = holdY;
            this.until = until;
            this.owner = owner;
            this.rite = rite;
        }
    }

    private static final Map<UUID, Line> LINES = new ConcurrentHashMap<>();
    /** Tangled legs and dead weights: until when. */
    private static final Map<UUID, Long> TANGLED = new ConcurrentHashMap<>(), DEAD = new ConcurrentHashMap<>();
    /** Hauls along a track: the creature, its step per tick, and the ticks left. */
    private static final List<Haul> HAULS = new ArrayList<>();

    record Haul(LivingEntity load, Vec3 step, Vec3 anchorStart, int[] left) {}

    // --- where a line hangs from --------------------------------------------------------------------------

    /** Where a line over {@code at} hangs from: the underside of the roof above, or the loft in the open. */
    public static Vec3 anchor(Level level, Vec3 at) {
        BlockPos p = BlockPos.containing(at);
        for (int dy = 2; dy <= RiggingRules.LOFT; dy++) {
            BlockPos q = p.above(dy);
            if (!level.getBlockState(q).getCollisionShape(level, q).isEmpty()) return new Vec3(at.x, q.getY(), at.z);
        }
        return new Vec3(at.x, at.y + RiggingRules.LOFT, at.z);
    }

    /** Whether {@code at} is under a roof (a line there hangs from it). */
    public static boolean roofed(Level level, Vec3 at) {
        return anchor(level, at).y < at.y + RiggingRules.LOFT - 0.01;
    }

    /** A rope from {@code a} down to {@code b}, seen by everyone near. */
    public static void rope(ServerLevel level, Vec3 a, Vec3 b) {
        Vec3 d = b.subtract(a);
        int n = (int) Math.max(2, Math.min(40, d.length() * 2));
        for (int i = 0; i <= n; i++) {
            Vec3 p = a.add(d.scale(i / (double) n));
            level.sendParticles(ROPE, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
    }

    // --- the primitives ------------------------------------------------------------------------------------

    /** Hoist: yanked up {@code height} blocks on a line and left hanging {@code ticks}. */
    public static void hoist(CastContext ctx, LivingEntity load, double height, int ticks) {
        if (EffectPrimitives.boss(load)) height *= 0.25;
        hang(ctx.level(), load, height, ticks, ctx.caster().getUUID(), false);
    }

    /** Puts {@code load} on a line {@code height} up for {@code ticks}. Returns its line. */
    static Line hang(ServerLevel level, LivingEntity load, double height, int ticks, @Nullable UUID owner, boolean rite) {
        Vec3 anchor = anchor(level, load.position());
        double top = Math.min(load.getY() + height, anchor.y - load.getBbHeight() - 0.2);
        Line l = new Line(load, anchor, Math.max(load.getY(), top), level.getGameTime() + ticks, owner, rite);
        Line old = LINES.put(load.getUUID(), l);
        if (old != null && old.rite && !rite) {
            // A rite line keeps its hold; a payload only lifts it again.
            LINES.put(load.getUUID(), new Line(load, old.anchor, Math.max(old.holdY, l.holdY), Math.max(old.until, l.until), old.owner, true));
        }
        load.setDeltaMovement(load.getDeltaMovement().multiply(0.3, 0, 0.3).add(0, 0.6, 0));
        load.hurtMarked = true;
        load.fallDistance = 0;
        rope(level, anchor, load.position().add(0, load.getBbHeight(), 0));
        RelicSounds.play(level, load.getX(), load.getY(), load.getZ(), SoundEvents.LEASH_KNOT_PLACE, SoundSource.PLAYERS, 1f, 0.6f);
        RelicSounds.play(level, anchor.x, anchor.y, anchor.z, com.jams.relicforge.secret.BuildingSounds.CREAK, SoundSource.PLAYERS, 0.6f, 0.7f);
        return LINES.get(load.getUUID());
    }

    /** Tangle: legs wrapped for {@code ticks}, slowed and unable to jump. */
    public static void tangle(CastContext ctx, LivingEntity load, int ticks) {
        TANGLED.merge(load.getUUID(), ctx.level().getGameTime() + ticks, Math::max);
        load.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN, ticks, 1, false, true), ctx.caster());
        RelicSounds.play(ctx.level(), load.getX(), load.getY(), load.getZ(), SoundEvents.LEASH_KNOT_PLACE, SoundSource.PLAYERS, 0.8f, 1.3f);
    }

    /** Flown out: hauled {@code distance} blocks sideways along an overhead track, across the caster's look. */
    public static void flownOut(CastContext ctx, LivingEntity load, double distance) {
        if (EffectPrimitives.boss(load)) distance *= 0.25;
        Vec3 look = ctx.look().multiply(1, 0, 1);
        if (look.lengthSqr() < 1e-4) look = new Vec3(1, 0, 0);
        Vec3 side = new Vec3(-look.z, 0, look.x).normalize();
        // The track runs the way the load is from the caster's line of sight, so it's hauled off to that side.
        Vec3 rel = load.position().subtract(ctx.feet());
        if (rel.dot(side) < 0) side = side.scale(-1);
        int ticks = RiggingRules.FLOWN_TICKS;
        synchronized (HAULS) {
            HAULS.add(new Haul(load, side.scale(distance / ticks), anchor(ctx.level(), load.position()), new int[]{ticks}));
        }
        RelicSounds.play(ctx.level(), load.getX(), load.getY(), load.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1f, 0.6f);
    }

    /** Dead weight: for {@code ticks} it falls fast and hard and can't be knocked up. */
    public static void deadWeight(CastContext ctx, LivingEntity load, int ticks) {
        DEAD.merge(load.getUUID(), ctx.level().getGameTime() + ticks, Math::max);
        LINES.remove(load.getUUID());
        RelicSounds.play(ctx.level(), load.getX(), load.getY(), load.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.4f, 0.5f);
    }

    /** Counterweight: the caster is moved {@code share} of the way the target was thrown, the other way. */
    public static void counterweight(CastContext ctx, LivingEntity target, double share) {
        LivingEntity c = ctx.caster();
        if (target == c) return;
        Vec3 away = c.position().subtract(target.position()).multiply(1, 0, 1);
        if (away.lengthSqr() < 1e-4) return;
        away = away.normalize().scale(0.8 * share);
        c.push(away.x, 0.15 * share, away.z);
        c.hurtMarked = true;
    }

    // --- the rite's lines ----------------------------------------------------------------------------------

    /** How many rite lines {@code owner} has up. */
    public static int linesOf(UUID owner) {
        int n = 0;
        for (Line l : LINES.values()) if (l.rite && owner.equals(l.owner) && l.load.isAlive()) n++;
        return n;
    }

    /** Lets go every rite line of {@code owner}: all they hang falls. Returns how many. */
    public static int letGo(ServerLevel level, UUID owner) {
        int n = 0;
        for (Iterator<Line> it = LINES.values().iterator(); it.hasNext(); ) {
            Line l = it.next();
            if (!l.rite || !owner.equals(l.owner)) continue;
            it.remove();
            n++;
            RelicSounds.play(level, l.load.getX(), l.load.getY(), l.load.getZ(), SoundEvents.LEASH_KNOT_BREAK, SoundSource.PLAYERS, 1f, 0.8f);
        }
        return n;
    }

    /** A rite line of {@code owner}'s, as the Rigging Plot shows it: what hangs, and until when. */
    public record Up(LivingEntity load, long until) {}

    /** {@code owner}'s rite lines up, oldest first. */
    public static List<Up> upOf(UUID owner) {
        List<Up> out = new java.util.ArrayList<>();
        for (Line l : LINES.values()) if (l.rite && owner.equals(l.owner) && l.load.isAlive()) out.add(new Up(l.load, l.until));
        out.sort(java.util.Comparator.comparingLong(Up::until));
        return out;
    }

    /** Lets go the one rite line of {@code owner}'s holding the creature {@code load}; whether there was one. */
    public static boolean cut(ServerLevel level, UUID owner, UUID load) {
        Line l = LINES.get(load);
        if (l == null || !l.rite || !owner.equals(l.owner)) return false;
        LINES.remove(load);
        RelicSounds.play(level, l.load.getX(), l.load.getY(), l.load.getZ(), SoundEvents.LEASH_KNOT_BREAK, SoundSource.PLAYERS, 1f, 0.8f);
        return true;
    }

    /** Drops the oldest rite line of {@code owner} (to make room for a new one). */
    static void dropOldest(UUID owner) {
        Line oldest = null;
        for (Line l : LINES.values()) if (l.rite && owner.equals(l.owner) && (oldest == null || l.until < oldest.until)) oldest = l;
        if (oldest != null) LINES.remove(oldest.load.getUUID());
    }

    /** Whether {@code e} hangs on a line. */
    public static boolean hanging(LivingEntity e) {
        return LINES.containsKey(e.getUUID());
    }

    // --- ticks ---------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        long tick = server.getTickCount();
        for (Iterator<Line> it = LINES.values().iterator(); it.hasNext(); ) {
            Line l = it.next();
            LivingEntity e = l.load;
            if (e.isRemoved() || !e.isAlive() || !(e.level() instanceof ServerLevel level) || level.getGameTime() > l.until) {
                it.remove();
                continue;
            }
            double dy = l.holdY - e.getY();
            Vec3 v = e.getDeltaMovement();
            // Held swinging under the anchor: drawn back under it, up or down to the hold.
            Vec3 under = new Vec3(l.anchor.x - e.getX(), 0, l.anchor.z - e.getZ()).scale(0.04);
            e.setDeltaMovement(v.x * 0.9 + under.x, Math.max(-0.3, Math.min(0.6, dy * 0.35)), v.z * 0.9 + under.z);
            e.hurtMarked = true;
            e.fallDistance = 0;
            if (tick % 4 == 0) rope(level, l.anchor, e.position().add(0, e.getBbHeight(), 0));
        }
        synchronized (HAULS) {
            for (Iterator<Haul> it = HAULS.iterator(); it.hasNext(); ) {
                Haul h = it.next();
                LivingEntity e = h.load();
                if (e.isRemoved() || !e.isAlive() || --h.left()[0] < 0 || !(e.level() instanceof ServerLevel level)) {
                    it.remove();
                    continue;
                }
                e.setDeltaMovement(h.step().x, Math.max(0.05, e.getDeltaMovement().y * 0.5), h.step().z);
                e.hurtMarked = true;
                e.fallDistance = 0;
                if (h.left()[0] % 3 == 0) {
                    Vec3 top = new Vec3(e.getX(), h.anchorStart().y, e.getZ());
                    rope(level, top, e.position().add(0, e.getBbHeight(), 0));
                    level.sendParticles(ROPE, top.x, top.y, top.z, 4, 0.6, 0, 0.6, 0);
                }
            }
        }
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (e.level().isClientSide()) return;
        long now = e.level().getGameTime();
        Long tangled = TANGLED.get(e.getUUID());
        if (tangled != null) {
            if (now > tangled) TANGLED.remove(e.getUUID());
            else if (e.onGround() && e.getDeltaMovement().y > 0) {
                e.setDeltaMovement(e.getDeltaMovement().multiply(1, 0, 1));
                e.hurtMarked = true;
            }
        }
        Long dead = DEAD.get(e.getUUID());
        if (dead != null) {
            if (now > dead) DEAD.remove(e.getUUID());
            else {
                Vec3 v = e.getDeltaMovement();
                double y = e.onGround() ? Math.min(0, v.y) : Math.min(v.y, -RiggingRules.DEAD_FALL);
                if (y != v.y) {
                    e.setDeltaMovement(v.x, y, v.z);
                    e.hurtMarked = true;
                }
            }
        }
    }

    /** A dead weight lands hard: fall damage counts from {@link RiggingRules#DEAD_FROM} blocks, not three. */
    @SubscribeEvent
    public static void onFall(LivingFallEvent event) {
        LivingEntity e = event.getEntity();
        Long dead = DEAD.get(e.getUUID());
        if (dead == null || e.level().getGameTime() > dead) return;
        if (event.getDistance() >= RiggingRules.DEAD_FROM) {
            event.setDistance(event.getDistance() + (3 - (float) RiggingRules.DEAD_FROM));
            event.setDamageMultiplier(event.getDamageMultiplier() * 1.5f);
            if (e.level() instanceof ServerLevel level)
                RelicSounds.play(level, e.getX(), e.getY(), e.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.8f, 0.5f);
        }
    }

    @SubscribeEvent
    public static void onStop(ServerStoppingEvent event) {
        LINES.clear();
        TANGLED.clear();
        DEAD.clear();
        synchronized (HAULS) {
            HAULS.clear();
        }
    }
}
