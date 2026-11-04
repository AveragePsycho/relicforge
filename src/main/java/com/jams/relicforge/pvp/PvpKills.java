package com.jams.relicforge.pvp;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.artifact.ArtifactLoadout;
import com.jams.relicforge.backrooms.BackroomsLevels;
import com.jams.relicforge.backrooms.FightHabits;
import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.core.emblem.Seats;
import com.jams.relicforge.core.pvp.PvpRules;
import com.jams.relicforge.core.pvp.Standing;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.research.Deed;
import com.jams.relicforge.core.research.Qualifier;
import com.jams.relicforge.core.research.Title;
import com.jams.relicforge.core.research.Verb;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.research.Research;
import com.jams.relicforge.research.ResearchEvents;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Backrooms PvP (pvp/backrooms-pvp-design.md sections 4-5, 8): a player killed in the Backrooms is a research deed for
 * whoever did it, worth what the {@link Standing} gap says (core.pvp.PvpRules), paid from the killer's own fund like any
 * deed (P5A). Each player's harm from players is logged while they live, so a kill knows who did the work, who helped
 * (a shared kill is split, and compared from the strongest helper's Standing), and how strong the victim stood when it
 * started (stripping mid-fight doesn't cheapen you).
 *
 * <p>Pays nothing (5.3): when the killer's side did under half the recent harm, the victim only just arrived, stood idle,
 * is under level 5, shared the killer's Crew lately, or the two have already traded kills today. Punching down (P7A)
 * earns Notice; being struck down files a Grievance (P8A). Blows are loud (P12A): both fighters warm, and idle
 * Facsimiles near the noise drift toward it. Server log lines start with {@code [pvp]}.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class PvpKills {
    private PvpKills() {}

    /** A fight's log ends when nobody has hurt the player for this long. */
    static final long FIGHT_ENDS = 600;
    /** Recent, for the health and outnumbered qualifiers (as research's own). */
    static final long RECENT = 200;
    /** How often a Noticed player's surroundings are leaned toward them, and the chance an idle Facsimile is. */
    static final int LEAN_EVERY = 40;
    static final double LEAN_CHANCE = 0.3;

    private record Hit(long at, UUID by, double amount) {}

    private static final class Log {
        final List<Hit> hits = new ArrayList<>();
        double standing = -1;
        long last;
    }

    private static final Map<UUID, Log> LOGS = new HashMap<>();
    /** When each player last moved under their own power or hurt a player (overworld game time). */
    private static final Map<UUID, Long> ACTIVE = new HashMap<>();
    private static final Map<UUID, double[]> WAS = new HashMap<>();
    /** Players killed by each player on this trip into the Backrooms. */
    private static final Map<UUID, Integer> TRIP = new HashMap<>();
    /** When a Facsimile drift was last stirred by each fighter. */
    private static final Map<UUID, Long> STIRRED = new HashMap<>();

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        LOGS.clear();
        ACTIVE.clear();
        WAS.clear();
        TRIP.clear();
        STIRRED.clear();
    }

    // --- Standing ------------------------------------------------------------------------------------------------

    /** {@code p}'s Standing now: level, the best relic in each core slot, worn artifact pieces, worn titles. */
    public static Standing standing(ServerPlayer p) {
        List<Rarity> relics = new ArrayList<>();
        List<ItemStack> trinkets = List.of();
        SpatialCore core = SpatialCore.get(p).orElse(null);
        if (core != null) {
            Rarity[] best = new Rarity[SpatialCore.SLOTS];
            for (int seat : core.seats()) {
                RelicGenome g = core.genome(seat);
                if (g == null) continue;
                int slot = Seats.slot(seat);
                if (best[slot] == null || g.rarity().compareTo(best[slot]) > 0) best[slot] = g.rarity();
            }
            for (Rarity r : best) if (r != null) relics.add(r);
            trinkets = core.trinkets();
        }
        List<Rarity> artifacts = new ArrayList<>();
        for (ArtifactLoadout.Piece piece : ArtifactLoadout.of(p, trinkets).pieces())
            if (!piece.where().startsWith("title")) artifacts.add(piece.profile().genome().rarity());
        List<Rarity> titles = new ArrayList<>();
        for (Title t : Research.wearing(p)) titles.add(t.rank());
        // Audit 2026-11-04 finding 6: New Leaf pages (the Margin and Illumination behind them) count toward Standing too.
        int pages = core == null ? 0 : core.stats().leaf().leaves();
        return Standing.of(Research.level(p) + com.jams.relicforge.stats.StatService.THREAT_PER_PAGE * pages, relics, artifacts, titles);
    }

    /** How {@code p} stands to whoever kills them: their Standing, higher while Noticed. */
    static double worth(ServerPlayer p, double standing, long now) {
        return standing + (PvpData.of(p.server).noticed(p.getUUID(), now) ? PvpRules.NOTICE_BOOST : 0);
    }

    // --- Crews ---------------------------------------------------------------------------------------------------

    /**
     * Whether the two shared a Crew lately ({@link PvpRules#CREW_RECENT}): a kill between them pays nothing. The party
     * system answers it (party.Crews: Crew-mates now, or parted within its RECENT_MATE_TICKS, which is this).
     */
    static boolean recentCrew(ServerPlayer a, ServerPlayer b) {
        return com.jams.relicforge.party.Crews.recentMates(a.server, a.getUUID(), b.getUUID());
    }

    // --- blows -----------------------------------------------------------------------------------------------------

    static long now(ServerPlayer p) {
        return p.server.overworld().getGameTime();
    }

    private static Log log(ServerPlayer p, long now) {
        Log l = LOGS.get(p.getUUID());
        if (l == null || now - l.last > FIGHT_ENDS) {
            l = new Log();
            LOGS.put(p.getUUID(), l);
        }
        return l;
    }

    /** The victim's Standing kept from the fight's first player blow (theirs or on them). */
    private static void startStanding(ServerPlayer p, Log l) {
        if (l.standing < 0) l.standing = standing(p).total();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamage(LivingDamageEvent event) {
        // Hurting anything is being active (not idle, for 5.3).
        if (event.getSource().getEntity() instanceof ServerPlayer hitter && PvpZones.inZone(hitter)) ACTIVE.put(hitter.getUUID(), now(hitter));
        if (!(event.getEntity() instanceof ServerPlayer victim) || event.getAmount() <= 0 || !PvpZones.inZone(victim)) return;
        long now = now(victim);
        ServerPlayer by = PvpZones.playerBehind(event.getSource().getEntity());
        Log l = log(victim, now);
        l.last = now;
        if (by != null && by != victim) {
            startStanding(victim, l);
            l.hits.add(new Hit(now, by.getUUID(), event.getAmount()));
            ACTIVE.put(by.getUUID(), now);
            // The attacker's own log starts too: their Standing counts from the first blow either way.
            Log mine = log(by, now);
            mine.last = now;
            startStanding(by, mine);
            loud(by, victim, now);
        } else {
            l.hits.add(new Hit(now, null, event.getAmount()));
        }
        l.hits.removeIf(h -> now - h.at > FIGHT_ENDS);
    }

    /** P12A: a blow between players warms both, and stirs idle Facsimiles near the noise toward it. */
    private static void loud(ServerPlayer by, ServerPlayer victim, long now) {
        FightHabits.pvpBlow(by);
        FightHabits.pvpBlow(victim);
        Long last = STIRRED.get(by.getUUID());
        if (last != null && now - last < 20) return;
        STIRRED.put(by.getUUID(), now);
        drift(victim.serverLevel(), victim, PvpRules.DRIFT_RADIUS, 1);
    }

    /** Idle Facsimiles within {@code radius} of {@code toward} walk to it, each at {@code chance}. */
    static void drift(ServerLevel level, Player toward, double radius, double chance) {
        for (Facsimile f : level.getEntitiesOfClass(Facsimile.class, toward.getBoundingBox().inflate(radius),
                f -> f.isAlive() && !f.isThrall() && f.getTarget() == null)) {
            if (chance < 1 && f.getRandom().nextDouble() >= chance) continue;
            f.getNavigation().moveTo(toward.getX(), toward.getY(), toward.getZ(), 1.0);
        }
    }

    // --- the kill ------------------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer victim)) return;
        long now = now(victim);
        PvpData data = PvpData.of(victim.server);
        Log log = LOGS.remove(victim.getUUID());
        TRIP.remove(victim.getUUID());
        boolean wasNoticed = data.noticed(victim.getUUID(), now);
        data.clearNotice(victim.getUUID()); // dying wipes Notice: you've been dealt with
        if (wasNoticed) PvpZones.dirty(victim.level());
        if (!PvpZones.inZone(victim) || log == null) return;

        // Who did the work: harm over the last few seconds, by player.
        Map<UUID, Double> by = new LinkedHashMap<>();
        double total = 0;
        // Crews: someone who bled out after going down is reckoned from when they went down.
        long reckon = com.jams.relicforge.party.CrewDowned.reckonFrom(victim, now);
        for (Hit h : log.hits) {
            if (reckon - h.at > PvpRules.CREDIT_TICKS) continue;
            total += h.amount;
            if (h.by != null) by.merge(h.by, h.amount, Double::sum);
        }
        ServerPlayer killer = PvpZones.playerBehind(event.getSource().getEntity());
        if (killer == null || killer == victim) {
            UUID top = null;
            double most = 0;
            for (Map.Entry<UUID, Double> e : by.entrySet()) if (e.getValue() > most) {
                most = e.getValue();
                top = e.getKey();
            }
            killer = top == null ? null : victim.server.getPlayerList().getPlayer(top);
        }
        if (killer == null || killer == victim) return;

        // The killer's side: the killer and whoever else did a real share.
        List<ServerPlayer> side = new ArrayList<>();
        side.add(killer);
        boolean killerCrew = com.jams.relicforge.party.Crews.of(killer) != null;
        double sideHarm = by.getOrDefault(killer.getUUID(), 0.0);
        for (Map.Entry<UUID, Double> e : by.entrySet()) {
            if (e.getKey().equals(killer.getUUID()) || total <= 0 || e.getValue() / total < PvpRules.HELPED) continue;
            ServerPlayer o = victim.server.getPlayerList().getPlayer(e.getKey());
            if (o == null || o == victim || !PvpZones.inZone(o)) continue;
            // Crews: a killer in a Crew fights as that Crew; a stranger who chipped in isn't on their side.
            if (killerCrew && !com.jams.relicforge.party.Crews.same(killer, o)) continue;
            side.add(o);
            sideHarm += e.getValue();
        }
        double share = total <= 0 ? 1 : sideHarm / total;
        double strongest = 0;
        for (ServerPlayer s : side) strongest = Math.max(strongest, Math.max(standing(s).total(), logged(s)));
        double victimStanding = Math.max(log.standing, standing(victim).total()) + (wasNoticed ? PvpRules.NOTICE_BOOST : 0);
        double gap = victimStanding - strongest;

        long killedBefore = data.killed(killer.getUUID(), victim.getUUID()), killedBack = data.killed(victim.getUUID(), killer.getUUID());
        long idle = now - ACTIVE.getOrDefault(victim.getUUID(), Long.MIN_VALUE / 2);
        String refused = PvpRules.refused(share, PvpZones.arrivedAgo(victim), idle, Research.level(victim), recentCrew(killer, victim),
                PvpRules.traded(killedBefore, killedBack, now));
        boolean grievance = PvpRules.grievance(data.grievance(killer.getUUID(), victim.getUUID()), now);

        // What the Ledger remembers, paid or not.
        data.killed(killer.getUUID(), victim.getUUID(), now);
        if (grievance) data.settle(killer.getUUID(), victim.getUUID());
        data.file(victim.getUUID(), killer.getUUID(), now);
        if (PvpRules.punchingDown(gap)) {
            boolean before = data.noticed(killer.getUUID(), now);
            data.addNotice(killer.getUUID(), now);
            if (!before && data.noticed(killer.getUUID(), now)) PvpZones.dirty(killer.level());
        }
        data.prune(now);
        for (ServerPlayer s : side) TRIP.merge(s.getUUID(), 1, Integer::sum);

        RelicForge.LOGGER.info("[pvp] {} killed {}: gap {} (victim {}, side {} of {}), share {}, grievance {}, {}",
                killer.getGameProfile().getName(), victim.getGameProfile().getName(), round(gap), round(victimStanding), round(strongest),
                side.size(), round(share), grievance, refused == null ? "counts" : "refused: " + refused);
        if (refused != null || !ServerConfig.pvpResearch()) return;

        for (ServerPlayer s : side) {
            Set<Qualifier> qs = EnumSet.noneOf(Qualifier.class);
            Set<String> tags = new LinkedHashSet<>(List.of("player", "pvp"));
            ResearchEvents.snapshot(s, qs, tags, false);
            // A player's blows are as real a threat as a monster's here.
            Log mine = LOGS.get(s.getUUID());
            boolean hurt = false;
            Set<UUID> against = new LinkedHashSet<>();
            if (mine != null) for (Hit h : mine.hits) {
                if (now - h.at > RECENT || h.by == null) continue;
                hurt = true;
                boolean ally = false;
                for (ServerPlayer o : side) if (o.getUUID().equals(h.by)) ally = true;
                if (!ally) against.add(h.by);
            }
            if (hurt && !qs.contains(Qualifier.LOW_HEALTH) && !qs.contains(Qualifier.VERY_LOW_HEALTH) && !qs.contains(Qualifier.HALF_HEART))
                qs.addAll(Qualifier.health(s.getHealth() / s.getMaxHealth()));
            if (against.size() >= 2) qs.add(Qualifier.OUTNUMBERED);
            if (s == killer && grievance) {
                qs.add(Qualifier.GRIEVANCE);
                tags.add("grievance");
            }
            if (gap >= PvpRules.PUNCH_DOWN) tags.add("giant_killer");
            if (TRIP.getOrDefault(s.getUUID(), 0) >= 3) tags.add("hostile_workplace");
            if (qs.contains(Qualifier.OUTNUMBERED) || s.getHealth() <= s.getMaxHealth() * 0.2) tags.add("holdout");
            Research.observe(s, new Deed(Verb.SLAY_PLAYER, "player:" + victim.getUUID(), words(gap), PvpRules.BASE, -1, Research.level(s), qs, tags,
                    side.size(), 1, gap));
        }
    }

    /** The Standing a player's own fight log kept for them (0 if none). */
    private static double logged(ServerPlayer p) {
        Log l = LOGS.get(p.getUUID());
        return l == null ? 0 : Math.max(0, l.standing);
    }

    /** What the write-up calls the victim, by how far above the killer they stood. */
    static String words(double gap) {
        if (gap >= 15) return "a colleague far above your grade";
        if (gap >= 5) return "a colleague above your grade";
        if (gap > -5) return "a colleague of your grade";
        return "a colleague beneath your grade";
    }

    private static String round(double d) {
        return String.format(java.util.Locale.ROOT, "%.1f", d);
    }

    // --- idling, trips, Notice's pull --------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 20 != 0) return;
        if (!BackroomsLevels.is(p.level())) {
            if (TRIP.remove(p.getUUID()) != null) WAS.remove(p.getUUID());
            return;
        }
        long now = now(p);
        double[] was = WAS.get(p.getUUID());
        if (was == null || (p.getVehicle() == null && Math.abs(p.getX() - was[0]) + Math.abs(p.getZ() - was[1]) > 0.5) || p.isSwimming())
            ACTIVE.put(p.getUUID(), now);
        WAS.put(p.getUUID(), new double[] {p.getX(), p.getZ()});
        // P7A: the place leans toward a Noticed player.
        if (p.tickCount % LEAN_EVERY == 0 && PvpData.of(p.server).noticed(p.getUUID(), now)) drift(p.serverLevel(), p, PvpRules.DRIFT_RADIUS, LEAN_CHANCE);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        LOGS.remove(id);
        ACTIVE.remove(id);
        WAS.remove(id);
        TRIP.remove(id);
        STIRRED.remove(id);
    }

    // --- the Ledger page -------------------------------------------------------------------------------------------

    /** Margin notes for {@code p}'s Research page: "pvp_noticed" while Noticed, "pvp_grievance" while they hold one. */
    public static List<String> notes(ServerPlayer p) {
        List<String> out = new ArrayList<>();
        PvpData data = PvpData.of(p.server);
        long now = now(p);
        if (data.noticed(p.getUUID(), now)) out.add("pvp_noticed");
        if (data.grievancesHeld(p.getUUID(), now) > 0) out.add("pvp_grievance");
        return out;
    }
}
