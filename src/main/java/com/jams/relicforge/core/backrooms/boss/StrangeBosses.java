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
        VACANCY(OffPlanLevel.UNFINISHED_FROM, true),
        /** SB5: drawn in chalk on its floor; its lines rise into walls, and it can only be hit in a room it has closed. */
        FLOOR_PLAN(OffPlanLevel.UNFINISHED_FROM, true),
        /** SB4: one room at two hours behind a glass wall; a blow shows up on the other half's body later. */
        NIGHT_SHIFT(OffPlanLevel.UNFINISHED_FROM, true),
        /** SB6: fought in a lift car that never stops; doors open on a floor's hazard, and it lives in the counterweight. */
        LIFT_OPERATOR(OffPlanLevel.UNFINISHED_FROM, true),
        /** SB7: made of what the server lost; it throws it, and its fall sends every piece home. */
        LOST_AND_FOUND(OffPlanLevel.UNFINISHED_FROM, true);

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

    // --- SB5, the Floor Plan ---------------------------------------------------------------------------

    /** Its chalk wash (a skin tint). */
    public static final int CHALK_TINT = 0xE8EEF5;
    /** Cells drawn a tick; ticks from a line being drawn to it rising; how long its walls stand; how tall they are. */
    public static final int DRAW_SPEED = 3, RISE_TICKS = 20, WALL_TICKS = 220, WALL_HEIGHT = 3;
    /** Ticks between one room falling and the next being drawn (shorter a stage). */
    public static int drawGap(int stage) {
        return Math.max(20, 60 - 15 * Math.max(0, stage));
    }

    /** A room's side, cells: from five to eight, a cell smaller a stage (tighter quarters). */
    public static int roomSide(long seed, int stage) {
        SeededRandom r = new SeededRandom(Seeds.combine(seed, Seeds.ofString("floor_plan")));
        return Math.max(4, 5 + r.nextInt(4) - Math.max(0, stage));
    }

    /** What standing on a line as it rises costs, of its attack. */
    public static final double RISE_SHARE = 0.7;
    /** Ticks a player crouches against a standing wall to rub out its column. */
    public static final int RUB_TICKS = 16;

    /**
     * The room it draws round a player at {@code x, z}: a square of {@code side} cells (walls included) centred on them,
     * slid to stay inside {@code arena}; inclusive {x0, z0, x1, z1}.
     */
    public static int[] room(int[] arena, int x, int z, int side) {
        int w = Math.min(side, arena[3] - arena[0] + 1), d = Math.min(side, arena[5] - arena[2] + 1);
        int x0 = Math.max(arena[0], Math.min(arena[3] - w + 1, x - w / 2));
        int z0 = Math.max(arena[2], Math.min(arena[5] - d + 1, z - d / 2));
        return new int[] {x0, z0, x0 + w - 1, z0 + d - 1};
    }

    /** A room's walls, cell by cell ({x, z}), drawn round from its corner. */
    public static List<int[]> walls(int[] room) {
        List<int[]> out = new ArrayList<>();
        for (int x = room[0]; x <= room[2]; x++) out.add(new int[] {x, room[1]});
        for (int z = room[1] + 1; z <= room[3]; z++) out.add(new int[] {room[2], z});
        for (int x = room[2] - 1; x >= room[0]; x--) out.add(new int[] {x, room[3]});
        for (int z = room[3] - 1; z > room[1]; z--) out.add(new int[] {room[0], z});
        return out;
    }

    /** Whether {@code x, z} (block coordinates) is inside a room, off its walls. */
    public static boolean within(int[] room, double x, double z) {
        return x >= room[0] + 1 && x < room[2] && z >= room[1] + 1 && z < room[3];
    }

    // --- SB4, the Night Shift --------------------------------------------------------------------------

    /** Its night body's wash (a skin tint). */
    public static final int NIGHT_TINT = 0x3A4C8C;
    /** Ticks from a blow to its showing up on the other half's body. */
    public static final int WOUND_DELAY = 200;
    /** Alone, the glass swaps you to the other half this often, ticks. */
    public static final int SWAP_TICKS = 800;
    /** Ticks crouched against the glass to step through it. */
    public static final int THROUGH_TICKS = 40;
    /** A crossing hazard: its tell, its reach, its share of an attack; and the gap between them (shorter a stage). */
    public static final int HAZARD_TELL = 30;
    public static final double HAZARD_REACH = 2.5, HAZARD_SHARE = 0.8;

    public static int hazardGap(int stage) {
        return Math.max(40, 130 - 30 * Math.max(0, stage));
    }

    /**
     * Where the glass stands in a room {@code arena} (inclusive x0, y0, z0, x1, y1, z1): {axis, at}, across its longer
     * side (axis 0: a wall of constant x, 1: of constant z), at the block column in the middle.
     */
    public static int[] glass(int[] arena) {
        boolean alongX = arena[3] - arena[0] >= arena[5] - arena[2];
        return alongX ? new int[] {0, (arena[0] + arena[3]) / 2} : new int[] {1, (arena[2] + arena[5]) / 2};
    }

    /** Which half {@code x, z} is in: 0 the day half (below the glass), 1 the night half, -1 in the glass itself. */
    public static int half(int[] glass, double x, double z) {
        double v = glass[0] == 0 ? x : z;
        return v < glass[1] ? 0 : v >= glass[1] + 1 ? 1 : -1;
    }

    /** {@code x, z} seen through the glass: the same spot on the other half. */
    public static double[] mirror(int[] glass, double x, double z) {
        double plane = glass[1] + 0.5;
        return glass[0] == 0 ? new double[] {2 * plane - x, z} : new double[] {x, 2 * plane - z};
    }

    // --- SB6, the Lift Operator ------------------------------------------------------------------------

    /** One stop of its ride, ticks: the doors open on a floor at 0 and close at {@link #DOORS_SHUT}. */
    public static final int STOP_TICKS = 400, DOORS_SHUT = 200;
    /** The counterweight passes the car from {@link #PASS_FROM}, taking {@link #PASS_TICKS} to go through. */
    public static final int PASS_FROM = 220, PASS_TICKS = 110;
    /** What being under it as it reaches the floor costs, of its attack, and its reach. */
    public static final double CRUSH_SHARE = 1.2, CRUSH_REACH = 2.0;

    /** What a floor the doors open on brings into the car. */
    public enum Stop {
        /** Water across the floor: slow, and it hurts to stand in it. */
        FLOODED,
        /** Tiles of the floor go hot after a puff of smoke. */
        HOT,
        /** The lights fail. */
        DARK,
        /** A draught through the open doors drags everyone to them. */
        DRAUGHT
    }

    /** The floor the doors open on at stop {@code n}: never the same twice running. */
    public static Stop stop(long seed, int n) {
        Stop[] all = Stop.values();
        SeededRandom r = new SeededRandom(Seeds.combine(seed, Seeds.ofString("lift_stop:" + n)));
        int at = r.nextInt(all.length);
        if (n > 0 && all[at] == stop(seed, n - 1)) at = (at + 1 + r.nextInt(all.length - 1)) % all.length;
        return all[at];
    }

    // --- SB7, the Lost and Found -----------------------------------------------------------------------

    /** At most this many lost things hang round it at once (the rest wait their turn as it throws). */
    public static final int CLUTTER = 16;
    /** What it hangs round it when the world has lost nothing yet: junk of its own (it goes home to nobody). */
    public static final List<String> JUNK = List.of("minecraft:wooden_pickaxe", "minecraft:skeleton_skull", "minecraft:leather_boots",
            "minecraft:fishing_rod", "minecraft:compass", "minecraft:bowl", "minecraft:stone_sword", "minecraft:zombie_head");
    /** A thrown thing's flight, ticks, reach and share of its attack. */
    public static final int CLUTTER_FLIGHT = 14;
    public static final double CLUTTER_REACH = 1.3, CLUTTER_SHARE = 0.5;

    /** Ticks between throws: quicker the more it has hung on it, and a stage in. */
    public static int clutterGap(int pieces, int stage) {
        return Math.max(12, 60 - 2 * Math.min(pieces, CLUTTER) - 12 * Math.max(0, stage));
    }

    /** How far round it its clutter hangs: wider the more it carries. */
    public static double clutterRadius(int pieces) {
        return 1.2 + 0.08 * Math.min(pieces, CLUTTER);
    }
}
