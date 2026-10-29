package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.Movement;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.leaf.PathRules;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;
import java.util.UUID;

/**
 * The Afterimage's Ascendancy (New Leaf depth pass, step 5b). Roots: Lingering Shade, Quick Echo, Light Trace. Echo
 * makes the afterimages stronger (and two of them), Phase slips about and trades places with one, Fade makes them
 * the thing creatures lose you to. Trials: a kill by an afterimage alone, three hundred afterimages, twenty-five casts
 * without a hit taken, and three kills in two seconds. Tells: the afterimage's own shade, portal shimmer on a swap.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AscendAfter {
    private AscendAfter() {}

    /** Lingering Shade: the echo's power; Quick Echo: this much sooner (ticks); Second Afterimage: its power. */
    static final double SHADE_POWER = 0.85;
    public static final double SECOND_POWER = 0.5;
    static final int QUICK_ECHO = 20;
    /** Thin Veil: casts cost this much in place of the Path's. Returned Breath: share of the cost an echo gives back. */
    static final double THIN_VEIL = 1.25, RETURNED = 0.1;
    /** Resonant Echo: echoes hit harder. Sidelong: relics on what isn't after you. */
    static final double RESONANT = 1.15, SIDELONG = 1.15;
    /** Fade Hit: the first blow this soon after a cast lands halved. */
    static final int FADE_TICKS = 20;
    /** Out of Sight and Never Here: how often; how far creatures lose you. */
    static final int VANISH_EVERY = 100;
    static final double NEVER_HERE_RANGE = 16;
    /** Trials: a streak of casts untouched; kills this close together. */
    static final int UNTOUCHED = 25, TRIPLE_TICKS = 40;

    private static final class Live {
        long lastCast = Long.MIN_VALUE / 2, lastVanish = Long.MIN_VALUE / 2, lastLost = Long.MIN_VALUE / 2;
        boolean faded, sneaking;
        /** Afterimages still waiting: {x, y, z, fires at}. */
        final ArrayDeque<double[]> waiting = new ArrayDeque<>();
        final ArrayDeque<Long> kills = new ArrayDeque<>();
    }

    private static final AscendKit.States<Live> LIVE = new AscendKit.States<>(Live::new);
    /** Whose afterimage is firing right now (its kills are its own). */
    private static UUID firing;

    private static boolean has(ServerPlayer p, String id) {
        return AscendKit.has(p, Path.AFTERIMAGE, id);
    }

    // ---- what the Path's own code asks ---------------------------------------------------------------------------------

    public static int delay(ServerPlayer p) {
        return PathRules.AFTERIMAGE_DELAY - (has(p, "quick_echo") ? QUICK_ECHO : 0);
    }

    public static double power(ServerPlayer p) {
        return has(p, "lingering_shade") ? SHADE_POWER : PathRules.AFTERIMAGE_POWER;
    }

    public static boolean twice(ServerPlayer p) {
        return has(p, "second_afterimage");
    }

    static double costBy(ServerPlayer p) {
        return has(p, "thin_veil") ? THIN_VEIL / PathRules.AFTERIMAGE_COST : 1;
    }

    /** An afterimage left where {@code ctx}'s caster stood, firing in {@code delay} ticks. */
    public static void left(CastContext ctx, Vec3 feet, int delay) {
        if (!(ctx.caster() instanceof ServerPlayer p) || !AscendKit.walks(p, Path.AFTERIMAGE)) return;
        Live l = LIVE.of(p);
        long now = p.level().getGameTime();
        l.waiting.addLast(new double[] {feet.x, feet.y, feet.z, now + delay});
        while (l.waiting.size() > 6) l.waiting.pollFirst();
        // Out of Sight: you slip away from it, unseen for a moment.
        if (has(p, "out_of_sight") && now - l.lastVanish >= VANISH_EVERY) {
            l.lastVanish = now;
            p.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 20, 0, false, false));
        }
        // Never Here: what hunted you loses you to it.
        if (has(p, "never_here") && now - l.lastLost >= VANISH_EVERY) {
            l.lastLost = now;
            for (Mob m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(NEVER_HERE_RANGE))) {
                if (m.getTarget() != p || AscendKit.boss(m)) continue;
                m.setTarget(null);
                m.getNavigation().moveTo(feet.x, feet.y, feet.z, 1.0);
            }
        }
    }

    /** An afterimage fires: its kills are its own, it counts, and Returned Breath gives a little back. */
    public static void firing(CastContext ctx, Vec3 feet, Runnable fire) {
        if (!(ctx.caster() instanceof ServerPlayer p) || !AscendKit.walks(p, Path.AFTERIMAGE)) {
            fire.run();
            return;
        }
        Live l = LIVE.of(p);
        l.waiting.removeIf(w -> Math.abs(w[0] - feet.x) < 1e-6 && Math.abs(w[1] - feet.y) < 1e-6 && Math.abs(w[2] - feet.z) < 1e-6
                && w[3] <= p.level().getGameTime() + 1);
        UUID was = firing;
        firing = p.getUUID();
        try {
            fire.run();
        } finally {
            firing = was;
        }
        AscendService.advance(p, "after_images", 1);
        if (has(p, "returned_breath") && ctx.profile().cost() > 0)
            EffectPrimitives.restore(p, ctx.profile().resource(), ctx.profile().cost() * RETURNED);
    }

    static void cast(ServerPlayer p, CastContext ctx) {
        Live l = LIVE.of(p);
        l.lastCast = p.level().getGameTime();
        l.faded = false;
        AscendService.advance(p, "after_untouched", 1);
    }

    static double relicHit(ServerPlayer p, CastContext ctx, LivingEntity target) {
        if (target == p) return 1;
        double f = 1;
        if (ctx.echo() && has(p, "resonant_echo")) f *= RESONANT;
        if (target instanceof Mob m && m.getTarget() != p && has(p, "sidelong")) f *= SIDELONG;
        return f;
    }

    // ---- events ------------------------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !AscendKit.walks(p, Path.AFTERIMAGE) || event.getAmount() <= 0) return;
        AscendService.reset(p, "after_untouched");
        Live l = LIVE.of(p);
        if (!l.faded && p.level().getGameTime() - l.lastCast <= FADE_TICKS && has(p, "fade_hit")) {
            l.faded = true;
            event.setAmount(event.getAmount() * 0.5f);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity() instanceof ServerPlayer) return;
        if (!(event.getSource().getEntity() instanceof ServerPlayer k) || !AscendKit.walks(k, Path.AFTERIMAGE)) return;
        if (k.getUUID().equals(firing)) AscendService.advance(k, "after_kill", 1);
        Live l = LIVE.of(k);
        long now = k.level().getGameTime();
        l.kills.addLast(now);
        while (!l.kills.isEmpty() && now - l.kills.peekFirst() > TRIPLE_TICKS) l.kills.pollFirst();
        if (l.kills.size() >= 3) {
            l.kills.clear();
            AscendService.advance(k, "after_triple", 1);
        }
    }

    /** Swap Places: crouching while an afterimage waits puts you where it stands. */
    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        Live l = LIVE.peek(p);
        if (l == null) return;
        boolean sneak = p.isShiftKeyDown();
        boolean pressed = sneak && !l.sneaking;
        l.sneaking = sneak;
        long now = p.level().getGameTime();
        l.waiting.removeIf(w -> w[3] < now);
        if (!pressed || l.waiting.isEmpty() || !has(p, "swap_places") || !(p.level() instanceof ServerLevel level)) return;
        double[] w = l.waiting.pollLast();
        Vec3 from = p.position(), to = new Vec3(w[0], w[1], w[2]);
        if (from.distanceTo(to) > 48) return;
        level.sendParticles(ParticleTypes.PORTAL, from.x, from.y + 1, from.z, 20, 0.3, 0.6, 0.3, 0.2);
        Movement.place(p, level, to, p.getYRot(), p.getXRot());
        p.fallDistance = 0;
        level.sendParticles(ParticleTypes.PORTAL, to.x, to.y + 1, to.z, 20, 0.3, 0.6, 0.3, 0.2);
        level.playSound(null, p.blockPosition(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 0.7f, 1.2f);
    }
}
