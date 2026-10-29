package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.research.Research;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;

/**
 * The Hollow Ascendancy (New Leaf depth pass, step 5d). Roots: Empty Vessel, Blank Face, Quiet Steps. Quirkwright leans
 * into every title's quirk (Odd Habits: quirks a quarter stronger; Oddities; Every Quirk Twice: twice as strong), Nameless
 * is forgotten (Forgettable: far creatures lose you ten seconds after they lose sight of you; Slip Away; Faceless Strike;
 * Unnamed: any creature, five seconds), Mask wears one title as a face though Hollow ({@link
 * com.jams.relicforge.research.TitleLoadout}: Half Mask at half, Borrowed Face whole). Trials: a title earned, a title
 * grown, twenty-five Findings, thirty creatures killed that weren't after you. Tells: grey smoke.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AscendHollow {
    private AscendHollow() {}

    static final int GREY = 0x4A4A4A;
    /** Odd Habits and Every Quirk Twice: each quirk's numbers, multiplied. */
    static final double ODD_HABITS = 1.25, TWICE = 2.0;
    /** Half Mask and Borrowed Face: the face title's boon and quirk, multiplied. */
    static final double HALF_MASK = 0.5, BORROWED_FACE = 1.0;
    /** Oddities: everything dealt, per title held, up to the cap. */
    static final double ODDITIES = 0.02, ODDITIES_MAX = 0.10;
    /** Faceless Strike: a blow on a creature not after you. */
    static final double FACELESS = 1.20;
    /** Forgettable and Unnamed: how long out of sight before a creature loses you (ticks); Forgettable only past this far. */
    static final int FORGET_TICKS = 200, UNNAMED_TICKS = 100;
    static final double FORGET_PAST = 16, FORGET_RANGE = 32;
    /** Slip Away: below this share of health, creatures this close lose you, once every so often (ticks). */
    static final double SLIP_AT = 1 / 3.0, SLIP_RANGE = 8;
    static final int SLIP_EVERY = 600;
    /** How long after a relic hit a kill is still the walker's (ticks). */
    static final int CREDIT = 10;

    private static final class Live {
        /** Creatures after the walker: when each last saw them. */
        final Map<Integer, Long> seen = new HashMap<>();
        long lastSlip = Long.MIN_VALUE / 2;
    }

    private static final AscendKit.States<Live> LIVE = new AscendKit.States<>(Live::new);

    private static boolean has(ServerPlayer p, String id) {
        return AscendKit.has(p, Path.HOLLOW, id);
    }

    /** What the quirks of the titles held are multiplied by. */
    public static double quirks(ServerPlayer p) {
        if (has(p, "every_quirk_twice")) return TWICE;
        return has(p, "odd_habits") ? ODD_HABITS : 1;
    }

    /** The face title's numbers (0: no face worn). */
    public static double face(ServerPlayer p) {
        if (has(p, "borrowed_face")) return BORROWED_FACE;
        return has(p, "half_mask") ? HALF_MASK : 0;
    }

    /** A research deed of note: a Finding or better, a title earned or grown, count for the trials. */
    static void found(ServerPlayer p, boolean finding, boolean earned, boolean grown) {
        if (!AscendKit.walks(p, Path.HOLLOW)) return;
        if (finding) AscendService.advance(p, "hollow_findings", 1);
        if (earned) AscendService.advance(p, "hollow_title", 1);
        if (grown) AscendService.advance(p, "hollow_grown", 1);
    }

    private static void smoke(LivingEntity at) {
        if (at.level() instanceof ServerLevel level)
            level.sendParticles(ParticleTypes.LARGE_SMOKE, at.getX(), at.getY() + 1, at.getZ(), 16, 0.4, 0.6, 0.4, 0.01);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;
        if (victim instanceof ServerPlayer p && has(p, "slip_away") && p.getHealth() - event.getAmount() < p.getMaxHealth() * SLIP_AT) {
            Live l = LIVE.of(p);
            long now = p.level().getGameTime();
            if (now - l.lastSlip >= SLIP_EVERY) {
                l.lastSlip = now;
                for (Mob m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(SLIP_RANGE)))
                    if (m.getTarget() == p && !AscendKit.boss(m)) m.setTarget(null);
                smoke(p);
                p.level().playSound(null, p.blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.6f, 0.6f);
            }
        }
        if (!(event.getSource().getEntity() instanceof ServerPlayer p) || p == victim || !AscendKit.walks(p, Path.HOLLOW)) return;
        float f = 1;
        if (has(p, "oddities")) f *= (float) (1 + Math.min(ODDITIES_MAX, ODDITIES * Research.held(p).size()));
        if (victim instanceof Mob m && m.getTarget() != p && has(p, "faceless_strike")) f *= (float) FACELESS;
        if (f != 1) event.setAmount(event.getAmount() * f);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof Mob dead)) return;
        ServerPlayer k = event.getSource().getEntity() instanceof ServerPlayer sp ? sp : AscendKit.who(dead, AscendKit.credit(dead, CREDIT));
        if (k != null && AscendKit.walks(k, Path.HOLLOW) && dead.getTarget() != k) AscendService.advance(k, "hollow_unseen", 1);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 10 != 3) return;
        if (!AscendKit.walks(p, Path.HOLLOW)) return;
        boolean unnamed = has(p, "unnamed");
        if (!unnamed && !has(p, "forgettable")) return;
        Live l = LIVE.of(p);
        long now = p.level().getGameTime();
        int after = unnamed ? UNNAMED_TICKS : FORGET_TICKS;
        double past = unnamed ? 0 : FORGET_PAST;
        Map<Integer, Long> keep = new HashMap<>();
        for (Mob m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(FORGET_RANGE))) {
            if (m.getTarget() != p || AscendKit.boss(m)) continue;
            long seen = m.getSensing().hasLineOfSight(p) ? now : l.seen.getOrDefault(m.getId(), now);
            if (now - seen >= after && m.distanceTo(p) >= past) {
                m.setTarget(null);
                m.getNavigation().stop();
                continue;
            }
            keep.put(m.getId(), seen);
        }
        l.seen.clear();
        l.seen.putAll(keep);
    }
}
