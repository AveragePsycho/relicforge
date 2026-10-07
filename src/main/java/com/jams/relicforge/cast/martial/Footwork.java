package com.jams.relicforge.cast.martial;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Casters;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.Movement;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.DeliveryRules;
import com.jams.relicforge.core.martial.ArtMotion;
import com.jams.relicforge.core.martial.LeapPlan;
import com.jams.relicforge.core.martial.MartialArt;
import com.jams.relicforge.core.martial.MartialRules;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.stats.ControlResist;
import com.jams.relicforge.effect.ControlEffects;
import com.jams.relicforge.effect.ControlResistance;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.network.VfxPacket.Kind;
import com.jams.relicforge.registry.ModEffects;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The arts of the body: Shove, Leap Slam, Grab, Warcry, Blade Dance and Thousand Cuts, and the slams they cause. */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Footwork {
    private Footwork() {}

    /** Casters mid-leap or mid-dance: no fall damage, and a dancer can't be struck. */
    private static final Set<UUID> LEAPING = new HashSet<>();
    private static final Set<UUID> DANCING = new HashSet<>();

    // --- slams ----------------------------------------------------------------------------------------

    /**
     * Follows a creature sent flying for up to {@code ticks}: if it hits a wall, it takes a slam; if it hits another
     * creature, both do (and the other is knocked on). {@code landing} also counts hitting the ground as a slam (a
     * creature spiked down). The slam is {@code share} of {@link MartialRules#SLAM_SHARE} of a relic hit plus half
     * the art's weapon share, and stuns briefly.
     */
    static void watchSlam(Martial.Swing s, LivingEntity t, int ticks, double share, boolean landing) {
        Set<UUID> done = new HashSet<>();
        done.add(t.getUUID());
        ArtTicker.start(age -> {
            if (!t.isAlive() || t.isRemoved() || age > ticks) return false;
            Vec3 v = t.getDeltaMovement();
            if (age > 1 && (t.horizontalCollision || landing && t.onGround())) {
                slam(s, t, v, share);
                return false;
            }
            for (LivingEntity other : t.level().getEntitiesOfClass(LivingEntity.class, t.getBoundingBox().inflate(0.2),
                    o -> o != t && o != s.caster && !done.contains(o.getUUID()) && Targeting.isValidTarget(s.ctx, o))) {
                done.add(other.getUUID());
                slam(s, t, v, share);
                slam(s, other, v, share);
                other.setDeltaMovement(other.getDeltaMovement().add(v.scale(0.6)).add(0, 0.2, 0));
                other.hurtMarked = true;
                return false;
            }
            return age > 3 && v.lengthSqr() < 0.04 && t.onGround() ? false : true;
        });
    }

    private static void slam(Martial.Swing s, LivingEntity t, Vec3 motion, double share) {
        s.hit(t, s.art.weapon * 0.5 * share, MartialRules.SLAM_SHARE * share, null);
        if (t.isAlive() && !EffectPrimitives.boss(t)) {
            t.addEffect(new MobEffectInstance(ModEffects.STUNNED.get(), MartialRules.SLAM_STUN_TICKS, 0, false, true), s.caster);
        }
        Visuals.art(s.ctx, Kind.ART_SLAM, t.position().add(0, t.getBbHeight() * 0.5, 0), motion, Math.max(t.getBbWidth(), t.getBbHeight() * 0.5), 1);
        Strikes.sound(t, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.6f);
    }

    /** Sends a creature flying along {@code dir}, less so the more it resists knockback. */
    private static void fling(LivingEntity t, Vec3 dir, double speed, double lift) {
        double resist = t.getAttribute(Attributes.KNOCKBACK_RESISTANCE) != null ? t.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) : 0;
        double k = Math.max(0.15, 1 - resist);
        t.setDeltaMovement(dir.scale(speed * k).add(0, lift, 0));
        t.hurtMarked = true;
        t.fallDistance = 0;
    }

    // --- shove ----------------------------------------------------------------------------------------

    /** A kick that blasts the creature in front away; what it hits on the way, it hits hard. */
    static void shove(Martial.Swing s) {
        CastContext ctx = s.ctx;
        s.pose(ArtMotion.Phase.STRIKE);
        RelicScheduler.later(3, () -> {
            if (Casters.gone(s.caster)) return;
            LivingEntity t = Martial.aimed(ctx, s.reach());
            if (t == null) {
                List<LivingEntity> front = Martial.inFront(ctx, s.reach(), MartialRules.FRONT_DOT);
                t = front.isEmpty() ? null : front.get(0);
            }
            Strikes.sound(s.caster, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.8f);
            if (t == null) return;
            s.hit(t, s.art.weapon, s.art.relic, t.position());
            Visuals.strike(ctx, t, ctx.eye());
            if (!t.isAlive() || EffectPrimitives.boss(t) || ControlResistance.tryResist(t, ControlResist.Control.STUN, 20)) return;
            fling(t, Martial.flatLook(ctx), MartialRules.SHOVE_SPEED * s.affinity, MartialRules.SHOVE_LIFT);
            watchSlam(s, t, MartialRules.SHOVE_FOLLOW, 1.0, false);
        });
    }

    // --- leap slam ------------------------------------------------------------------------------------

    /** Leap toward your aim and come down like a hammer: a shockwave where you land. */
    static void leap(Martial.Swing s) {
        CastContext ctx = s.ctx;
        LivingEntity c = s.caster;
        ServerLevel level = ctx.level();
        double range = MartialRules.LEAP_RANGE * ctx.profile().range() / 24.0;
        Vec3 eye = ctx.eye();
        Vec3 aim = Targeting.blockEnd(ctx, eye, ctx.look(), range);
        Vec3 flat = new Vec3(aim.x - c.getX(), 0, aim.z - c.getZ());
        if (flat.length() > range) flat = flat.normalize().scale(range);
        Vec3 over = c.position().add(flat);
        // Come down on the ground under the aim point (or where the leap tops out over a drop).
        var down = level.clip(new ClipContext(over.add(0, 1.5, 0), over.add(0, -8, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, c));
        double landY = down.getType() == net.minecraft.world.phys.HitResult.Type.MISS ? c.getY() : down.getLocation().y;
        LeapPlan.Plan plan = LeapPlan.plan(flat.length(), landY - c.getY());
        Vec3 dir = flat.lengthSqr() < 1e-4 ? Martial.flatLook(ctx) : flat.normalize();
        c.setDeltaMovement(dir.scale(plan.horizontal()).add(0, plan.vertical(), 0));
        c.hurtMarked = true;
        c.fallDistance = 0;
        LEAPING.add(c.getUUID());
        s.pose(ArtMotion.Phase.DRAW);
        Visuals.shockwave(ctx, c.position(), 1.2);
        Strikes.sound(c, SoundEvents.ENDER_DRAGON_FLAP, 0.8f);
        ArtTicker.start(age -> {
            if (Casters.gone(c)) {
                LEAPING.remove(c.getUUID());
                return false;
            }
            c.fallDistance = 0;
            boolean down2 = age > 3 && (c.onGround() || c.isInWater());
            if (!down2 && age < MartialRules.LEAP_MAX_TICKS) return true;
            land(s);
            return false;
        });
    }

    private static void land(Martial.Swing s) {
        CastContext ctx = s.ctx;
        LivingEntity c = s.caster;
        RelicScheduler.later(10, () -> LEAPING.remove(c.getUUID()));
        s.pose(ArtMotion.Phase.FOLLOW);
        double radius = ctx.profile().radius() + (s.favoured() ? MartialRules.LEAP_RADIUS_FAVOURED : 0);
        Vec3 feet = c.position();
        Visuals.shockwave(ctx, feet, radius);
        if (s.favoured()) Visuals.eruption(ctx, feet, radius * 0.6);
        Strikes.sound(c, SoundEvents.GENERIC_EXPLODE, 1.4f);
        Strikes.sound(c, SoundEvents.ANVIL_LAND, 0.6f);
        boolean first = true;
        for (LivingEntity e : Targeting.inArea(ctx, feet, radius)) {
            s.hit(e, s.art.weapon, s.art.relic, first ? feet : null);
            first = false;
            if (e.isAlive() && !EffectPrimitives.boss(e)) {
                Vec3 out = e.position().subtract(feet).multiply(1, 0, 1);
                fling(e, out.lengthSqr() < 1e-4 ? Vec3.ZERO : out.normalize(), 0.5, 0.45);
            }
        }
        if (first) com.jams.relicforge.cast.EffectRunner.resolve(ctx, List.of(), feet); // nothing hit: the ground effects still land
    }

    @SubscribeEvent
    public static void onFall(LivingFallEvent event) {
        if (LEAPING.contains(event.getEntity().getUUID()) || DANCING.contains(event.getEntity().getUUID())) event.setDistance(0);
    }

    // --- grab -----------------------------------------------------------------------------------------

    private static final class Grab {
        final CastContext ctx;
        final LivingEntity target;
        final long since;
        long lastPulse;

        Grab(CastContext ctx, LivingEntity target, long since) {
            this.ctx = ctx;
            this.target = target;
            this.since = since;
            this.lastPulse = since;
        }
    }

    private static final Map<UUID, Grab> GRABS = new HashMap<>();
    /** Grabbers that reached and found nothing: they wait, hands out, until the key comes up. */
    private static final Set<UUID> REACHING = new HashSet<>();

    /** One pulse of a held grab: seize the creature in front, then keep it held up in front of you. */
    static void grab(Martial.Swing s) {
        CastContext ctx = s.ctx;
        LivingEntity c = s.caster;
        long now = ctx.level().getGameTime();
        Grab held = GRABS.get(c.getUUID());
        if (held != null) {
            held.lastPulse = now;
            s.hit(held.target, 0, MartialRules.GRAB_HOLD_SHARE, null);
            return;
        }
        LivingEntity t = Martial.aimed(ctx, s.reach());
        boolean liftable = t != null && !EffectPrimitives.boss(t) && t.getBbWidth() <= MartialRules.GRAB_MAX_WIDTH
                && t.getBbHeight() <= MartialRules.GRAB_MAX_HEIGHT;
        if (!liftable || ControlResistance.tryResist(t, ControlResist.Control.ROOT, MartialRules.GRAB_MAX_TICKS)) {
            if (REACHING.add(c.getUUID())) s.pose(ArtMotion.Phase.HOLD);
            return;
        }
        REACHING.remove(c.getUUID());
        Grab g = new Grab(ctx, t, now);
        GRABS.put(c.getUUID(), g);
        s.pose(ArtMotion.Phase.HOLD);
        Strikes.sound(c, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.4f);
        s.hit(t, s.art.weapon * 0.25, 0, null);
        ArtTicker.start(age -> {
            if (GRABS.get(c.getUUID()) != g) return false;
            long tick = c.level().getGameTime();
            if (Casters.gone(c) || !t.isAlive() || t.level() != c.level()) {
                GRABS.remove(c.getUUID());
                Martial.pose(c, ctx.genome(), MartialArt.GRAB, ArtMotion.Phase.STOP, 0, Martial.weaponClass(c.getMainHandItem()));
                return false;
            }
            // Held too long, or the hold stopped pulsing without the key coming up (a mob's): it's thrown.
            if (tick - g.since > MartialRules.GRAB_MAX_TICKS || tick - g.lastPulse > 10) {
                release(c, ctx.genome());
                return false;
            }
            Vec3 at = c.getEyePosition().add(c.getLookAngle().scale(1.2 + t.getBbWidth() * 0.5)).add(0, -t.getBbHeight() * 0.55, 0);
            if (!c.level().noCollision(t, t.getBoundingBox().move(at.subtract(t.position())))) at = t.position();
            if (t instanceof Player) Movement.place(t, (ServerLevel) t.level(), at, t.getYRot(), t.getXRot());
            else t.teleportTo(at.x, at.y, at.z);
            t.setDeltaMovement(Vec3.ZERO);
            t.fallDistance = 0;
            t.hurtMarked = true;
            return true;
        });
    }

    /** The grab's key came up: what's held is thrown along your aim. */
    static void release(LivingEntity caster, RelicGenome g) {
        REACHING.remove(caster.getUUID());
        Grab held = GRABS.remove(caster.getUUID());
        if (held == null) {
            Martial.pose(caster, g, MartialArt.GRAB, ArtMotion.Phase.STOP, 0, Martial.weaponClass(caster.getMainHandItem()));
            return;
        }
        Martial.Swing s = new Martial.Swing(held.ctx, MartialArt.GRAB);
        s.pose(ArtMotion.Phase.FOLLOW);
        LivingEntity t = held.target;
        RelicScheduler.later(3, () -> {
            if (!t.isAlive() || Casters.gone(caster)) return;
            fling(t, caster.getLookAngle(), MartialRules.GRAB_THROW_SPEED * s.affinity, 0.25);
            Strikes.sound(caster, SoundEvents.PLAYER_ATTACK_STRONG, 0.7f);
            watchSlam(s, t, 30, 1.0, true);
        });
    }

    // --- warcry ---------------------------------------------------------------------------------------

    /** A shout that draws every enemy round you onto you (or frightens them off, by element) and steels you. */
    static void warcry(Martial.Swing s) {
        CastContext ctx = s.ctx;
        LivingEntity c = s.caster;
        s.pose(ArtMotion.Phase.STRIKE);
        double radius = MartialRules.WARCRY_RADIUS * ctx.profile().radius() / 4.0;
        boolean frighten = !ctx.genome().elements().isEmpty() && MartialRules.frightens(ctx.genome().elements().get(0));
        Visuals.art(ctx, Kind.ART_ROAR, c.getEyePosition(), ctx.look(), radius, frighten ? 1 : 0);
        Strikes.sound(c, SoundEvents.RAVAGER_ROAR, 1.25f);
        int edge = (int) Math.round(MartialRules.WARCRY_EDGE_TICKS * DeliveryRules.durationScale(ctx.genome()));
        c.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, edge, 0, false, true));
        c.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, edge, 0, false, true));
        boolean first = true;
        for (LivingEntity e : Targeting.inArea(ctx, c.position(), radius)) {
            s.hit(e, 0, s.art.relic, first ? c.position() : null);
            first = false;
            if (!(e instanceof Mob m) || !e.isAlive() || EffectPrimitives.boss(e) || c.isAlliedTo(e)) continue;
            if (frighten) {
                ControlEffects.remember(e, c);
                e.addEffect(new MobEffectInstance(ModEffects.FEARED.get(), MartialRules.WARCRY_TAUNT_TICKS / 2, 0, false, true), c);
            } else if (!ControlResistance.tryResist(e, ControlResist.Control.FEAR, MartialRules.WARCRY_TAUNT_TICKS)) {
                m.setTarget(c);
            }
        }
    }

    // --- blade dance ----------------------------------------------------------------------------------

    /** Flicker from enemy to enemy, cutting each, then land back where you began. You can't be struck mid-dance. */
    static void bladeDance(Martial.Swing s) {
        CastContext ctx = s.ctx;
        LivingEntity c = s.caster;
        ServerLevel level = ctx.level();
        double reach = MartialRules.DANCE_REACH * ctx.profile().range() / 24.0;
        int count = MartialRules.DANCE_TARGETS + ctx.profile().extraTargets() - 2 + (s.favoured() ? 1 : 0);
        List<LivingEntity> pool = new ArrayList<>(Targeting.around(ctx, c.position(), reach));
        pool.removeIf(e -> !c.hasLineOfSight(e));
        List<LivingEntity> chain = new ArrayList<>();
        Vec3 at = c.position();
        while (chain.size() < count && !pool.isEmpty()) {
            final Vec3 from = at;
            LivingEntity next = pool.stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(from))).orElseThrow();
            pool.remove(next);
            chain.add(next);
            at = next.position();
        }
        if (chain.isEmpty()) {
            Strikes.sound(c, SoundEvents.PLAYER_ATTACK_NODAMAGE, 1.2f);
            return;
        }
        Vec3 start = c.position();
        float yaw = c.getYRot(), pitch = c.getXRot();
        DANCING.add(c.getUUID());
        s.pose(ArtMotion.Phase.HOLD);
        int gap = MartialRules.DANCE_GAP;
        Vec3[] last = {start};
        RelicScheduler.repeat(1, chain.size() + 1, gap, i -> {
            if (Casters.gone(c)) {
                DANCING.remove(c.getUUID());
                return;
            }
            if (i == chain.size()) {
                Visuals.art(ctx, Kind.ART_STEP, last[0], start, 0, c.getId());
                Movement.place(c, level, start, yaw, pitch);
                c.setDeltaMovement(Vec3.ZERO);
                c.hurtMarked = true;
                Martial.pose(c, ctx.genome(), MartialArt.BLADE_DANCE, ArtMotion.Phase.STOP, 0, s.weapon);
                RelicScheduler.later(6, () -> DANCING.remove(c.getUUID()));
                return;
            }
            LivingEntity t = chain.get(i);
            if (!t.isAlive() || t.level() != level) return;
            Vec3 d = t.position().subtract(last[0]).multiply(1, 0, 1);
            Vec3 dir = d.lengthSqr() < 1e-4 ? Martial.flatLook(ctx) : d.normalize();
            Vec3 dest = null;
            for (double side : new double[]{1, -1}) {
                // Land just past it (or just short, if past is a wall), facing back at it.
                Vec3 cand = t.position().add(dir.scale(side * (t.getBbWidth() * 0.5 + 0.9)));
                if (level.noCollision(c, c.getBoundingBox().move(cand.subtract(c.position())))) {
                    dest = cand;
                    break;
                }
            }
            if (dest == null) dest = c.position();
            Vec3 face = t.position().subtract(dest);
            float fy = (float) (Math.toDegrees(Math.atan2(-face.x, face.z)));
            Visuals.art(ctx, Kind.ART_STEP, last[0], dest, 1, c.getId());
            Movement.place(c, level, dest, fy, 10);
            c.setDeltaMovement(Vec3.ZERO);
            c.hurtMarked = true;
            last[0] = dest;
            s.hit(t, s.art.weapon, s.art.relic, i == 0 ? t.position() : null);
            Visuals.strike(ctx, t, dest.add(0, 1.2, 0));
            Strikes.sound(c, SoundEvents.PLAYER_ATTACK_SWEEP, 1.5f + 0.1f * i);
        });
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onAttacked(LivingAttackEvent event) {
        if (!DANCING.isEmpty() && DANCING.contains(event.getEntity().getUUID())
                && !event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            event.setCanceled(true);
        }
    }

    // --- thousand cuts --------------------------------------------------------------------------------

    /**
     * Everything round you is held still while a storm of cuts falls on it, then it all shatters at once. Bosses aren't
     * held, but are cut all the same.
     */
    static void thousandCuts(Martial.Swing s) {
        CastContext ctx = s.ctx;
        LivingEntity c = s.caster;
        double radius = MartialRules.CUTS_RADIUS * ctx.profile().radius() / 4.0;
        List<LivingEntity> caught = new ArrayList<>(Targeting.inArea(ctx, c.position(), radius));
        s.pose(ArtMotion.Phase.STRIKE);
        Visuals.art(ctx, Kind.ART_CUTS, c.position(), Vec3.ZERO, radius, MartialRules.CUTS_TICKS);
        Strikes.sound(c, SoundEvents.BEACON_ACTIVATE, 0.5f);
        Map<UUID, Vec3> pins = new HashMap<>();
        for (LivingEntity e : caught) {
            if (EffectPrimitives.boss(e)) continue;
            pins.put(e.getUUID(), e.position());
            int ticks = MartialRules.CUTS_TICKS + 4;
            e.addEffect(new MobEffectInstance(ModEffects.TIME_SLOWED.get(), ticks, 0, false, true), c);
            if (e instanceof Player) e.addEffect(new MobEffectInstance(ModEffects.STUNNED.get(), ticks, 0, false, true), c);
        }
        int pulses = MartialRules.CUTS_PULSES;
        double small = MartialRules.CUTS_SPLIT / pulses;
        ArtTicker.start(age -> {
            if (Casters.gone(c)) return false;
            for (LivingEntity e : caught) {
                Vec3 pin = pins.get(e.getUUID());
                if (pin == null || !e.isAlive() || e instanceof Player) continue;
                e.teleportTo(pin.x, pin.y, pin.z);
                e.setDeltaMovement(Vec3.ZERO);
                e.hurtMarked = true;
            }
            if (age > 0 && age % (MartialRules.CUTS_TICKS / pulses) == 0 && age < MartialRules.CUTS_TICKS) {
                for (LivingEntity e : caught) {
                    s.hit(e, s.art.weapon * small, s.art.relic * small, null);
                    // Stay held: the cuts mustn't knock anything out of the stillness.
                    if (pins.containsKey(e.getUUID())) e.setDeltaMovement(Vec3.ZERO);
                }
                Strikes.sound(c, SoundEvents.PLAYER_ATTACK_SWEEP, 1.6f + 0.05f * age / 5f);
            }
            if (age < MartialRules.CUTS_TICKS) return true;
            boolean first = true;
            for (LivingEntity e : caught) {
                s.hit(e, s.art.weapon * (1 - MartialRules.CUTS_SPLIT), s.art.relic * (1 - MartialRules.CUTS_SPLIT), first ? e.position() : null);
                Visuals.shatter(ctx, e.getBoundingBox().getCenter(), Math.max(1, e.getBbWidth()));
                first = false;
            }
            Strikes.sound(c, SoundEvents.GLASS_BREAK, 0.6f);
            Strikes.sound(c, SoundEvents.WARDEN_SONIC_BOOM, 1.4f);
            return false;
        });
    }

    // --- shared ---------------------------------------------------------------------------------------

    static void forget(LivingEntity e) {
        UUID id = e.getUUID();
        LEAPING.remove(id);
        DANCING.remove(id);
        GRABS.remove(id);
        REACHING.remove(id);
    }

    static void clear() {
        LEAPING.clear();
        DANCING.clear();
        GRABS.clear();
        REACHING.clear();
    }
}
