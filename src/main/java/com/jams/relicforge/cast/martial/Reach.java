package com.jams.relicforge.cast.martial;

import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Casters;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.Movement;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.martial.ArtMotion;
import com.jams.relicforge.core.martial.MartialArt;
import com.jams.relicforge.core.martial.MartialRules;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.stats.ControlResist;
import com.jams.relicforge.effect.ControlResistance;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.network.VfxPacket.Kind;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The arts whose blow leaves the blade: Crescent Wave, Weapon Throw, Impale and Severance. */
public final class Reach {
    private Reach() {}

    // --- crescent wave --------------------------------------------------------------------------------

    /** A slash that flies on as a crescent of the element, cutting everything it passes until a wall stops it. */
    static void wave(Martial.Swing s) {
        CastContext ctx = s.ctx;
        if (!ctx.fromAfar()) s.pose(ArtMotion.Phase.STRIKE);
        boolean fav = s.favoured();
        double range = MartialRules.waveRange(ctx.profile().range(), fav);
        double half = MartialRules.waveHalfWidth(ctx.profile().radius(), fav);
        RelicScheduler.later(ctx.fromAfar() ? 0 : 4, () -> {
            if (Casters.gone(s.caster)) return;
            Vec3 from = ctx.eye().add(0, -0.35, 0);
            Vec3 dir = ctx.look();
            Vec3 end = Targeting.blockEnd(ctx, from, dir, range);
            double dist = end.distanceTo(from);
            int ticks = Math.max(1, (int) Math.ceil(dist / MartialRules.WAVE_SPEED));
            Vec3 v = dir.scale(MartialRules.WAVE_SPEED);
            Visuals.art(ctx, Kind.ART_WAVE, from, v, half, ticks);
            Strikes.sound(s.caster, SoundEvents.PLAYER_ATTACK_SWEEP, 0.6f);
            Set<UUID> cut = new HashSet<>();
            ArtTicker.start(age -> {
                if (s.caster.isRemoved()) return false;
                Vec3 a = from.add(v.scale(age)), b = from.add(v.scale(Math.min(ticks, age + 1)));
                AABB box = new AABB(a, b).inflate(half, MartialRules.WAVE_HALF_HEIGHT + 0.4, half);
                for (LivingEntity e : ctx.level().getEntitiesOfClass(LivingEntity.class, box, e -> Targeting.isValidTarget(ctx, e))) {
                    if (distanceToSegment(e.getBoundingBox().getCenter(), a, b) > half + e.getBbWidth() * 0.5) continue;
                    if (!cut.add(e.getUUID())) continue;
                    s.hit(e, s.art.weapon, s.art.relic, cut.size() == 1 ? e.position() : null);
                    Visuals.strike(ctx, e, a);
                }
                return age + 1 < ticks;
            });
        });
    }

    // --- weapon throw ---------------------------------------------------------------------------------

    private static final class Thrown {
        final CastContext ctx;
        final Martial.Swing swing;
        Vec3 pos;
        /** 0 flying out, 1 stuck, 2 coming home. */
        int stage;
        long stuckUntil;
        final Set<UUID> hit = new HashSet<>();

        Thrown(CastContext ctx, Martial.Swing swing, Vec3 pos) {
            this.ctx = ctx;
            this.swing = swing;
            this.pos = pos;
        }
    }

    private static final Map<UUID, Thrown> THROWN = new HashMap<>();

