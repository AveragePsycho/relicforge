package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectRunner;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.leaf.PathRules;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.leaf.LeafPaths;
import com.jams.relicforge.leaf.NewLeaf;
import com.jams.relicforge.party.Crews;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

/**
 * The Duelist's Ascendancy (New Leaf depth pass, step 5b). Roots: En Garde, Measure, Footwork. Riposte answers
 * blocked blows, Marked turns the Path's last-struck foe into the crew's target, Arena scratches a ring to fight in.
 * Trials: ten elites in a row without dying, twenty kills while crowded, a hundred blows blocked, and a Department
 * Head beaten with no crewmate near. Tells: steel sparks, the ring of scratches on the ground.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AscendDuel {
    private AscendDuel() {}

    /** Measure: the mark's bonus grows by this. Read the Guard: relics on the mark. */
    static final double MEASURE = 0.05, READ_THE_GUARD = 1.1;
    /** Counter: the next blow after a block (within this long) hits this much harder. */
    static final double COUNTER = 1.3;
    static final int COUNTER_TICKS = 60;
    /** Bind: how long a blocked attacker is slowed. Quick Return: the share off every cooldown. */
    static final int BIND_TICKS = 40;
    static final double QUICK_RETURN = 0.1;
    /** Perfect Riposte: how often. */
    static final int RIPOSTE_EVERY = 60;
    /** Called Target and Death Mark: what crewmates deal to your mark, and how near they must be. */
    static final double CALLED = 1.1, DEATH_MARK = 1.3, CREW_RANGE = 32;
    /** Cleared Floor: what a kill while crowded heals. */
    static final double CLEARED = 0.04;
    /** The ring: sneak still this long to scratch it; how wide; how long it stays; what it takes off hits inside. */
    static final int RING_SCRATCH = 40, RING_TICKS = 1200;
    static final double RING_RADIUS = 6, RING_GUARD = 0.9;

    private static final class Live {
        RelicGenome lastCast;
        long counterUntil = Long.MIN_VALUE, lastRiposte = Long.MIN_VALUE / 2, sneakSince = Long.MIN_VALUE, ringUntil = Long.MIN_VALUE;
        Vec3 ring, sneakAt;
    }

    private static final AscendKit.States<Live> LIVE = new AscendKit.States<>(Live::new);

    private static boolean has(ServerPlayer p, String id) {
        return AscendKit.has(p, Path.DUELIST, id);
    }

    private static boolean inRing(ServerPlayer p) {
        Live l = LIVE.peek(p);
        return l != null && l.ring != null && p.level().getGameTime() < l.ringUntil && p.position().distanceTo(l.ring) <= RING_RADIUS;
    }

    // ---- what the Path's own code asks ---------------------------------------------------------------------------------

    /** What a Duelist's blow is multiplied by: the Path's mark and crowd, as the Ascendancy bends them. */
    public static double dealt(ServerPlayer p, boolean marked, int foes) {
        if (inRing(p) && has(p, "ring_out")) foes = 0;
        double f = PathRules.duelDealt(marked, foes);
        if (marked && has(p, "measure")) f *= (PathRules.DUEL_MARKED + MEASURE) / PathRules.DUEL_MARKED;
        return f;
    }

    /** What a blow a Duelist takes is multiplied by. */
    public static double taken(ServerPlayer p, int foes) {
        boolean ring = inRing(p);
        if (ring && has(p, "ring_out")) foes = 0;
        double f = PathRules.duelTaken(foes);
        if (f > 1 && has(p, "hold_the_line")) f = 1 + (f - 1) / 2;
        if (ring && has(p, "scratch_the_ring")) f *= RING_GUARD;
        return f;
    }

    static void cast(ServerPlayer p, CastContext ctx) {
        LIVE.of(p).lastCast = ctx.genome();
    }

    static double relicHit(ServerPlayer p, CastContext ctx, LivingEntity target) {
        return has(p, "read_the_guard") && target.getUUID().equals(LeafPaths.marked(p)) ? READ_THE_GUARD : 1;
    }

    // ---- events ------------------------------------------------------------------------------------------------------

    /** Counter's blow, and the crew's on a Duelist's mark (Called Target, Death Mark). */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || !(event.getSource().getEntity() instanceof ServerPlayer k) || k == victim) return;
        long now = k.level().getGameTime();
        Live kl = LIVE.peek(k);
        if (kl != null && now < kl.counterUntil) {
            kl.counterUntil = Long.MIN_VALUE;
            event.setAmount(event.getAmount() * (float) COUNTER);
            if (k.level() instanceof ServerLevel level)
                level.sendParticles(ParticleTypes.CRIT, victim.getX(), victim.getY() + victim.getBbHeight() * 0.6, victim.getZ(), 8, 0.3, 0.3, 0.3, 0.2);
        }
        double best = 1;
        for (ServerPlayer o : Crews.near(k, k.position(), CREW_RANGE)) {
            if (o == k || !NewLeaf.walks(o, Path.DUELIST) || !victim.getUUID().equals(LeafPaths.marked(o))) continue;
            if (AscendService.has(o, "death_mark")) best = Math.max(best, DEATH_MARK);
            else if (AscendService.has(o, "called_target")) best = Math.max(best, CALLED);
        }
        if (best > 1) event.setAmount(event.getAmount() * (float) best);
    }

    @SubscribeEvent
    public static void blocked(ShieldBlockEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p) || !AscendKit.walks(p, Path.DUELIST)) return;
        AscendService.advance(p, "duel_blocks", 1);
        Entity src = event.getDamageSource().getEntity();
        LivingEntity attacker = src instanceof LivingEntity l && l != p ? l : null;
        Live l = LIVE.of(p);
        long now = p.level().getGameTime();
        if (has(p, "counter")) l.counterUntil = now + COUNTER_TICKS;
        if (attacker != null && has(p, "bind")) attacker.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, BIND_TICKS, 2));
        if (has(p, "quick_return")) AscendKit.cooldowns(p, QUICK_RETURN);
        if (attacker != null && l.lastCast != null && has(p, "perfect_riposte") && now - l.lastRiposte >= RIPOSTE_EVERY) {
            // The last relic cast goes straight back at whoever struck, from where the Duelist stands.
            l.lastRiposte = now;
            Vec3 eye = p.getEyePosition();
            Vec3 at = attacker.getBoundingBox().getCenter().subtract(eye).normalize();
            EffectRunner.fire(CastContext.of(p, l.lastCast, 1.0).from(p.position(), at).asEcho());
            p.level().playSound(null, p.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.35f, 1.8f);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.isCanceled()) return;
        LivingEntity dead = event.getEntity();
        if (dead instanceof ServerPlayer p) {
            if (AscendKit.walks(p, Path.DUELIST)) AscendService.reset(p, "duel_elites");
            return;
        }
        if (event.getSource().getEntity() instanceof ServerPlayer k && AscendKit.walks(k, Path.DUELIST)) {
            boolean crowded = LeafPaths.foes(k) >= PathRules.DUEL_CROWD;
            if (crowded) {
                AscendService.advance(k, "duel_crowd", 1);
                if (has(k, "cleared_floor")) {
                    k.heal((float) (k.getMaxHealth() * CLEARED));
                    AscendKit.motes(k, 0xC8C8D8, 5, 0.8f);
                }
            }
            if (AscendKit.elite(dead)) AscendService.advance(k, "duel_elites", 1);
        }
        if (AscendKit.head(dead))
            for (ServerPlayer p : AscendKit.walkersNear(dead, Path.DUELIST))
                if (Crews.near(p, p.position(), AscendKit.FIGHT_RANGE).size() <= 1) AscendService.advance(p, "duel_alone", 1);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 5 != 0) return;
        if (!AscendKit.walks(p, Path.DUELIST)) return;
        long now = p.level().getGameTime();
        // Scratch the Ring: crouch still and the ring is scratched round you.
        if (has(p, "scratch_the_ring")) {
            Live l = LIVE.of(p);
            if (p.isShiftKeyDown() && (l.sneakAt == null || l.sneakAt.distanceToSqr(p.position()) < 0.01)) {
                if (l.sneakAt == null) {
                    l.sneakAt = p.position();
                    l.sneakSince = now;
                } else if (now - l.sneakSince >= RING_SCRATCH && (l.ring == null || l.ring.distanceToSqr(l.sneakAt) > 0.01 || now >= l.ringUntil)) {
                    l.ring = l.sneakAt;
                    l.ringUntil = now + RING_TICKS;
                    p.level().playSound(null, p.blockPosition(), SoundEvents.GRINDSTONE_USE, SoundSource.PLAYERS, 0.5f, 1.4f);
                }
            } else l.sneakAt = null;
            if (l.ring != null && now < l.ringUntil && p.tickCount % 20 == 0 && p.level() instanceof ServerLevel level) {
                for (int i = 0; i < 32; i++) {
                    double a = Math.PI * 2 * i / 32;
                    level.sendParticles(ParticleTypes.SCRAPE, l.ring.x + Math.cos(a) * RING_RADIUS, l.ring.y + 0.1, l.ring.z + Math.sin(a) * RING_RADIUS, 1, 0, 0, 0, 0);
                }
            }
        }
        // Marked Prey: your mark shows through walls.
        if (p.tickCount % 20 == 0 && has(p, "marked_prey")) {
            UUID m = LeafPaths.marked(p);
            if (m != null && p.level() instanceof ServerLevel level && level.getEntity(m) instanceof LivingEntity e && e.isAlive()
                    && e.distanceTo(p) <= 48)
                e.addEffect(new MobEffectInstance(MobEffects.GLOWING, 30, 0, false, false));
        }
    }
}
