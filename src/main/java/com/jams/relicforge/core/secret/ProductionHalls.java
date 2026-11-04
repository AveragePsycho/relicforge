package com.jams.relicforge.core.secret;

import com.jams.relicforge.core.secret.FloorLayout.Department;
import com.jams.relicforge.core.secret.ResearchPlan.Kind;
import java.util.ArrayList;
import java.util.List;

/**
 * The production halls (Jams 2026-11-02, the alien lab step 4): a department's biggest room sunk into a pit with a
 * railed catwalk round it at the door's level and a stair down, and a line running the length of the pit. Robotics
 * builds defenders (the alarm's reinforcements walk off its end), Runics etches rune blocks, Biology carries specimen
 * vats round an overhead track. The parts riding a line are display-only (secret.ProductionLines moves them); the
 * plan only lays the hall, the machines along the line, its power valve and the path. Pure.
 */
final class ProductionHalls {
    private ProductionHalls() {}

    static final int FLOOR = ResearchPlan.FLOOR, PIT = FLOOR - 4;

    /** The line each department runs, or null. */
    static String kind(Department d) {
        return switch (d) {
            case ROBOTICS -> "defender";
            case RUNICS -> "rune";
            case BIOLOGY -> "specimen";
            default -> null;
        };
    }

    /** Builds the hall in {@code room}; false if it's too small (it's furnished as a store instead). */
    static boolean build(ResearchPlan p, Department d, FloorLayout.Room room, int wx, int wz) {
        String kind = kind(d);
        int c = FloorLayout.CELL;
        int x0 = wx + room.c0() * c + 1, z0 = wz + room.r0() * c + 1, x1 = wx + (room.c1() + 1) * c - 2, z1 = wz + (room.r1() + 1) * c - 2;
        if (kind == null || Math.max(x1 - x0, z1 - z0) < 28 || Math.min(x1 - x0, z1 - z0) < 12) return false;
        Hall h = new Hall(x0, z0, x1, z1, ResearchRooms.TALL);
        Kind floor = ResearchRooms.floor(d);
        int U = h.U, V = h.V, mid = V / 2;
        // The pit, four down, inside a catwalk two wide.
        for (int u = 2; u <= U - 2; u++) for (int v = 2; v <= V - 2; v++) {
            for (int y = PIT + 1; y <= FLOOR; y++) h.set(p, u, y, v, Kind.AIR);
            h.set(p, u, PIT, v, floor);
        }
        // Rails along the catwalk's edge, but where the stair comes up.
        for (int u = 1; u <= U - 1; u++) for (int v = 1; v <= V - 1; v++) {
            if (!(u == 1 || u == U - 1 || v == 1 || v == V - 1)) continue;
            if (u == 1 && v >= 2 && v <= 3) continue;
            h.set(p, u, FLOOR + 1, v, Kind.RAIL);
        }
        // The stair down, two wide, in the corner by the line's head.
        for (int k = 0; k < 3; k++) for (int v = 2; v <= 3; v++) {
            int y = FLOOR - 1 - k;
            for (int f = PIT + 1; f < y; f++) h.set(p, 2 + k, f, v, floor);
            h.step(p, 2 + k, y, v);
            for (int a = y + 1; a <= FLOOR; a++) h.set(p, 2 + k, a, v, Kind.AIR);
        }
        int a = 7, b = U - 6, ceil = ResearchRooms.TALL;
        // The power: a valve at the line's head, a conduit up from it and along the ceiling over the line.
        int[] valve = h.at(a - 2, PIT + 1, mid);
        h.set(p, a - 2, PIT + 1, mid, Kind.LINE_VALVE);
        h.set(p, a - 2, PIT + 2, mid, Kind.JUNCTION);
        for (int y = PIT + 3; y < ceil; y++) h.set(p, a - 2, y, mid, Kind.STRIP);
        for (int u = a - 2; u <= b + 2; u++) h.set(p, u, ceil - 1, mid + 2, Kind.STRIP);
        List<double[]> path = new ArrayList<>();
        double change;
        int[] end = h.at(b + 2, PIT + 1, mid);
        switch (kind) {
            case "defender" -> {
                // Chutes drop parts onto the belt, cradles fit limbs, the finished defender steps off onto a pad.
                for (int u = a; u <= b; u++) {
                    h.set(p, u, PIT + 1, mid, Kind.BELT);
                    if ((u - a) % 5 == 1) h.set(p, u, ceil - 1, mid, Kind.CHUTE);
                    if ((u - a) % 4 == 2) { h.set(p, u, PIT + 1, mid - 1, Kind.ASSEMBLER); h.set(p, u, PIT + 1, mid + 1, Kind.ASSEMBLER); }
                    h.set(p, u, PIT, mid - 2, u % 2 == 0 ? Kind.HAZARD : Kind.HAZARD_DARK);
                    h.set(p, u, PIT, mid + 2, u % 2 == 1 ? Kind.HAZARD : Kind.HAZARD_DARK);
                }
                h.set(p, b + 2, PIT, mid, Kind.DOCK);
                h.set(p, b + 2, ceil, mid, Kind.LIGHT);
                path.add(h.centre(a, PIT + 1.5, mid));
                path.add(h.centre(b, PIT + 1.5, mid));
                change = (b - a) * 0.55;
            }
            case "rune" -> {
                // Blank stone in at the head, lathes etching along the belt, finished runes racked at the end.
                h.set(p, a, ceil - 1, mid, Kind.CHUTE);
                for (int u = a; u <= b; u++) {
                    h.set(p, u, PIT + 1, mid, Kind.BELT);
                    if ((u - a) % 4 == 3) { h.set(p, u, PIT + 1, mid - 1, Kind.LATHE); h.set(p, u, PIT + 1, mid + 1, Kind.LATHE); }
                }
                for (int v = mid - 1; v <= mid + 1; v++) for (int y = PIT + 1; y <= PIT + 3; y++) h.set(p, b + 2, y, v, y == PIT + 2 ? Kind.RUNE : Kind.SAMPLES);
                path.add(h.centre(a, PIT + 1.5, mid));
                path.add(h.centre(b, PIT + 1.5, mid));
                change = 4;
            }
            default -> {
                // Vats hung from a track round the hall's ceiling, stopping over the stations below.
                int lo = mid - 2, hi = mid + 2;
                for (int u = a - 1; u <= b + 1; u++) { h.set(p, u, ceil - 1, lo, Kind.BEAM); h.set(p, u, ceil - 1, hi, Kind.BEAM); }
                for (int v = lo; v <= hi; v++) { h.set(p, a - 1, ceil - 1, v, Kind.BEAM); h.set(p, b + 1, ceil - 1, v, Kind.BEAM); }
                for (int u = a + 2; u <= b - 2; u += 5) for (int v : new int[] {lo - 1, hi + 1}) {
                    h.set(p, u, PIT + 1, v, Kind.VAT);
                    h.set(p, u, PIT + 2, v, Kind.VAT_TOP);
                    h.set(p, u, PIT + 3, v, Kind.JUNCTION);
                }
                double y = ceil - 2.6;
                path.add(h.centre(a - 1, y, lo));
                path.add(h.centre(b + 1, y, lo));
                path.add(h.centre(b + 1, y, hi));
                path.add(h.centre(a - 1, y, hi));
                path.add(h.centre(a - 1, y, lo));
                change = -1;
            }
        }
        int[] lo = h.at(0, PIT, 0), hi = h.at(U, ceil, V);
        int[] box = {Math.min(lo[0], hi[0]), PIT, Math.min(lo[2], hi[2]), Math.max(lo[0], hi[0]), ceil, Math.max(lo[2], hi[2])};
        p.lineAt(new ResearchPlan.Line(kind, path, change, valve, end, h.yaw(), box));
        // "A working lab" step 3: the hopper the line's finished pieces drop into, at its end on the pit floor, and the
        // machine's writ cut along the catwalk floor beside the line (the far side from the stair).
        int[] out = switch (kind) {
            case "defender" -> h.at(b + 2, PIT + 1, mid + 2);
            case "rune" -> h.at(b + 1, PIT + 1, mid + 2);
            default -> h.at(b + 2, PIT + 1, mid);
        };
        int[] w0 = h.at(a, FLOOR, V), w1 = h.at(b, FLOOR, V);
        p.machineAt(out, w0[0], w0[2], w1[0], w1[2]);
        return true;
    }

