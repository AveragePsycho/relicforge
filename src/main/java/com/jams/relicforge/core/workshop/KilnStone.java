package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.rune.works.WritStone;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Kiln stones (Jams 2026-11-07, "a wider variety of stones like those used in the runic awling system for kilns imparting
 * effects on the kilns function"; K5-K8 A): the stone family a kiln's walls are built of gives it one thing it's better
 * at and one cost, like a writ stone's grain and complication. The families are the writ families ({@link WritStone}).
 *
 * <p>The family with the most wall blocks gives its full {@link Quirk}; a second family with at least a quarter of the
 * walls gives half of its own; anything less is trim ({@link #mix}). Weathered copper is copper at half strength.
 * Numbers are first guesses for playtesting (K6 A). Pure.
 */
public final class KilnStone {
    private KilnStone() {}

    /**
     * What a kiln's stone does. Multipliers are 1 for nothing; purity shifts are added to the unit's purity.
     *
     * @param pace        how fast it melts
     * @param coldPace    how fast it melts when not stoked (on top of {@code pace})
     * @param draught     how fast it burns fuel (coal, charcoal and the like)
     * @param lavaDraught how fast it burns lava
     * @param stoke       how long a pump of the bellows keeps it stoked
     * @param cold        purity added to a unit melted unstoked
     * @param stoked      purity added to a unit melted stoked
     * @param coldLift    the least an unstoked unit comes in at, above the plain cold purity (magma: never cold)
     * @param room        how much metal its hollow holds
     * @param heat        how much its heat ceiling moves
     * @param duct        how much each kiln joined by a Kiln Duct adds to its pace
     * @param selfFuel    the pace it melts at with no fuel at all (netherrack burns by itself)
     * @param essencePace how fast shard essence melts in it
     * @param essence     purity added to a unit of shard essence
     * @param metal       purity added to a unit of any other metal
     * @param window      how much wider the cast's pour window is
     */
    public record Quirk(double pace, double coldPace, double draught, double lavaDraught, double stoke, double cold, double stoked,
                        double coldLift, double room, int heat, double duct, double selfFuel, double essencePace, double essence,
                        double metal, double window) {
        public static final Quirk PLAIN = new Quirk(1, 1, 1, 1, 1, 0, 0, 0, 1, 0, 1, 0, 1, 0, 0, 1);

        /** This quirk at {@code w} of its strength (half for a second family). */
        public Quirk scaled(double w) {
            return new Quirk(m(pace, w), m(coldPace, w), m(draught, w), m(lavaDraught, w), m(stoke, w), cold * w, stoked * w,
                    coldLift * w, m(room, w), (int) (heat * w), m(duct, w), selfFuel * w, m(essencePace, w), essence * w, metal * w,
                    m(window, w));
        }

        /** Both quirks at once. */
        public Quirk with(Quirk o) {
            return new Quirk(pace * o.pace, coldPace * o.coldPace, draught * o.draught, lavaDraught * o.lavaDraught, stoke * o.stoke,
                    cold + o.cold, stoked + o.stoked, coldLift + o.coldLift, room * o.room, heat + o.heat, duct * o.duct,
                    selfFuel + o.selfFuel, essencePace * o.essencePace, essence + o.essence, metal + o.metal, window * o.window);
        }

        private static double m(double v, double w) {
            return 1 + (v - 1) * w;
        }
    }

    /** A quirk built from a plain one, field by field. */
    private static final class B {
        double pace = 1, coldPace = 1, draught = 1, lavaDraught = 1, stoke = 1, cold, stoked, coldLift, room = 1, duct = 1, selfFuel,
                essencePace = 1, essence, metal, window = 1;
        int heat;

        Quirk q() {
            return new Quirk(pace, coldPace, draught, lavaDraught, stoke, cold, stoked, coldLift, room, heat, duct, selfFuel, essencePace,
                    essence, metal, window);
        }
    }

    private static final Map<WritStone, Quirk> QUIRKS = new EnumMap<>(WritStone.class);

    private static void q(WritStone s, java.util.function.Consumer<B> set) {
        B b = new B();
        set.accept(b);
        QUIRKS.put(s, b.q());
    }

    static {
        // Firebrick holds the bellows' heat; a cold one is a little slow.
        q(WritStone.BRICKS, b -> {
            b.stoke = 1.5;
            b.coldPace = 0.9;
        });
        q(WritStone.MUD, b -> {
            b.room = 1.25;
            b.draught = 1.25;
        });
        // Andesite evens the melt out.
        q(WritStone.ANDESITE, b -> {
            b.cold = 0.08;
            b.stoked = -0.04;
        });
        q(WritStone.GRANITE, b -> {
            b.pace = 1.25;
            b.draught = 1.25;
        });
        q(WritStone.DIORITE, b -> {
            b.window = 1.2;
            b.pace = 0.9;
        });
        q(WritStone.TUFF, b -> {
            b.draught = 1 / 1.3;
            b.room = 0.85;
        });
        q(WritStone.CALCITE, b -> {
            b.cold = 0.05;
            b.stoked = 0.05;
            b.pace = 0.85;
        });
        // Damp moss steams the dross off.
        q(WritStone.MOSSY, b -> {
            b.cold = 0.08;
            b.stoked = 0.08;
            b.pace = 0.75;
        });
        q(WritStone.SANDSTONE, b -> {
            b.room = 1.25;
            b.heat = -1;
        });
        q(WritStone.DEEPSLATE, b -> {
            b.draught = 1 / 1.2;
            b.stoke = 1.2;
            b.pace = 0.9;
        });
        q(WritStone.DRIPSTONE, b -> {
            b.pace = 1.15;
            b.room = 0.85;
        });
        // Copper carries heat between kilns joined by ducts (writs: heat spreads through copper).
        q(WritStone.COPPER, b -> {
            b.duct = 2;
            b.room = 0.9;
        });
        // Netherrack burns by itself, a little dirtily.
        q(WritStone.NETHERRACK, b -> {
            b.selfFuel = 0.25;
            b.cold = -0.05;
            b.stoked = -0.05;
        });
        // Nether bricks carry heat over (writs: heat carries to the next cycle).
        q(WritStone.NETHER_BRICKS, b -> {
            b.stoke = 2;
            b.draught = 1.15;
        });
        QUIRKS.put(WritStone.RED_NETHER_BRICKS, QUIRKS.get(WritStone.NETHER_BRICKS));
        q(WritStone.BLACKSTONE, b -> {
            b.lavaDraught = 1 / 1.5;
            b.draught = 1.2;
        });
        q(WritStone.GILDED, b -> {
            b.lavaDraught = 1 / 1.5;
            b.draught = 1.2;
            b.essencePace = 1.25;
        });
        q(WritStone.BASALT, b -> {
            b.room = 1.2;
            b.pace = 0.9;
        });
        // Magma is never cold (writs: magma starts hot).
        q(WritStone.MAGMA, b -> {
            b.coldLift = 0.15;
            b.draught = 1.2;
        });
        q(WritStone.QUARTZ, b -> {
            b.cold = 0.1;
            b.stoked = 0.1;
            b.pace = 0.8;
        });
        q(WritStone.AMETHYST, b -> {
            b.essence = 0.1;
            b.metal = -0.05;
        });
        q(WritStone.PRISMARINE, b -> {
            b.window = 1.3;
            b.pace = 0.8;
        });
        QUIRKS.put(WritStone.DARK_PRISMARINE, QUIRKS.get(WritStone.PRISMARINE));
        q(WritStone.OBSIDIAN, b -> {
            b.lavaDraught = 0.5;
            b.stoke = 0.75;
        });
        QUIRKS.put(WritStone.CRYING_OBSIDIAN, QUIRKS.get(WritStone.OBSIDIAN));
        // Bigger inside than out.
        q(WritStone.END_STONE, b -> {
            b.room = 1.5;
            b.draught = 1.2;
        });
        QUIRKS.put(WritStone.PURPUR, QUIRKS.get(WritStone.END_STONE));
        // Weathered copper is copper at half strength.
        QUIRKS.put(WritStone.WEATHERED_COPPER, QUIRKS.get(WritStone.COPPER).scaled(0.5));
    }

    /** A family's quirk at full strength (plain for a family with none). */
    public static Quirk of(WritStone s) {
        return QUIRKS.getOrDefault(s, Quirk.PLAIN);
    }

    /** Whether a family does anything in a kiln. */
    public static boolean quirky(WritStone s) {
        return QUIRKS.containsKey(s);
    }

    /** The family key a family shows and is named by (red nether bricks are nether bricks, crying obsidian obsidian...). */
    public static WritStone shown(WritStone s) {
        return switch (s) {
            case RED_NETHER_BRICKS -> WritStone.NETHER_BRICKS;
            case DARK_PRISMARINE -> WritStone.PRISMARINE;
            case CRYING_OBSIDIAN -> WritStone.OBSIDIAN;
            case PURPUR -> WritStone.END_STONE;
            case WEATHERED_COPPER -> WritStone.COPPER;
            default -> s;
        };
    }

    /**
     * Prismarine walls draw the heat off a mold: a casting poured from such a kiln sets in half the time (three quarters
     * as the kiln's second stone). 1 for every other kiln. (The design's first idea for prismarine; rf779 gave casts a
     * set time for it to act on.)
     */
    public static double setTime(Mix mix) {
        for (Share s : mix.shares()) {
            if (s.family() == WritStone.PRISMARINE && s.weight() > 0) return s.weight() >= 1 ? 0.5 : 0.75;
        }
        return 1;
    }

    /** One family's share of the walls and the strength it acts at (1, 0.5 or 0: trim). */
    public record Share(WritStone family, int blocks, double weight) {}

    /** A kiln's walls as families: their shares, biggest first, and the quirk they make. */
    public record Mix(List<Share> shares, int walls, Quirk quirk) {
        public static final Mix NONE = new Mix(List.of(), 0, Quirk.PLAIN);

        /** The family that sets the kiln's look and tells (the biggest), or PLAIN. */
        public WritStone lead() {
            return shares.isEmpty() ? WritStone.PLAIN : shares.get(0).family();
        }
    }

    /**
     * K5 A: the biggest family full, a second with at least a quarter of {@code walls} at half, the rest trim. Families
     * counted together by {@link #shown}, except weathered copper (counted as copper but at half its strength).
     */
    public static Mix mix(Map<WritStone, Integer> blocks, int walls) {
        Map<WritStone, Integer> byShown = new EnumMap<>(WritStone.class);
        blocks.forEach((s, n) -> byShown.merge(shown(s), n, Integer::sum));
        List<Map.Entry<WritStone, Integer>> order = new ArrayList<>(byShown.entrySet());
        order.sort(Comparator.<Map.Entry<WritStone, Integer>>comparingInt(Map.Entry::getValue).reversed()
                .thenComparing(e -> e.getKey().ordinal()));
        List<Share> shares = new ArrayList<>();
        Quirk q = Quirk.PLAIN;
        for (int i = 0; i < order.size(); i++) {
            WritStone s = order.get(i).getKey();
            int n = order.get(i).getValue();
            double w = i == 0 && n > 0 ? 1 : i == 1 && n * 4 >= walls ? 0.5 : 0;
            shares.add(new Share(s, n, w));
            if (w > 0) q = q.with(strength(blocks, s).scaled(w));
        }
        return new Mix(shares, walls, q);
    }

    /** A shown family's quirk as its blocks make it: copper weighed by how much of it is weathered. */
    private static Quirk strength(Map<WritStone, Integer> blocks, WritStone shown) {
        if (shown != WritStone.COPPER) return of(shown);
        int fresh = blocks.getOrDefault(WritStone.COPPER, 0), aged = blocks.getOrDefault(WritStone.WEATHERED_COPPER, 0);
        return aged > fresh ? of(WritStone.WEATHERED_COPPER) : of(WritStone.COPPER);
    }

    /** The purity a unit melted here comes in at: stoked or cold, its family's shifts, kept within 0..1. */
    public static double purity(Quirk q, boolean stoked, boolean essence) {
        double p = stoked ? KilnStore.STOKED + q.stoked() : Math.max(KilnStore.COLD + q.cold(), KilnStore.COLD + q.coldLift());
        p += essence ? q.essence() : q.metal();
        return Math.max(0, Math.min(1, p));
    }
}