    /** Hurl the weapon in hand along your aim: it hits what it passes, sticks where it stops; cast again to call it home. */
    static void weaponThrow(Martial.Swing s) {
        CastContext ctx = s.ctx;
        if (THROWN.containsKey(s.caster.getUUID())) return; // it's already out (a press recalls it; see PressBindings)
        s.pose(ArtMotion.Phase.STRIKE);
        Thrown t = new Thrown(ctx, s, ctx.hand());
        THROWN.put(s.caster.getUUID(), t);
        RelicScheduler.later(4, () -> {
            if (Casters.gone(s.caster) || THROWN.get(s.caster.getUUID()) != t) {
                THROWN.remove(s.caster.getUUID(), t);
                return;
            }
            Vec3 from = ctx.hand();
            t.pos = from;
            double range = MartialRules.THROW_RANGE * ctx.profile().range() / 24.0;
            Vec3 end = Targeting.blockEnd(ctx, ctx.eye(), ctx.look(), range);
            Vec3 path = end.subtract(from);
            double dist = path.length();
            int ticks = Math.max(1, (int) Math.ceil(dist / MartialRules.THROW_SPEED));
            Vec3 v = dist < 1e-3 ? Vec3.ZERO : path.scale(1.0 / ticks);
            Visuals.art(ctx, Kind.ART_THROW, from, end, ticks, s.caster.getId() * 4);
            Strikes.sound(s.caster, SoundEvents.TRIDENT_THROW, 1.2f);
            ArtTicker.start(age -> {
                if (THROWN.get(s.caster.getUUID()) != t || t.stage != 0) return false;
                if (Casters.gone(s.caster)) {
                    THROWN.remove(s.caster.getUUID());
                    return false;
                }
                Vec3 a = t.pos, b = age + 1 >= ticks ? end : from.add(v.scale(age + 1));
                sweepHits(t, a, b, 1.0);
                t.pos = b;
                if (age + 1 >= ticks) {
                    t.stage = 1;
                    t.stuckUntil = ctx.level().getGameTime() + MartialRules.THROW_HOLD_TICKS;
                    Visuals.art(ctx, Kind.ART_THROW, end, end.subtract(from), MartialRules.THROW_HOLD_TICKS, s.caster.getId() * 4 + 1);
                    Strikes.sound(s.caster, SoundEvents.TRIDENT_HIT_GROUND, 1.0f);
                    // Left alone it comes home by itself.
                    ArtTicker.start(wait -> {
                        if (THROWN.get(s.caster.getUUID()) != t || t.stage != 1) return false;
                        if (Casters.gone(s.caster)) {
                            THROWN.remove(s.caster.getUUID());
                            return false;
                        }
                        if (ctx.level().getGameTime() < t.stuckUntil) return true;
                        recall(s.caster);
                        return false;
                    });
                    return false;
                }
                return true;
            });
        });
    }

    /** Creatures the weapon passes on this leg of its flight, each hit once a leg. */
    private static void sweepHits(Thrown t, Vec3 a, Vec3 b, double share) {
        AABB box = new AABB(a, b).inflate(0.7);
        for (LivingEntity e : t.ctx.level().getEntitiesOfClass(LivingEntity.class, box, e -> Targeting.isValidTarget(t.ctx, e))) {
            if (!e.getBoundingBox().inflate(0.45).clip(a, b).isPresent() && !e.getBoundingBox().inflate(0.45).contains(b)) continue;
            if (!t.hit.add(e.getUUID())) continue;
            t.swing.hit(e, t.swing.art.weapon * share, t.swing.art.relic * share, t.hit.size() == 1 && t.stage == 0 ? e.position() : null);
            Visuals.strike(t.ctx, e, a);
        }
    }

    /** True while this relic's weapon is out (PressBindings gives the press to calling it home). */
    public static boolean isOut(LivingEntity caster, RelicGenome g) {
        Thrown t = THROWN.get(caster.getUUID());
        return t != null && t.ctx.genome().seed() == g.seed() && t.stage != 2;
    }

    /** Calls the thrown weapon home: it flies back to your hand, hitting what it passes on the way. */
    public static void recall(LivingEntity caster) {
        Thrown t = THROWN.get(caster.getUUID());
        if (t == null || t.stage == 2) return;
        t.stage = 2;
        t.hit.clear();
        CastContext ctx = t.ctx;
        Visuals.art(ctx, Kind.ART_THROW, t.pos, caster.position(), 0, caster.getId() * 4 + 2);
        Strikes.sound(caster, SoundEvents.TRIDENT_RETURN, 1.1f);
        ArtTicker.start(age -> {
            if (THROWN.get(caster.getUUID()) != t) return false;
            if (Casters.gone(caster) || caster.level() != ctx.level() || age > 200) {
                THROWN.remove(caster.getUUID());
                return false;
            }
            Vec3 hand = Casters.hand(caster);
            Vec3 to = hand.subtract(t.pos);
            double d = to.length();
            Vec3 next = d <= MartialRules.RECALL_SPEED ? hand : t.pos.add(to.scale(MartialRules.RECALL_SPEED / d));
            sweepHits(t, t.pos, next, MartialRules.RECALL_SHARE);
            t.pos = next;
            if (d <= MartialRules.RECALL_SPEED + 0.3) {
                THROWN.remove(caster.getUUID());
                t.swing.pose(ArtMotion.Phase.FOLLOW);
                Visuals.art(ctx, Kind.ART_THROW, hand, hand, 0, caster.getId() * 4 + 3);
                Strikes.sound(caster, SoundEvents.ITEM_PICKUP, 0.8f);
                return false;
            }
            return true;
        });
    }

