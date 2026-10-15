package com.jams.relicforge.core.rune.works;

import java.util.ArrayList;
import java.util.List;

/**
 * A rubbing (Runeworks step 5, rf354): carved faces copied onto paper, to carve again elsewhere. One face goes onto any
 * bare face; a whole module (sneaking at its keystone) is every carved face on its frame, kept as offsets from the
 * keystone, and goes down turned to fit the face it's laid on. A keystone carved on a side turns with that side; one
 * carved on top or bottom turns with the way the player faces, as it did when they took the rubbing.
 */
public final class Rubbing {
    private Rubbing() {}

    /** Mana each stroke costs to carve from a rubbing (from the Spatial Core). */
    public static final double MANA_PER_STROKE = 1; // rf383: was 2; a 20 Mana pool carves 20 strokes
    /** Most faces one rubbing holds. */
    public static final int MAX_FACES = 64;

    /** One carved face: where it is from the keystone (or the face rubbed), the side it's on, its strokes encoded. */
    public record Entry(int dx, int dy, int dz, Side face, List<String> strokes) {
        public Entry {
            strokes = List.copyOf(strokes);
        }

        /** Turned {@code quarters} clockwise round the vertical, seen from above. */
        public Entry turned(int quarters) {
            int x = dx, z = dz;
            for (int i = 0; i < Math.floorMod(quarters, 4); i++) {
                int t = x;
                x = -z;
                z = t;
            }
            return new Entry(x, dy, z, turn(face, quarters), strokes);
        }
    }

    /**
     * What's on a rubbing: {@code whole} a module's faces (else one face), the side its keystone was carved on, the way
     * the player faced when they took it, and the faces, the keystone's (or the one face) first at 0, 0, 0.
     */
    public record Copy(boolean whole, Side key, Side facing, List<Entry> entries) {
        public Copy {
            entries = List.copyOf(entries);
        }

        public int strokes() {
            int n = 0;
            for (Entry e : entries) n += e.strokes().size();
            return n;
        }
    }

    /** {@code s} turned {@code quarters} clockwise round the vertical (up and down stay). */
    public static Side turn(Side s, int quarters) {
        if (s.vertical()) return s;
        List<Side> ring = List.of(Side.NORTH, Side.EAST, Side.SOUTH, Side.WEST);
        return ring.get(Math.floorMod(ring.indexOf(s) + quarters, 4));
    }

    /** Clockwise quarter turns from one horizontal side to another. */
    public static int quarters(Side from, Side to) {
        List<Side> ring = List.of(Side.NORTH, Side.EAST, Side.SOUTH, Side.WEST);
        return Math.floorMod(ring.indexOf(to) - ring.indexOf(from), 4);
    }

    /**
     * The faces to carve when the rubbing is laid on a face on side {@code target} with the player facing {@code facing}
     * (horizontal), offsets from that face's block; null when a whole module's rubbing won't go on that side (a keystone
     * carved on a side goes on a side, one carved on top goes on top).
     */
    public static List<Entry> place(Copy c, Side target, Side facing) {
        List<Entry> out = new ArrayList<>();
        if (!c.whole()) {
            for (Entry e : c.entries()) out.add(new Entry(0, 0, 0, target, e.strokes()));
            return out;
        }
        int q;
        if (c.key().vertical()) {
            if (target != c.key() || facing.vertical() || c.facing().vertical()) return null;
            q = quarters(c.facing(), facing);
        } else {
            if (target.vertical()) return null;
            q = quarters(c.key(), target);
        }
        for (Entry e : c.entries()) out.add(e.turned(q));
        return out;
    }
}
