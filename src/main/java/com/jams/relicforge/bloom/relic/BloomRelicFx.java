package com.jams.relicforge.bloom.relic;

import com.jams.relicforge.bloom.BloomPlayers;
import com.jams.relicforge.bloom.BloomSites;
import com.jams.relicforge.bloom.moves.BloomClouds;
import com.jams.relicforge.bloom.moves.BloomEars;
import com.jams.relicforge.bloom.moves.BloomMoveSet;
import com.jams.relicforge.bloom.moves.Mending;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.EffectRunner;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.city.CityBiomes;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.entity.BloomedFacsimile;
import com.jams.relicforge.horde.HordeService;
import com.jams.relicforge.registry.ModEffects;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.support.Allies;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * The Bloom's relic versions at work (zombie outbreak thread E; entries in core.axis.BloomEntries): the "bloom" effect's
 * moves, the four Bloom delivery looks (spores, smokestack, pods, shell) and the two target states (unlooking, heard).
 * <p>
 * E5 A: spores and bites take hold of a player only inside a Bloom city, and only where you could hurt them anyway; a
 * creature is Spored instead (its healing cut a while, the grievous wound), and what dies Spored to a Host Rising rises.
 */
public final class BloomRelicFx {
    private BloomRelicFx() {}

    /** How long a creature stays Spored (Host Rising reads it), ticks, and how hard the spores cut healing. */
    public static final int SPORED_TICKS = 120;
    private static final EffectSpec SPORED = EffectSpec.of("grievous", "seconds", 6, "player_seconds", 3);
    /** A relic cloud breathes the relic's own payload at this share of a hit, once a second. */
    public static final double CLOUD_SHARE = 0.25;
    /** Most Host Rising Bloomed one caster keeps standing; the oldest crumbles. */
    public static final int MAX_HOSTS = 3;

    private static final Map<LivingEntity, Long> SPORED_UNTIL = new WeakHashMap<>();
    private static final Map<UUID, Deque<BloomedFacsimile>> HOSTS = new java.util.HashMap<>();

