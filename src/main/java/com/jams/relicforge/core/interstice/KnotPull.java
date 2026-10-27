package com.jams.relicforge.core.interstice;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Nether/End step 8 (design 4b.2): the Dragon's Knot pulls. At each stage line the Keeper of the Knot perches and
 * hauls on one of the Knot's Strands, and a Seam tears open at the island's edge on that Strand's side, held by three
 * knots in its fibre, spilling that room's creatures until the knots are cut or it closes on its own. Which room is
 * drawn from where the players at the fight have been: the fight reflects where you've been.
 */
public final class KnotPull {
    private KnotPull() {}

    /** The rooms a pull can tear onto (each with creatures of its own to spill). */
    public static final List<Room> PULLED = List.of(Room.OVERWORLD, Room.LOBBY, Room.PLENUM, Room.ABYSS, Room.ANNEX);
    /** Knots holding a tear open. */
    public static final int KNOTS = 3;
    /** How long a tear stays open on its own (ticks), and how long cutting all three stuns the Dragon. */
    public static final int OPEN = 40 * 20, STUN = 5 * 20;
    /** Ticks between two waves, and the most of a tear's creatures loose at once. */
    public static final int WAVE_EVERY = 6 * 20, LOOSE_CAP = 8;
    /** How far out from the island's middle a tear is looked for first, and the nearest it may be. */
    public static final int EDGE = 44, NEAREST = 16;

    /**
     * The room a pull tears onto: one of those the players have {@code been} to (never the overworld when there's
     * another), not the {@code last} pulled while there's a choice. Nowhere at all, the overworld.
     */
    public static Room pick(Set<Room> been, Room last, long seed) {
        List<Room> options = new ArrayList<>();
        for (Room r : PULLED) if (r != Room.OVERWORLD && been.contains(r)) options.add(r);
        if (options.size() > 1) options.remove(last);
        if (options.isEmpty()) return Room.OVERWORLD;
        return options.get(new SeededRandom(seed).nextInt(options.size()));
    }

    /** The rooms that count as pulled-from for a set of room ids (lang ids, as {@link Room#id}). */
    public static Set<Room> rooms(Set<String> ids) {
        Set<Room> out = EnumSet.noneOf(Room.class);
        for (String id : ids) {
            Room r = Room.byId(id);
            if (r != null && PULLED.contains(r)) out.add(r);
        }
        return out;
    }

    /**
     * Which way from the Knot (0, 0) {@code room}'s side is: along the first of the Knot's own Strands tied to that
     * room, or a way of its own for a room with none there. A unit (x, z).
     */
    public static double[] way(StrandWeb web, Room room) {
        StrandWeb.Node knot = web.node(0, 0);
        for (StrandWeb.Strand s : web.strandsAround(0, 0, 1)) {
            if (s.room != room) continue;
            StrandWeb.Node other = s.a.i() == 0 && s.a.j() == 0 ? s.b : s.b.i() == 0 && s.b.j() == 0 ? s.a : null;
            if (other == null) continue;
            double dx = other.x() - knot.x(), dz = other.z() - knot.z(), len = Math.hypot(dx, dz);
            if (len > 0) return new double[] {dx / len, dz / len};
        }
        double a = new SeededRandom(web.webSeed() ^ (room.ordinal() * 0x9E3779B97F4A7C15L)).nextDouble() * Math.PI * 2;
        return new double[] {Math.cos(a), Math.sin(a)};
    }

    /** How many come out in one wave, for this many players fighting. */
    public static int wave(int fighters) {
        return Math.min(4, 1 + Math.max(0, fighters) / 2);
    }
}
