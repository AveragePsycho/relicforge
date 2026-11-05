package com.jams.relicforge.core.secret;

import com.jams.relicforge.core.secret.FloorLayout.Department;
import com.jams.relicforge.core.secret.ResearchPlan.Kind;
import java.util.ArrayList;
import java.util.List;

/**
 * "A working lab" step 4 (Jams 2026-11-04, "large multiblock is the aesthetic"): the room machines that aren't
 * production lines, each filling its room wall to wall. Physics's lens array: two rings of lenses on struts round a
 * beam column, capacitor banks at both ends feeding them, the beam rising out of a floor cradle into a collector. The
 * Linguistics loom press: eight looms in two rows feeding a belt into a seven-square press. And one smaller machine in
 * another room of each department (capacitors, a typesetter, an incubator, an attuner, a test rig). Each carries its
 * writ in the floor walkway and (but the beam and the capacitors) an output hopper; secret.FloorWorks runs them off the
 * mains. Pure.
 */
final class LabWorks {
    private LabWorks() {}

    static final int FLOOR = ResearchPlan.FLOOR;

    /** The small machine each department runs, or null. */
    static String small(Department d) {
        return switch (d) {
            case PHYSICS -> "capacitor";
            case LINGUISTICS -> "typesetter";
            case BIOLOGY -> "incubator";
            case RUNICS -> "attuner";
            case ROBOTICS -> "test_rig";
            default -> null;
        };
    }

    private static int[] bounds(FloorLayout.Room room, int wx, int wz) {
        int c = FloorLayout.CELL;
        return new int[] {wx + room.c0() * c + 1, wz + room.r0() * c + 1, wx + (room.c1() + 1) * c - 2, wz + (room.r1() + 1) * c - 2};
    }

    private static int[] box(ProductionHalls.Hall h, int ceil) {
        int[] lo = h.at(0, FLOOR, 0), hi = h.at(h.U, ceil, h.V);
        return new int[] {Math.min(lo[0], hi[0]), FLOOR, Math.min(lo[2], hi[2]), Math.max(lo[0], hi[0]), ceil, Math.max(lo[2], hi[2])};
    }

    /** A lit conduit under the ceiling (a strip only goes on something solid, so an alloy run first). */
    private static void lit(ResearchPlan p, ProductionHalls.Hall h, int u, int y, int v) {
        h.set(p, u, y, v, Kind.FRAME);
        h.set(p, u, y, v, Kind.STRIP);
    }

    /** The writ along the walkway at the room's far side (v = V - rows + 1 .. V), from u0 to u1. */
    private static void works(ResearchPlan p, ProductionHalls.Hall h, ResearchPlan.Works w, int u0, int u1, int rows) {
        int[] a = h.at(u0, FLOOR, h.V - rows + 1), b = h.at(u1, FLOOR, h.V);
        p.worksAt(w, a[0], a[2], b[0], b[2]);
    }

    // --- Physics: the lens array ---------------------------------------------------------------------------

