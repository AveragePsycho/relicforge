package com.jams.relicforge.core.backrooms;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The decor audit (2026-10-25, Jams: "an audit of block placement for things like clocks, posters"): checks what a
 * level hangs and stands where. Pure; {@code DecorPlacementTest} keeps every level clean and
 * {@code tools/backrooms_audit/run.sh} prints it for a bigger sample.
 *
 * <ul>
 *   <li>Something hung on a wall (a clock, a noticeboard, a painting, a sconce, a caged bulb, a payphone, a valve, an
 *       extinguisher, a mirror, a fountain, lockers) has a full wall block behind it: never a door, a doorway, a shop
 *       window or a grille, never open air.</li>
 *   <li>Nothing solid stands right in front of it (a flight of stairs, another wall), so it can be seen.</li>
 *   <li>Something hung from the ceiling (a lamp, a pendant, a fan, an exit sign) has the ceiling over it.</li>
 *   <li>Furniture stands on something.</li>
 * </ul>
 */
public final class DecorAudit {
    private DecorAudit() {}

    static final int[][] DIR = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}}; // N E S W

    /** What the audit found: problems by rule (with up to three example spots "x y z"), and what it looked at. */
    public record Report(Map<String, Integer> problems, Map<String, List<String>> where, Map<String, Integer> placed) {
        public boolean clean() {
            return problems.isEmpty();
        }
    }

    /** Audits {@code regions} by {@code regions} regions from the level's (0, 0), at epochs 0 to {@code epochs} - 1. */
    public static Report run(LevelPlan plan, int regions, int epochs) {
        Report r = new Report(new TreeMap<>(), new TreeMap<>(), new TreeMap<>());
        int h = plan.height(), size = regions * plan.span(), n = size + 2, x0 = -1, z0 = -1;
        for (int ep = 0; ep < epochs; ep++) {
            final int e = ep;
            // Epoch 0 drawn the old way, the later ones with the new generation (rf570).
            Epochs eps = (rx, rz) -> e == 0 ? 0 : e | Epochs.MODERN;
            int[] grid = new int[n * n * h];
            // Chunk by chunk, as the generator draws it.
            for (int cx = Math.floorDiv(x0, 16); cx * 16 < x0 + n; cx++) {
                for (int cz = Math.floorDiv(z0, 16); cz * 16 < z0 + n; cz++) {
                    plan.fill(cx * 16, cz * 16, 16, 16, eps, (x, y, z, t) -> {
                        int lx = x - x0, lz = z - z0;
                        if (y >= 0 && y < h && lx >= 0 && lz >= 0 && lx < n && lz < n) grid[(lx * n + lz) * h + y] = t;
                    });
                }
            }
            for (int x = 1; x < n - 1; x++) {
                for (int z = 1; z < n - 1; z++) {
                    for (int y = 1; y < h - 1; y++) {
                        int t = grid[(x * n + z) * h + y];
                        if (t != Tile.AIR) check(r, grid, n, h, x, y, z, t, x + x0, z + z0, ep);
                    }
                }
            }
        }
        return r;
    }

    static int at(int[] g, int n, int h, int x, int y, int z) {
        if (x < 0 || z < 0 || x >= n || z >= n || y < 0 || y >= h) return Tile.FILLER;
        return g[(x * n + z) * h + y];
    }

    /** What a wall-hung thing may hang on: a full block of wall. */
    static boolean wall(int t) {
        return switch (Tile.kind(t)) {
            case Tile.WALL, Tile.BASEBOARD, Tile.CROWN, Tile.FILLER, Tile.LEDGE, Tile.CONCRETE, Tile.PILLAR, Tile.BRICK, Tile.POOL_TILE,
                 Tile.MALL_WALL, Tile.HOTEL_WALL, Tile.SCHOOL_WALL, Tile.LIBRARY_WALL, Tile.BOOKSHELF, Tile.CHALKBOARD,
                 Tile.BOILER, Tile.CEILING, Tile.HOTEL_CEILING -> true;
            default -> false;
        };
    }

    /** A whole block standing in front of a wall-hung thing, hiding it (small props, rails and belts don't count). */
    static boolean hides(int t) {
        if (Tile.open(t)) return false;
        return switch (Tile.kind(t)) {
            case Tile.AIR, Tile.WATER, Tile.CARPET, Tile.PARTITION, Tile.RAILING, Tile.GLASS_RAIL, Tile.WOOD_RAIL, Tile.PIPES,
                 Tile.PRODUCT, Tile.PROCESS, Tile.MACHINE -> false;
            default -> true;
        };
    }

    /** A short name for a tile, for the report. */
    public static String name(int t) {
        int k = Tile.kind(t), p = Tile.piecePart(t);
        return switch (k) {
            case Tile.SCHOOL_FIXTURE -> "school." + new String[] {"desk", "teacher", "clock", "notices", "fountain", "case", "case_top", "lunch", "hoop", "bell"}[Math.min(p, 9)];
            case Tile.PARKADE_FIXTURE -> "parkade." + new String[] {"wheelstop", "cone", "pay", "extinguisher", "exit", "trolley", "mirror", "bollard", "pipe", "fan"}[Math.min(p, 9)];
            case Tile.HOTEL_FIXTURE -> "hotel." + new String[] {"dumbwaiter", "dumbwaiter_open", "desk", "desk_bell", "keys", "settee", "palm", "palm_top", "luggage", "stanchion"}[Math.min(p, 9)];
            case Tile.MALL_FIXTURE -> "mall." + new String[] {"mannequin", "mannequin_top", "arcade", "arcade_top", "table", "chair", "rack", "counter", "horse", "payphone"}[Math.min(p, 9)];
            case Tile.LIBRARY_FIXTURE -> "library." + new String[] {"table", "chair", "catalogue", "globe", "cart", "desk", "pile", "armchair", "lectern", "ladder"}[Math.min(p, 9)];
            case Tile.OFFICE_FIXTURE -> "office." + new String[] {"clock", "poster", "print", "cork", "whiteboard", "plan", "alarm", "extinguisher", "thermostat", "switch"}[Math.min(p, 9)];
            case Tile.LOBBY_FURNITURE -> "office." + new String[] {"filing", "cooler", "vending", "vending_top", "copier", "boxes", "stacked", "coat", "bin", "fern"}[Math.min(p, 9)];
            case Tile.HOTEL_PAINTING -> "hotel.painting";
            case Tile.SCONCE -> "sconce";
            case Tile.CAGED_LAMP -> "caged_lamp";
            case Tile.VALVE -> "valve";
            case Tile.PIPES -> "pipes";
            case Tile.LOCKER -> "locker";
            case Tile.CHALKBOARD -> "chalkboard";
            case Tile.SODIUM_LAMP -> "sodium_lamp";
            case Tile.CHANDELIER -> "chandelier";
            case Tile.PENDANT -> "pendant";
            case Tile.AIR -> "air";
            default -> "kind" + k + (k >= 67 ? "." + p : "");
        };
    }

    /** The way a wall-hung thing faces (out of its wall), or -1 if it isn't one. */
    public static int wallFacing(int t) {
        int k = Tile.kind(t), p = Tile.piecePart(t), v = Tile.variant(t);
        return switch (k) {
            case Tile.SCHOOL_FIXTURE -> p == Tile.SCH_CLOCK || p == Tile.SCH_NOTICES || p == Tile.SCH_HOOP || p == Tile.SCH_BELL || p == Tile.SCH_FOUNTAIN ? v & 3 : -1;
            case Tile.PARKADE_FIXTURE -> p == Tile.PK_EXTINGUISHER || p == Tile.PK_MIRROR ? v & 3 : -1;
            case Tile.MALL_FIXTURE -> p == Tile.FIX_PAYPHONE ? v & 3 : -1;
            case Tile.HOTEL_FIXTURE -> p == Tile.LOBBY_KEYS ? v & 3 : -1;
            case Tile.OFFICE_FIXTURE, Tile.HOTEL_PAINTING, Tile.SCONCE, Tile.CAGED_LAMP, Tile.VALVE, Tile.PIPES, Tile.LOCKER -> v & 3;
            default -> -1;
        };
    }

    static boolean hungFromCeiling(int t) {
        int k = Tile.kind(t), p = Tile.piecePart(t);
        return k == Tile.SODIUM_LAMP || k == Tile.PENDANT || k == Tile.CHANDELIER && (Tile.variant(t) & Tile.HUNG) == 0
                || k == Tile.PARKADE_FIXTURE && (p == Tile.PK_EXIT || p == Tile.PK_FAN || p == Tile.PK_PIPE);
    }

    static boolean standsOnFloor(int t) {
        int k = Tile.kind(t), p = Tile.piecePart(t);
        return switch (k) {
            case Tile.DESK, Tile.CHAIR, Tile.HOTEL_FURNITURE, Tile.LOUNGER, Tile.LOBBY_FURNITURE -> true;
            case Tile.MACHINE -> p != Tile.MACH_PRESS_RAM && p != Tile.MACH_PRESS_HEAD && p != Tile.MACH_DRILL_HEAD; // a press's ram rides over the belt
            case Tile.SCHOOL_FIXTURE -> p == Tile.SCH_DESK || p == Tile.SCH_TEACHER || p == Tile.SCH_CASE || p == Tile.SCH_LUNCH;
            case Tile.LIBRARY_FIXTURE -> p != Tile.LIB_LADDER;
            case Tile.PARKADE_FIXTURE -> p == Tile.PK_WHEELSTOP || p == Tile.PK_CONE || p == Tile.PK_PAY || p == Tile.PK_TROLLEY || p == Tile.PK_BOLLARD;
            case Tile.MALL_FIXTURE -> p == Tile.FIX_MANNEQUIN || p == Tile.FIX_ARCADE || p == Tile.FIX_TABLE || p == Tile.FIX_CHAIR || p == Tile.FIX_RACK || p == Tile.FIX_COUNTER;
            case Tile.MALL_DECOR -> p == Tile.DECOR_BENCH || p == Tile.DECOR_BIN || p == Tile.DECOR_DIRECTORY || p == Tile.DECOR_PALM || p == Tile.DECOR_WET_FLOOR;
            case Tile.HOTEL_FIXTURE -> p == Tile.LOBBY_DESK || p == Tile.LOBBY_DESK_BELL || p == Tile.LOBBY_SETTEE || p == Tile.LOBBY_PALM || p == Tile.LOBBY_LUGGAGE || p == Tile.LOBBY_STANCHION;
            default -> false;
        };
    }

    static void check(Report r, int[] g, int n, int h, int x, int y, int z, int t, int wx, int wz, int ep) {
        int f = wallFacing(t);
        if (f >= 0) {
            String nm = name(t);
            r.placed().merge(nm, 1, Integer::sum);
            int[] d = DIR[f];
            int behind = at(g, n, h, x - d[0], y, z - d[1]);
            int front = at(g, n, h, x + d[0], y, z + d[1]);
            // Lockers stand in banks: a locker may stand against the next one's side round a corner.
            if (!wall(behind) && !(Tile.kind(t) == Tile.LOCKER && Tile.kind(behind) == Tile.LOCKER))
                flag(r, nm + " has no wall behind it (" + name(behind) + ")", wx, y, wz, ep);
            // Pipes run on round a corner into the next wall's pipes; that's the corner, not a pipe buried.
            if (hides(front) && !(Tile.kind(t) == Tile.PIPES && Tile.kind(front) == Tile.PIPES))
                flag(r, nm + " is hidden behind " + name(front), wx, y, wz, ep);
        }
        if (Tile.kind(t) == Tile.CHALKBOARD) {
            int[] d = DIR[Tile.variant(t) & 3];
            r.placed().merge("chalkboard", 1, Integer::sum);
            int front = at(g, n, h, x + d[0], y, z + d[1]);
            if (hides(front)) flag(r, "chalkboard is hidden behind " + name(front), wx, y, wz, ep);
        }
        if (hungFromCeiling(t)) {
            String nm = name(t);
            r.placed().merge(nm, 1, Integer::sum);
            int up = at(g, n, h, x, y + 1, z);
            if (Tile.open(up) && Tile.kind(up) != Tile.CHAIN) flag(r, nm + " hangs from nothing", wx, y, wz, ep);
        }
        if (standsOnFloor(t)) {
            r.placed().merge(name(t), 1, Integer::sum);
            if (Tile.kind(at(g, n, h, x, y - 1, z)) == Tile.AIR) flag(r, name(t) + " floats over air", wx, y, wz, ep);
        }
    }

    static void flag(Report r, String rule, int x, int y, int z, int ep) {
        r.problems().merge(rule, 1, Integer::sum);
        List<String> l = r.where().computeIfAbsent(rule, k -> new ArrayList<>());
        if (l.size() < 3) l.add(x + " " + y + " " + z + (ep > 0 ? " epoch " + ep : ""));
    }
}
