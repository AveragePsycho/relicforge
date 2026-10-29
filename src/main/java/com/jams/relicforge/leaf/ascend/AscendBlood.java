package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.leaf.PathRules;
import com.jams.relicforge.effect.Wounds;
import com.jams.relicforge.leaf.NewLeaf;
import com.jams.relicforge.party.Crews;
import com.jams.relicforge.support.Allies;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Bloodcaster's Ascendancy at work (New Leaf depth pass, step 5). Roots: Vein Tap, Thin Blood, Sanguine Crown.
 * Haemomancer lays Bleeding (the lacerate wound) and feeds on it; Sanguine Ward closes the Bloodcaster's own wounds;
 * Tithe pays for the crew in health. Its trials: a cast near death lived through, a boss beaten dry, two hundred casts
 * paid in blood, and a Department Head fight carried by healing. Every rule shows itself (dark blood, a heartbeat);
 * none says a word.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AscendBlood {
    private AscendBlood() {}

    /** Vein Tap: the share of damage dealt that heals. */
    static final double VEIN_TAP = 0.02;
    /** Thin Blood: casts cost this much; heals land this many times (in place of the Path's two). */
    static final double THIN_COST = 0.85, THIN_HEAL = 1.5;
    /** Open Wound: the Bleeding a relic hit lays (still, moving shares a second; seconds). */
    static final EffectSpec OPEN_WOUND = EffectSpec.of("lacerate", "still", 0.03, "moving", 0.09, "seconds", 4);
    /** Clotted Spear: relic hits on a Bleeding foe. */
    static final double CLOTTED_SPEAR = 1.15;
    /** Arterial: how far a crit spreads Bleeding. */
    static final double ARTERIAL_RANGE = 4;
    /** Scab: the share of a hit that comes back, over this many half-seconds. */
    static final double SCAB = 0.05;
    static final int SCAB_STEPS = 8;
    /** Second Pulse: how near, the hearts given, how often for each crewmate (ticks). */
    static final double PULSE_RANGE = 8;
    static final float PULSE_ABSORB = 6;
    static final int PULSE_EVERY = 600;
    /** Clot: how often (ticks). */
    static final int CLOT_EVERY = 1200;
    /** Blood Price: heals on a crewmate land this many times; the healer pays this share of what landed. */
    static final double PRICE_HEAL = 2, PRICE_PAID = 0.25;
    /** Shared Vein: how near; the share of each crewmate's max health given a second; never below this share of your own. */
    static final double VEIN_RANGE = 8, VEIN_SHARE = 0.01, VEIN_FLOOR = 0.5;
    /** Haemal Sight: how far. */
    static final double SIGHT_RANGE = 32;
    /** Tithe Collector and Red Tithe: how near a crewmate's kill or hurt counts; the share of max health a kill gives. */
    static final double TITHE_RANGE = 16, COLLECT = 0.03;
    /** Red Tithe: the share of a crewmate's hurt banked (health), and the most banked. */
    static final double RED_TITHE = 0.5, RED_TITHE_MAX = 10;

    /** Trials: under this share of max health, lived this long; a dose this recent spoils a boss; a fight's length. */
    static final double LOW = 0.2;
    static final int LIVE_TICKS = 600, DRY_TICKS = 3600, FIGHT_TICKS = 6000;
    static final double FIGHT_RANGE = 48, KEEPER_HEAL = 20;

    private static final class Live {
        double lastCost, bank;
        boolean clotFree;
        long lastClot = Long.MIN_VALUE / 2, lowCast = Long.MIN_VALUE, lastDose = Long.MIN_VALUE / 2, crewDied = Long.MIN_VALUE / 2;
        final List<double[]> scabs = new ArrayList<>();
        /** Heals given to crewmates: {game time, health}. */
        final ArrayDeque<double[]> lent = new ArrayDeque<>();
    }

    private static final Map<UUID, Live> LIVE = new HashMap<>();
    private static final Map<UUID, Long> PULSED = new HashMap<>();

    private static Live live(Player p) {
        return LIVE.computeIfAbsent(p.getUUID(), u -> new Live());
    }

    private static boolean blood(Player p) {
        return p instanceof ServerPlayer sp && NewLeaf.walks(sp, Path.BLOODCASTER);
    }

    private static boolean has(Player p, String id) {
        return blood(p) && AscendService.has(p, id);
    }

    // ---- what the Path's own code asks ---------------------------------------------------------------------------------

    /**
     * A Bloodcaster's cast is about to take {@code cost} health: Thin Blood, a free cast after a Clot, and the Red Tithe
     * bank take their share off it. Counts toward the cast trials.
     */
    public static float paid(ServerPlayer p, float cost) {
        if (cost <= 0) return cost;
        Live l = live(p);
        double c = cost;
        if (AscendService.has(p, "thin_blood")) c *= THIN_COST;
        if (l.clotFree) {
            l.clotFree = false;
            c = 0;
        }
        if (l.bank > 0 && c > 0 && AscendService.has(p, "red_tithe")) {
            double use = Math.min(l.bank, c);
            l.bank -= use;
            c -= use;
            dust(p, p, 8, 0.55f);
        }
        l.lastCost = c;
        AscendService.advance(p, "blood_casts", 1);
        if (p.getHealth() - c < p.getMaxHealth() * LOW && l.lowCast == Long.MIN_VALUE) l.lowCast = p.level().getGameTime();
        return (float) c;
    }

    /** What a Bloodcaster's heals are multiplied by (Thin Blood takes the doubling down). */
    public static double healFactor(ServerPlayer p) {
        return AscendService.has(p, "thin_blood") ? THIN_HEAL : PathRules.BLOOD_HEAL;
    }

    /** A dose drunk (the dry-boss trial). */
    public static void drank(ServerPlayer p) {
        live(p).lastDose = p.level().getGameTime();
    }

    /**
     * A relic's heal of {@code amount} landing on {@code r} from {@code caster}: Blood Price doubles it on a crewmate
     * and the caster pays a share of it in health. Every heal on another player counts toward the keeper's trial.
     */
    public static double lend(LivingEntity caster, LivingEntity r, double amount) {
        if (!(caster instanceof ServerPlayer p) || !(r instanceof Player) || r == caster || amount <= 0 || !blood(p)) return amount;
        double out = amount;
        if (AscendService.has(p, "blood_price")) {
            out = amount * PRICE_HEAL;
            p.setHealth((float) Math.max(1, p.getHealth() - out * PRICE_PAID));
            dust(p, r, 5, 0.8f);
        }
        Live l = live(p);
        l.lent.addLast(new double[] {p.level().getGameTime(), Math.min(out, r.getMaxHealth() - r.getHealth())});
        while (l.lent.size() > 256) l.lent.pollFirst();
        return out;
    }

    /** A Bloodcaster's relic hit: Open Wound, and Clotted Spear on what already bleeds. */
    public static double relicHit(ServerPlayer p, CastContext ctx, LivingEntity target) {
        if (!blood(p) || target == p) return 1;
        double f = 1;
        if (AscendService.has(p, "clotted_spear") && Wounds.bleeding(target)) f *= CLOTTED_SPEAR;
        if (AscendService.has(p, "open_wound") && Allies.foe(p, target)) Wounds.lacerate(ctx, target, OPEN_WOUND);
        return f;
    }

    /** A Bloodcaster's relic crit: Arterial spreads the Bleeding, then Exsanguinate tears it out. */
    public static void crit(ServerPlayer p, CastContext ctx, LivingEntity target) {
        if (!blood(p) || target == p || !Wounds.bleeding(target)) return;
        if (AscendService.has(p, "arterial")) {
            for (LivingEntity o : target.level().getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(ARTERIAL_RANGE))) {
                if (o == target || o == p || !o.isAlive() || o.distanceTo(target) > ARTERIAL_RANGE || !Allies.foe(p, o)) continue;
                Wounds.lacerate(ctx, o, OPEN_WOUND);
                dust(p, o, 4, 0.9f);
            }
        }
        if (AscendService.has(p, "exsanguinate") && Wounds.tearBleeds(target, p) > 0) {
            dust(p, target, 14, 1.2f);
            target.level().playSound(null, target.blockPosition(), SoundEvents.HONEY_BLOCK_BREAK, SoundSource.PLAYERS, 0.8f, 0.6f);
        }
    }

    // ---- events ------------------------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void damaged(LivingDamageEvent event) {
        if (event.isCanceled() || event.getAmount() <= 0) return;
        LivingEntity victim = event.getEntity();
        float amount = event.getAmount();
        // Vein Tap: blows dealt heal the dealer.
        if (event.getSource().getEntity() instanceof ServerPlayer p && p != victim && has(p, "vein_tap"))
            p.heal((float) (amount * VEIN_TAP));
        if (!(victim instanceof ServerPlayer v)) return;
        // Scab: a little of the hit comes back over four seconds.
        if (has(v, "scab")) live(v).scabs.add(new double[] {amount * SCAB / SCAB_STEPS, SCAB_STEPS});
        long now = v.level().getGameTime();
        float third = v.getMaxHealth() / 3f;
        boolean dropping = v.getHealth() >= third && v.getHealth() - amount < third && v.getHealth() - amount > 0;
        for (ServerPlayer o : Crews.near(v, v.position(), TITHE_RANGE)) {
            if (o == v || !blood(o)) continue;
            // Red Tithe: a crewmate's hurt is banked against the next cast.
            if (AscendService.has(o, "red_tithe")) {
                Live l = live(o);
                l.bank = Math.min(RED_TITHE_MAX, l.bank + amount * RED_TITHE);
            }
            // Second Pulse: a crewmate falling past a third gets a ward of blood.
            if (dropping && o.distanceTo(v) <= PULSE_RANGE && AscendService.has(o, "second_pulse")
                    && now - PULSED.getOrDefault(v.getUUID(), Long.MIN_VALUE / 2) >= PULSE_EVERY) {
                PULSED.put(v.getUUID(), now);
                v.setAbsorptionAmount(Math.max(v.getAbsorptionAmount(), PULSE_ABSORB));
                dust(o, v, 12, 1f);
                v.level().playSound(null, v.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 0.8f, 1.2f);
            }
        }
    }

    /** Clot: once a minute, a blow that would kill leaves a Bloodcaster at 1 health, and their next cast is free. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void dying(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p) || !has(p, "clot")) return;
        Live l = live(p);
        long now = p.level().getGameTime();
        if (now - l.lastClot < CLOT_EVERY) return;
        l.lastClot = now;
        l.clotFree = true;
        event.setCanceled(true);
        p.setHealth(1);
        dust(p, p, 20, 1.3f);
        p.level().playSound(null, p.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.2f, 0.7f);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.isCanceled()) return;
        LivingEntity dead = event.getEntity();
        if (!(dead.level() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        if (dead instanceof ServerPlayer p) {
            LIVE.computeIfPresent(p.getUUID(), (u, l) -> {
                l.lowCast = Long.MIN_VALUE; // a cast near death only counts when lived through
                l.scabs.clear();
                return l;
            });
            // The keeper's trial is spoiled by a crewmate dying in the fight.
            for (ServerPlayer o : Crews.near(p, p.position(), FIGHT_RANGE)) if (o != p && blood(o)) live(o).crewDied = now;
            return;
        }
        // Red Tide: a Bleeding foe dying gives back the last cast's health to whoever bled it.
        for (UUID u : Wounds.bleeders(dead)) {
            if (!(level.getEntity(u) instanceof ServerPlayer p) || !has(p, "red_tide")) continue;
            Live l = live(p);
            if (l.lastCost <= 0) continue;
            p.setHealth((float) Math.min(p.getMaxHealth(), p.getHealth() + l.lastCost));
            l.lastCost = 0;
            dust(p, dead, 10, 1f);
            dust(p, p, 8, 0.8f);
        }
        if (event.getSource().getEntity() instanceof ServerPlayer killer) {
            // Tithe Collector: a crewmate's kill feeds you.
            for (ServerPlayer o : Crews.near(killer, killer.position(), TITHE_RANGE))
                if (o != killer && has(o, "tithe_collector")) {
                    o.heal((float) (o.getMaxHealth() * COLLECT));
                    dust(o, o, 4, 0.7f);
                }
        }
        if (EffectPrimitives.boss(dead)) {
            boolean head = dead instanceof com.jams.relicforge.entity.DepartmentHead;
            for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, dead.getBoundingBox().inflate(FIGHT_RANGE))) {
                if (!blood(p) || !p.isAlive()) continue;
                Live l = live(p);
                if (now - l.lastDose > DRY_TICKS) AscendService.advance(p, "blood_dry_boss", 1);
                if (head && now - l.crewDied > FIGHT_TICKS && lent(l, now) >= KEEPER_HEAL) AscendService.advance(p, "blood_keeper", 1);
            }
        }
    }

    private static double lent(Live l, long now) {
        double sum = 0;
        for (double[] d : l.lent) if (now - d[0] <= FIGHT_TICKS) sum += d[1];
        return sum;
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || !p.isAlive()) return;
        Live l = LIVE.get(p.getUUID());
        long now = p.level().getGameTime();
        if (l != null) {
            if (l.lowCast != Long.MIN_VALUE && now - l.lowCast >= LIVE_TICKS) {
                l.lowCast = Long.MIN_VALUE;
                AscendService.advance(p, "blood_low_cast", 1);
            }
            if (!l.scabs.isEmpty() && p.tickCount % 10 == 0) {
                double heal = 0;
                for (double[] s : l.scabs) {
                    heal += s[0];
                    s[1]--;
                }
                l.scabs.removeIf(s -> s[1] <= 0);
                p.heal((float) heal);
            }
        }
        if (p.tickCount % 20 != 0 || !blood(p)) return;
        // Shared Vein: crewmates close by draw on your health.
        if (AscendService.has(p, "shared_vein") && p.getHealth() > p.getMaxHealth() * VEIN_FLOOR) {
            for (ServerPlayer o : Crews.near(p, p.position(), VEIN_RANGE)) {
                if (o == p || o.getHealth() >= o.getMaxHealth() || p.getHealth() <= p.getMaxHealth() * VEIN_FLOOR) continue;
                float give = (float) (o.getMaxHealth() * VEIN_SHARE);
                o.heal(give);
                p.setHealth(Math.max(p.getMaxHealth() * (float) VEIN_FLOOR, p.getHealth() - give));
                dust(p, o, 2, 0.6f);
            }
        }
        // Haemal Sight: what bleeds near you glows through walls.
        if (AscendService.has(p, "haemal_sight")) {
            for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(SIGHT_RANGE))) {
                if (e != p && e.isAlive() && Wounds.bleeding(e)) e.addEffect(new MobEffectInstance(MobEffects.GLOWING, 30, 0, false, false));
            }
        }
    }

    @SubscribeEvent
    public static void left(PlayerEvent.PlayerLoggedOutEvent event) {
        LIVE.remove(event.getEntity().getUUID());
        PULSED.remove(event.getEntity().getUUID());
    }

    /** The tell: dark blood off {@code at} (seen by everyone near). */
    private static void dust(ServerPlayer p, LivingEntity at, int count, float size) {
        if (!(p.level() instanceof ServerLevel level)) return;
        level.sendParticles(new DustParticleOptions(new Vector3f(0.45f, 0.03f, 0.06f), size), at.getX(), at.getY() + at.getBbHeight() * 0.6,
                at.getZ(), count, at.getBbWidth() * 0.4, at.getBbHeight() * 0.3, at.getBbWidth() * 0.4, 0);
    }
}
