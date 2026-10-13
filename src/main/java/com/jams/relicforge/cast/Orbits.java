package com.jams.relicforge.cast;

import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.conjure.OrbitSpec;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Orbiting constructs on the server (rf89, {@link OrbitSpec}). Each pulse tells nearby clients the ring
 * is up and then, every tick until the next pulse, checks where each construct is: whatever a construct
 * passes through is hit once per pass and shoved outward and along the orbit; boulders swat projectiles
 * out of the air. Sneak-cast while the ring is up hurls the construct nearest your aim, which grows back
 * {@link OrbitSpec#REGROW_TICKS} after it lands.
 */
public final class Orbits {
    private Orbits() {}

    private record Key(UUID caster, long seed) {}

    private static final class Ring {
        final long[] regrowAt;
        final long born;
        long lastPulse;
        /** (entity id << 3 | construct) to the tick it last hit, so one pass hits once. */
        final Map<Long, Long> lastHit = new HashMap<>();

        Ring(int count, long now) {
            regrowAt = new long[count];
            born = now;
            lastPulse = now;
        }

        int missingMask(long now) {
            int mask = 0;
            for (int i = 0; i < regrowAt.length; i++) if (regrowAt[i] > now) mask |= 1 << i;
            return mask;
        }

        boolean present(int i, long now) {
            return regrowAt[i] <= now && now >= born + OrbitSpec.ASSEMBLE_TICKS;
        }
    }

    private static final Map<Key, Ring> RINGS = new ConcurrentHashMap<>();

    public static OrbitSpec spec(RelicGenome g) {
        return OrbitSpec.of(com.jams.relicforge.core.conjure.FormSpec.look(com.jams.relicforge.RelicContent.pool(), g.form()), g.rarity().ordinal());
    }

    /** Where construct {@code i} is at {@code time}. */
    public static Vec3 at(OrbitSpec o, LivingEntity caster, double radius, int i, double time) {
        double a = o.angle(i, time);
        return caster.position().add(Math.cos(a) * radius, o.height() + o.bob(i, time), Math.sin(a) * radius);
    }

    public static void pulse(CastContext ctx) {
        LivingEntity caster = ctx.caster();
        ServerLevel level = ctx.level();
        long now = level.getGameTime();
        OrbitSpec o = spec(ctx.genome());
        Key key = new Key(caster.getUUID(), ctx.genome().seed());
        Ring ring = RINGS.get(key);
        boolean fresh = ring == null || ring.lastPulse < now - ctx.pulseTicks() * 3L || ring.regrowAt.length != o.count();
        if (fresh) {
            ring = new Ring(o.count(), now);
            RINGS.put(key, ring);
            RINGS.entrySet().removeIf(e -> e.getValue().lastPulse < now - 400);
        }
        ring.lastPulse = now;
        double radius = ctx.profile().radius();
        Visuals.orbit(ctx, radius, ring.missingMask(now), OrbitSpec.index(o.form()), fresh);
        // A pulse carries pulseTicks/20 of a second's worth; each pass gets its share of a second's worth.
        double perHit = ctx.intensity() * (20.0 / Math.max(1, ctx.pulseTicks())) * o.hitShare();
        CastContext hit = ctx.withIntensity(perHit);
        final Ring r = ring;
        RelicScheduler.repeat(1, Math.max(1, ctx.pulseTicks()), 1, k -> contacts(hit, o, key, r, radius));
    }

    private static void contacts(CastContext ctx, OrbitSpec o, Key key, Ring ring, double radius) {
        LivingEntity caster = ctx.caster();
        if (RINGS.get(key) != ring || caster.isRemoved() || !caster.isAlive()) return;
        ServerLevel level = ctx.level();
        long now = level.getGameTime();
        if (now > ring.lastPulse + ctx.pulseTicks() + 1) return; // switched off: no pulse came
        // A construct takes this long to come round again; a creature it touches is hit once per pass.
        long passTicks = Math.max(4, Math.round(Math.PI * 2 / o.speed() / 2));
        int form = OrbitSpec.index(o.form());
        for (int i = 0; i < o.count(); i++) {
            if (!ring.present(i, now)) continue;
            Vec3 p = at(o, caster, radius, i, now);
            double a = o.angle(i, now);
            Vec3 along = new Vec3(-Math.sin(a), 0, Math.cos(a));
            AABB reach = new AABB(p, p).inflate(o.hitRadius() + 1.5);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, reach, e -> Targeting.isValidTarget(ctx, e))) {
                if (!e.getBoundingBox().inflate(o.hitRadius()).contains(p)) continue;
                long id = ((long) e.getId() << 3) | i;
                Long last = ring.lastHit.get(id);
                if (last != null && now - last < passTicks) continue;
                ring.lastHit.put(id, now);
                double dealt = PayloadApplier.applyTo(ctx, e);
                EffectRunner.heal(ctx, dealt);
                Vec3 out = e.position().subtract(caster.position()).multiply(1, 0, 1);
                out = out.lengthSqr() < 1e-4 ? along : out.normalize();
                Vec3 shove = out.scale(0.6).add(along.scale(0.4)).scale(o.knockback());
                if (!EffectPrimitives.boss(e)) {
                    e.push(shove.x, 0.05 + 0.12 * o.knockback(), shove.z);
                    e.hurtMarked = true;
                }
                Visuals.orbitHit(ctx, p, along, form, false);
            }
            if (o.form().equals(OrbitSpec.BOULDERS)) {
                // Stones in the way: arrows and fireballs that meet one are knocked out of the air.
                for (Projectile pr : level.getEntitiesOfClass(Projectile.class, new AABB(p, p).inflate(o.hitRadius() + 0.4),
                        pr -> pr.isAlive() && pr.getOwner() != caster)) {
                    Visuals.orbitHit(ctx, pr.position(), along, form, true);
                    pr.discard();
                }
            }
        }
        if (ring.lastHit.size() > 64) ring.lastHit.values().removeIf(t -> now - t > 40);
    }

    /** Sneak-cast while the ring is up: hurl the construct nearest your aim where you're looking. */
    public static void loose(ServerPlayer player, RelicGenome genome, CastProfile profile) {
        Ring ring = RINGS.get(new Key(player.getUUID(), genome.seed()));
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        OrbitSpec o = spec(genome);
        if (ring == null || ring.regrowAt.length != o.count()) return;
        boolean[] present = new boolean[o.count()];
        for (int i = 0; i < present.length; i++) present[i] = ring.present(i, now);
        Vec3 look = player.getLookAngle();
        int i = o.nearest(Math.atan2(look.z, look.x), now, present);
        if (i < 0) {
            RelicSounds.play(level, player.getX(), player.getY(), player.getZ(), SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.5f, 1.4f);
            return;
        }
        CastContext ctx = CastContext.of(player, genome, profile, OrbitSpec.LOOSE_SHARE, false, 0);
        double radius = profile.radius();
        Vec3 from = at(o, player, radius, i, now);
        Vec3 eye = player.getEyePosition();
        Vec3 far = eye.add(look.scale(OrbitSpec.LOOSE_RANGE));
        BlockHitResult block = level.clip(new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        Vec3 to = block.getType() == HitResult.Type.MISS ? far : block.getLocation();
        EntityHitResult ent = ProjectileUtil.getEntityHitResult(level, player, eye, to, new AABB(eye, to).inflate(1),
                e -> Targeting.body(e) instanceof LivingEntity le && Targeting.isValidTarget(ctx, le), 0.4f);
        LivingEntity target = ent == null ? null : Targeting.living(ent.getEntity());
        boolean onBlock = target == null && block.getType() != HitResult.Type.MISS;
        if (target != null) to = target.getBoundingBox().getCenter();
        int ticks = OrbitSpec.flightTicks(from.distanceTo(to));
        ring.regrowAt[i] = now + ticks + OrbitSpec.REGROW_TICKS;
        int form = OrbitSpec.index(o.form());
        Visuals.orbitLoose(ctx, from, to, ticks, i, form, onBlock);
        Visuals.orbit(ctx, radius, ring.missingMask(now), form, false);
        final Vec3 end = to;
        final Vec3 dir = to.subtract(from).normalize();
        RelicScheduler.later(ticks, () -> {
            if (player.isRemoved() || player.level() != level) return;
            // Whatever is at the landing spot when it gets there takes it (it may have stepped aside).
            List<LivingEntity> struck = Targeting.around(ctx, end, o.form().equals(OrbitSpec.BOULDERS) ? 1.8 : 1.3);
            double dealt = 0;
            for (LivingEntity e : struck) {
                dealt += PayloadApplier.applyTo(ctx, e);
                if (!EffectPrimitives.boss(e)) {
                    double k = 0.4 + o.knockback();
                    e.push(dir.x * k, 0.15 + 0.15 * k, dir.z * k);
                    e.hurtMarked = true;
                }
            }
            EffectRunner.heal(ctx, dealt);
        });
    }

    /** The ring's relic switched off (or ran dry): its constructs come down. */
    public static void end(LivingEntity caster, RelicGenome genome) {
        if (!genome.delivery().equals("orbiting_constructs") || !(caster.level() instanceof ServerLevel)) return;
        if (RINGS.remove(new Key(caster.getUUID(), genome.seed())) == null) return;
        Visuals.orbitEnd(CastContext.of(caster, genome, 0));
    }

    /** Whether the ring is up, for the cast binding that hurls. */
    public static boolean up(Entity caster, RelicGenome genome) {
        Ring ring = RINGS.get(new Key(caster.getUUID(), genome.seed()));
        return ring != null && ring.lastPulse >= caster.level().getGameTime() - 30;
    }
}