    /** The "bloom" effect: {@code e}'s "move" says which. */
    public static void apply(CastContext ctx, EffectSpec e, @Nullable LivingEntity target, @Nullable Vec3 point) {
        LivingEntity caster = ctx.caster();
        ServerLevel level = ctx.level();
        boolean onSelf = e.target().equals("self");
        LivingEntity t = onSelf ? caster : target;
        switch (e.str("move", "")) {
            case "spore" -> { if (t != null && t != caster) spore(ctx, t); }
            case "bite" -> {
                if (t instanceof ServerPlayer p && t != caster && infects(ctx, p)) BloomPlayers.bite(p, 1);
            }
            case "call" -> {
                if (t == null || t == caster || !t.isAlive()) return;
                double r = e.num("radius", 16);
                int ticks = (int) Math.round(e.num("seconds", 6) * 20);
                for (Mob m : level.getEntitiesOfClass(Mob.class, t.getBoundingBox().inflate(r), m -> m != t && m instanceof Enemy)) {
                    if (Allies.of(caster, m)) continue;
                    com.jams.relicforge.effect.Allegiance.lure(m, t, ticks);
                }
                RelicSounds.play(level, t.getX(), t.getY(), t.getZ(), SoundEvents.ZOMBIE_VILLAGER_AMBIENT, SoundSource.HOSTILE, 1f, 0.5f);
                noise(level, t.position(), r * 2, 0.5f);
            }
            case "puddle" -> {
                Vec3 at = point != null ? point : t != null ? t.position() : null;
                if (at == null) return;
                cloud(ctx, BloomClouds.Kind.PUDDLE, at, e.num("radius", 2.5), 0.6, (int) e.num("seconds", 6), true);
            }
            case "mend" -> {
                if (t != null) Mending.start(level, t);
            }
            case "lockjaw" -> {
                if (t == null || t == caster || !t.isAlive()) return;
                double secs = EffectPrimitives.boss(t) ? e.num("boss_seconds", 1) : e.num("seconds", 3);
                t.addEffect(new MobEffectInstance(ModEffects.ROOTED.get(), (int) Math.round(secs * 20), 0, false, true), caster);
                RelicSounds.play(level, t.getX(), t.getY(), t.getZ(), SoundEvents.EVOKER_FANGS_ATTACK, SoundSource.PLAYERS, 0.8f, 0.7f);
            }
            case "knock" -> knock(ctx, e.num("radius", 32), (int) Math.round(e.num("seconds", 5) * 20));
            case "last_breath" -> {
                cloud(ctx, BloomClouds.Kind.SPORE, caster.position(), e.num("radius", 4), 2.5, (int) e.num("seconds", 8), false);
                RelicSounds.play(level, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.PUFFER_FISH_BLOW_UP, SoundSource.PLAYERS, 1f, 0.5f);
            }
            case "vent" -> {
                // Only a blow from behind: the vents are on the back.
                if (t == null || t == caster) return;
                Vec3 facing = Vec3.directionFromRotation(0, caster.yBodyRot);
                Vec3 to = t.position().subtract(caster.position());
                if (new Vec3(to.x, 0, to.z).normalize().dot(facing) > -0.2) return;
                Vec3 at = caster.position().add(to.scale(0.5));
                cloud(ctx, BloomClouds.Kind.SPORE, at, e.num("radius", 3), 2, (int) e.num("seconds", 4), false);
                RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.LAVA_EXTINGUISH, SoundSource.PLAYERS, 0.6f, 1.6f);
            }
            case "host_rising" -> {
                if (t != null && t != caster && !t.isAlive()) rise(ctx, t, (int) Math.round(e.num("seconds", 30) * 20));
            }
            default -> {}
        }
    }

    // --- spores ---------------------------------------------------------------------------------------------

    /** E5 A: whether the Bloom takes {@code p} from {@code ctx}'s caster: in a Bloom city, and only where you could hurt them. */
    static boolean infects(CastContext ctx, ServerPlayer p) {
        return p != ctx.caster() && Allies.pvp(ctx.caster(), p) && CityBiomes.city(ctx.level(), p.blockPosition());
    }

    /** The spores land on {@code t}: a player in a Bloom city breathes the Bloom, anything else is Spored. */
    public static void spore(CastContext ctx, LivingEntity t) {
        if (!t.isAlive()) return;
        if (t instanceof ServerPlayer p) {
            if (infects(ctx, p)) BloomPlayers.spores(p, 1f);
            return;
        }
        if (t instanceof Player) return;
        com.jams.relicforge.effect.Wounds.grievous(ctx, t, SPORED);
        SPORED_UNTIL.put(t, ctx.level().getGameTime() + SPORED_TICKS);
    }

    /** Whether {@code e} is Spored now. */
    public static boolean spored(LivingEntity e) {
        Long until = SPORED_UNTIL.get(e);
        return until != null && e.level().getGameTime() <= until;
    }

    /**
     * A relic cloud: {@code payload} true breathes the relic's own payload on what stands in it (at {@link #CLOUD_SHARE}
     * a second) as well as the spores; false only the spores.
     */
    static void cloud(CastContext ctx, BloomClouds.Kind kind, Vec3 at, double r, double h, int seconds, boolean slows) {
        boolean ashen = ashen(ctx.level(), at);
        BloomClouds.relic(ctx.level(), kind, at, r, h, Math.max(1, seconds), ashen, ctx.caster(), e -> {
            if (!Targeting.isValidTarget(ctx, e)) return;
            spore(ctx, e);
            if (slows) e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 1, false, true), ctx.caster());
        });
    }

    /** A delivery's cloud: the relic's payloads breathe from it once a second, with the spores. */
    static void payloadCloud(CastContext ctx, BloomClouds.Kind kind, Vec3 at, double r, double h, int seconds) {
        boolean ashen = ashen(ctx.level(), at);
        CastContext pulse = ctx.pulse(ctx.intensity() * CLOUD_SHARE, 20);
        BloomClouds.relic(ctx.level(), kind, at, r, h, seconds, ashen, ctx.caster(), e -> {
            if (!Targeting.isValidTarget(pulse, e)) return;
            spore(ctx, e);
            e.invulnerableTime = 0;
            EffectRunner.resolve(pulse, List.of(e), null);
        });
    }

    /** The ashen colours in an ashen city, the overgrown anywhere else. */
    public static boolean ashen(ServerLevel level, Vec3 at) {
        return level.getBiome(BlockPos.containing(at)).is(BloomSites.ASHEN);
    }

    // --- the delivery looks ------------------------------------------------------------------------------

    /** Cap Breath (cone, "spores"): the gill spores hang where they were breathed. */
    public static void spores(CastContext ctx, Vec3 mid, double range) {
        if (ctx.sustained()) return;
        payloadCloud(ctx, BloomClouds.Kind.SPORE, mid, Math.max(2.5, range * 0.6), 2.5, 6);
        RelicSounds.play(ctx.level(), mid.x, mid.y, mid.z, SoundEvents.PUFFER_FISH_BLOW_OUT, SoundSource.PLAYERS, 1f, 0.5f);
        noise(ctx.level(), mid, 16, 0.3f);
    }

    /** Smokestack (around, "smokestack"): a plume goes up off you and its haze lies downwind a while. */
    public static void smokestack(CastContext ctx, Vec3 feet, double radius) {
        ServerLevel level = ctx.level();
        boolean ashen = ashen(level, feet);
        BloomClouds.relic(level, BloomClouds.Kind.PLUME, feet, 1.5, 8, 12, ashen, ctx.caster(), e -> {});
        Vec3 wind = BloomMoveSet.wind(level);
        payloadCloud(ctx, BloomClouds.Kind.HAZE, feet.add(wind.scale(radius)), radius, 3, 12);
        RelicSounds.play(level, feet.x, feet.y, feet.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 1f, 0.6f);
        noise(level, feet, 24, 0.4f);
    }

    /** Pod Volley (area, "pods"): three to five pods lobbed high, bursting round the aim as they come down. */
    public static void pods(CastContext ctx, Vec3 point, double radius) {
        ServerLevel level = ctx.level();
        RandomSource rng = level.getRandom();
        int n = 3 + rng.nextInt(3);
        RelicSounds.play(level, ctx.caster().getX(), ctx.caster().getY(), ctx.caster().getZ(), SoundEvents.SNOW_GOLEM_SHOOT,
                SoundSource.PLAYERS, 1f, 0.5f);
        for (int i = 0; i < n; i++) {
            double a = rng.nextDouble() * Math.PI * 2, d = i == 0 ? 0 : rng.nextDouble() * radius * 1.5;
            Vec3 at = point.add(Math.cos(a) * d, 0, Math.sin(a) * d);
            RelicScheduler.later(12 + i * 5, () -> {
                if (ctx.caster().isRemoved() || ctx.caster().level() != level) return;
                Visuals.ring(ctx, at, radius * 0.7);
                RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.SLIME_SQUISH, SoundSource.PLAYERS, 1f, 0.6f);
                List<LivingEntity> under = Targeting.inArea(ctx, at, radius * 0.7);
                for (LivingEntity e : under) {
                    e.invulnerableTime = 0;
                    spore(ctx, e);
                }
                EffectRunner.resolve(ctx.withIntensity(ctx.intensity() * 0.45), under, at);
                cloud(ctx, BloomClouds.Kind.SPORE, at, radius * 0.6, 1.5, 3, false);
            });
        }
        noise(level, point, 48, 0.5f);
    }

    /** The spore barrel's puffballs (a Metamorph shape): {@code n} lobbed round the aim, each a small spore cloud. */
    public static void puffballs(CastContext ctx, Vec3 aim, int n) {
        ServerLevel level = ctx.level();
        RandomSource rng = level.getRandom();
        for (int i = 0; i < n; i++) {
            double a = rng.nextDouble() * Math.PI * 2, d = rng.nextDouble() * 3;
            Vec3 at = aim.add(Math.cos(a) * d, 0, Math.sin(a) * d);
            RelicScheduler.later(8 + i * 3, () -> {
                if (ctx.caster().isRemoved() || ctx.caster().level() != level) return;
                RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.PUFFER_FISH_BLOW_OUT, SoundSource.PLAYERS, 0.8f, 0.7f);
                cloud(ctx, BloomClouds.Kind.SPORE, at, 2, 1.5, 4, false);
            });
        }
        noise(level, aim, 32, 0.4f);
    }

    /**
     * The Bulwark's Charge (dash, "shell"): what it hits is thrown aside; in a Bloom city where you may build, weak blocks
     * in its way burst (glass, doors, fences: what a horde breaks), never in settled ground.
     */
    public static void shell(CastContext ctx, Vec3 from, Vec3 to, Vec3 dir, List<LivingEntity> hits) {
        ServerLevel level = ctx.level();
        for (LivingEntity e : hits) {
            Vec3 side = new Vec3(-dir.z, 0, dir.x);
            if (side.dot(e.position().subtract(from)) < 0) side = side.scale(-1);
            e.push(side.x * 0.6 + dir.x * 0.5, 0.35, side.z * 0.6 + dir.z * 0.5);
            e.hurtMarked = true;
            if (!EffectPrimitives.boss(e)) e.addEffect(new MobEffectInstance(ModEffects.STUNNED.get(), 15, 0, false, true), ctx.caster());
        }
        RelicSounds.play(level, to.x, to.y, to.z, SoundEvents.RAVAGER_ATTACK, SoundSource.PLAYERS, 1f, 0.8f);
        noise(level, to, 48, 0.5f);
        if (!CityBiomes.city(level, BlockPos.containing(to))) return;
        double len = from.distanceTo(to) + 1.5;
        for (double s = 0; s <= len; s += 0.5) {
            Vec3 at = from.add(dir.scale(s));
            for (int dy = 0; dy < 2; dy++) {
                BlockPos p = BlockPos.containing(at.x, at.y + dy + 0.2, at.z);
                BlockState st = level.getBlockState(p);
                if (st.isAir() || !HordeService.Instance.weak(st)) continue;
                if (com.jams.relicforge.realm.PlacedBlocks.get(level).settled(p) || !com.jams.relicforge.cast.Casters.mayEdit(ctx, p, null)) continue;
                level.destroyBlock(p, false, ctx.caster());
            }
        }
    }

    // --- Knock, Host Rising -----------------------------------------------------------------------------------

    /** Knock: every creature that moves within {@code r} shows through walls for you and your Crew near you. */
    static void knock(CastContext ctx, double r, int ticks) {
        LivingEntity caster = ctx.caster();
        ServerLevel level = ctx.level();
        List<LivingEntity> moving = new ArrayList<>();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, caster.getBoundingBox().inflate(r),
                e -> e != caster && e.isAlive() && e.distanceToSqr(caster) <= r * r)) {
            if (moving(e) || heard(e)) moving.add(e);
        }
        RelicSounds.play(level, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.WOOD_HIT, SoundSource.PLAYERS, 1.2f, 0.5f);
        noise(level, caster.position(), 32, 0.4f);
        if (moving.isEmpty()) return;
        for (ServerPlayer p : level.getPlayers(p -> p.distanceToSqr(caster) <= r * r && (p == caster || Allies.of(caster, p)))) {
            com.jams.relicforge.effect.Illusions.mark(p, moving, ticks, 0xE8DCC0);
        }
    }

    /** Host Rising: what died Spored to you stands back up as a Turned Bloomed fighting for you a while. */
    static void rise(CastContext ctx, LivingEntity dead, int ticks) {
        if (!spored(dead) || dead instanceof Player || EffectPrimitives.boss(dead) || dead instanceof com.jams.relicforge.entity.BloomedLike) return;
        if (dead.getBbHeight() < 0.6f) return;   // a chicken doesn't stand up as a body
        ServerLevel level = ctx.level();
        LivingEntity caster = ctx.caster();
        Vec3 at = dead.position();
        RelicScheduler.later(20, () -> {
            if (caster.isRemoved() || caster.level() != level) return;
            BloomedFacsimile b = ModEntities.BLOOMED.get().create(level);
            if (b == null) return;
            long roll = level.getRandom().nextLong();
            BloomKind site = BloomSites.kindAt(level, BlockPos.containing(at), roll);
            b.moveTo(at.x, at.y, at.z, dead.getYRot(), 0);
            b.bloom(new BloomKind(site.strain(), 1, ashen(level, at) ? 1 : 0).stamp(roll));
            b.becomeHost(caster, ticks);
            if (!level.addFreshEntity(b)) return;
            Deque<BloomedFacsimile> mine = HOSTS.computeIfAbsent(caster.getUUID(), k -> new ArrayDeque<>());
            mine.removeIf(h -> !h.isAlive());
            mine.addLast(b);
            while (mine.size() > MAX_HOSTS) {
                BloomedFacsimile old = mine.pollFirst();
                if (old != null && old.isAlive()) com.jams.relicforge.summon.ThrallService.crumble(old);
            }
            RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.ZOMBIE_VILLAGER_CONVERTED, SoundSource.HOSTILE, 0.8f, 0.5f);
        });
    }

    // --- the target states ----------------------------------------------------------------------------------

    /** Unseen: {@code e} isn't looking your way (more than 60 degrees off you, or it can't see you at all). */
    public static boolean unlooking(LivingEntity e, LivingEntity caster) {
        Vec3 look = e.getViewVector(1f);
        Vec3 to = caster.getEyePosition().subtract(e.getEyePosition());
        if (to.lengthSqr() < 1e-4) return false;
        return look.dot(to.normalize()) < 0.5 || !e.hasLineOfSight(caster);
    }

    /** Keen Ear: {@code e} is moving, or made a noise within 3 blocks of where it is in the last 3 s. */
    public static boolean heard(LivingEntity e) {
        if (moving(e)) return true;
        return e.level() instanceof ServerLevel sl && BloomEars.near(sl, e.position(), 3, 60);
    }

    private static boolean moving(LivingEntity e) {
        if (e.isCrouching()) return false;
        Vec3 v = e.getDeltaMovement();
        double dx = e.getX() - e.xo, dz = e.getZ() - e.zo;
        return v.x * v.x + v.z * v.z > 0.003 || dx * dx + dz * dz > 0.0005 || e.isSprinting();
    }

    /** H5 A: a Bloom relic is a noisy one (the horde hears it). */
    private static void noise(ServerLevel level, Vec3 at, double radius, float strength) {
        HordeService.noise(level, at.x, at.y, at.z, radius, strength);
    }
}
