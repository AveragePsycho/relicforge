package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Casters;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.ElementStyle;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.compose.DamageScales;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.Primitives;
import com.jams.relicforge.core.compose.Scaling;
import com.jams.relicforge.core.compose.WoundRules;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.ui.LastingStatus;
import com.jams.relicforge.core.visual.PowerCue;
import com.jams.relicforge.registry.ModDamageTypes;
import com.jams.relicforge.support.Allies;
import com.jams.relicforge.variant.VariantHealth;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * The damage payloads' wounds (2026-10-23, relic-powers/damage-payloads/damage-payloads-design.md): hits that grow with the
 * moment (core.compose.DamageScales), and what a hit leaves in a body. A rupture crystal that grows and pops, a shove that
 * hurts when it ends in a wall, barbs the caster's next blow tears out, a bleed that runs faster on the move, shrapnel out
 * of the far side, overkill leaping on, guards broken through, healing refused and the ground cracking a moment later.
 * Numbers in core.compose.WoundRules. Every wound shows itself on the body (core.visual.PowerCue WOUND_*); none says a word.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Wounds {
    private Wounds() {}

    public enum Kind { RUPTURE, IMPACT, BARBS, LACERATE, GRIEVOUS }

    /** One wound on a creature, kept in its {@link Afflictions#wounds} by kind and relic. */
    public static final class Mark {
        public Kind kind;
        public RelicGenome genome;
        public UUID caster;
        /** The relic's damage per hit when it was laid (variant health), for whatever it deals later. */
        public double ref;
        public ElementStyle style;
        public String type = "";
        public int ticks, life, count;
        public double share, a, b;
        public long laid, last;
        public Vec3 lastPos;
    }

    private static String key(Kind kind, long seed) {
        return kind.name() + ":" + seed;
    }

    /** What a caster's relics remember: when each last fired, and the streak each is on. */
    private static final class CasterState {
        /** By relic seed: game time it last fired, and the gap before that. */
        final Map<Long, long[]> fired = new HashMap<>();
        /** By relic seed: the target its streak is on, how long, and when it last landed. */
        final Map<Long, Streak> streaks = new HashMap<>();
        /** By relic seed: the haymaker charge stage last shown. */
        final Map<Long, Integer> shown = new HashMap<>();
    }

    private static final class Streak {
        UUID target;
        int count;
        long last;
    }

    private static final Map<LivingEntity, CasterState> CASTERS = new WeakHashMap<>();

    private static CasterState state(LivingEntity caster) {
        return CASTERS.computeIfAbsent(caster, k -> new CasterState());
    }

    // --- the hit -------------------------------------------------------------------------------------------------

    /** What the moment adds to one hit: more share, a multiplier (breach) and the heavy-hit cue it earned (-1 for none). */
    public record Hit(double extra, double multiplier, int heavy) {
        public static final Hit NONE = new Hit(0, 1, -1);
    }

    /** A relic firing (EffectRunner.fire, a real cast): its haymaker charge starts again. */
    public static void fired(CastContext ctx) {
        if (ctx.sustained() || ctx.echo() || ctx.depth() > 0) return;
        long now = ctx.level().getGameTime();
        CasterState s = state(ctx.caster());
        long[] f = s.fired.computeIfAbsent(ctx.genome().seed(), k -> new long[]{Long.MIN_VALUE, Long.MAX_VALUE});
        f[1] = f[0] == Long.MIN_VALUE ? Long.MAX_VALUE : now - f[0];
        f[0] = now;
        s.shown.remove(ctx.genome().seed());
    }

    /** Seconds this relic waited before its latest firing (long ago if it never had). */
    private static double waited(LivingEntity caster, long seed) {
        CasterState s = CASTERS.get(caster);
        long[] f = s == null ? null : s.fired.get(seed);
        if (f == null || f[1] == Long.MAX_VALUE) return 1e6;
        return f[1] / 20.0;
    }

    /** Before the hit lands (PayloadApplier): what the moment adds, and a raised shield knocked aside by a breach. */
    public static Hit before(CastContext ctx, LivingEntity target) {
        List<EffectSpec> fx = EffectPrimitives.payloadEffects(ctx.genome());
        if (fx.isEmpty()) return Hit.NONE;
        double extra = 0, multiplier = 1;
        int heavy = -1;
        DamageScales.Facts facts = null;
        for (EffectSpec raw : fx) {
            EffectSpec e = Scaling.resolve(raw, ctx.scale());
            if (DamageScales.scaled(e) && e.target().equals("target")) {
                if (facts == null) facts = facts(ctx, target, e);
                double more = DamageScales.share(e, facts) - e.num("share", 0);
                extra += more;
                if (more >= 0.4) heavy = heavyTheme(e.str("scale_by", ""), heavy);
            } else if (e.type().equals("breach") && guarded(target)) {
                multiplier *= Math.max(1, e.num("multiplier", WoundRules.BREACH_MULTIPLIER));
                if (target instanceof Player p && p.isBlocking()) p.disableShield(true);
                Vec3 mid = target.getBoundingBox().getCenter();
                Visuals.cue(ctx, PowerCue.WOUND_BREACH, mid, ctx.caster().getEyePosition(), target.getBbWidth(), 0);
            }
        }
        return new Hit(extra, multiplier, heavy);
    }

    private static int heavyTheme(String by, int was) {
        int t = switch (by) {
            case "missing_health" -> 0;
            case "unaware" -> 1;
            case "target_size" -> 2;
            case "isolation" -> 3;
            default -> -1;
        };
        return t >= 0 ? t : was;
    }

    /** After the hit (PayloadApplier): its heavy cue, and the streak it adds to. */
    public static void after(CastContext ctx, LivingEntity target, Hit hit, boolean dealt) {
        if (!dealt) return;
        Vec3 mid = target.getBoundingBox().getCenter();
        if (hit.heavy() >= 0) Visuals.cue(ctx, PowerCue.WOUND_HEAVY, mid, ctx.caster().getEyePosition(), target.getBbWidth(), hit.heavy());
        boolean streaks = false;
        for (EffectSpec e : EffectPrimitives.payloadEffects(ctx.genome())) {
            if (DamageScales.scaled(e) && e.str("scale_by", "").equals("same_target_streak")) streaks = true;
        }
        if (!streaks) return;
        long now = ctx.level().getGameTime();
        Streak s = state(ctx.caster()).streaks.computeIfAbsent(ctx.genome().seed(), k -> new Streak());
        // A beam or aura counts a second of contact as one hit.
        if (ctx.sustained() && target.getUUID().equals(s.target) && now - s.last < 20) return;
        boolean same = target.getUUID().equals(s.target) && now - s.last <= DamageScales.STREAK_WINDOW_SECONDS * 20;
        s.count = same ? Math.min(DamageScales.STREAK_CAP, s.count + 1) : 1;
        s.target = target.getUUID();
        s.last = now;
        Visuals.cue(ctx, PowerCue.WOUND_HONE, mid, ctx.hand(), target.getBbWidth(), s.count);
    }

    /** What a scaled hit reads off the moment. */
    private static DamageScales.Facts facts(CastContext ctx, LivingEntity target, EffectSpec first) {
        LivingEntity caster = ctx.caster();
        double max = Math.max(1e-3, target.getMaxHealth());
        boolean hunting = target instanceof Mob m && m.getTarget() == caster;
        boolean unaware = target.getHealth() >= max - 0.01 && !hunting;
        double size = DamageScales.size(target.getBbHeight(), target.getBbWidth(), target.getMaxHealth(),
                caster.getBbHeight(), caster.getBbWidth(), caster.getMaxHealth());
        double radius = first.str("scale_by", "").equals("isolation") ? first.num("radius", DamageScales.ISOLATION_RADIUS) : DamageScales.ISOLATION_RADIUS;
        boolean isolated = ctx.level().getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(radius),
                o -> o != target && o != caster && o.isAlive() && !o.isSpectator() && !(o instanceof ArmorStand)
                        && !Allies.of(caster, o) && !Casters.spares(caster, o) && !Summons.serves(o, caster)
                        && o.distanceToSqr(target) <= radius * radius).isEmpty();
        int statuses = target.isOnFire() ? 1 : 0;
        for (MobEffectInstance i : target.getActiveEffects()) if (i.getEffect().getCategory() == MobEffectCategory.HARMFUL) statuses++;
        Streak s = state(caster).streaks.get(ctx.genome().seed());
        long now = ctx.level().getGameTime();
        int streak = s != null && target.getUUID().equals(s.target) && now - s.last <= DamageScales.STREAK_WINDOW_SECONDS * 20 ? s.count : 0;
        return new DamageScales.Facts(1 - target.getHealth() / max, unaware, size, isolated, statuses,
                waited(caster, ctx.genome().seed()), streak, EffectPrimitives.boss(target));
    }

    /** Anything a breach goes through: absorption, a relic barrier, a raised shield, a boss's plating. */
    private static boolean guarded(LivingEntity target) {
        return target.getAbsorptionAmount() > 0 || com.jams.relicforge.support.SupportService.hasBarrier(target)
                || target.isBlocking() || com.jams.relicforge.fight.BossFights.plating(target) > 0.005;
    }

    /** A kill (PayloadApplier): a spillover relic's overkill leaps on to the nearest creatures. */
    public static void killed(CastContext ctx, LivingEntity dead, double overkill) {
        for (EffectSpec raw : EffectPrimitives.payloadEffects(ctx.genome())) {
            EffectSpec e = Scaling.resolve(raw, ctx.scale());
            if (!e.type().equals("spillover")) continue;
            spill(ctx, dead, overkill, e.integer("jumps", WoundRules.SPILL_JUMPS), e.num("keep", WoundRules.SPILL_KEEP),
                    e.num("range", WoundRules.SPILL_RANGE));
        }
    }

    private static void spill(CastContext ctx, LivingEntity from, double overkill, int jumps, double keep, double range) {
        double carried = WoundRules.spill(overkill, keep);
        if (jumps <= 0 || carried < 0.5) return;
        Vec3 at = from.getBoundingBox().getCenter();
        LivingEntity next = null;
        double best = range * range;
        for (LivingEntity o : ctx.level().getEntitiesOfClass(LivingEntity.class, from.getBoundingBox().inflate(range), o -> spills(ctx, o) && o != from)) {
            double d = o.distanceToSqr(at);
            if (d <= best) {
                best = d;
                next = o;
            }
        }
        if (next == null) return;
        LivingEntity to = next;
        Vec3 there = to.getBoundingBox().getCenter();
        Visuals.cue(ctx, PowerCue.WOUND_SPILL, at, there, 0, 0);
        // The ember takes a moment to arc over.
        RelicScheduler.later(4, () -> {
            if (!to.isAlive() || Casters.gone(ctx.caster())) return;
            double before = VariantHealth.current(to);
            if (AfflictionService.damage(ctx, to, carried) && !to.isAlive()) spill(ctx, to, carried - before, jumps - 1, keep, range);
        });
    }

    /** Whether a wound's spill (shrapnel, a pop, spillover, an aftershock) may land on {@code o}: foes only, never a friend. */
    private static boolean spills(CastContext ctx, LivingEntity o) {
        return Targeting.isValidTarget(ctx, o) && !(o instanceof ArmorStand)
                && (!(ctx.caster() instanceof Player) || Allies.foe(ctx.caster(), o));
    }

    private static boolean spills(@Nullable LivingEntity caster, LivingEntity o) {
        if (!o.isAlive() || o.isSpectator() || o instanceof ArmorStand || o == caster) return false;
        if (caster == null) return true;
        return caster instanceof Player ? Allies.foe(caster, o) : !Casters.spares(caster, o);
    }

    // --- primitives (EffectPrimitives.apply) ---------------------------------------------------------------------

    private static double ref(CastContext ctx) {
        // A pulse's intensity is its length in seconds; a wound counts a whole second of it.
        return ctx.profile().damage() * (ctx.sustained() ? 1 : ctx.intensity());
    }

    private static Mark lay(CastContext ctx, LivingEntity target, Kind kind, Afflictions a) {
        Mark m = a.wounds.computeIfAbsent(key(kind, ctx.genome().seed()), k -> new Mark());
        m.kind = kind;
        m.genome = ctx.genome();
        m.caster = ctx.caster().getUUID();
        m.ref = ref(ctx);
        m.style = ctx.primary();
        return m;
    }

    private static int seconds(CastContext ctx, EffectSpec e, double fallback) {
        return (int) Math.round(Primitives.seconds(e, fallback, ctx.sustained()) * 20);
    }

    /** rupture: a crystal grows in the target; struck again before it pops, the fuse starts over and it grows bigger. */
    public static void rupture(CastContext ctx, LivingEntity target, EffectSpec e) {
        Afflictions.get(target).ifPresent(a -> {
            long now = ctx.level().getGameTime();
            Mark old = a.wounds.get(key(Kind.RUPTURE, ctx.genome().seed()));
            if (old != null && ctx.sustained() && now - old.laid < WoundRules.RUPTURE_REARM_TICKS) return;
            Mark m = lay(ctx, target, Kind.RUPTURE, a);
            boolean again = old != null;
            m.count = again ? Math.min(WoundRules.RUPTURE_MAX_ADDS, m.count + 1) : 0;
            m.share = e.num("share", WoundRules.RUPTURE_SHARE);
            m.a = e.num("radius", WoundRules.RUPTURE_RADIUS);
            m.b = e.num("add", WoundRules.RUPTURE_ADD);
            m.life = m.ticks = Math.max(10, (int) Math.round(e.num("seconds", WoundRules.RUPTURE_FUSE_SECONDS) * 20));
            m.laid = now;
            Statuses.show(ctx, target, LastingStatus.RUPTURING, m.ticks, null);
            cueRupture(target, m, 1);
        });
    }

    /** impact: a hard shove; slammed into something within a second, it hurts (and so does what it hit). */
    public static void impact(CastContext ctx, LivingEntity target, EffectSpec e) {
        if (EffectPrimitives.boss(target)) return;
        double strength = e.num("strength", WoundRules.IMPACT_STRENGTH) * Math.min(1, ctx.intensity());
        LivingEntity caster = ctx.caster();
        Vec3 away = target.position().subtract(caster.position());
        away = new Vec3(away.x, 0, away.z);
        if (away.lengthSqr() < 1e-4) away = new Vec3(ctx.look().x, 0, ctx.look().z);
        if (away.lengthSqr() < 1e-4) return;
        away = away.normalize();
        target.knockback(strength, -away.x, -away.z);
        target.setDeltaMovement(target.getDeltaMovement().add(0, 0.12, 0));
        target.hurtMarked = true;
        Afflictions.get(target).ifPresent(a -> {
            Mark m = lay(ctx, target, Kind.IMPACT, a);
            m.share = e.num("share", WoundRules.IMPACT_SHARE);
            m.a = e.num("splash", WoundRules.IMPACT_SPLASH);
            m.life = m.ticks = WoundRules.IMPACT_WINDOW_TICKS;
            m.lastPos = target.position();
            m.laid = ctx.level().getGameTime();
        });
    }

    /** barbs: a shard stays in the target; the caster's next blow of any kind tears them all out. */
    public static void barbs(CastContext ctx, LivingEntity target, EffectSpec e) {
        Afflictions.get(target).ifPresent(a -> {
            long now = ctx.level().getGameTime();
            Mark old = a.wounds.get(key(Kind.BARBS, ctx.genome().seed()));
            if (old != null && ctx.sustained() && now - old.last < WoundRules.BARB_PULSE_TICKS) return;
            Mark m = lay(ctx, target, Kind.BARBS, a);
            m.count = Math.min(e.integer("max", WoundRules.BARB_MAX), (old == null ? 0 : m.count) + 1);
            m.share = e.num("share", WoundRules.BARB_SHARE);
            m.life = m.ticks = (int) Math.round(e.num("seconds", WoundRules.BARB_SECONDS) * 20);
            m.last = now;
            m.laid = now; // torn out only by a blow after this one
            Statuses.show(target, LastingStatus.BARBED.id() + ":" + ctx.genome().seed(), LastingStatus.BARBED, Statuses.colour(ctx.genome()),
                    m.ticks, LastingStatus.BARBED.text(String.valueOf(m.count)), null);
            Vec3 mid = target.getBoundingBox().getCenter();
            Visuals.cue(ctx, PowerCue.WOUND_BARBS, mid, ctx.caster().getEyePosition(), target.getBbWidth(), m.count);
        });
    }

    /** lacerate: a bleed, slow while it stands still and three times as fast on the move. */
    public static void lacerate(CastContext ctx, LivingEntity target, EffectSpec e) {
        Afflictions.get(target).ifPresent(a -> {
            Mark m = lay(ctx, target, Kind.LACERATE, a);
            m.a = e.num("still", WoundRules.LACERATE_STILL);
            m.b = e.num("moving", WoundRules.LACERATE_MOVING);
            m.life = m.ticks = Math.max(m.ticks, seconds(ctx, e, WoundRules.LACERATE_SECONDS));
            if (m.lastPos == null) m.lastPos = target.position();
            Statuses.show(ctx, target, LastingStatus.LACERATED, m.ticks, null);
        });
    }

    /** Whether {@code target} is Bleeding (a lacerate wound still running). */
    public static boolean bleeding(LivingEntity target) {
        return Afflictions.get(target).map(a -> {
            for (Mark m : a.wounds.values()) if (m.kind == Kind.LACERATE && m.ticks > 0) return true;
            return false;
        }).orElse(false);
    }

    /** Who laid the Bleeding on {@code target}. */
    public static java.util.Set<UUID> bleeders(LivingEntity target) {
        java.util.Set<UUID> out = new java.util.HashSet<>();
        Afflictions.get(target).ifPresent(a -> {
            for (Mark m : a.wounds.values()) if (m.kind == Kind.LACERATE && m.ticks > 0 && m.caster != null) out.add(m.caster);
        });
        return out;
    }

    /**
     * Tears every bleed out of {@code target}: what each had left (at its running rate) lands at once, from
     * {@code by}. Returns what was dealt.
     */
    public static double tearBleeds(LivingEntity target, LivingEntity by) {
        if (!(target.level() instanceof ServerLevel level)) return 0;
        double[] total = {0};
        Mark[] style = {null};
        Afflictions.get(target).ifPresent(a -> {
            for (Map.Entry<String, Mark> en : new ArrayList<>(a.wounds.entrySet())) {
                Mark m = en.getValue();
                if (m.kind != Kind.LACERATE || m.ticks <= 0) continue;
                total[0] += m.ref * WoundRules.bleed(m.a, m.b, WoundRules.MOVING_BLOCKS) * m.ticks / 20.0;
                style[0] = m;
                a.wounds.remove(en.getKey(), m);
            }
        });
        if (total[0] > 0 && style[0] != null) hurt(level, target, style[0], by, total[0]);
        return total[0];
    }

    /** shrapnel: shards burst out of the far side of the target and cut what stands behind it. */
    public static void shrapnel(CastContext ctx, LivingEntity target, EffectSpec e) {
        Vec3 mid = target.getBoundingBox().getCenter();
        Vec3 dir = mid.subtract(ctx.caster().getEyePosition());
        if (dir.lengthSqr() < 1e-4) dir = ctx.look();
        if (dir.lengthSqr() < 1e-4) return;
        dir = dir.normalize();
        double range = e.num("range", WoundRules.SHRAPNEL_RANGE), angle = e.num("angle", WoundRules.SHRAPNEL_ANGLE);
        double amount = ctx.profile().damage() * e.num("share", WoundRules.SHRAPNEL_SHARE) * ctx.intensity();
        Vec3 out = mid.add(dir.scale(target.getBbWidth() * 0.6));
        Visuals.cue(ctx, PowerCue.WOUND_SHRAPNEL, out, out.add(dir.scale(range)), (float) range, e.integer("count", WoundRules.SHRAPNEL_COUNT));
        final Vec3 d = dir;
        for (LivingEntity o : ctx.level().getEntitiesOfClass(LivingEntity.class, new AABB(mid, mid).inflate(range + 1),
                o -> o != target && spills(ctx, o))) {
            Vec3 to = o.getBoundingBox().getCenter().subtract(mid);
            double along = to.dot(d);
            double across = to.subtract(d.scale(along)).length();
            if (!WoundRules.inCone(along, Math.max(0, across - o.getBbWidth() / 2), range, angle)) continue;
            AfflictionService.damage(ctx, o, amount);
        }
    }

    /** breach, after the hit: what's left of its absorption and its barrier is cracked away. */
    public static void breach(CastContext ctx, LivingEntity target, EffectSpec e) {
        double strip = Math.max(0, Math.min(1, e.num("strip", WoundRules.BREACH_STRIP)));
        boolean any = false;
        if (target.getAbsorptionAmount() > 0) {
            target.setAbsorptionAmount((float) (target.getAbsorptionAmount() * (1 - strip)));
            any = true;
        }
        any |= com.jams.relicforge.support.SupportService.crack(target, strip);
        if (any) {
            Vec3 mid = target.getBoundingBox().getCenter();
            com.jams.relicforge.effect.RelicSounds.play(ctx.level(), mid.x, mid.y, mid.z, SoundEvents.SHIELD_BREAK, SoundSource.PLAYERS, 0.8f, 1.2f);
        }
    }

    /** grievous: no healing for a while (a shorter while on a player). */
    public static void grievous(CastContext ctx, LivingEntity target, EffectSpec e) {
        double secs = target instanceof Player ? e.num("player_seconds", WoundRules.GRIEVOUS_PLAYER_SECONDS) : e.num("seconds", WoundRules.GRIEVOUS_SECONDS);
        int ticks = (int) Math.round((ctx.sustained() ? Math.max(1, secs * Primitives.SUSTAINED_DURATION) : secs) * 20);
        Afflictions.get(target).ifPresent(a -> {
            Mark m = lay(ctx, target, Kind.GRIEVOUS, a);
            m.life = m.ticks = Math.max(m.ticks, ticks);
            Statuses.show(ctx, target, LastingStatus.GRIEVOUS, m.ticks, null);
        });
        Vec3 mid = target.getBoundingBox().getCenter();
        Visuals.cue(ctx, PowerCue.WOUND_GRIEVOUS, mid, mid, target.getBbWidth(), 0);
    }

    /** aftershock: a moment later the ground cracks out from where the blow fell, on everything standing on it. */
    public static void aftershock(CastContext ctx, LivingEntity target, EffectSpec e) {
        Vec3 at = target.position();
        double radius = e.num("radius", WoundRules.AFTERSHOCK_RADIUS);
        double amount = ctx.profile().damage() * e.num("share", WoundRules.AFTERSHOCK_SHARE) * ctx.intensity();
        int hobble = (int) Math.round(e.num("hobble", WoundRules.AFTERSHOCK_HOBBLE_SECONDS) * 20);
        int delay = Math.max(4, (int) Math.round(e.num("seconds", WoundRules.AFTERSHOCK_DELAY_SECONDS) * 20));
        Visuals.cue(ctx, PowerCue.WOUND_AFTERSHOCK, at, at, (float) radius, 0);
        ServerLevel level = ctx.level();
        RelicScheduler.later(delay, () -> {
            if (Casters.gone(ctx.caster()) || ctx.caster().level() != level) return;
            Visuals.cue(ctx, PowerCue.WOUND_AFTERSHOCK, at, at, (float) radius, 1);
            double r2 = radius * radius;
            for (LivingEntity o : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius, 2, radius),
                    o -> spills(ctx, o) && o.onGround() && !o.isInWater() && o.position().distanceToSqr(at) <= r2 && Math.abs(o.getY() - at.y) < 1.5)) {
                AfflictionService.damage(ctx, o, amount);
                if (hobble > 0 && !EffectPrimitives.boss(o)) {
                    o.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, com.jams.relicforge.stats.StatEffects.statusTicks(o,
                            MobEffects.MOVEMENT_SLOWDOWN, hobble), 2, false, true), ctx.caster());
                }
            }
        });
    }

    /** consume_status (catalyst): the longest harmful effect on the target, or its burning, is used up. */
    public static void consumeStatus(CastContext ctx, LivingEntity target) {
        MobEffectInstance longest = null;
        for (MobEffectInstance i : target.getActiveEffects()) {
            if (i.getEffect().getCategory() != MobEffectCategory.HARMFUL) continue;
            if (longest == null || i.getDuration() > longest.getDuration()) longest = i;
        }
        Vec3 mid = target.getBoundingBox().getCenter();
        int colour;
        if (longest != null && (!target.isOnFire() || longest.getDuration() >= target.getRemainingFireTicks())) {
            colour = longest.getEffect().getColor();
            target.removeEffect(longest.getEffect());
        } else if (target.isOnFire()) {
            colour = 0xFF8A2B;
            target.clearFire();
        } else {
            return;
        }
        Visuals.tinted(ctx.level(), colour, PowerCue.WOUND_CATALYST, mid, mid, target.getBbWidth(), 0);
    }

    // --- every tick (AfflictionService.tick) ---------------------------------------------------------------------

    /**
     * Thread D (city goods): a dressing or a suture closes every wound of {@code kind} on {@code who} (bleeding or
     * healing refused), and its status cell goes with it. True if there was one to close.
     */
    public static boolean treat(LivingEntity who, Kind kind) {
        if (who.level().isClientSide()) return false;
        LastingStatus cell = kind == Kind.LACERATE ? LastingStatus.LACERATED : kind == Kind.GRIEVOUS ? LastingStatus.GRIEVOUS : null;
        boolean[] any = {false};
        Afflictions.get(who).ifPresent(a -> {
            for (Map.Entry<String, Mark> en : new ArrayList<>(a.wounds.entrySet())) {
                if (en.getValue().kind != kind) continue;
                a.wounds.remove(en.getKey());
                any[0] = true;
                String seed = en.getKey().substring(en.getKey().indexOf(':') + 1);
                if (cell != null) Statuses.end(who, cell.id() + ":" + seed);
            }
        });
        return any[0];
    }

    public static void tick(ServerLevel level, LivingEntity entity, Afflictions a) {
        if (a.wounds.isEmpty()) return;
        // Pops and slams hurt, and hurting can lay or tear out wounds: walk a copy (tick-list-snapshots).
        for (Map.Entry<String, Mark> en : new ArrayList<>(a.wounds.entrySet())) {
            Mark m = en.getValue();
            if (!entity.isAlive()) break;
            if (a.wounds.get(en.getKey()) != m) continue;
            m.ticks--;
            boolean done = switch (m.kind) {
                case RUPTURE -> tickRupture(level, entity, m);
                case IMPACT -> tickImpact(level, entity, m);
                case BARBS -> {
                    if (entity.tickCount % 10 == 0 && m.genome != null) Visuals.cue(level, m.genome, PowerCue.WOUND_BARBS,
                            entity.getBoundingBox().getCenter(), entity.getBoundingBox().getCenter(), entity.getBbWidth(), m.count);
                    yield m.ticks <= 0;
                }
                case LACERATE -> tickBleed(level, entity, m);
                case GRIEVOUS -> {
                    if (entity.tickCount % 20 == 0 && m.genome != null) Visuals.cue(level, m.genome, PowerCue.WOUND_GRIEVOUS,
                            entity.getBoundingBox().getCenter(), entity.getBoundingBox().getCenter(), entity.getBbWidth(), 0);
                    yield m.ticks <= 0;
                }
            };
            if (done) a.wounds.remove(en.getKey(), m);
        }
    }

    private static void cueRupture(LivingEntity entity, Mark m, int stage) {
        if (m.genome == null || !(entity.level() instanceof ServerLevel level)) return;
        Vec3 at = entity.getBoundingBox().getCenter().add(0, entity.getBbHeight() * 0.15, 0);
        Visuals.cue(level, m.genome, PowerCue.WOUND_RUPTURE, at, at, entity.getBbWidth(), stage);
    }

    private static boolean tickRupture(ServerLevel level, LivingEntity entity, Mark m) {
        if (m.ticks > 0) {
            if (entity.tickCount % 5 == 0) {
                int stage = 1 + Math.min(2, (int) ((m.life - m.ticks) * 3L / Math.max(1, m.life)));
                cueRupture(entity, m, stage);
            }
            return false;
        }
        cueRupture(entity, m, 4);
        double amount = m.ref * WoundRules.rupturePop(m.share, m.b, m.count, WoundRules.RUPTURE_MAX_ADDS);
        LivingEntity caster = caster(level, m);
        Vec3 at = entity.getBoundingBox().getCenter();
        List<LivingEntity> hit = new ArrayList<>();
        hit.add(entity);
        double r = m.a;
        for (LivingEntity o : level.getEntitiesOfClass(LivingEntity.class, entity.getBoundingBox().inflate(r), o -> o != entity && spills(caster, o))) hit.add(o);
        for (LivingEntity o : hit) hurt(level, o, m, caster, amount);
        return true;
    }

    private static boolean tickImpact(ServerLevel level, LivingEntity entity, Mark m) {
        if (m.ticks <= 0) return true;
        if (level.getGameTime() - m.laid < 2) return false; // give the shove a tick to start
        LivingEntity caster = caster(level, m);
        LivingEntity into = null;
        for (LivingEntity o : level.getEntitiesOfClass(LivingEntity.class, entity.getBoundingBox().inflate(0.15),
                o -> o != entity && o != caster && o.isAlive() && !o.isSpectator() && !(o instanceof ArmorStand))) {
            into = o;
            break;
        }
        if (!entity.horizontalCollision && into == null) return false;
        Vec3 mid = entity.getBoundingBox().getCenter();
        Vec3 dir = m.lastPos == null ? Vec3.ZERO : entity.position().subtract(m.lastPos);
        Vec3 where = into != null ? into.getBoundingBox().getCenter().add(mid).scale(0.5)
                : mid.add(dir.lengthSqr() < 1e-4 ? Vec3.ZERO : new Vec3(dir.x, 0, dir.z).normalize().scale(entity.getBbWidth() * 0.6));
        if (m.genome != null) Visuals.cue(level, m.genome, PowerCue.WOUND_IMPACT, where, mid, entity.getBbWidth(), 0);
        hurt(level, entity, m, caster, m.ref * m.share);
        if (into != null && spills(caster, into)) hurt(level, into, m, caster, m.ref * m.a);
        return true;
    }

    private static boolean tickBleed(ServerLevel level, LivingEntity entity, Mark m) {
        if (m.ticks <= 0) return true;
        if (m.ticks % 10 != 0) return false;
        Vec3 now = entity.position();
        double moved = m.lastPos == null ? 0 : Math.sqrt(Math.pow(now.x - m.lastPos.x, 2) + Math.pow(now.z - m.lastPos.z, 2)) * 2;
        m.lastPos = now;
        boolean moving = moved >= WoundRules.MOVING_BLOCKS;
        if (m.genome != null) Visuals.cue(level, m.genome, PowerCue.WOUND_BLEED, entity.getBoundingBox().getCenter(),
                entity.position(), entity.getBbWidth(), moving ? 1 : 0);
        // Half a second's worth each half second.
        double share = WoundRules.bleed(m.a, m.b, moved);
        LivingEntity caster = caster(level, m);
        com.jams.relicforge.juice.Juice.quietly(() -> hurt(level, entity, m, caster, m.ref * share * 0.5));
        return false;
    }

    @Nullable
    private static LivingEntity caster(ServerLevel level, Mark m) {
        return m.caster != null && level.getEntity(m.caster) instanceof LivingEntity l ? l : null;
    }

    /** Above 0 while a wound itself deals damage (a pop, a slam, a bleed, barbs torn out): that's no fresh blow. */
    private static int wounding;

    private static void hurt(ServerLevel level, LivingEntity entity, Mark m, @Nullable LivingEntity caster, double amount) {
        if (amount <= 0 || !entity.isAlive()) return;
        DamageSource source = ModDamageTypes.source(level, (m.style == null ? ElementStyle.NEUTRAL : m.style).damage(), caster);
        entity.invulnerableTime = 0;
        wounding++;
        try {
            VariantHealth.hurt(entity, source, amount);
        } finally {
            wounding--;
        }
    }

    // --- events ------------------------------------------------------------------------------------------------------

    /** The caster's next blow of any kind (a sword, an arrow, another relic) tears out the barbs it left. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onHurt(LivingHurtEvent event) {
        LivingEntity entity = event.getEntity();
        if (!(entity.level() instanceof ServerLevel level) || event.getAmount() <= 0) return;
        // A blow, not a wound going off or something ticking (a burn, a bleed, stacks).
        if (wounding > 0 || com.jams.relicforge.juice.Juice.quiet()) return;
        if (!(event.getSource().getEntity() instanceof LivingEntity attacker)) return;
        Afflictions.get(entity).ifPresent(a -> {
            if (a.wounds.isEmpty()) return;
            long now = level.getGameTime();
            for (Map.Entry<String, Mark> en : new ArrayList<>(a.wounds.entrySet())) {
                Mark m = en.getValue();
                if (m.kind != Kind.BARBS || !attacker.getUUID().equals(m.caster) || m.laid >= now) continue;
                a.wounds.remove(en.getKey(), m);
                a.statuses.remove(LastingStatus.BARBED.id() + ":" + (m.genome == null ? 0 : m.genome.seed()));
                double amount = m.ref * m.share * m.count;
                Vec3 mid = entity.getBoundingBox().getCenter();
                if (m.genome != null) Visuals.cue(level, m.genome, PowerCue.WOUND_BARBS, mid, attacker.getEyePosition(), entity.getBbWidth(), 8 + m.count);
                // Torn out just after the blow that did it, not inside it.
                RelicScheduler.later(1, () -> hurt(level, entity, m, attacker.isAlive() ? attacker : null, amount));
            }
        });
    }

    /** A grievous wound takes no healing, whatever it comes from. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onHeal(LivingHealEvent event) {
        LivingEntity entity = event.getEntity();
        if (!(entity.level() instanceof ServerLevel level)) return;
        Afflictions.get(entity).ifPresent(a -> {
            if (a.wounds.isEmpty()) return;
            for (Mark m : a.wounds.values()) {
                if (m.kind != Kind.GRIEVOUS || m.ticks <= 0) continue;
                event.setCanceled(true);
                long now = level.getGameTime();
                if (now - m.last >= 10 && m.genome != null) {
                    m.last = now;
                    Vec3 mid = entity.getBoundingBox().getCenter();
                    Visuals.cue(level, m.genome, PowerCue.WOUND_GRIEVOUS, mid, mid, entity.getBbWidth(), 1);
                }
                return;
            }
        });
    }

    /** A wound-up relic glints in the hand as it gathers (only its bearer hears it hum). */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player) || player.tickCount % 10 != 0) return;
        com.jams.relicforge.spatial.SpatialCore.get(player).ifPresent(core -> {
            RelicGenome g = core.genome(core.selected());
            if (g == null || !g.isActive()) return;
            double full = haymakerFull(g);
            if (full <= 0) return;
            CasterState s = state(player);
            long[] f = s.fired.get(g.seed());
            double waited = f == null ? 1e6 : (player.level().getGameTime() - f[0]) / 20.0;
            int stage = (int) Math.min(3, Math.floor(waited / full * 3));
            int was = s.shown.getOrDefault(g.seed(), 0);
            if (stage == was) return;
            s.shown.put(g.seed(), stage);
            if (stage <= 0) return;
            Vec3 hand = player.getEyePosition().add(player.getLookAngle().scale(0.6)).add(0, -0.35, 0);
            Visuals.cue((ServerLevel) player.level(), g, PowerCue.WOUND_HAYMAKER, hand, hand, 0, stage);
            player.playNotifySound(stage >= 3 ? SoundEvents.BEACON_POWER_SELECT : SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS,
                    0.35f + 0.15f * stage, 0.7f + 0.2f * stage);
        });
    }

    /** Seconds to a full charge for a relic whose hit grows with the wait, or 0 for any other relic. */
    private static double haymakerFull(RelicGenome g) {
        var pool = com.jams.relicforge.RelicContent.pool();
        for (String p : g.payloads()) {
            var entry = pool.get(com.jams.relicforge.core.axis.AxisType.PAYLOAD, p).orElse(null);
            if (entry == null) continue;
            for (EffectSpec e : entry.effects()) {
                if (DamageScales.scaled(e) && e.str("scale_by", "").equals("since_last_cast")) return e.num("full", DamageScales.FULL_SECONDS);
            }
        }
        return 0;
    }

}