    /** Builds the lens array in {@code room} (a 3x2); false if it's too small. */
    static boolean beam(ResearchPlan p, Department d, FloorLayout.Room room, int wx, int wz) {
        int[] r = bounds(room, wx, wz);
        if (Math.max(r[2] - r[0], r[3] - r[1]) < 28 || Math.min(r[2] - r[0], r[3] - r[1]) < 17) return false;
        int ceil = ResearchRooms.TALL;
        ProductionHalls.Hall h = new ProductionHalls.Hall(r[0], r[1], r[2], r[3], ceil);
        int U = h.U, V = h.V, cu = U / 2, cv = V / 2, F = FLOOR;
        double r1 = Math.min(6.5, cv - 2.5), r2 = r1 - 2.5;
        List<int[]> parts = new ArrayList<>();
        // The floor: a hazard ring round the cradle, spokes out to the struts, a ring of inlay at their feet.
        for (int u = 2; u <= U - 2; u++) for (int v = 2; v <= V - 2; v++) {
            double dd = Math.hypot(u - cu, v - cv), ang = Math.atan2(v - cv, u - cu);
            if (dd >= 2.5 && dd < 3.5) h.set(p, u, F, v, Math.floorMod((int) Math.floor(ang / (Math.PI / 8)), 2) == 0 ? Kind.HAZARD : Kind.HAZARD_DARK);
            else if (dd >= r1 - 0.5 && dd < r1 + 0.5) h.set(p, u, F, v, Kind.INLAY);
            else if (dd >= 3.5 && dd < r1 - 0.5 && Math.abs(Math.sin(4 * ang)) * dd < 0.5) h.set(p, u, F, v, Kind.INLAY);
            // Ceiling girders: a ring over each ring of lenses.
            if (Math.abs(dd - r1) < 0.5 || Math.abs(dd - r2) < 0.5) h.set(p, u, ceil - 1, v, Kind.BEAM);
        }
        // The bus: from the capacitor banks along the ceiling into the collector (and on to the Core, the lift's charge).
        for (int u = 3; u <= U - 3; u++) lit(p, h, u, ceil - 1, cv);
        // The cradle the beam rises from: a lamp in the floor, steel round it, the column itself left open.
        h.set(p, cu, F, cv, Kind.LIGHT);
        for (int du = -1; du <= 1; du++) for (int dv = -1; dv <= 1; dv++) {
            if (du == 0 && dv == 0) continue;
            boolean corner = du != 0 && dv != 0;
            h.set(p, cu + du, F + 1, cv + dv, corner ? Kind.FRAME : Kind.JUNCTION);
            h.set(p, cu + du, ceil - 1, cv + dv, corner ? Kind.CAP : Kind.JUNCTION);
        }
        for (int y = F + 1; y < ceil - 1; y++) h.set(p, cu, y, cv, Kind.AIR);
        h.set(p, cu, ceil - 1, cv, Kind.LENS);
        // The lower ring: eight struts floor to ceiling, a lens on each at head height, turned on the column.
        for (int a = 0; a < 8; a++) {
            double t = a * Math.PI / 4;
            int u = cu + (int) Math.round(r1 * Math.cos(t)), v = cv + (int) Math.round(r1 * Math.sin(t));
            for (int y = F + 1; y <= F + 3; y++) h.set(p, u, y, v, Kind.FRAME);
            h.set(p, u, F + 4, v, Kind.LENS);
            h.set(p, u, F + 5, v, Kind.JUNCTION);
            for (int y = F + 6; y < ceil; y++) h.set(p, u, y, v, Kind.FRAME);
            parts.add(h.at(u, F + 4, v));
        }
        // The upper ring: eight lenses hung from the girder between them.
        for (int a = 0; a < 8; a++) {
            double t = (a + 0.5) * Math.PI / 4;
            int u = cu + (int) Math.round(r2 * Math.cos(t)), v = cv + (int) Math.round(r2 * Math.sin(t));
            h.set(p, u, F + 7, v, Kind.LENS);
            for (int y = F + 8; y < ceil; y++) h.set(p, u, y, v, Kind.FRAME);
            parts.add(h.at(u, F + 7, v));
        }
        // Capacitor banks filling both ends: stacks in rows, each on a steel foot with a junction cap.
        int reach = (int) Math.ceil(r1) + 2;
        for (int u = 3; u <= U - 3; u += 2) {
            if (Math.abs(u - cu) <= reach) continue;
            for (int v = 3; v <= V - 3; v += 3) {
                h.set(p, u, F + 1, v, Kind.FRAME);
                for (int y = F + 2; y <= F + 4; y++) h.set(p, u, y, v, Kind.TANK);
                h.set(p, u, F + 5, v, Kind.JUNCTION);
                for (int y = F + 6; y < ceil - 1; y++) h.set(p, u, y, v, Kind.CHAIN);
            }
            for (int v = 3; v <= V - 3; v++) lit(p, h, u, ceil - 1, v);
        }
        int[] focus = h.at(cu, F + 1, cv);
        works(p, h, new ResearchPlan.Works("beam", box(h, ceil), null, focus, parts), 3, U - 3, 2);
        return true;
    }

    // --- Linguistics: the loom press ---------------------------------------------------------------------

