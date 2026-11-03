package com.jams.relicforge.core.secret;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The Incident Board's Floor Plan (Jams 2026-11-03: plans were all rectangles and said nothing of what goes to what).
 * Each seal is a room on the floor of its layer, its outline rolled per secret (a box, an L, a notched room); the
 * room's floor is tiled in its seal's stamp, faint, a pattern in the parquet rather than a label (Jams: stamps "a touch
 * hidden ... in the room's design"); a corridor joins two rooms where one seal's clues sit behind the other; a lamp
 * stands in a room for each of its Facts. What is drawn of it is up to the board (rooms nobody has a card of stay off
 * the plan). Pure: the server rolls the rooms and links and sends them, never the secret's seed.
 */
public final class FloorPlan {
    private FloorPlan() {}

    /** A room as sent: its seal's stamp, the floor (layer) it is on, its outline, its Facts and how many are lit. */
    public record Room(int stamp, int layer, int shape, int facts, int lit) {
        public int w() {
            return shape & 7;
        }

        public int h() {
            return shape >> 3 & 3;
        }

        /** 0 a box, 1-4 a corner cut (top left, top right, bottom right, bottom left), 5 a notch in the top, 6 in the bottom. */
        public int cut() {
            return shape >> 5 & 7;
        }

        /** How wide the cut is, in units. */
        public int cutW() {
            return Math.max(1, shape >> 8 & 3);
        }

        /** Whether unit cell (cx, cy) of the room's box is floor. */
        public boolean has(int cx, int cy) {
            if (cx < 0 || cy < 0 || cx >= w() || cy >= h()) return false;
            int cw = Math.min(cutW(), w() - 1);
            return switch (cut()) {
                case 1 -> !(cx < cw && cy == 0);
                case 2 -> !(cx >= w() - cw && cy == 0);
                case 3 -> !(cx >= w() - cw && cy == h() - 1);
                case 4 -> !(cx < cw && cy == h() - 1);
                case 5 -> !(cy == 0 && cx >= (w() - cw) / 2 && cx < (w() - cw) / 2 + cw);
                case 6 -> !(cy == h() - 1 && cx >= (w() - cw) / 2 && cx < (w() - cw) / 2 + cw);
                default -> true;
            };
        }
    }

    /** The outline of seal {@code seal} under the secret {@code seed}: 3-5 units wide, 2-3 deep, mostly not a box. */
    public static int shape(long seed, int seal) {
        SeededRandom r = new SeededRandom(Seeds.combine(Seeds.combine(seed, Seeds.ofString("floor plan")), seal));
        int w = 3 + r.nextInt(3), h = 2 + r.nextInt(2);
        int cut = r.nextInt(8);
        if (cut == 7) cut = 1 + r.nextInt(4);   // corners the likeliest
        int cw = 1 + r.nextInt(w >= 5 ? 2 : 1);
        return w | h << 3 | cut << 5 | cw << 8;
    }

    /** Every room of {@code w}: stamps, floors and outlines; {@code lit} is how many of each seal's Facts to light. */
    public static List<Room> rooms(SecretWeb w, int[] lit) {
        List<Room> out = new ArrayList<>();
        for (SecretWeb.Seal s : w.seals)
            out.add(new Room(SealStamps.stamp(w.seed, s.id()), s.kind().layer, shape(w.seed, s.id()), s.facts().length,
                    s.id() < lit.length ? Math.min(lit[s.id()], s.facts().length) : 0));
        return out;
    }

    /** The corridors: seal pairs (lower id first) where a clue of one seal's Fact sits behind the other seal. */
    public static List<int[]> links(SecretWeb w) {
        Set<Long> seen = new LinkedHashSet<>();
        for (SecretWeb.Clue c : w.clues) {
            if (c.behind() < 0) continue;
            int a = w.facts.get(c.fact()).seal(), b = c.behind();
            if (a == b) continue;
            seen.add((long) Math.min(a, b) << 32 | Math.max(a, b));
        }
        List<int[]> out = new ArrayList<>();
        for (long k : seen) out.add(new int[] {(int) (k >> 32), (int) k});
        return out;
    }
}