    // --- impale ---------------------------------------------------------------------------------------

    /** A lunging thrust: you drive forward until the point finds a creature, then it's carried on, into whatever's behind. */
    static void impale(Martial.Swing s) {
        CastContext ctx = s.ctx;
        LivingEntity c = s.caster;
        ServerLevel level = ctx.level();
        Vec3 look = ctx.look();
        Vec3 flat = new Vec3(look.x, Math.max(-0.3, Math.min(0.3, look.y)), look.z);
        Vec3 dir = (flat.lengthSqr() < 1e-4 ? Martial.flatLook(ctx) : flat).normalize();
        double lunge = (s.favoured() ? MartialRules.IMPALE_LUNGE_FAVOURED : MartialRules.IMPALE_LUNGE) * ctx.profile().range() / 24.0;
        int lungeTicks = Math.max(2, (int) Math.ceil(lunge / MartialRules.IMPALE_SPEED));
        double reach = Math.max(1.2, s.reach() - 1.5);
        Vec3 from = c.position();
        // The point held back, then a real run: you charge along your aim until the point finds someone.
        s.pose(ArtMotion.Phase.DRAW);
        Strikes.sound(c, SoundEvents.TRIDENT_THROW, 0.7f);
        Footwork.LEAPING.add(c.getUUID());
        LivingEntity[] skewered = {null};
        int[] carried = {0};
        ArtTicker.start(age -> {
            if (Casters.gone(c) || c.level() != level) {
                Footwork.LEAPING.remove(c.getUUID());
                return false;
            }
            LivingEntity t = skewered[0];
            if (t == null) {
                if (age >= lungeTicks || (age > 0 && c.horizontalCollision)) {
                    // Nothing met: the thrust goes into the air and the run spends itself.
                    s.pose(ArtMotion.Phase.STRIKE);
                    c.setDeltaMovement(dir.scale(0.25).add(0, c.getDeltaMovement().y, 0));
                    c.hurtMarked = true;
                    Visuals.dash(ctx, from, c.position());
                    RelicScheduler.later(10, () -> Footwork.LEAPING.remove(c.getUUID()));
                    return false;
                }
                c.setDeltaMovement(dir.scale(MartialRules.IMPALE_SPEED).add(0, Math.min(0, c.getDeltaMovement().y), 0));
                c.hurtMarked = true;
                AABB point = c.getBoundingBox().expandTowards(dir.scale(reach + MartialRules.IMPALE_SPEED));
                LivingEntity met = level.getEntitiesOfClass(LivingEntity.class, point, e -> Targeting.isValidTarget(ctx, e)).stream()
                        .min(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(c))).orElse(null);
                if (met == null) return true;
                // Run through: the thrust lands, and whatever can be carried is driven on with you.
                s.pose(ArtMotion.Phase.STRIKE);
                Visuals.dash(ctx, from, c.position());
                s.hit(met, s.art.weapon, s.art.relic, met.position());
                Visuals.strike(ctx, met, c.getEyePosition());
                Strikes.sound(c, SoundEvents.TRIDENT_HIT, 1.0f);
                if (!met.isAlive() || EffectPrimitives.boss(met) || ControlResistance.tryResist(met, ControlResist.Control.STUN, 20)) {
                    c.setDeltaMovement(dir.scale(0.2));
                    c.hurtMarked = true;
                    RelicScheduler.later(10, () -> Footwork.LEAPING.remove(c.getUUID()));
                    return false;
                }
                skewered[0] = met;
                Footwork.watchSlam(s, met, MartialRules.IMPALE_CARRY_TICKS + 10, 1.0, false);
                return true;
            }
            // Carrying: both of you keep going; the creature stays on the point until something stops it.
            boolean stopped = !t.isAlive() || t.horizontalCollision || c.horizontalCollision
                    || ++carried[0] > MartialRules.IMPALE_CARRY_TICKS;
            if (stopped) {
                if (t.isAlive()) {
                    // Thrown off the point with what's left of the run.
                    t.setDeltaMovement(dir.scale(MartialRules.IMPALE_RELEASE).add(0, 0.18, 0));
                    t.hurtMarked = true;
                }
                c.setDeltaMovement(dir.scale(0.15));
                c.hurtMarked = true;
                RelicScheduler.later(10, () -> Footwork.LEAPING.remove(c.getUUID()));
                return false;
            }
            Vec3 v = dir.scale(MartialRules.IMPALE_CARRY_SPEED);
            c.setDeltaMovement(v.add(0, Math.min(0, c.getDeltaMovement().y), 0));
            c.hurtMarked = true;
            Vec3 hold = c.position().add(dir.scale(c.getBbWidth() * 0.5 + t.getBbWidth() * 0.5 + 0.5));
            if (t.position().distanceToSqr(hold) > 1.0 && level.noCollision(t, t.getBoundingBox().move(hold.subtract(t.position())))) {
                t.teleportTo(hold.x, Math.max(hold.y, t.getY()), hold.z);
            }
            t.setDeltaMovement(v.add(0, 0.04, 0));
            t.hurtMarked = true;
            t.fallDistance = 0;
            return true;
        });
    }

    // --- severance ------------------------------------------------------------------------------------

    /**
     * The world-cutting slash (Mythic). The cast key draws the blade back; letting go cuts a line through everything
     * along your aim, walls and all. The world shows the seam for a few seconds (no blocks are harmed).
     */
    static void severance(Martial.Swing s) {
        CastContext ctx = s.ctx;
        s.pose(ArtMotion.Phase.STRIKE);
        double length = MartialRules.severLength(ctx.profile().range());
        Vec3 from = ctx.eye().add(0, -0.3, 0);
        Vec3 to = from.add(ctx.look().scale(length));
        Visuals.art(ctx, Kind.ART_SEAM, from, to, 0, MartialRules.SEVER_TELL);
        Strikes.sound(s.caster, SoundEvents.WARDEN_SONIC_CHARGE, 1.6f);
        RelicScheduler.later(MartialRules.SEVER_TELL, () -> {
            if (s.caster.isRemoved()) return;
            Visuals.art(ctx, Kind.ART_SEAM, from, to, MartialRules.SEVER_SEAM_TICKS, 1);
            Strikes.sound(s.caster, SoundEvents.WARDEN_SONIC_BOOM, 0.7f);
            AABB box = new AABB(from, to).inflate(MartialRules.SEVER_HALF_WIDTH + 1);
            List<LivingEntity> cut = new ArrayList<>(ctx.level().getEntitiesOfClass(LivingEntity.class, box, e -> Targeting.isValidTarget(ctx, e)));
            cut.removeIf(e -> distanceToSegment(e.getBoundingBox().getCenter(), from, to) > MartialRules.SEVER_HALF_WIDTH + e.getBbWidth() * 0.5 + e.getBbHeight() * 0.25);
            cut.sort(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(from)));
            if (!cut.isEmpty() && s.caster instanceof net.minecraft.server.level.ServerPlayer sp) com.jams.relicforge.advancement.CodeAdvancements.award(sp, "relics/severance");
            boolean first = true;
            for (LivingEntity e : cut) {
                s.hit(e, s.art.weapon, s.art.relic, first ? e.position() : null);
                Visuals.strike(ctx, e, from);
                first = false;
            }
        });
    }

    // --- shared ---------------------------------------------------------------------------------------

    static double distanceToSegment(Vec3 p, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double len2 = ab.lengthSqr();
        if (len2 < 1e-8) return p.distanceTo(a);
        double t = Math.max(0, Math.min(1, p.subtract(a).dot(ab) / len2));
        return p.distanceTo(a.add(ab.scale(t)));
    }

    /** A weapon still out when its thrower leaves comes home with them. */
    static void forget(LivingEntity e) {
        THROWN.remove(e.getUUID());
    }

    static void clear() {
        THROWN.clear();
    }

    @Nullable
    static Vec3 thrownAt(ServerPlayer p) {
        Thrown t = THROWN.get(p.getUUID());
        return t == null ? null : t.pos;
    }
}
