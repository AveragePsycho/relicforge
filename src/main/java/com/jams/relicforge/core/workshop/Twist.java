package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * rf516: a twist, a party-game turn a Fabled or Mythic relic forging takes at one of its stations (Jams: "think mario
 * party, not pure punishment"). A Fabled work meets one, a Mythic two, each at its own station (never the Inscription
 * Table, which already asks more of rarer work). The station's wheel lands on it as the stage opens.
 * <ul>
 *   <li>A <b>chance</b> is a golden opportunity: take it and the stage scores {@link #CHANCE_WON} more, let it slip and
 *       {@link #CHANCE_LOST} less.</li>
 *   <li>A <b>hazard</b> is a setback to ride out: weather it and the stage scores {@link #HAZARD_WON} more, fail and
 *       {@link #HAZARD_LOST} less.</li>
 *   <li>A <b>lucky break</b> asks nothing and gives {@link #LUCKY_BONUS}, one wheel in six.</li>
 * </ul>
 * A smith who plays the twists well comes out ahead; an average one a little behind. The wheel is seeded by the work,
 * so the same inputs meet the same twists.
 */
public enum Twist {
    NONE(null, Kind.NONE),
    LUCKY(null, Kind.LUCKY),
    /** Furnace: a gold ember glows in the band for three seconds; hold the needle on it. */
    GOLDEN_EMBER(Stage.HEAT, Kind.CHANCE),
    /** Furnace: after a roar, the band lurches up or down the gauge for four seconds; stay with it. */
    BACKDRAFT(Stage.HEAT, Kind.HAZARD),
    /** Anvil: one strike is gold, its sweet spot half as wide; land it dead centre with the right hammer. */
    GOLDEN_STRIKE(Stage.SHAPE, Kind.CHANCE),
    /** Anvil: three strikes in a row come at a half again the speed; land two of them. */
    DOUBLE_TIME(Stage.SHAPE, Kind.HAZARD),
    /** Altar: one ring rings gold for five seconds; keep its notch true for three of them. */
    TUNING_FORK(Stage.RESONANCE, Kind.CHANCE),
    /** Altar: after a shiver, a tremor knocks every ring askew; set them back within four seconds. */
    TREMOR(Stage.RESONANCE, Kind.HAZARD),
    /** Trough: a gold draw on the gap gauge for three seconds; ride the gap just under the line for half of it. */
    GOLDEN_DRAW(Stage.QUENCH, Kind.CHANCE),
    /** Trough: the bath turns icy for three seconds and bites far harder; come through with hardly any strain. */
    COLD_SNAP(Stage.QUENCH, Kind.HAZARD);

    public enum Kind { NONE, LUCKY, CHANCE, HAZARD }

    public static final double CHANCE_WON = 0.06, CHANCE_LOST = -0.03, HAZARD_WON = 0.03, HAZARD_LOST = -0.08, LUCKY_BONUS = 0.04;
    /** One wheel in this many lands on a lucky break. */
    static final int LUCKY_ONE_IN = 6;
    /** The stations a twist can come at. */
    static final List<Stage> STATIONS = List.of(Stage.HEAT, Stage.SHAPE, Stage.RESONANCE, Stage.QUENCH);

    /** The station it comes at, or null for none and a lucky break (which can come at any). */
    public final Stage stage;
    public final Kind kind;

    Twist(Stage stage, Kind kind) {
        this.stage = stage;
        this.kind = kind;
    }

    public boolean any() {
        return this != NONE;
    }

    /** What the stage's score moves by, won or lost. */
    public double delta(boolean won) {
        return switch (kind) {
            case NONE -> 0;
            case LUCKY -> LUCKY_BONUS;
            case CHANCE -> won ? CHANCE_WON : CHANCE_LOST;
            case HAZARD -> won ? HAZARD_WON : HAZARD_LOST;
        };
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Twist byId(String id) {
        for (Twist t : values()) if (t.id().equals(id)) return t;
        return NONE;
    }

    /** The twists a station's wheel can land on, lucky break included. */
    public static List<Twist> wheel(Stage stage) {
        // Relic forging rework: a relic's cast melts at the bellows, so it meets the furnace's twists.
        // Forging rework: the Soul Font's binding is the altar's ring game, so it spins the altar's wheel.
        Stage at = stage == Stage.CAST ? Stage.HEAT : stage == Stage.SOUL ? Stage.RESONANCE : stage;
        List<Twist> out = new ArrayList<>();
        for (Twist t : values()) if (t.stage == at) out.add(t);
        out.add(LUCKY);
        return out;
    }

    /** How many twists a work of this rank meets: one for Fabled, two for Mythic, none below. */
    public static int count(Rarity r) {
        return r == Rarity.MYTHIC ? 2 : r == Rarity.FABLED ? 1 : 0;
    }

    /**
     * The twists a relic work meets, by station: {@link #count} of them at different stations among those it runs
     * (the altar only with two or more elements).
     */
    public static Map<Stage, Twist> roll(long seed, Rarity rarity, int elements) {
        Map<Stage, Twist> out = new EnumMap<>(Stage.class);
        List<Stage> stations = new ArrayList<>(STATIONS);
        if (elements < 2) stations.remove(Stage.RESONANCE);
        SeededRandom r = new SeededRandom(Seeds.combine(seed, Seeds.ofString("twists")));
        for (int i = 0; i < count(rarity) && !stations.isEmpty(); i++) {
            Stage s = stations.remove(r.nextInt(stations.size()));
            out.put(s, land(r, s));
        }
        return out;
    }

    /**
     * Relic forging rework (R5 A): the twists a relic cast at the Casting Forge meets. The first always comes at the cast
     * (its melt, where the relic takes shape, with the furnace's twists); a Mythic's second at the altar (two or more
     * elements) or the trough.
     */
    public static Map<Stage, Twist> rollRelicCast(long seed, Rarity rarity, int elements) {
        Map<Stage, Twist> out = new EnumMap<>(Stage.class);
        if (count(rarity) == 0) return out;
        SeededRandom r = new SeededRandom(Seeds.combine(seed, Seeds.ofString("twists")));
        out.put(Stage.CAST, land(r, Stage.HEAT));
        if (count(rarity) > 1) {
            List<Stage> rest = new ArrayList<>(List.of(Stage.RESONANCE, Stage.QUENCH));
            if (elements < 2) rest.remove(Stage.RESONANCE);
            Stage s = rest.get(r.nextInt(rest.size()));
            out.put(s, land(r, s));
        }
        return out;
    }

    /** The twist a relic cast meets at its melt (what the cast's screen spins before the bellows). */
    public static Twist relicMelt(long seed, Rarity rarity) {
        return rollRelicCast(seed, rarity, 0).getOrDefault(Stage.CAST, NONE);
    }

    /**
     * Forging rework (gear): the twist a binding at the Soul Font meets, where a gear piece's rank is decided. A Fabled or
     * Mythic soul spins the altar's wheel (the font's rings are the altar's game); a Mythic binding never lands on a lucky
     * break. Below Fabled there is none.
     */
    public static Twist font(long seed, Rarity ceiling) {
        if (ceiling == null || count(ceiling) == 0) return NONE;
        SeededRandom r = new SeededRandom(Seeds.combine(seed, Seeds.ofString("font-twist")));
        Twist t = land(r, Stage.RESONANCE);
        while (ceiling == Rarity.MYTHIC && t == LUCKY) t = land(r, Stage.RESONANCE);
        return t;
    }

    /** The twist a work meets at {@code stage}, or {@link #NONE}. */
    public static Twist at(long seed, Rarity rarity, int elements, Stage stage) {
        return roll(seed, rarity, elements).getOrDefault(stage, NONE);
    }

    /** A practice run's twist: every practice at a station whose tier makes Fabled spins the wheel. */
    public static Twist practice(long seed, Rarity rarity, Stage stage) {
        if (count(rarity) == 0 || !STATIONS.contains(stage)) return NONE;
        return land(new SeededRandom(Seeds.combine(seed, Seeds.ofString("twists"))), stage);
    }

    private static Twist land(SeededRandom r, Stage stage) {
        if (r.nextInt(LUCKY_ONE_IN) == 0) return LUCKY;
        List<Twist> kinds = wheel(stage);
        kinds.remove(LUCKY);
        return kinds.get(r.nextInt(kinds.size()));
    }

    /** Where in a stage the twist comes, from the work's seed: a seeded value in [min, max]. */
    public int startTick(long seed, int min, int max) {
        return new SeededRandom(Seeds.combine(seed, Seeds.ofString("twist:" + id()))).nextInt(min, max);
    }

    /** A second seeded draw for the twist (which ring, which way), in [0, bound). */
    public int pick(long seed, int bound) {
        return new SeededRandom(Seeds.combine(seed, Seeds.ofString("twist-pick:" + id()))).nextInt(Math.max(1, bound));
    }
}
