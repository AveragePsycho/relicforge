package com.jams.relicforge.withheld.pipework;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.EffectRunner;
import com.jams.relicforge.cast.Props;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.withheld.PipeworkRules;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.plenum.PlenumRegistry;
import com.jams.relicforge.registry.ModEffects;
import com.jams.relicforge.support.Allies;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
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
 * The Pipework suite's payloads, motifs and the laid_line delivery in the world (Withheld Index S3): backflow (a
 * creature's next blow comes back on it), pressure drop (all round it sucked in, then a pop), lockout-tagout (a tag on
 * it: no doors or blocks for a player, a creature stands rooted), water hammer (a second hit just after the first
 * slams), and the laid line's pipe (while it stands, the next shot sprays out of its far end too).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class PipeworkFx {
    private PipeworkFx() {}

    /** Creatures whose next blow flows back: until when (game time). */
    private static final Map<UUID, Long> BACKFLOW = new ConcurrentHashMap<>();
    /** Players tagged out of using blocks: until when. */
    private static final Map<UUID, Long> LOCKED = new ConcurrentHashMap<>();
    /** Water hammer: when a relic (caster + seed) last hit a creature. */
    private static final Map<String, Long> LAST_HIT = new ConcurrentHashMap<>();
    /** Laid lines standing, by relic (caster + seed): the pipe's far end and its prop. */
    private static final Map<String, Line> LINES = new ConcurrentHashMap<>();

    record Line(ServerLevel level, Vec3 end, Entity pipe, long until) {}

    static boolean foe(LivingEntity caster, LivingEntity e) {
        return e != caster && e.isAlive() && !e.isSpectator() && !Allies.takesAlong(caster, e)
                && (!(e instanceof Player) || Allies.pvp(caster, e));
    }

    // --- backflow ---------------------------------------------------------------------------------------------

    public static void backflow(CastContext ctx, LivingEntity target, int ticks) {
        if (!(target.level() instanceof ServerLevel level)) return;
        BACKFLOW.put(target.getUUID(), level.getGameTime() + ticks);
        SceneFx.play(level, SceneVerb.DRIP, SceneLook.PIPE_HEAT, new Vec3(target.getX(), target.getY() + target.getBbHeight(), target.getZ()), 0.45f, 4); // was DRIPPING_WATER
        RelicSounds.play(level, target.getX(), target.getY(), target.getZ(), SoundEvents.BUCKET_EMPTY, SoundSource.PLAYERS, 0.8f, 0.6f);
    }

    /** A backflowed creature's next blow is turned round onto itself. */
    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        if (!(event.getSource().getEntity() instanceof LivingEntity attacker) || !(attacker.level() instanceof ServerLevel level)) return;
        Long until = BACKFLOW.get(attacker.getUUID());
        if (until == null) return;
        BACKFLOW.remove(attacker.getUUID());
        if (until < level.getGameTime() || attacker == event.getEntity()) return;
        float amount = event.getAmount();
        event.setCanceled(true);
        attacker.hurt(level.damageSources().magic(), amount);
        SceneFx.play(level, SceneVerb.RING, SceneLook.PIPE_HEAT, new Vec3(attacker.getX(), attacker.getY() + attacker.getBbHeight() * 0.6, attacker.getZ()), 0.6f, 10); // was SPLASH
        RelicSounds.play(level, attacker.getX(), attacker.getY(), attacker.getZ(), SoundEvents.BUCKET_FILL, SoundSource.PLAYERS, 1f, 0.5f);
    }

    // --- pressure drop ----------------------------------------------------------------------------------------

    /** Everything within {@code radius} of {@code target} is sucked toward it; half a second later it pops. */
    public static void pressureDrop(CastContext ctx, LivingEntity target, double radius, double share) {
        if (!(target.level() instanceof ServerLevel level)) return;
        LivingEntity caster = ctx.caster();
        Vec3 c = target.position();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(radius), e -> e != target && foe(caster, e))) {
            if (EffectPrimitives.boss(e)) continue;
            Vec3 to = c.subtract(e.position());
            double d = Math.max(0.5, to.length());
            e.setDeltaMovement(e.getDeltaMovement().add(to.normalize().scale(Math.min(1.2, 0.4 + d * 0.15))).add(0, 0.1, 0));
            e.hurtMarked = true;
        }
        SceneFx.play(level, SceneVerb.PUFF, SceneLook.PIPE_HEAT, new Vec3(c.x, c.y + 1, c.z), (float) Math.max(0.2, radius * 0.4 * 1.5), 10); // was CLOUD
        RelicSounds.play(level, c.x, c.y, c.z, SoundEvents.BUCKET_FILL_LAVA, SoundSource.PLAYERS, 1f, 1.6f);
        RelicScheduler.later(10, () -> {
            if (!target.isAlive()) return;
            Vec3 at = target.position();
            SceneFx.play(level, SceneVerb.SHATTER, SceneLook.PIPE_HEAT, new Vec3(at.x, at.y + 1, at.z), 2f, 6); // was EXPLOSION
            SceneFx.play(level, SceneVerb.PUFF, SceneLook.PIPE_HEAT, new Vec3(at.x, at.y + 1, at.z), 0.9f, 13); // was CLOUD
            RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.6f, 1.8f);
            EffectSpec hit = EffectSpec.of("damage", "share", share);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(2), e -> e == target || foe(caster, e)))
                EffectPrimitives.apply(ctx, hit, e, at);
        });
    }

    // --- lockout-tagout ---------------------------------------------------------------------------------------

    /** A tag on {@code target}: a player can't use doors or blocks, a creature stands rooted. */
    public static void lockout(CastContext ctx, LivingEntity target, int ticks) {
        if (!(target.level() instanceof ServerLevel level)) return;
        if (target instanceof Player) lockOut(target, ticks);
        else if (!EffectPrimitives.boss(target)) target.addEffect(new MobEffectInstance(ModEffects.ROOTED.get(), ticks, 0, false, true), ctx.caster());
        SceneFx.tint(level, 0xF2261A, SceneVerb.BURST, SceneLook.PIPE_HEAT, new Vec3(target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ()), 0.45f, 5); // was new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(0.95f, 0.15f, 0.1f), 1.2f)
        RelicSounds.play(level, target.getX(), target.getY(), target.getZ(), SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.PLAYERS, 1f, 0.6f);
    }

    /** {@code p} can't use doors or blocks for {@code ticks} (the Pipefitter's tag). */
    public static void lockOut(LivingEntity p, int ticks) {
        if (p instanceof Player) LOCKED.put(p.getUUID(), p.level().getGameTime() + ticks);
    }

    @SubscribeEvent
    public static void onUse(PlayerInteractEvent.RightClickBlock event) {
        Long until = LOCKED.get(event.getEntity().getUUID());
        if (until == null) return;
        if (until < event.getLevel().getGameTime()) {
            LOCKED.remove(event.getEntity().getUUID());
            return;
        }
        event.setCanceled(true);
        if (!event.getLevel().isClientSide)
            RelicSounds.play(event.getLevel(), event.getPos().getX(), event.getPos().getY(), event.getPos().getZ(), SoundEvents.CHAIN_HIT,
                    SoundSource.PLAYERS, 0.8f, 0.5f);
    }

    // --- water hammer -----------------------------------------------------------------------------------------

    /** A second hit of the same relic soon after the first slams: a stun and the extra damage. */
    public static void waterHammer(CastContext ctx, LivingEntity target, double share) {
        if (!(target.level() instanceof ServerLevel level)) return;
        String key = ctx.caster().getUUID() + "/" + ctx.genome().seed() + "/" + target.getUUID();
        long now = level.getGameTime();
        Long last = LAST_HIT.get(key);
        if (last != null && now - last >= 3 && now - last <= PipeworkRules.HAMMER) {
            LAST_HIT.remove(key);
            if (!EffectPrimitives.boss(target)) target.addEffect(new MobEffectInstance(ModEffects.STUNNED.get(), 20, 0, false, true), ctx.caster());
            EffectPrimitives.apply(ctx, EffectSpec.of("damage", "share", share), target, target.position());
            RelicSounds.play(level, target.getX(), target.getY(), target.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.7f, 0.5f);
            SceneFx.play(level, SceneVerb.SPARKS, SceneLook.PIPE_HEAT, new Vec3(target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ()), 0.45f, 5); // was CRIT
            return;
        }
        LAST_HIT.put(key, now);
        if (LAST_HIT.size() > 512) LAST_HIT.entrySet().removeIf(en -> now - en.getValue() > PipeworkRules.HAMMER);
    }

    // --- the laid line ----------------------------------------------------------------------------------------

    /**
     * A laid_line shot from {@code from} to {@code end}: a pipe that was standing from the last shot sprays this one's
     * payloads out of its far end as well; then a new pipe is laid along this shot.
     */
    public static void laidLine(CastContext ctx, Vec3 from, Vec3 end) {
        if (!(ctx.caster().level() instanceof ServerLevel level) || ctx.echo() || ctx.depth() > 0) return;
        String key = ctx.caster().getUUID() + "/" + ctx.genome().seed();
        long now = level.getGameTime();
        Line old = LINES.remove(key);
        if (old != null) {
            Props.remove(old.pipe());
            if (old.until() >= now && old.level() == level) spray(ctx, level, old.end());
        }
        Entity pipe = Props.beam(level, from, end, PlenumRegistry.PLATE.get().defaultBlockState(), 0.3f);
        if (pipe == null) return;
        long until = now + PipeworkRules.PIPE_RUN_TICKS;
        Line line = new Line(level, end, pipe, until);
        LINES.put(key, line);
        RelicSounds.play(level, end.x, end.y, end.z, SoundEvents.ANVIL_PLACE, SoundSource.PLAYERS, 0.4f, 1.4f);
        RelicScheduler.later(PipeworkRules.PIPE_RUN_TICKS, () -> {
            if (LINES.remove(key, line)) Props.remove(pipe);
        });
    }

    /** This cast's payloads, sprayed out at {@code at} onto the foes round it. */
    static void spray(CastContext ctx, ServerLevel level, Vec3 at) {
        List<LivingEntity> hit = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(PipeworkRules.SPRAY),
                e -> foe(ctx.caster(), e) && e.position().distanceTo(at) <= PipeworkRules.SPRAY + e.getBbWidth()));
        SceneFx.play(level, SceneVerb.PUFF, SceneLook.PIPE_HEAT, at, 0.75f, 8); // was CLOUD
        RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.8f, 0.8f);
        EffectRunner.resolve(ctx, hit, at, false);
    }

    @Nullable
    static Line line(String key) {
        return LINES.get(key);
    }

    @SubscribeEvent
    public static void onStop(ServerStoppingEvent event) {
        BACKFLOW.clear();
        LOCKED.clear();
        LAST_HIT.clear();
        LINES.clear();
    }
}
