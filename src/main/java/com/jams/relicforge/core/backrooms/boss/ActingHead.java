package com.jams.relicforge.core.backrooms.boss;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * An Acting Head (secrets design, "Acting Heads", S17 A): the boss of an Off-Plan boss floor, a Department Head covering
 * for two or three departments at once ("the Acting Head of Pools and Parking"). Built out of the Heads that exist, so
 * every piece is already polished; the roll only decides how they combine:
 * <ul>
 *   <li><b>Body.</b> The lair level's Head ({@link #primary}) with fixtures grafted on from the levels it covers.</li>
 *   <li><b>Moves.</b> Its own level's moves, plus each grafted fixture's move from its level's room, each keeping its own
 *   tell.</li>
 *   <li><b>One twist</b> ({@link Quirk}).</li>
 *   <li><b>Guard rails</b> ({@link #rails}): a move only if it has a tell, a covered level's move only if it works away
 *   from that level's own room ({@link #ROOM_BOUND} moves need its doors, mannequins, shelves or water), at most
 *   {@link #BUDGET} moves, and every covered level brings at least one.</li>
 * </ul>
 * Pure; the entity side is {@code entity.DepartmentHead} and {@code entity.boss.ActingRoom}.
 */
public final class ActingHead {
    private ActingHead() {}

    /** The twist on top. */
    public enum Quirk {
        /** Every room move lands a second time a moment later (its moveset mirrored back at you). */
        ECHO,
        /** Its stages pull fittings off a third level's room it isn't even covering, and their moves with them. */
        STOLEN_STAGE,
        /** Covering too many shifts: half the rest between moves, a little more health. */
        OVERTIME,
        /**
         * Strange side SB0: two bodies, one health; each only takes a blow while the other is being looked at. Only on a
         * Misfiled floor or deeper ({@link #strange}).
         */
        TWINS,
        /** Strange side SB0: at its second stage its arena turns upside down with everyone in it; it stays the right way up. */
        ARENA_FLIP,
        /**
         * Strange side SB0: its body is another level's Head's ({@link Roll#stolen()} names it), its moves its own: the
         * tells stay true, so ears beat eyes.
         */
        MISFILED
    }

    /** The quirks every Acting Head may roll; the strange ones come only by {@link #strange}. */
    static final Quirk[] ORIGINAL = {Quirk.ECHO, Quirk.STOLEN_STAGE, Quirk.OVERTIME};
    static final Quirk[] STRANGE = {Quirk.TWINS, Quirk.ARENA_FLIP, Quirk.MISFILED};
    /** How often an Acting Head of a Misfiled floor or deeper takes a strange quirk in place of its own. */
    public static final double STRANGE_CHANCE = 0.5;

    /**
     * Strange side SB0: on Off-Plan floor {@code depth} (a version 2 slot), from the Misfiled floors down, half the time
     * the quirk is a strange one, rolled from its own stream so nothing else about the roll moves. A Misfiled Head's
     * body comes from a level it doesn't draw on.
     */
    public static Roll strange(Roll roll, long seed, int depth) {
        if (depth < com.jams.relicforge.core.backrooms.OffPlanLevel.MISFILED) return roll;
        SeededRandom r = new SeededRandom(Seeds.combine(seed, Seeds.ofString("strange_quirk")));
        if (!r.chance(STRANGE_CHANCE)) return roll;
        Quirk q = STRANGE[r.nextInt(STRANGE.length)];
        // The Floorwalker already hangs from its track, and a pool's water can't turn over: no flip with either.
        if (q == Quirk.ARENA_FLIP && (roll.levels().contains("mall") || roll.levels().contains("pool_rooms"))) q = Quirk.TWINS;
        String looks = null;
        if (q == Quirk.MISFILED) {
            List<String> rest = new ArrayList<>();
            for (String l : LEVELS) if (!l.equals(roll.primary()) && !roll.covers().contains(l)) rest.add(l);
            looks = rest.get(r.nextInt(rest.size()));
        }
        return new Roll(roll.primary(), roll.covers(), looks, roll.parts(), q);
    }

    /** At most this many room moves (the cooldown budget). */
    public static final int BUDGET = 7;

    /** The levels with a Department Head an Acting Head can be built from. */
    public static final List<String> LEVELS = List.of("lobby", "parkade", "boiler_rooms", "pool_rooms", "mall", "hotel", "school", "library");

    /** Moves that only work in their own level's room: they need its doors, mannequins, shelves, forms, cars or water. */
    public static final Set<String> ROOM_BOUND = Set.of(
            BossSheet.HotelMoves.ROOM_SERVICE, BossSheet.HotelMoves.CHECK_OUT, BossSheet.HotelMoves.WAKE_UP_CALL,
            BossSheet.MallMoves.DISPLAY, BossSheet.MallMoves.CLEARANCE, BossSheet.MallMoves.ESCALATOR,
            BossSheet.LibraryMoves.AVALANCHE, BossSheet.SchoolMoves.THE_BELL,
            BossSheet.BoilerMoves.BATCH, BossSheet.BoilerMoves.LINE_SPEED, BossSheet.BoilerMoves.PRESSURE,
            BossSheet.ParkadeMoves.CAR_ALARM, BossSheet.PoolMoves.UNDERTOW, BossSheet.PoolMoves.QUIET);

    /** What each level's department is called on the door. */
    static final Map<String, String> DEPARTMENTS = Map.of("lobby", "Floors", "parkade", "Parking", "boiler_rooms", "Plant",
            "pool_rooms", "Pools", "mall", "Retail", "hotel", "Guest Services", "school", "Education", "library", "Records");

    /**
     * A rolled Acting Head: its own level, the levels it covers (and, for {@link Quirk#STOLEN_STAGE}, the one it steals
     * from last), the parts it rises with (its own and the grafts), its twist.
     */
    public record Roll(String primary, List<String> covers, @Nullable String stolen, List<String> parts, Quirk quirk) {
        /** Every level it draws on, its own first (a Misfiled one's look isn't one: it only wears it). */
        public List<String> levels() {
            List<String> out = new ArrayList<>();
            out.add(primary);
            out.addAll(covers);
            if (stolen != null && quirk != Quirk.MISFILED) out.add(stolen);
            return out;
        }
    }

    /**
     * Rolls one for a lair of {@code primary}, covering one or two of {@code also} (the floor's other levels; others
     * from {@link #LEVELS} if it has none). Rolled again until it passes the guard rails.
     */
    public static Roll roll(long seed, String primary, List<String> also) {
        for (int t = 0; t < 64; t++) {
            Roll r = tryRoll(Seeds.combine(seed, t), primary, also);
            if (r != null && rails(r).isEmpty()) return r;
        }
        throw new IllegalStateException("no Acting Head for " + primary + " passed its guard rails");
    }

    @Nullable
    static Roll tryRoll(long seed, String primary, List<String> also) {
        SeededRandom r = new SeededRandom(Seeds.combine(seed, Seeds.ofString("acting_head")));
        BossSheet own = BossSheet.of(primary);
        if (own == null) return null;
        List<String> pool = new ArrayList<>();
        for (String l : also) if (!l.equals(primary) && BossSheet.of(l) != null && LEVELS.contains(l) && !pool.contains(l)) pool.add(l);
        if (pool.isEmpty()) for (String l : LEVELS) if (!l.equals(primary)) pool.add(l);
        int n = Math.min(pool.size(), r.chance(0.3) ? 2 : 1);
        List<String> covers = new ArrayList<>();
        for (int i = 0; i < n; i++) covers.add(pool.remove(r.nextInt(pool.size())));
        Quirk quirk = ORIGINAL[r.nextInt(ORIGINAL.length)];
        String stolen = null;
        if (quirk == Quirk.STOLEN_STAGE) {
            List<String> rest = new ArrayList<>();
            for (String l : LEVELS) if (!l.equals(primary) && !covers.contains(l)) rest.add(l);
            stolen = rest.get(r.nextInt(rest.size()));
        }
        List<String> parts = new ArrayList<>(own.startParts(Seeds.combine(seed, Seeds.ofString("own"))));
        // Each covered level's fixtures with a move that travels: one or two of them, grafted on.
        for (String c : covers) {
            List<String> grafts = grafts(c);
            for (int i = grafts.size() - 1; i > 0; i--) java.util.Collections.swap(grafts, i, r.nextInt(i + 1));
            int take = Math.min(grafts.size(), 1 + (r.chance(0.5) ? 1 : 0));
            for (int i = 0; i < take; i++) if (BossSheet.canAdd(parts, grafts.get(i))) parts.add(grafts.get(i));
        }
        Roll roll = new Roll(primary, List.copyOf(covers), stolen, List.copyOf(parts), quirk);
        // Over the budget: drop grafts (never its own parts) until it fits.
        while (moves(roll, roll.parts()).size() > BUDGET) {
            List<String> ps = new ArrayList<>(roll.parts());
            int i = ps.size() - 1;
            while (i >= 0 && own.parts().contains(ps.get(i))) i--;
            if (i < 0) break;
            ps.remove(i);
            roll = new Roll(primary, roll.covers(), stolen, List.copyOf(ps), quirk);
        }
        return roll;
    }

    /** A level's fixtures whose move works away from its own room and has a tell. */
    public static List<String> grafts(String level) {
        BossSheet s = BossSheet.of(level);
        List<String> out = new ArrayList<>();
        if (s == null) return out;
        for (String p : s.parts()) {
            String m = s.partMoves().get(p);
            if (BossSheet.slot(p).equals("fixture") && m != null && travels(level, m)) out.add(p);
        }
        return out;
    }

    /** Whether a level's move can be used in another level's room: not room-bound, and it has a tell to give. */
    public static boolean travels(String level, String move) {
        return !ROOM_BOUND.contains(move) && told(level, move);
    }

    /** Whether there's a tell for the move ({@link BossCues}: "level.move"). */
    public static boolean told(String level, String move) {
        return BossCues.all().containsKey(cuePrefix(level) + "." + move);
    }

    static String cuePrefix(String level) {
        return switch (level) {
            case "boiler_rooms" -> "boiler";
            case "pool_rooms" -> "pool";
            default -> level;
        };
    }

    /** The level whose sheet a part (or a move) belongs to, among the roll's levels; null if none. */
    @Nullable
    public static String ownerOfPart(Roll roll, String part) {
        for (String l : roll.levels()) {
            BossSheet s = BossSheet.of(l);
            if (s != null && s.parts().contains(part)) return l;
        }
        return null;
    }

    @Nullable
    public static String ownerOfMove(Roll roll, String move) {
        for (String l : roll.levels()) {
            BossSheet s = BossSheet.of(l);
            if (s != null && (s.signature().equals(move) || s.partMoves().containsValue(move))) return l;
        }
        return null;
    }

    /**
     * Its room moves with these parts on: its own level's (signature and parts' moves, as any Head of it), then each
     * other level's part's move where it travels. Within the {@link #BUDGET}.
     */
    public static Set<String> moves(Roll roll, List<String> parts) {
        BossSheet own = BossSheet.of(roll.primary());
        Set<String> out = new LinkedHashSet<>();
        if (own == null) return out;
        List<String> mine = new ArrayList<>();
        for (String p : parts) if (own.parts().contains(p)) mine.add(p);
        out.addAll(own.moves(mine));
        for (String p : parts) {
            String l = ownerOfPart(roll, p);
            if (l == null || l.equals(roll.primary()) || out.size() >= BUDGET) continue;
            String m = BossSheet.of(l).partMoves().get(p);
            if (m != null && travels(l, m)) out.add(m);
        }
        return out;
    }

    /** The part a stage pulls: off its own room, or with {@link Quirk#STOLEN_STAGE}, a fitting of the stolen level's. */
    @Nullable
    public static String pull(Roll roll, List<String> has, int stage) {
        if (roll.quirk() == Quirk.STOLEN_STAGE && roll.stolen() != null) {
            for (String p : grafts(roll.stolen())) if (BossSheet.canAdd(has, p)) return p;
        }
        return BossSheet.of(roll.primary()).pull(has, stage);
    }

    /** "the Acting Head of Pools and Parking" (its own department first). */
    public static String title(Roll roll) {
        List<String> names = new ArrayList<>();
        names.add(DEPARTMENTS.getOrDefault(roll.primary(), roll.primary()));
        for (String c : roll.covers()) names.add(DEPARTMENTS.getOrDefault(c, c));
        String list = names.size() == 1 ? names.get(0)
                : String.join(", ", names.subList(0, names.size() - 1)) + " and " + names.get(names.size() - 1);
        return "the Acting Head of " + list;
    }

    /** What's wrong with a roll (empty: it may spawn). */
    public static List<String> rails(Roll roll) {
        List<String> out = new ArrayList<>();
        Set<String> moves = moves(roll, roll.parts());
        if (moves.size() > BUDGET) out.add("over budget: " + moves.size());
        for (String m : moves) {
            String l = ownerOfMove(roll, m);
            if (l == null) out.add("no level for " + m);
            else if (!l.equals(roll.primary()) && !travels(l, m)) out.add(m + " doesn't travel");
            else if (!l.equals(roll.primary()) && !told(l, m)) out.add(m + " has no tell");
        }
        for (String c : roll.covers()) {
            boolean brings = false;
            for (String m : moves) brings |= c.equals(ownerOfMove(roll, m));
            if (!brings) out.add(c + " brings no move");
        }
        return out;
    }
}
