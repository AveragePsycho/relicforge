package com.jams.relicforge.core.backrooms;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.Provenance;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * rf281: each Backrooms level's floor stock (backrooms/floor-relics/floor-relics-design.md, Jams's answers 89C to 95A).
 * Its entries carry the origin "relicforge:floor/&lt;level&gt;" (core.axis.Provenance#floorOf); this says how often a floor's
 * Facsimiles carry one (90A: 35% a relic, 60% for an elite), which two of them are player-only finds that only its Lost
 * Property holds (91A), what the floor leans towards, and the colour its relics show (93A). On its own floor a floor relic
 * has {@link #HOME_POWER} more power and costs {@link #HOME_REFUND} less (92B).
 */
public final class FloorStock {
    private FloorStock() {}

    /** The chance each relic an ordinary Facsimile of the floor carries is built around one floor entry (90A). */
    public static final double CHANCE = 0.35;
    /** As {@link #CHANCE}, for an elite's relics. */
    public static final double ELITE_CHANCE = 0.6;
    /** A floor relic on its own floor: its power times this (92B). */
    public static final double HOME_POWER = 1.15;
    /** ...and this share of its cost back. */
    public static final double HOME_REFUND = 0.15;
    /** A Lost Property relic is Uncommon, or Rare this often (rf473: was a quarter). */
    public static final double FIND_RARE_CHANCE = 0.10;

    /**
     * One floor: its level id ("parkade"), its stock's origin, the colour its relics show (0xRRGGBB), what its Facsimiles'
     * other rolls lean towards, and its two finds.
     */
    public record Floor(String level, String origin, int colour, Set<String> affinity, List<String> finds) {
        /** The level's own origin, the one its Department Head's entries carry ("relicforge:parkade"). */
        public String levelOrigin() {
            return Provenance.levelOf(origin);
        }

        /** The lang key of the floor's name ("floor.relicforge.parkade"). */
        public String nameKey() {
            return "floor.relicforge." + level;
        }

        public boolean isFind(String id) {
            return finds.contains(id);
        }
    }

    private static final Map<String, Floor> BY_LEVEL = new LinkedHashMap<>();
    private static final Map<String, Floor> BY_ORIGIN = new LinkedHashMap<>();

    public static final Floor LOBBY = add("lobby", 0xE8D44D, Set.of("lightning", "psychic"), "exit_sign", "lookalikes");
    public static final Floor PARKADE = add("parkade", 0xF08A24, Set.of("force", "metal"), "cctv", "car_keys");
    public static final Floor BOILER_ROOMS = add("boiler_rooms", 0xB5412C, Set.of("fire", "metal"), "hi_vis", "maintenance");
    public static final Floor POOL_ROOMS = add("pool_rooms", 0x4FD6C4, Set.of("water", "ice"), "goggles", "dolphin_kick");
    public static final Floor MALL = add("mall", 0x1E9E8F, Set.of("sound", "psychic"), "window_shopping", "gift_wrap");
    public static final Floor HOTEL = add("hotel", 0x8E1F36, Set.of("shadow", "void"), "wake_up_call", "guest_book");
    public static final Floor SCHOOL = add("school", 0x3F8A4A, Set.of("force", "wind"), "substitute", "lunch_money");
    public static final Floor LIBRARY = add("library", 0xB8A443, Set.of("psychic", "earth"), "index_card", "on_loan");

    /**
     * Strange side step 3: the Off-Plan floors' odd stock (core.axis.Provenance#OFF_PLAN), carried by Facsimiles on a
     * Misfiled floor or deeper. Kept out of {@link #all()} and {@link #ofOrigin}: it is no Backrooms level's stock.
     */
    public static final Floor OFF_PLAN = new Floor("off_plan", Provenance.OFF_PLAN, 0x2B2B30, Set.of("void", "psychic"), List.of());

    private static Floor add(String level, int colour, Set<String> affinity, String... finds) {
        Floor f = new Floor(level, Provenance.floorOf("relicforge:" + level), colour, affinity, List.of(finds));
        BY_LEVEL.put(level, f);
        BY_ORIGIN.put(f.origin(), f);
        return f;
    }

    public static Collection<Floor> all() {
        return BY_LEVEL.values();
    }

    /** The floor of a level id ("parkade"), or null. */
    public static Floor of(String level) {
        return level == null ? null : BY_LEVEL.get(level);
    }

    /** Abyss step 6: the Abyss has no floor stock of its own, but its badge and Ledger row still take a colour (deep water). */
    public static final int ABYSS_COLOUR = 0x1F6F7A;

    /** The colour a level's name badge and Ledger row show: its floor's, the Abyss's, else the Lobby's yellow. */
    public static int colour(String level) {
        Floor f = of(level);
        return f != null ? f.colour() : "abyss".equals(level) ? ABYSS_COLOUR : LOBBY.colour();
    }

    /** The floor an origin belongs to, its stock's ("relicforge:floor/parkade") or its level's ("relicforge:parkade"); or null. */
    public static Floor ofOrigin(String origin) {
        return origin == null ? null : BY_ORIGIN.get(Provenance.floorOf(origin));
    }

    /** The entries of {@code floor} an ordinary Facsimile of it can be built around at {@code rarity} (no finds). */
    public static List<AxisEntry> stock(AxisPool pool, Floor floor, Rarity rarity) {
        List<AxisEntry> out = new ArrayList<>();
        for (AxisEntry e : entries(pool, floor)) {
            if (!floor.isFind(e.id()) && rarity.atLeast(e.minRarity())) out.add(e);
        }
        return out;
    }

    /** {@code floor}'s finds, for its Lost Property. */
    public static List<AxisEntry> finds(AxisPool pool, Floor floor) {
        List<AxisEntry> out = new ArrayList<>();
        for (AxisEntry e : entries(pool, floor)) if (floor.isFind(e.id())) out.add(e);
        return out;
    }

    /** Every entry of {@code floor}'s stock, finds included, on any axis. */
    public static List<AxisEntry> entries(AxisPool pool, Floor floor) {
        List<AxisEntry> out = new ArrayList<>();
        for (AxisType axis : AxisType.values()) {
            for (AxisEntry e : pool.entries(axis)) if (floor.origin().equals(e.origin())) out.add(e);
        }
        return out;
    }

    /** One of {@code options} by weight, or null if there are none. */
    public static AxisEntry pick(List<AxisEntry> options, SeededRandom rng) {
        return rng.pickWeighted(options, AxisEntry::weight);
    }
}