    /** A hall's own frame: u along its length, v across it, from its first inside corner. */
    static final class Hall {
        final int x0, z0, U, V;
        final boolean alongX;

        Hall(int x0, int z0, int x1, int z1, int ceil) {
            this.x0 = x0;
            this.z0 = z0;
            alongX = x1 - x0 >= z1 - z0;
            U = alongX ? x1 - x0 : z1 - z0;
            V = alongX ? z1 - z0 : x1 - x0;
        }

        int[] at(int u, int y, int v) {
            return alongX ? new int[] {x0 + u, y, z0 + v} : new int[] {x0 + v, y, z0 + u};
        }

        double[] centre(double u, double y, double v) {
            return alongX ? new double[] {x0 + u + 0.5, y, z0 + v + 0.5} : new double[] {x0 + v + 0.5, y, z0 + u + 0.5};
        }

        void set(ResearchPlan p, int u, int y, int v, Kind k) {
            int[] w = at(u, y, v);
            p.set(w[0], y, w[2], k);
        }

        /** A stair step climbing back toward the catwalk (toward u = 0). */
        Kind get(ResearchPlan p, int u, int y, int v) {
            int[] w = at(u, y, v);
            return p.at(w[0], y, w[2]);
        }

        void step(ResearchPlan p, int u, int y, int v) {
            int[] w = at(u, y, v);
            p.stepAt(w[0], y, w[2], alongX ? 3 : 0);
        }

        /** Facing on down the line (+u). */
        float yaw() {
            return alongX ? 270f : 0f;
        }
    }
}
