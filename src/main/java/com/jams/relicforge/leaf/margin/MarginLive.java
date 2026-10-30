package com.jams.relicforge.leaf.margin;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.leaf.margin.MarginContent;
import com.jams.relicforge.core.leaf.margin.MarginContent.Cond;
import com.jams.relicforge.core.leaf.margin.MarginContent.Proc;
import com.jams.relicforge.core.leaf.margin.Margins;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.stats.PlayerStats;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * The Margin's Glosses at work (New Leaf depth pass, step 3). Every few ticks it watches the conditions a reader's lit
 * Glosses wait on (sprinting, in the air, just after a kill...) and the crew Glosses of crewmates within
 * {@link MarginContent#CREW_RANGE} blocks; when what holds changes, their stats are rebuilt
 * ({@link com.jams.relicforge.stats.StatService} adds {@link #now} to the Margin's modifiers). Procs go off on kills,
 * crits, heavy hits and healing past full, each with the same small tell: a fleck of ink off the reader. Nothing is
 * said in chat.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class MarginLive {
    private MarginLive() {}

    /** How often the conditions are looked at. */
    static final int EVERY = 4;
    /** How often the Margin's advancements are looked at (ticks; a multiple of {@link #EVERY}). */
    static final int DEEDS_EVERY = 100;
    /** How long "just after" lasts: a kill or a cast, and a hit taken. */
    static final int RECENT = 100, RECENT_HIT = 80;
    /** A heavy hit: this share of max health in one blow. */
    static final double HEAVY = 0.25;
    /** Ward Glosses go off once in this long. */
    static final int WARD_EVERY = 400;
    /** Crit refunds go off at most once in this long. */
    static final int REFUND_EVERY = 10;

    private static final class Live {
        long lastKill = Long.MIN_VALUE / 2, lastCast = Long.MIN_VALUE / 2, stillSince, lastWard = Long.MIN_VALUE / 2,
                lastRefund = Long.MIN_VALUE / 2, blightAt = Long.MIN_VALUE / 2;
        Vec3 lastPos;
        boolean blight;
        Set<Cond> holding = EnumSet.noneOf(Cond.class);
        Set<String> crew = new TreeSet<>();
        long lastSpark = Long.MIN_VALUE / 2, lastCrit = Long.MIN_VALUE / 2;
        boolean sparking, sustaining;
        final Map<String, Integer> casts = new HashMap<>();
        final java.util.ArrayDeque<Object[]> recent = new java.util.ArrayDeque<>();
        final java.util.ArrayDeque<double[]> spent = new java.util.ArrayDeque<>();
        String last;
        final Set<String> awarded = new java.util.HashSet<>();
    }

    private static final Map<UUID, Live> LIVE = new HashMap<>();

    private static Live live(ServerPlayer p) {
        return LIVE.computeIfAbsent(p.getUUID(), u -> new Live());
    }

    /** The lit Glosses that hold only sometimes, go to the crew, or have a proc. */
    private static List<MarginContent.Gloss> lit(PlayerStats st) {
        if (MarginService.pages(st) <= 0) return List.of();
        List<MarginContent.Gloss> ascend = com.jams.relicforge.leaf.ascend.AscendService.conditional(st);
        List<MarginContent.Gloss> margin = Margins.conditional(MarginService.web(), MarginService.book(st), MarginService.lit(st));
        if (ascend.isEmpty()) return margin;
        List<MarginContent.Gloss> out = new java.util.ArrayList<>(margin);
        out.addAll(ascend); // the Ascendancy's taken nodes that hold only sometimes (step 5)
        return out;
    }

    /**
     * Each tick, before the stats: every {@link #EVERY} ticks the conditions and the crew round the reader are looked
     * at, and their stats marked to be rebuilt when anything changed.
     */
    public static void tick(ServerPlayer p, PlayerStats st) {
        if (p.tickCount % EVERY != 0) return;
        List<MarginContent.Gloss> glosses = lit(st);
        Set<String> crew = new TreeSet<>(Margins.crewGlosses(MarginService.web(), MarginService.book(st), MarginService.lit(st)));
        // Crewmates near give theirs (one of each, however many hold it).
        for (ServerPlayer o : com.jams.relicforge.party.Crews.near(p, p.position(), MarginContent.CREW_RANGE)) {
            if (o == p) continue;
            SpatialCore.get(o).ifPresent(core -> crew.addAll(Margins.crewGlosses(MarginService.web(), MarginService.book(core.stats()), MarginService.lit(core.stats()))));
        }
        Live l = live(p);
        // The Margin's advancements (step 7), looked at now and then; each awarded once a session at most.
        if (p.tickCount % DEEDS_EVERY == 0 && MarginService.pages(st) > 0) {
            Set<String> deeds = new TreeSet<>(Margins.deeds(MarginService.web(), MarginService.book(st), MarginService.lit(st)));
            if (!com.jams.relicforge.leaf.ascend.AscendService.book(st).taken().isEmpty()) deeds.add("relics/illumination");
            for (String d : deeds) if (l.awarded.add(d)) com.jams.relicforge.advancement.CodeAdvancements.award(p, d);
        }
        // A lit Forbidden Margin Inkstone lends its Crown.
        com.jams.relicforge.leaf.ascend.AscendService.forbidden(p, MarginService.pages(st) <= 0 ? ""
                : Margins.forbidden(MarginService.web(), MarginService.book(st), MarginService.lit(st)));
        // The Rubrics and Seals lit: onto the core (cast profiles, dark seats) and to the client (sprinting).
        Set<String> keys = MarginService.pages(st) <= 0 ? Set.of() : Margins.keystonesLit(MarginService.web(), MarginService.lit(st));
        SpatialCore.get(p).ifPresent(core -> {
            if (core.marginKeys().equals(keys)) return;
            core.marginKeys(keys);
            st.markDirty();
            com.jams.relicforge.network.ModNetwork.CHANNEL.send(net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> p),
                    new com.jams.relicforge.network.MarginKeysPacket(List.copyOf(keys)));
        });
        Set<Cond> holding = holding(p, st, l, Margins.watched(glosses));
        boolean sparking = keys.contains("spent_spark") && p.level().getGameTime() - l.lastSpark <= com.jams.relicforge.core.leaf.margin.MarginRules.SPARK_TICKS;
        if (sparking != l.sparking) {
            l.sparking = sparking;
            st.markDirty();
        }
        // Reserve Blood's toughness follows whether a toggle or channel is up.
        boolean sustaining = keys.contains("reserve_blood") && SpatialCore.get(p).map(MarginKeys::sustaining).orElse(false);
        if (sustaining != l.sustaining) {
            l.sustaining = sustaining;
            st.markDirty();
        }
        if (!holding.equals(l.holding) || !crew.equals(l.crew)) {
            l.holding = holding;
            l.crew = crew;
            st.markDirty();
        }
    }

    /** What the sometimes-Glosses and the crew's Glosses give now (added to the Margin's steady stats). */
    public static Map<String, Double> now(ServerPlayer p, PlayerStats st) {
        Live l = LIVE.get(p.getUUID());
        if (l == null) return Map.of();
        Map<String, Double> out = new HashMap<>(Margins.whenStats(lit(st), l.holding, l.crew));
        // Spent Spark: element power for a while after a crit.
        if (l.sparking) out.merge(com.jams.relicforge.core.stats.Stats.ELEMENT_POWER, com.jams.relicforge.core.leaf.margin.MarginRules.SPARK_POWER, Double::sum);
        return out;
    }

    private static Set<Cond> holding(ServerPlayer p, PlayerStats st, Live l, Set<Cond> watched) {
        Set<Cond> out = EnumSet.noneOf(Cond.class);
        long now = p.level().getGameTime();
        Vec3 pos = p.position();
        if (l.lastPos == null || l.lastPos.distanceToSqr(pos) > 0.0025) l.stillSince = now;
        l.lastPos = pos;
        if (watched.isEmpty()) return out;
        boolean nearCrew = watched.contains(Cond.NEAR_CREW) || watched.contains(Cond.ALONE)
                ? com.jams.relicforge.party.Crews.near(p, pos, MarginContent.CREW_RANGE).size() > 1 : false;
        for (Cond c : watched) {
            boolean holds = switch (c) {
                case ALWAYS -> true;
                case LOW_HEALTH -> p.getHealth() < p.getMaxHealth() * 0.5f;
                case FULL_HEALTH -> p.getHealth() >= p.getMaxHealth() - 0.01f;
                case HIGH_HEALTH -> p.getHealth() >= p.getMaxHealth() * 0.9f;
                case WARDED -> p.getAbsorptionAmount() > 0;
                case WARD_BROKEN -> p.getAbsorptionAmount() <= 0;
                case IN_RAIN -> com.jams.relicforge.leaf.ascend.AscendHooks.rainy(p);
                case DEEP_WATER -> com.jams.relicforge.leaf.ascend.AscendHooks.deep(p);
                case DOSED -> com.jams.relicforge.leaf.LeafPaths.empowered(p);
                case STILL -> now - l.stillSince >= 20;
                case SPRINTING -> p.isSprinting();
                case AIRBORNE -> !p.onGround() && !p.isInWater() && !p.isPassenger() && !p.onClimbable();
                case IN_WATER -> p.isInWater();
                case NEAR_CREW -> nearCrew;
                case ALONE -> !nearCrew;
                case NIGHT -> p.level().isNight();
                case IN_BACKROOMS -> com.jams.relicforge.backrooms.Backrooms.inside(p.level());
                case IN_BLIGHT -> blight(p, l, now);
                case RECENT_KILL -> now - l.lastKill <= RECENT;
                case RECENT_HIT_TAKEN -> now - st.lastHurt() <= RECENT_HIT;
                case RECENT_CAST -> now - l.lastCast <= RECENT;
                case SHIELD -> p.isBlocking();
                case OUT_OF_COMBAT -> st.outOfCombat(now);
            };
            if (holds) out.add(c);
        }
        return out;
    }

    /** On Blight ground: within a Hive's strain, or inside the Annex (looked at once a second). */
    private static boolean blight(ServerPlayer p, Live l, long now) {
        if (now - l.blightAt < 20) return l.blight;
        l.blightAt = now;
        boolean annex = p.level().dimension().location().getPath().contains("annex");
        l.blight = annex || (p.level() instanceof ServerLevel level && com.jams.relicforge.blight.PlaceStrain.at(level, p.getX(), p.getZ()) > 0);
        return l.blight;
    }

    // ---- what the Glosses hear --------------------------------------------------------------------------------------

    /** Whether {@code p} landed a crit this tick (Quick Mend). */
    public static boolean critNow(ServerPlayer p) {
        Live l = LIVE.get(p.getUUID());
        return l != null && l.lastCrit == p.level().getGameTime();
    }

    /** A relic went off (cast side effects, first press). */
    public static void cast(ServerPlayer p) {
        live(p).lastCast = p.level().getGameTime();
    }

    /** As above, with what was cast: its element (Many Ribbons, Single Tongue) and Mana paid (Spent Will). */
    public static void cast(ServerPlayer p, com.jams.relicforge.core.relic.RelicGenome g, com.jams.relicforge.core.cast.CastProfile profile) {
        cast(p);
        if (g == null) return;
        Live l = live(p);
        long now = p.level().getGameTime();
        String element = g.elements().isEmpty() ? "" : g.elements().get(0);
        if (!element.isEmpty()) {
            l.casts.merge(element, 1, Integer::sum);
            l.recent.addLast(new Object[] {now, element});
            l.last = element;
        }
        if (profile != null && profile.resource() == ResourceKind.MANA && profile.cost() > 0) l.spent.addLast(new double[] {now, profile.cost()});
        if (profile != null && profile.resource() == ResourceKind.MANA) MarginKeys.fall(p);
        trim(l, now);
        SpatialCore.get(p).ifPresent(core -> core.marginElements(l.last, most(l)));
    }

    private static void trim(Live l, long now) {
        while (!l.recent.isEmpty() && now - (long) l.recent.peekFirst()[0] > com.jams.relicforge.core.leaf.margin.MarginRules.RIBBON_TICKS) l.recent.pollFirst();
        while (!l.spent.isEmpty() && now - (long) l.spent.peekFirst()[0] > com.jams.relicforge.core.leaf.margin.MarginRules.WILL_TICKS) l.spent.pollFirst();
    }

    /** The element {@code p} has cast most (null before any). */
    public static String most(ServerPlayer p) {
        Live l = LIVE.get(p.getUUID());
        return l == null ? null : most(l);
    }

    private static String most(Live l) {
        String best = null;
        int n = 0;
        for (Map.Entry<String, Integer> e : l.casts.entrySet()) if (e.getValue() > n) {
            best = e.getKey();
            n = e.getValue();
        }
        return best;
    }

    /** How many different elements {@code p} cast in the last ten seconds (Many Ribbons). */
    public static int ribbons(ServerPlayer p) {
        Live l = LIVE.get(p.getUUID());
        if (l == null) return 0;
        trim(l, p.level().getGameTime());
        Set<String> seen = new java.util.HashSet<>();
        for (Object[] r : l.recent) seen.add((String) r[1]);
        return seen.size();
    }

    /** Mana {@code p} spent on casts in the last four seconds (Spent Will). */
    public static double spent(ServerPlayer p) {
        Live l = LIVE.get(p.getUUID());
        if (l == null) return 0;
        trim(l, p.level().getGameTime());
        double sum = 0;
        for (double[] d : l.spent) sum += d[1];
        return sum;
    }

    /** A crit landed (melee or relic): crit refunds take a share off every cooldown. */
    public static void crit(ServerPlayer p) {
        live(p).lastCrit = p.level().getGameTime();
        SpatialCore.get(p).ifPresent(core -> {
            // Spent Spark: the crit charges the next 8 s (tell: a crackle of sparks off the hands).
            if (core.marginKeys().contains("spent_spark")) {
                Live sl = live(p);
                if (!sl.sparking && p.level() instanceof ServerLevel level)
                    level.sendParticles(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK, p.getX(), p.getY() + 1.1, p.getZ(), 8, 0.3, 0.3, 0.3, 0.05);
                sl.lastSpark = p.level().getGameTime();
                if (!sl.sparking) {
                    sl.sparking = true;
                    core.stats().markDirty();
                }
            }
            double share = Margins.proc(lit(core.stats()), Proc.CRIT_REFUND);
            if (share <= 0) return;
            Live l = live(p);
            long now = p.level().getGameTime();
            if (now - l.lastRefund < REFUND_EVERY) return;
            l.lastRefund = now;
            boolean any = false;
            for (int i = 0; i < SpatialCore.SEATS; i++) {
                int cd = core.cooldown(i);
                if (cd <= 0) continue;
                core.setCooldown(i, (int) Math.floor(cd * (1 - share)));
                any = true;
            }
            if (any) {
                core.markStateDirty();
                fleck(p);
            }
        });
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void killed(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getSource().getEntity() instanceof ServerPlayer p) || event.getEntity() == p) return;
        live(p).lastKill = p.level().getGameTime();
        SpatialCore.get(p).ifPresent(core -> {
            List<MarginContent.Gloss> glosses = lit(core.stats());
            if (glosses.isEmpty()) return;
            boolean any = false;
            double heal = Margins.proc(glosses, Proc.KILL_HEAL);
            if (heal > 0 && p.getHealth() < p.getMaxHealth()) {
                p.heal((float) (p.getMaxHealth() * heal));
                any = true;
            }
            any |= refill(p, core, ResourceKind.MANA, Margins.proc(glosses, Proc.KILL_MANA));
            any |= refill(p, core, ResourceKind.STAMINA, Margins.proc(glosses, Proc.KILL_STAMINA));
            if (any) fleck(p);
        });
    }

    private static boolean refill(ServerPlayer p, SpatialCore core, ResourceKind kind, double share) {
        if (share <= 0) return false;
        double max = SpatialCore.max(p, kind);
        var pool = core.pool(kind);
        if (pool.current() >= max) return false;
        pool.set(Math.min(max, pool.current() + max * share), max);
        core.markStateDirty();
        return true;
    }

    /** A heavy hit (a quarter of max health or more, after armour): the push and the ward. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void hurt(LivingDamageEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p) || event.getAmount() < p.getMaxHealth() * HEAVY) return;
        SpatialCore.get(p).ifPresent(core -> {
            List<MarginContent.Gloss> glosses = lit(core.stats());
            if (glosses.isEmpty()) return;
            boolean any = false;
            double push = Margins.proc(glosses, Proc.HURT_PUSH);
            if (push > 0) {
                for (Mob m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(push))) {
                    if (m.distanceTo(p) > push || !com.jams.relicforge.support.Allies.foe(p, m)) continue;
                    m.knockback(1.2, p.getX() - m.getX(), p.getZ() - m.getZ());
                    m.hurtMarked = true;
                    any = true;
                }
            }
            double ward = Margins.proc(glosses, Proc.HURT_WARD);
            Live l = live(p);
            long now = p.level().getGameTime();
            if (ward > 0 && now - l.lastWard >= WARD_EVERY) {
                l.lastWard = now;
                p.setAbsorptionAmount(Math.max(p.getAbsorptionAmount(), (float) ward * 2));
                any = true;
            }
            if (any) fleck(p);
        });
    }

    /** Healing past full: the overflow becomes absorption, up to the Gloss's hearts. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void healed(LivingHealEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p)) return;
        float over = p.getHealth() + event.getAmount() - p.getMaxHealth();
        if (over <= 0) return;
        SpatialCore.get(p).ifPresent(core -> {
            double cap = Margins.proc(lit(core.stats()), Proc.OVERHEAL_ABSORB) * 2;
            if (cap <= 0 || p.getAbsorptionAmount() >= cap) return;
            p.setAbsorptionAmount((float) Math.min(cap, p.getAbsorptionAmount() + over));
        });
    }

    @SubscribeEvent
    public static void left(PlayerEvent.PlayerLoggedOutEvent event) {
        LIVE.remove(event.getEntity().getUUID());
    }

    /** The tell: a few flecks of dark ink shaken off the reader (seen by everyone near). */
    static void fleck(ServerPlayer p) {
        if (!(p.level() instanceof ServerLevel level)) return;
        level.sendParticles(new DustParticleOptions(new Vector3f(0.12f, 0.09f, 0.07f), 0.9f), p.getX(), p.getY() + 1.1, p.getZ(), 6, 0.35, 0.45, 0.35, 0);
    }
}