    /** Builds the loom press in {@code room} (a 3x2); false if it's too small. */
    static boolean press(ResearchPlan p, Department d, FloorLayout.Room room, int wx, int wz) {
        int[] r = bounds(room, wx, wz);
        if (Math.max(r[2] - r[0], r[3] - r[1]) < 28 || Math.min(r[2] - r[0], r[3] - r[1]) < 17) return false;
        int ceil = ResearchRooms.TALL;
        ProductionHalls.Hall h = new ProductionHalls.Hall(r[0], r[1], r[2], r[3], ceil);
        int U = h.U, V = h.V, cv = V / 2, F = FLOOR;
        int pu0 = U - 9, pu1 = U - 3, pc = (pu0 + pu1) / 2;
        List<int[]> parts = new ArrayList<>();
        // The press: a seven-square bed, four columns to the ceiling, a crosshead, the platen hung over the mould, a ram.
        for (int u = pu0; u <= pu1; u++) for (int v = cv - 3; v <= cv + 3; v++) {
            boolean edge = u == pu0 || u == pu1 || v == cv - 3 || v == cv + 3, corner = (u == pu0 || u == pu1) && (v == cv - 3 || v == cv + 3);
            h.set(p, u, F + 1, v, Kind.FRAME);
            if (corner) for (int y = F + 2; y < ceil; y++) h.set(p, u, y, v, Kind.FRAME);
            if (edge) h.set(p, u, F + 7, v, Kind.FRAME);
            if (edge && !corner) h.set(p, u, F + 2, v, (u + v) % 2 == 0 ? Kind.HAZARD : Kind.HAZARD_DARK);
        }
        for (int u = pc - 1; u <= pc + 1; u++) for (int v = cv - 1; v <= cv + 1; v++) {
            boolean mid = u == pc && v == cv;
            h.set(p, u, F + 2, v, mid ? Kind.GRINDER : Kind.SEAM);   // the mould, the die in it
            h.set(p, u, F + 5, v, Kind.CAP);                         // the platen
            h.set(p, u, F + 6, v, mid ? Kind.JUNCTION : Kind.FRAME);
        }
        for (int u = pu0 + 1; u < pu1; u++) { h.set(p, u, F + 7, cv, Kind.FRAME); }
        for (int v = cv - 3; v <= cv + 3; v++) h.set(p, pc, F + 7, v, Kind.FRAME);
        for (int y = F + 8; y < ceil; y++) h.set(p, pc, y, cv, Kind.FRAME);
        // The feed: a belt down the middle into the bed.
        for (int u = 3; u < pu0; u++) h.set(p, u, F + 1, cv, Kind.BELT);
        // Eight looms, four a side: warp chains up to a roller between steel uprights, a short belt to the feed.
        for (int side : new int[] {-1, 1}) {
            int vr = cv + side * 4;
            for (int ua = 3; ua + 2 < pu0 - 1; ua += 4) {
                for (int u = ua; u <= ua + 2; u++) {
                    h.set(p, u, F + 1, vr, Kind.LOOM);
                    for (int y = F + 2; y <= F + 4; y++) h.set(p, u, y, vr, Kind.CHAIN);
                }
                for (int u = ua; u <= ua + 2; u++) h.set(p, u, F + 5, vr, Kind.BEAM);
                for (int y = F + 1; y <= F + 6; y++) { h.set(p, ua - 1, y, vr, Kind.FRAME); h.set(p, ua + 3, y, vr, Kind.FRAME); }
                h.set(p, ua + 1, ceil - 1, vr, Kind.CHUTE);
                for (int v = Math.min(vr, cv) + 1; v < Math.max(vr, cv); v++) h.set(p, ua + 1, F + 1, v, Kind.BELT);
                parts.add(h.at(ua + 1, F + 1, vr));
            }
            // Stock racks along the wall behind each row.
            int vw = side < 0 ? 2 : V - 2;
            for (int u = 3; u < pu0 - 1; u++) {
                h.set(p, u, F + 1, vw, Kind.CABINET);
                if (u % 2 == 1) h.set(p, u, F + 2, vw, Kind.SAMPLES);
            }
        }
        // Overhead: the House's lines in over the looms.
        for (int u = 2; u <= pu1; u++) { lit(p, h, u, ceil - 1, cv - 4); lit(p, h, u, ceil - 1, cv + 4); }
        int[] out = h.at(U - 2, F + 1, cv);
        int[] focus = h.at(pc, F + 2, cv);
        works(p, h, new ResearchPlan.Works("press", box(h, ceil), out, focus, parts), 3, pu0 - 2, 2);
        return true;
    }

    // --- the smaller machines ------------------------------------------------------------------------------

