package com.jams.relicforge.core.backrooms.boss;

import com.jams.relicforge.core.backrooms.OffPlanLevel;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Strange side step 4b (design SB1-SB9, Jams X7 A): the bosses that break the Department Head mould. Each holds Off-Plan
 * boss floors of one stratum and deeper, in place of the floor's Acting Head {@link #CHANCE} of the time; the rest stay
 * Acting Heads. They are built one at a time: {@link Kind#built} says which may spawn yet. Pure; the entity side is
 * {@code entity.DepartmentHead} (each one is a Department Head with a strange part to play, so it keeps the frame: its
 * room, its bar, its stages, its loot and the floor's lift).
 */
public final class StrangeBosses {
    private StrangeBosses() {}

    public enum Kind {
        /** SB3: a bare mannequin that copies the relic of whoever hurts it most, and late on the whole Crew's. */
        UNDERSTUDY(OffPlanLevel.MISFILED, true),
        /** SB8: the last Department Head the Crew beat, washed out, every move drawn first as outlines to step out of. */
        RERUN(OffPlanLevel.MISFILED, true),
        /** SB2: three to five Heads of different levels at one table; each round they vote, and the majority's move goes. */
        COMMITTEE(OffPlanLevel.MISFILED, true),
        /** SB1: a room that is missing; the room is the boss. Its fixtures are its weak points: put out all its lights. */
        VACANCY(OffPlanLevel.UNFINISHED_FROM, true);

        /** The shallowest Off-Plan floor it holds. */
        public final int from;
        /** Whether it is built yet (only built ones spawn). */
        public final boolean built;

        Kind(int from, boolean built) {
            this.from = from;
            this.built = built;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        @Nullable
        public static Kind of(String id) {
            for (Kind k : values()) if (k.id().equals(id)) return k;
            return null;
        }
    }

    /** How often a boss floor that one could hold has a strange boss in place of its Acting Head. */
    public static final double CHANCE = 0.4;

    /** The strange boss holding boss floor {@code depth} rolled from {@code seed}, or null for its Acting Head. */
    @Nullable
    public static Kind pick(long seed, int depth) {
        List<Kind> can = new ArrayList<>();
        for (Kind k : Kind.values()) if (k.built && depth >= k.from) can.add(k);
        if (can.isEmpty()) return null;
        SeededRandom r = new SeededRandom(Seeds.combine(seed, Seeds.ofString("strange_boss")));
        return r.chance(CHANCE) ? can.get(r.nextInt(can.size())) : null;
    }

    // --- SB3, the Understudy --------------------------------------------------------------------------

    /** How long it watches before it takes a part, ticks. */
    public static final int LEARN_TICKS = 600;
    /** From this stage on it wears everyone's part at once. */
    public static final int ENSEMBLE_STAGE = 2;
    /** At most this many parts at once. */
    public static final int MAX_PARTS = 4;

    // --- SB2, the Committee ----------------------------------------------------------------------------

    /** Seats: one per player in the fight, at least three, at most five. */
    public static int seats(int players) {
        return Math.max(3, Math.min(5, players));
    }

    /** Each other member's share of the Chair's health. */
    public static final double MEMBER_HEALTH = 0.45;
    /** Ticks between the end of one motion and the next vote; how long the cards stay up. */
    public static final int VOTE_GAP = 100, CARDS_UP = 50;

    /** The levels of the other {@code n - 1} members beside a Chair of {@code chair}: each a different one, never the mall. */
    public static List<String> members(long seed, String chair, int n) {
        List<String> pool = new ArrayList<>(ActingHead.LEVELS);
        pool.remove(chair);
        pool.remove("mall");   // the Floorwalker hangs from its own track: it can't sit at a table
        SeededRandom r = new SeededRandom(Seeds.combine(seed, Seeds.ofString("committee")));
        List<String> out = new ArrayList<>();
        for (int i = 0; i < n - 1 && !pool.isEmpty(); i++) out.add(pool.remove(r.nextInt(pool.size())));
        return out;
    }

    /**
     * The motion carried: the move most of {@code votes} (voter index to move) name; a tie goes to the move whose
     * voters hold the most health between them ({@code health} by voter index). Null with no votes.
     */
    @Nullable
    public static String carried(java.util.Map<Integer, String> votes, java.util.Map<Integer, Double> health) {
        java.util.Map<String, Integer> count = new java.util.LinkedHashMap<>();
        java.util.Map<String, Double> weight = new java.util.HashMap<>();
        for (var e : votes.entrySet()) {
            count.merge(e.getValue(), 1, Integer::sum);
            weight.merge(e.getValue(), health.getOrDefault(e.getKey(), 0.0), Double::sum);
        }
        String best = null;
        for (String m : count.keySet()) {
            if (best == null || count.get(m) > count.get(best) || count.get(m).equals(count.get(best)) && weight.get(m) > weight.get(best)) best = m;
        }
        return best;
    }

    /** The colour of the card a move is voted with (a wool colour, 0-15): the same move, the same card, every fight. */
    public static int card(String move) {
        return Math.floorMod(Seeds.ofString("card:" + move), 16);
    }

    // --- SB8, the Rerun --------------------------------------------------------------------------------

    /** On a player: the level of the last Department Head they helped beat. */
    public static final String LAST_HEAD = "relicforge_last_head";
    /** Its cold wash (a skin tint). */
    public static final int RERUN_TINT = 0x9AB4FF;
    /** An outline's reach, blocks, and what standing in one costs, of its attack. */
    public static final double OUTLINE_RADIUS = 2.0, OUTLINE_SHARE = 0.9;

    /**
     * The Head a Rerun replays for whoever called it up: the one they last beat, else
     * the floor's own ({@code fallback}).
     */
    public static String rerunOf(@Nullable String last, String fallback) {
        return last != null && !last.isEmpty() && BossSheet.of(last) != null ? last : fallback;
    }

    // --- SB1, the Vacancy ------------------------------------------------------------------------------

    /** How many fixtures its walls hold: two more than the players in the fight, at least three, at most six. */
    public static int fixtures(int players) {
        return Math.max(3, Math.min(6, players + 2));
    }

    /** Ticks a fixture stays off before it comes back on: longer alone (one player has to run them all). */
    public static int relight(int players, int stage) {
        int base = players <= 1 ? 520 : 320;
        return (int) (base * (1 - 0.15 * Math.max(0, stage)));
    }

    /** It loses a third of itself (one stage) each time every fixture is off at once; the third time it is gone. */
    public static final int BLACKOUTS = 3;
    /** Ticks the room stays dark after a blackout before its fixtures come back on, somewhere else. */
    public static final int DARK_TICKS = 60;

    /** A thrown piece of furniture: its tell (it rattles on the wall), its flight, its reach where it lands, its share of an attack. */
    public static final int THROW_TELL = 16, THROW_FLIGHT = 18;
    public static final double THROW_REACH = 1.5, THROW_SHARE = 0.8;

    /** Ticks between throws: faster the more of its lights are on, and deeper into the fight. */
    public static int throwGap(int lit, int of, int stage) {
        double share = of <= 0 ? 1 : (double) lit / of;
        return (int) Math.max(20, (90 - 25 * stage) * (1.6 - 0.8 * share));
    }

    /** Doors slam on whoever stands this close to a wall: the walls close in a step a stage. */
    public static double slamReach(int stage) {
        return 2.5 + Math.max(0, stage);
    }

    /** A slam's tell and gap, ticks, and its share of an attack. */
    public static final int SLAM_TELL = 20, SLAM_GAP = 140;
    public static final double SLAM_SHARE = 0.6;

    /**
     * Where its {@code n} fixtures go round a room {@code arena} (inclusive x0, y0, z0, x1, y1, z1): evenly round its
     * walls from a seeded start, each {x, z, yaw} on the wall's inner face, facing into the room. They sit far apart,
     * so one player can't keep them all off.
     */
    public static List<double[]> fixturePlaces(int[] arena, int n, long seed) {
        double x0 = arena[0] + 0.55, z0 = arena[2] + 0.55, x1 = arena[3] + 0.45, z1 = arena[5] + 0.45;
        double w = x1 - x0, d = z1 - z0, round = 2 * (w + d);
        SeededRandom r = new SeededRandom(Seeds.combine(seed, Seeds.ofString("vacancy")));
        double start = r.nextDouble() * round;
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double t = (start + round * i / n) % round;
            if (t < w) out.add(new double[] {x0 + t, z0, 0});                    // the north wall, facing south
            else if ((t -= w) < d) out.add(new double[] {x1, z0 + t, 90});      // the east wall, facing west
            else if ((t -= d) < w) out.add(new double[] {x1 - t, z1, 180});     // the south wall, facing north
            else out.add(new double[] {x0, z1 - (t - w), 270});                 // the west wall, facing east
        }
        return out;
    }
}
