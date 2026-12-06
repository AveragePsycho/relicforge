package com.jams.relicforge.withheld.cradle;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.EffectRunner;
import com.jams.relicforge.cast.Props;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.withheld.CradleRules;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.interstice.IntersticeRegistry;
import com.jams.relicforge.registry.ModEffects;
import com.jams.relicforge.support.Allies;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Cat's Cradle suite's payloads, motifs and deliveries in the world (Withheld Index S4): thrum (a stun that spreads
 * to what touches it), tension (it and the nearest other foe slammed together), unravel (its boons come off one a
 * second), tied_off (on a short leash where it was hit), drawn_string, resonant_span, the guy line's posts and line,
 * and the strand shot's tether.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class CradleFx {
    private CradleFx() {}

    /** The strands' grey, a little blue. */

    /** Creatures on a leash: where it's tied, how long, until when, and whether the leash is drawn to a block. */
    private static final Map<UUID, Tie> TIED = new ConcurrentHashMap<>();
    /** resonant_span: what a relic (caster + seed) hit lately, and when. */
    private static final Map<String, Map<UUID, Long>> SPAN = new ConcurrentHashMap<>();
    /** Guy lines: a relic's planted post waiting for its partner. */
    private static final Map<String, Post> POSTS = new ConcurrentHashMap<>();
    private static final ThreadLocal<Boolean> ECHOING = ThreadLocal.withInitial(() -> false);

    record Tie(Vec3 at, double radius, long until, boolean drawn) {}

    record Post(ServerLevel level, Vec3 at, @Nullable Entity prop, long until) {}

    static boolean foe(LivingEntity caster, LivingEntity e) {
        return e != caster && e.isAlive() && !e.isSpectator() && !Allies.takesAlong(caster, e)
                && (!(e instanceof Player) || Allies.pvp(caster, e));
    }

    /** A strand's particles from {@code a} to {@code b}. */
    public static void strand(ServerLevel level, Vec3 a, Vec3 b, double sag) {
        // its sag as four straight runs (was a STRAND dust packet every half block)
        Vec3 d = b.subtract(a), last = a;
        for (int i = 1; i <= 4; i++) {
            double t = i / 4.0;
            Vec3 p = a.add(d.scale(t)).add(0, -sag * 4 * t * (1 - t), 0);
            SceneFx.play(level, SceneVerb.TRAIL, SceneLook.THREAD, last, p, 0.2f, 1);
            last = p;
        }
    }

    // --- thrum, tension, unravel -------------------------------------------------------------------------------

    /** A stun on it that runs into everything touching it. */
    public static void thrum(CastContext ctx, LivingEntity target, int ticks, double radius) {
        if (!(target.level() instanceof ServerLevel level)) return;
        AABB box = target.getBoundingBox().inflate(radius);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> e == target || foe(ctx.caster(), e))) {
            if (!EffectPrimitives.boss(e)) e.addEffect(new MobEffectInstance(ModEffects.STUNNED.get(), ticks, 0, false, true), ctx.caster());
            if (e != target) strand(level, target.getBoundingBox().getCenter(), e.getBoundingBox().getCenter(), 0);
        }
        RelicSounds.play(level, target.getX(), target.getY(), target.getZ(), IntersticeRegistry.THRUM.get(), SoundSource.PLAYERS, 1f, 1.2f);
    }

    /** It and the nearest other foe within {@code radius} are hauled together and slammed. */
    public static void tension(CastContext ctx, LivingEntity target, double radius, double share) {
        if (!(target.level() instanceof ServerLevel level)) return;
        LivingEntity other = null;
        double best = radius * radius;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(radius), e -> e != target && foe(ctx.caster(), e))) {
            double d = e.distanceToSqr(target);
            if (d < best) {
                best = d;
                other = e;
            }
        }
        if (other == null) return;
        LivingEntity o = other;
        Vec3 mid = target.position().add(o.position()).scale(0.5);
        for (LivingEntity e : List.of(target, o)) {
            if (EffectPrimitives.boss(e)) continue;
            Vec3 to = mid.subtract(e.position());
            e.setDeltaMovement(to.scale(0.35).add(0, 0.15, 0));
            e.hurtMarked = true;
        }
        strand(level, target.getBoundingBox().getCenter(), o.getBoundingBox().getCenter(), 0);
        RelicSounds.play(level, mid.x, mid.y, mid.z, SoundEvents.CROSSBOW_LOADING_END, SoundSource.PLAYERS, 1f, 0.6f);
        RelicScheduler.later(8, () -> {
            if (!target.isAlive() || !o.isAlive()) return;
            EffectSpec hit = EffectSpec.of("damage", "share", share);
            EffectPrimitives.apply(ctx, hit, target, target.position());
            EffectPrimitives.apply(ctx, hit, o, o.position());
            Vec3 m = target.position().add(o.position()).scale(0.5);
            SceneFx.play(level, SceneVerb.SPARKS, SceneLook.THREAD, new Vec3(m.x, m.y + 1, m.z), 0.6f, 7); // was CRIT
            RelicSounds.play(level, m.x, m.y, m.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1f, 0.6f);
        });
    }

    /** Its boons come off one a second for {@code ticks}. */
    public static void unravel(CastContext ctx, LivingEntity target, int ticks) {
        for (int i = 1; i <= Math.max(1, ticks / 20); i++)
            RelicScheduler.later(i * 20, () -> {
                if (!target.isAlive() || !(target.level() instanceof ServerLevel level)) return;
                for (MobEffectInstance m : new ArrayList<>(target.getActiveEffects())) {
                    if (!m.getEffect().isBeneficial()) continue;
                    target.removeEffect(m.getEffect());
                    SceneFx.play(level, SceneVerb.TRAIL, SceneLook.THREAD, new Vec3(target.getX(), target.getY() + target.getBbHeight(), target.getZ()), 0.45f, 3); // was STRAND
                    RelicSounds.play(level, target.getX(), target.getY(), target.getZ(), SoundEvents.WOOL_BREAK, SoundSource.PLAYERS, 0.8f, 1.4f);
                    break;
                }
            });
    }

    // --- tied off, and the strand shot's tether ------------------------------------------------------------------

    /** It can't get more than {@code radius} from {@code at} for {@code ticks}. */
    public static void tie(LivingEntity target, Vec3 at, double radius, int ticks, boolean drawn) {
        if (EffectPrimitives.boss(target)) radius *= 2;
        TIED.put(target.getUUID(), new Tie(at, radius, target.level().getGameTime() + ticks, drawn));
    }

    public static void tiedOff(CastContext ctx, LivingEntity target, int ticks, double radius) {
        tie(target, target.position(), radius, ticks, false);
        if (target.level() instanceof ServerLevel level)
            RelicSounds.play(level, target.getX(), target.getY(), target.getZ(), SoundEvents.LEASH_KNOT_PLACE, SoundSource.PLAYERS, 1f, 0.8f);
    }

    /** The strand shot: what it hits is tied to the nearest block (within 6) on a short strand. */
    public static void strandShot(CastContext ctx, LivingEntity target) {
        if (!(target.level() instanceof ServerLevel level) || target == ctx.caster()) return;
        BlockPos c = target.blockPosition();
        Vec3 best = null;
        double bd = Double.MAX_VALUE;
        for (BlockPos q : BlockPos.betweenClosed(c.offset(-6, -3, -6), c.offset(6, 3, 6))) {
            if (!level.getBlockState(q).isSolidRender(level, q)) continue;
            Vec3 p = Vec3.atCenterOf(q);
            double d = p.distanceToSqr(target.position());
            if (d < bd && d > 1) {
                bd = d;
                best = p;
            }
        }
        if (best == null) return;
        tie(target, best, Math.max(1.5, Math.min(3, Math.sqrt(bd))), 100, true);
        strand(level, target.getBoundingBox().getCenter(), best, 0);
        RelicSounds.play(level, best.x, best.y, best.z, SoundEvents.LEASH_KNOT_PLACE, SoundSource.PLAYERS, 1f, 1f);
    }

    @SubscribeEvent
    public static void onTick(LivingEvent.LivingTickEvent event) {
        if (TIED.isEmpty()) return;
        LivingEntity e = event.getEntity();
        if (!(e.level() instanceof ServerLevel level)) return;
        Tie t = TIED.get(e.getUUID());
        if (t == null) return;
        if (t.until() < level.getGameTime() || !e.isAlive()) {
            TIED.remove(e.getUUID());
            return;
        }
        Vec3 off = e.position().subtract(t.at());
        double d = off.length();
        if (d > t.radius()) {
            Vec3 back = t.at().add(off.scale(t.radius() / d));
            e.teleportTo(back.x, e.getY() > back.y ? back.y + (e.getY() - back.y) * 0.5 : back.y, back.z);
            e.setDeltaMovement(off.normalize().scale(-0.2));
            e.hurtMarked = true;
        }
        if (e.tickCount % 5 == 0) strand(level, e.getBoundingBox().getCenter(), t.drawn() ? t.at() : t.at().add(0, 0.1, 0), 0);
    }

    // --- the motifs ------------------------------------------------------------------------------------------

    /** drawn_string: more the farther it is from the caster. */
    public static void drawnString(CastContext ctx, LivingEntity target, double share) {
        double s = CradleRules.drawn(share, target.distanceTo(ctx.caster()));
        if (s > 0.02) EffectPrimitives.apply(ctx, EffectSpec.of("damage", "share", s), target, target.position());
    }

    /** resonant_span: the hit echoes on every foe this relic hit in the last 3 s. */
    public static void resonantSpan(CastContext ctx, LivingEntity target, double share) {
        if (ECHOING.get() || !(target.level() instanceof ServerLevel level)) return;
        String key = ctx.caster().getUUID() + "/" + ctx.genome().seed();
        long now = level.getGameTime();
        Map<UUID, Long> recent = SPAN.computeIfAbsent(key, k -> new ConcurrentHashMap<>());
        recent.values().removeIf(t -> now - t > CradleRules.ECHO);
        ECHOING.set(true);
        try {
            EffectSpec hit = EffectSpec.of("damage", "share", share);
            for (UUID id : recent.keySet()) {
                if (id.equals(target.getUUID())) continue;
                if (!(level.getEntity(id) instanceof LivingEntity o) || !o.isAlive() || o.distanceTo(target) > 32) continue;
                EffectPrimitives.apply(ctx, hit, o, o.position());
                strand(level, target.getBoundingBox().getCenter(), o.getBoundingBox().getCenter(), 0.4);
            }
        } finally {
            ECHOING.set(false);
        }
        recent.put(target.getUUID(), now);
    }

    // --- the guy line ------------------------------------------------------------------------------------------

    /**
     * A guy_line cast at {@code at}: with no post waiting it plants one; with one waiting (in reach) it plants the
     * second, and for 10 s the line between them lands the relic on whatever crosses it.
     */
    public static void guyPost(CastContext ctx, Vec3 at) {
        if (!(ctx.caster().level() instanceof ServerLevel level) || ctx.echo() || ctx.depth() > 0) return;
        String key = ctx.caster().getUUID() + "/" + ctx.genome().seed();
        long now = level.getGameTime();
        Entity prop = Props.block(level, at.add(0, 0.3, 0), IntersticeRegistry.STRAND_BINDING.get().defaultBlockState(), 0.35f,
                new org.joml.Quaternionf(), false);
        RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.LEASH_KNOT_PLACE, SoundSource.PLAYERS, 1f, 1.2f);
        Post first = POSTS.remove(key);
        if (first == null || first.until() < now || first.level() != level || first.at().distanceTo(at) > CradleRules.LONGEST) {
            if (first != null) Props.remove(first.prop());
            POSTS.put(key, new Post(level, at, prop, now + 400));
            RelicScheduler.later(400, () -> {
                Post p = POSTS.get(key);
                if (p != null && p.prop() == prop) {
                    POSTS.remove(key);
                    Props.remove(prop);
                }
            });
            return;
        }
        Vec3 a = first.at().add(0, 0.6, 0), b = at.add(0, 0.6, 0);
        Map<UUID, Long> struck = new ConcurrentHashMap<>();
        for (int i = 0; i <= 200; i += 5) {
            int tick = i;
            RelicScheduler.later(i, () -> {
                if (tick % 10 == 0) strand(level, a, b, 0);
                AABB box = new AABB(a, b).inflate(1);
                List<LivingEntity> hit = new ArrayList<>();
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> foe(ctx.caster(), e))) {
                    Vec3 c = e.getBoundingBox().getCenter();
                    double t = CradleRules.along(new double[]{a.x, a.y, a.z}, new double[]{b.x, b.y, b.z}, new double[]{c.x, c.y, c.z});
                    Vec3 q = a.add(b.subtract(a).scale(t));
                    if (!e.getBoundingBox().inflate(0.3).contains(q)) continue;
                    Long last = struck.get(e.getUUID());
                    if (last != null && level.getGameTime() - last < 20) continue;
                    struck.put(e.getUUID(), level.getGameTime());
                    hit.add(e);
                }
                if (!hit.isEmpty()) {
                    EffectRunner.resolve(ctx, hit, hit.get(0).position(), false);
                    RelicSounds.play(level, hit.get(0).getX(), hit.get(0).getY(), hit.get(0).getZ(), SoundEvents.TRIPWIRE_CLICK_ON, SoundSource.PLAYERS, 1f, 0.8f);
                }
                if (tick == 200) {
                    Props.remove(first.prop());
                    Props.remove(prop);
                }
            });
        }
    }

    @SubscribeEvent
    public static void onStop(ServerStoppingEvent event) {
        TIED.clear();
        SPAN.clear();
        POSTS.clear();
    }
}
