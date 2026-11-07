package com.jams.relicforge.core.rune.works;

import com.jams.relicforge.core.withheld.Reserves;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Conservator's numbers (Vault dungeons design, step 2; Jams 2026-11-07 all A). A Conservator is a Runeworks module:
 * a square plinth of frame blocks, 3 or 5 across, an upright on each corner, its keystone carved on the plinth. It puts a
 * Preservation Order over a box round it: the orders switched on its Works page each stop one kind of thing inside.
 * Its carver and their side are never bound; a House order (one the dungeons raise, fed by a House Font) binds everyone.
 * Pure: the game side is rune.Conservators.
 */
public final class ConservatorRules {
    private ConservatorRules() {}

    /** The seven orders, each one bit. */
    public enum Order {
        /** Blocks broken by anyone drop nothing, leave a passable ghost and regrow. */
        HOLD,
        /** No blocks placed (relic powers' own short-lived blocks still go in). */
        BAR,
        /** No fluids poured in or flowing in from outside. */
        DAM,
        /** No pistons moving or breaking blocks, no creatures taking them. */
        FIX,
        /** No arriving by ender pearl, chorus fruit or an Enderman's step. */
        BOLT,
        /** Anything placed crumbles a while after (scaffolding doesn't last). */
        PLUMB,
        /** No boats, minecarts, leads or cobwebs used on the creatures inside. */
        UNSNARED;

        public int bit() {
            return 1 << ordinal();
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Order byId(String id) {
            for (Order o : values()) if (o.id().equals(id)) return o;
            return null;
        }
    }

    /** Every order. */
    public static final int ALL = (1 << Order.values().length) - 1;
    /** What a House Conservator keeps by default: everything but Plumb (a dungeon has its own scaffolding puzzles). */
    public static final int HOUSE_DEFAULT = ALL & ~Order.PLUMB.bit();

    /** Its Works page's switches, "conserve_" + an order's id. */
    public static final String SETTING = "conserve_";

    /** How far the box reaches out from the plinth's middle, by its weakest frame block (Crude, Tempered, Resonant). */
    static final int[] HALF = {2, 4, 8};
    /** A plinth 5 across reaches this much further. */
    public static final int WIDE = 2;
    /** Plinth widths that make one. */
    public static final int NARROW_PLINTH = 3, WIDE_PLINTH = 5;

    /** A broken protected block's ghost regrows this long after (ticks). */
    public static final int REGROW_TICKS = 60;
    /** Protected blocks mine this many times slower. */
    public static final float MINE_SLOW = 4f;
    /** Plumb: a placed block crumbles this long after (ticks), creaking {@link #CREAK_BEFORE} ticks first. */
    public static final int PLUMB_TICKS = 100, CREAK_BEFORE = 20;
    /** An order that can't pay falls this long (ticks), as an Aegis Ward does. */
    public static final int FALL_TICKS = 1200;
    /** House Conservators find their Font through at most this many House Conduits. */
    public static final int CONDUIT_REACH = 512;
    /** A House Conservator's box by default, half each way (17 across), and the most it may reach (a whole wing). */
    public static final int HOUSE_HALF = 8, HOUSE_MOST = 200;

    /** Mana each order costs a second, before its box's size. */
    static final double ORDER_BASE = 0.4;
    /** Mana each order costs a second per thousand blocks of box. */
    static final double ORDER_PER_THOUSAND = 0.6;
    /** What turning one thing aside costs the order's keystone. */
    public static final double REGROW_COST = 2, BLAST_COST = 1, PEARL_COST = 10, REFUSE_COST = 0.5, DAM_COST = 0.25;

    /** How far its box reaches from the plinth's middle, for a plinth {@code width} across at {@code tier}. */
    public static int half(int tier, int width) {
        int t = Math.max(0, Math.min(HALF.length - 1, tier));
        return HALF[t] + (width >= WIDE_PLINTH ? WIDE : 0);
    }

    /** The box an order keeps: {@code half} each way round x, y, z. */
    public static Reserves.Box box(int x, int y, int z, int half) {
        return box(x, y, z, half, half, half);
    }

    public static Reserves.Box box(int x, int y, int z, int hx, int hy, int hz) {
        return new Reserves.Box(x - hx, y - hy, z - hz, x + hx, y + hy, z + hz);
    }

    /** A House Conservator's reach each way, made good: 1 to {@link #HOUSE_MOST}. */
    public static int houseHalf(int h) {
        return Math.max(1, Math.min(HOUSE_MOST, h));
    }

    /** Mana a second for {@code orders} over a box of {@code volume} blocks. */
    public static double upkeep(int orders, long volume) {
        return Integer.bitCount(orders & ALL) * (ORDER_BASE + ORDER_PER_THOUSAND * volume / 1000.0);
    }

    public static boolean has(int orders, Order o) {
        return (orders & o.bit()) != 0;
    }

    /** The orders named in {@code list} (ids split by commas or spaces; "all", "none"), or -1 if one isn't an order. */
    public static int parse(String list) {
        int bits = 0;
        for (String s : list.toLowerCase(Locale.ROOT).split("[,\\s]+")) {
            if (s.isEmpty() || s.equals("none")) continue;
            if (s.equals("all")) {
                bits = ALL;
                continue;
            }
            Order o = Order.byId(s);
            if (o == null) return -1;
            bits |= o.bit();
        }
        return bits;
    }

    /** The ids of the orders in {@code bits}, in order. */
    public static List<String> ids(int bits) {
        List<String> out = new ArrayList<>();
        for (Order o : Order.values()) if (has(bits, o)) out.add(o.id());
        return out;
    }

    /** Whether two boxes share a block. */
    public static boolean meet(Reserves.Box a, Reserves.Box b) {
        return a.minX() <= b.maxX() && b.minX() <= a.maxX() && a.minY() <= b.maxY() && b.minY() <= a.maxY()
                && a.minZ() <= b.maxZ() && b.minZ() <= a.maxZ();
    }

    /**
     * Whether {@code x, y, z} lies in the box's outer shell (one block thick): where Dam looks for fluid creeping in.
     */
    public static boolean shell(Reserves.Box b, int x, int y, int z) {
        return b.contains(x, y, z) && (x == b.minX() || x == b.maxX() || y == b.minY() || y == b.maxY() || z == b.minZ() || z == b.maxZ());
    }

    /** How many blocks a box's shell holds. */
    public static long shellSize(Reserves.Box b) {
        long w = b.maxX() - b.minX() + 1, h = b.maxY() - b.minY() + 1, d = b.maxZ() - b.minZ() + 1;
        long inner = Math.max(0, w - 2) * Math.max(0, h - 2) * Math.max(0, d - 2);
        return w * h * d - inner;
    }

    /** Dam watches a shell only up to this size (a House order over a whole wing walls its own fluids). */
    public static final long DAM_SHELL_MOST = 40_000;

    /**
     * Which way something standing in a regrowing block is pushed out: through the nearest face of it, from its middle's
     * offset {@code dx, dy, dz} from the block's middle; up when it's dead centre or mostly above. A unit step {x, y, z}.
     */
    public static int[] pushOut(double dx, double dy, double dz) {
        double ax = Math.abs(dx), ay = Math.abs(dy), az = Math.abs(dz);
        if (ay >= ax && ay >= az || ax < 1e-3 && az < 1e-3) return new int[] {0, dy < -0.25 ? -1 : 1, 0};
        if (ax >= az) return new int[] {dx >= 0 ? 1 : -1, 0, 0};
        return new int[] {0, 0, dz >= 0 ? 1 : -1};
    }
}