    /** Builds the department's smaller machine in {@code room} (two or four cells); false if it has none. */
    static boolean small(ResearchPlan p, Department d, FloorLayout.Room room, int wx, int wz) {
        String kind = small(d);
        int[] r = bounds(room, wx, wz);
        if (kind == null || Math.max(r[2] - r[0], r[3] - r[1]) < 17 || Math.min(r[2] - r[0], r[3] - r[1]) < 8) return false;
        int ceil = ResearchRooms.LOW, F = FLOOR;
        ProductionHalls.Hall h = new ProductionHalls.Hall(r[0], r[1], r[2], r[3], ceil);
        int U = h.U, V = h.V, top = V - 2;   // (the far walkway keeps the writ)
        List<int[]> parts = new ArrayList<>();
        int[] out = h.at(U - 2, F + 1, 2);
        switch (kind) {
            case "capacitor" -> {
                // (Jams 2026-11-05, fewer repeated units) A coil column in the middle, vessels of different heights
                // round it three out, each bussed to the coil overhead; they arc to it while they hold a charge.
                out = null;
                int cu = U / 2, cv = (2 + top) / 2;
                h.set(p, cu, F, cv, Kind.PLINTH);
                for (int y = F + 1; y < ceil; y++) { if (y % 2 == 0) h.set(p, cu, y, cv, Kind.JUNCTION); else lit(p, h, cu, y, cv); }
                parts.add(h.at(cu, F + 2, cv));
                int[][] at = {{cu - 3, cv}, {cu + 3, cv}, {cu, cv - 3}, {cu, cv + 3}, {cu - 6, cv - 1}, {cu + 6, cv + 1}};
                int[] tall = {4, 2, 3, 1, 3, 2};
                for (int i = 0; i < at.length; i++) {
                    int u = at[i][0], v = at[i][1];
                    if (u < 2 || u > U - 3 || v < 2 || v > top) continue;
                    for (int y = F + 1; y <= F + tall[i]; y++) h.set(p, u, y, v, Kind.TANK);
                    h.set(p, u, F + tall[i] + 1, v, Kind.JUNCTION);
                    parts.add(h.at(u, F + tall[i] + 1, v));
                    for (int y = F + tall[i] + 2; y < ceil; y++) h.set(p, u, y, v, Kind.FRAME);
                    for (int k = Math.min(u, cu); k <= Math.max(u, cu); k++) if (h.get(p, k, ceil - 1, v) == Kind.AIR) h.set(p, k, ceil - 1, v, Kind.BEAM);
                    for (int k = Math.min(v, cv); k <= Math.max(v, cv); k++) if (h.get(p, cu, ceil - 1, k) == Kind.AIR) h.set(p, cu, ceil - 1, k, Kind.BEAM);
                }
            }
            case "typesetter" -> {
                // One composing stone down the room, a type-case tower at each end, a single setting head on a bridge.
                int cv = (2 + top) / 2;
                for (int u = 5; u <= U - 6; u++) {
                    for (int v = cv - 1; v <= cv + 1; v++) { h.set(p, u, F + 1, v, Kind.FRAME); h.set(p, u, F + 2, v, Kind.PLINTH); }
                    lit(p, h, u, F + 1, cv - 1);
                }
                for (int u0 : new int[] {2, U - 5}) for (int u = u0; u <= u0 + 1; u++) for (int v = cv - 1; v <= cv + 1; v++)
                    for (int y = F + 1; y < ceil; y++) h.set(p, u, y, v, y == ceil - 1 ? Kind.FRAME : (y + u + v) % 3 == 0 ? Kind.SAMPLES : Kind.CABINET);
                int bu = 5 + Math.floorMod(r[0] * 7 + r[1] * 3, Math.max(1, U - 11));
                for (int v = 2; v <= top; v++) h.set(p, bu, ceil - 1, v, Kind.BEAM);
                for (int v : new int[] {2, top}) for (int y = F + 1; y < ceil - 1; y++) h.set(p, bu, y, v, Kind.FRAME);
                h.set(p, bu, F + 3, cv, Kind.LOOM);
                h.set(p, bu, F + 4, cv, Kind.FRAME);
                parts.add(h.at(bu, F + 3, cv));
                for (int u : new int[] {4, U - 6}) { h.set(p, u, F + 1, cv - 2, Kind.CONSOLE); parts.add(h.at(u, F + 1, cv - 2)); }
                for (int u = 2; u <= U - 4; u++) lit(p, h, u, ceil - 1, cv);
            }
            case "incubator" -> {
                // Pods round a chiller housing with a vessel each side, every pod's cap piped back to it.
                int cu = U / 2, cv = (2 + top) / 2;
                for (int u = cu - 1; u <= cu + 1; u++) for (int v = cv - 1; v <= cv + 1; v++) for (int y = F + 1; y < ceil; y++) h.set(p, u, y, v, Kind.FRAME);
                for (int u = cu - 1; u <= cu + 1; u++) lit(p, h, u, F + 2, cv - 1);
                for (int du : new int[] {-2, 2}) {
                    for (int y = F + 1; y <= F + (du < 0 ? 3 : 4); y++) h.set(p, cu + du, y, cv, Kind.TANK);
                    h.set(p, cu + du, F + (du < 0 ? 4 : 5), cv, Kind.JUNCTION);
                }
                int[][] pods = {{cu - 5, cv - 2}, {cu - 5, cv + 2}, {cu + 5, cv - 2}, {cu + 5, cv + 2}, {cu - 2, cv - 3}, {cu + 2, cv + 3}, {cu - 8, cv}, {cu + 8, cv}};
                for (int[] q : pods) {
                    int u = q[0], v = q[1];
                    if (u < 2 || u > U - 3 || v < 2 || v > top || (u == U - 2 && v == 2)) continue;
                    h.set(p, u, F, v, Kind.PLINTH);
                    h.set(p, u, F + 1, v, Kind.VAT);
                    h.set(p, u, F + 2, v, Kind.VAT_TOP);
                    h.set(p, u, F + 3, v, Kind.JUNCTION);
                    parts.add(h.at(u, F + 2, v));
                    int y = ceil - 1;
                    for (int k = F + 4; k < y; k++) h.set(p, u, k, v, Kind.FRAME);
                    for (int k = Math.min(u, cu); k <= Math.max(u, cu); k++) if (h.get(p, k, y, v) == Kind.AIR) h.set(p, k, y, v, Kind.BEAM);
                    for (int k = Math.min(v, cv); k <= Math.max(v, cv); k++) if (h.get(p, cu, y, k) == Kind.AIR) h.set(p, cu, y, k, Kind.BEAM);
                }
            }
            case "attuner" -> {
                // A raised dais with a lens on it, eight posts round it each carrying a lathe turned on the lens, a ring
                // girder over them and a second lens hung over the first; lathe benches along the walls.
                int cu = U / 2, cv = (2 + top) / 2;
                double rad = Math.min(5, Math.min(cu, cv) - 3);
                if (rad >= 3) {
                    for (int u = 2; u <= U - 2; u++) for (int v = 2; v <= top; v++) {
                        double dd = Math.hypot(u - cu, v - cv);
                        if (dd <= 2.5) h.set(p, u, F + 1, v, Kind.PLINTH);
                        else if (dd < 3.5) h.set(p, u, F, v, Kind.INLAY);
                        if (Math.abs(dd - rad) < 0.5) h.set(p, u, ceil - 1, v, Kind.BEAM);
                    }
                    h.set(p, cu, F + 2, cv, Kind.FRAME);
                    h.set(p, cu, F + 3, cv, Kind.LENS);
                    for (int du = -1; du <= 1; du++) for (int dv = -1; dv <= 1; dv++) h.set(p, cu + du, ceil - 1, cv + dv, du == 0 && dv == 0 ? Kind.LENS : Kind.JUNCTION);
                    for (int k = 0; k < 8; k++) {
                        double t = k * Math.PI / 4;
                        int u = cu + (int) Math.round(rad * Math.cos(t)), v = cv + (int) Math.round(rad * Math.sin(t));
                        for (int y = F + 1; y <= F + 3; y++) h.set(p, u, y, v, Kind.PILLAR);
                        h.set(p, u, F + 4, v, Kind.LATHE);
                        parts.add(h.at(u, F + 4, v));
                    }
                } else {
                    // (a narrow room: the dais with four lathe posts at its corners, a girder square over them)
                    for (int u = cu - 1; u <= cu + 1; u++) for (int v = cv - 1; v <= cv + 1; v++) h.set(p, u, F + 1, v, Kind.PLINTH);
                    h.set(p, cu, F + 2, cv, Kind.LENS);
                    for (int du : new int[] {-2, 2}) for (int dv : new int[] {-2, 2}) {
                        int u = cu + du, v = cv + dv;
                        for (int y = F + 1; y <= F + 2; y++) h.set(p, u, y, v, Kind.PILLAR);
                        h.set(p, u, F + 3, v, Kind.LATHE);
                        parts.add(h.at(u, F + 3, v));
                    }
                    for (int u = cu - 2; u <= cu + 2; u++) { h.set(p, u, ceil - 1, cv - 2, Kind.BEAM); h.set(p, u, ceil - 1, cv + 2, Kind.BEAM); }
                    for (int v = cv - 2; v <= cv + 2; v++) { h.set(p, cu - 2, ceil - 1, v, Kind.BEAM); h.set(p, cu + 2, ceil - 1, v, Kind.BEAM); }
                    h.set(p, cu, ceil - 1, cv, Kind.LENS);
                    for (int u = cu - 1; u <= cu + 1; u += 2) h.set(p, u, ceil - 1, cv, Kind.BEAM);
                    // A tool bench at each end of the room.
                    for (int u : new int[] {3, U - 4}) {
                        h.set(p, u, F + 1, cv, Kind.CONSOLE);
                        for (int y = F + 1; y < ceil; y++) h.set(p, u + (u < cu ? -1 : 1), y, cv, Kind.FRAME);
                    }
                }
            }
            default -> {
                // The test rig: one gantry over one line of cradles on a hazard strip, three different stations on it:
                // an arm, a drop and a lens gate.
                int cv = (2 + top) / 2;
                for (int u : new int[] {2, U - 3}) for (int v : new int[] {2, top}) for (int y = F + 1; y < ceil; y++) h.set(p, u, y, v, Kind.FRAME);
                for (int u = 2; u <= U - 3; u++) { lit(p, h, u, ceil - 1, 2); lit(p, h, u, ceil - 1, top); }
                for (int u = 3; u <= U - 4; u++) {
                    h.set(p, u, F, cv, u % 2 == 0 ? Kind.HAZARD : Kind.HAZARD_DARK);
                    h.set(p, u, F, cv + 1, u % 2 == 1 ? Kind.HAZARD : Kind.HAZARD_DARK);
                    h.set(p, u, F + 1, cv, Kind.BELT);
                }
                int third = (U - 7) / 3;
                int[] at = {3 + third / 2, 3 + third + third / 2, 3 + 2 * third + third / 2};
                for (int i = 0; i < 3; i++) {
                    int u = at[i];
                    for (int v = 2; v <= top; v++) h.set(p, u, ceil - 1, v, Kind.BEAM);
                    switch (i) {
                        case 0 -> {
                            h.set(p, u, F + 1, cv, Kind.ASSEMBLER);
                            h.set(p, u, F + 1, cv - 1, Kind.FRAME);
                            h.set(p, u, F + 2, cv - 1, Kind.FRAME);
                            h.set(p, u, F + 3, cv - 1, Kind.BEAM);
                            h.set(p, u, F + 3, cv, Kind.JUNCTION);
                        }
                        case 1 -> {
                            h.set(p, u, F + 1, cv, Kind.ASSEMBLER);
                            for (int y = F + 4; y < ceil - 1; y++) h.set(p, u, y, cv, Kind.FRAME);
                            h.set(p, u, F + 3, cv, Kind.CHUTE);
                        }
                        default -> {
                            h.set(p, u, F + 1, cv, Kind.ASSEMBLER);
                            for (int v : new int[] {cv - 1, cv + 1}) for (int y = F + 1; y <= F + 3; y++) h.set(p, u, y, v, Kind.FRAME);
                            for (int v = cv - 1; v <= cv + 1; v++) h.set(p, u, F + 4, v, Kind.BEAM);
                            h.set(p, u, F + 3, cv, Kind.LENS);
                        }
                    }
                    parts.add(h.at(u, F + 1, cv));
                }
            }
        }
        works(p, h, new ResearchPlan.Works(kind, box(h, ceil), out, h.at(U / 2, F + 1, V / 2), parts), 3, U - 3, 1);
        return true;
    }
}
