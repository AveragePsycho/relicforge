package com.jams.relicforge.core.secret;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.secret.ResearchPlan.Kind;
import java.util.ArrayList;
import java.util.List;

/**
 * The department rooms' machines. Jams 2026-11-05: "the old non-multiblock machinery needs to be either removed or
 * updated", then "fewer repeated units and more dynamic designs". Each room holds one large machine (its hero) built
 * of alloy round a single working part, plus up to two different satellites (a vessel bank, a control desk, a stock
 * tower, a pylon) piped into it overhead. Where the hero stands, which satellites come and how tall the vessels run are
 * rolled per room, so no two rooms of a kind match. Runics: a rune billet under a one-head gantry, a proving cage round
 * one great lens. Linguistics: a plotter table with one travelling pen, a great loom with a chain warp and one
 * shuttle, a transcription ring round a core. Robotics: one line through different stations, a parts block under a
 * picking crane, a charging dais under its arch. Biology: pods round a chiller, a specimen tower. Plant: one boiler
 * with its flue, one sump with its pump. Each works in the furnishing box's own frame (u along its long side, v
 * across), so every one scales from a single cell to a 3x2 room. Pure.
 */
final class RoomRigs {
    private RoomRigs() {}

    static final int F = ResearchPlan.FLOOR;

    enum Sat { VESSELS, DESK, STOCK, PYLON }

    /** Builds {@code template}'s machine in the furnishing box; false if it isn't one of these. */
    static boolean build(ResearchPlan p, String template, int ix0, int iz0, int ix1, int iz1, int ceil) {
        Sat[] pool = switch (template) {
            case "etching_lab" -> new Sat[] {Sat.DESK, Sat.STOCK, Sat.VESSELS};
            case "test_bench" -> new Sat[] {Sat.DESK, Sat.VESSELS, Sat.PYLON};
            case "drafting" -> new Sat[] {Sat.DESK, Sat.STOCK};
            case "glyph_board" -> new Sat[] {Sat.VESSELS, Sat.DESK, Sat.STOCK};
            case "typing_pool" -> new Sat[] {Sat.STOCK, Sat.PYLON};
            case "assembly" -> new Sat[] {Sat.VESSELS, Sat.DESK};
            case "parts_racks" -> new Sat[] {Sat.DESK, Sat.PYLON};
            case "charging" -> new Sat[] {Sat.VESSELS, Sat.PYLON, Sat.DESK};
            case "cold_store" -> new Sat[] {Sat.DESK, Sat.STOCK, Sat.VESSELS};
            case "jars" -> new Sat[] {Sat.DESK, Sat.VESSELS, Sat.STOCK};
            case "boilers" -> new Sat[] {Sat.VESSELS, Sat.PYLON};
            case "pumps" -> new Sat[] {Sat.VESSELS, Sat.DESK};
            default -> null;
        };
        if (pool == null) return false;
        SeededRandom r = new SeededRandom(ix0 * 0x9E3779B1L + iz0 * 0x85EBCA77L + template.hashCode());
        Rig g = new Rig(p, new ProductionHalls.Hall(ix0, iz0, ix1, iz1, ceil), ceil, r);
        g.lay(pool);
        switch (template) {
            case "etching_lab" -> g.etching();
            case "test_bench" -> g.proving();
            case "drafting" -> g.plotter();
            case "glyph_board" -> g.loom();
            case "typing_pool" -> g.transcription();
            case "assembly" -> g.line();
            case "parts_racks" -> g.racks();
            case "charging" -> g.dais();
            case "cold_store" -> g.pods();
            case "jars" -> g.tower();
            case "boilers" -> g.boiler();
            default -> g.pump();
        }
        g.satellites();
        return true;
    }

    private static final class Rig {
        final ResearchPlan p;
        final ProductionHalls.Hall h;
        final SeededRandom r;
        final int U, V, cv, top;   // (top: the last air layer under the ceiling)
        /** The hero's span along u. */
        int a, b;
        /** Satellite zones (u0, u1) and what stands in each. */
        final List<int[]> zones = new ArrayList<>();
        final List<Sat> sats = new ArrayList<>();

        Rig(ResearchPlan p, ProductionHalls.Hall h, int ceil, SeededRandom r) {
            this.p = p;
            this.h = h;
            this.r = r;
            U = h.U;
            V = h.V;
            cv = V / 2;
            top = ceil - 1;
        }

        // --- placing -------------------------------------------------------------------------------------

        /** Where the hero stands (all of a small box; else three quarters of it, at one end or the middle) and the satellites beside it. */
        void lay(Sat[] pool) {
            if (U < 9) { a = 0; b = U; return; }
            int w = U * 3 / 4;
            switch (r.nextInt(3)) {
                case 0 -> { a = 0; b = w; }
                case 1 -> { a = U - w; b = U; }
                default -> { a = (U - w) / 2; b = a + w; }
            }
            List<Sat> left = new ArrayList<>(List.of(pool));
            for (int[] z : new int[][] {{0, a - 2}, {b + 2, U}}) {
                if (z[1] - z[0] < 2 || left.isEmpty()) continue;
                zones.add(z);
                sats.add(left.remove(r.nextInt(left.size())));
            }
        }

        int mid() {
            return (a + b) / 2;
        }

        void set(int u, int y, int v, Kind k) {
            if (u < 0 || u > U || v < 0 || v > V || y > top) return;
            h.set(p, u, y, v, k);
        }

        Kind at(int u, int y, int v) {
            return h.get(p, u, y, v);
        }

        /** A lit conduit (a strip only goes on something solid). */
        void lit(int u, int y, int v) {
            set(u, y, v, Kind.FRAME);
            set(u, y, v, Kind.STRIP);
        }

        void post(int u, int v, int y0, int y1) {
            for (int y = y0; y <= y1; y++) set(u, y, v, Kind.FRAME);
        }

        void fill(int u0, int u1, int y0, int y1, int v0, int v1, Kind k) {
            for (int u = u0; u <= u1; u++) for (int v = v0; v <= v1; v++) for (int y = y0; y <= y1; y++) set(u, y, v, k);
        }

        /** An overhead run along u then v, a junction at the bend (skips what's already solid). */
        void pipe(int u0, int v0, int u1, int v1, int y) {
            for (int u = Math.min(u0, u1); u <= Math.max(u0, u1); u++) if (at(u, y, v0) == Kind.AIR) set(u, y, v0, Kind.BEAM);
            for (int v = Math.min(v0, v1); v <= Math.max(v0, v1); v++) if (at(u1, y, v) == Kind.AIR) set(u1, y, v, Kind.BEAM);
            if (u0 != u1 && v0 != v1) set(u1, y, v0, Kind.JUNCTION);
        }

        /** A tank stood {@code n} high (stacked tanks join into one vessel), a junction on top, its riser to the ceiling. */
        void vessel(int u, int v, int n) {
            n = Math.max(1, Math.min(n, top - F - 1));
            for (int y = F + 1; y <= F + n; y++) set(u, y, v, Kind.TANK);
            set(u, F + n + 1, v, Kind.JUNCTION);
            post(u, v, F + n + 2, top);
        }

        // --- the satellites ------------------------------------------------------------------------------

        void satellites() {
            for (int i = 0; i < zones.size(); i++) {
                int[] z = zones.get(i);
                int c = (z[0] + z[1]) / 2, near = z[1] < a ? z[1] : z[0];
                int sv = switch (sats.get(i)) {
                    case VESSELS -> vessels(z[0], z[1]);
                    case DESK -> desk(z[0], z[1]);
                    case STOCK -> stock(z[0], z[1]);
                    case PYLON -> pylon(c);
                };
                // Fed from the hero overhead.
                pipe(z[1] < a ? a : b, sv, near, sv, top);
            }
        }

        /** Two or three vessels of different heights in a group, joined at the top. */
        int vessels(int u0, int u1) {
            int n = Math.min(3, Math.max(1, (V + 1) / 3)), tall = top - F - 1;
            int u = (u0 + u1) / 2, v0 = Math.max(0, cv - (n - 1) * 3 / 2);
            List<Integer> hs = new ArrayList<>(List.of(tall, Math.max(1, tall - 2), Math.max(1, tall / 2)));
            for (int i = 0; i < n; i++) {
                int v = Math.min(V, v0 + i * 3);
                vessel(u + (i % 2 == 1 && u + 1 <= u1 ? 1 : 0), v, hs.remove(r.nextInt(hs.size())));
            }
            for (int v = v0; v <= Math.min(V, v0 + (n - 1) * 3); v++) if (at(u, top, v) == Kind.AIR) lit(u, top, v);
            return cv;
        }

        /** A control desk: consoles on a cabinet plinth facing the machine, a screen post at one end. */
        int desk(int u0, int u1) {
            int u = u1 < a ? u1 : u0, back = u1 < a ? u - 1 : u + 1;
            int w = Math.min(V, 2 + r.nextInt(3)), v0 = Math.max(0, cv - w / 2);
            for (int v = v0; v <= v0 + w && v <= V; v++) {
                set(u, F + 1, v, Kind.CONSOLE);
                set(back, F + 1, v, Kind.CABINET);
                set(back, F + 2, v, Kind.FRAME);
            }
            post(back, v0, F + 3, top);
            set(back, F + 3, v0 + 1, Kind.SCREEN);
            return v0;
        }

        /** A stock tower: cabinets and racks round an alloy core, as tall as the room. */
        int stock(int u0, int u1) {
            int u = (u0 + u1) / 2, v = r.nextInt(Math.max(1, V - 1));
            post(u, v, F + 1, top);
            for (int[] d : new int[][] {{1, 0}, {0, 1}, {1, 1}}) for (int y = F + 1; y <= top - 1; y++)
                set(u + d[0], y, v + d[1], (y - F) % 2 == 0 ? Kind.SAMPLES : Kind.CABINET);
            return v;
        }

        /** A pylon: a lit column on a plinth, junctions where it takes the cables. */
        int pylon(int u) {
            int v = Math.min(V, cv + r.nextInt(3) - 1);
            set(u, F, v, Kind.PLINTH);
            for (int y = F + 1; y <= top; y++) {
                if (y == F + 2 || y == top - 1) set(u, y, v, Kind.JUNCTION);
                else lit(u, y, v);
            }
            return v;
        }

        // --- Runics --------------------------------------------------------------------------------------

        /** A rune lathe: a billet of House rune stock turned between a headstock and a tailstock, a gantry over it with one tool head. */
        void etching() {
            fill(a, b, F, F, 0, V, Kind.RUNE_PLATE);
            for (int u = a; u <= b; u++) { set(u, F + 1, 0, Kind.FRAME); set(u, F + 1, V, Kind.FRAME); }
            int bw = V >= 8 ? 1 : 0, w2 = Math.min(2, cv), l = b - a;
            int s0 = a + 1, s1 = b - 1;   // (the billet's ends)
            if (l >= 9) {
                fill(a, a + 2, F + 1, top - 1, cv - w2, cv + w2, Kind.FRAME);
                for (int v = cv - w2; v <= cv + w2; v++) lit(a + 2, F + 3 + bw, v);
                set(a + 3, F + 1 + bw, cv, Kind.LATHE);
                fill(b - 1, b, F + 1, F + 2 + bw, cv - 1, cv + 1, Kind.FRAME);
                set(b - 2, F + 1 + bw, cv, Kind.JUNCTION);
                s0 = a + 4;
                s1 = b - 3;
            }
            fill(s0, s1, F + 1, F + 1 + bw, cv - bw, cv + bw, Kind.RUNE);
            for (int u : new int[] {a, b}) for (int v : new int[] {0, V}) post(u, v, F + 2, top);
            for (int v : new int[] {0, V}) for (int u = a; u <= b; u++) lit(u, top, v);
            int hu = s0 + r.nextInt(Math.max(1, s1 - s0 + 1)), ly = F + 2 + 2 * bw;
            for (int v = 0; v <= V; v++) set(hu, top - 1, v, Kind.BEAM);
            set(hu, ly, cv, Kind.LATHE);
            for (int y = ly + 1; y <= top - 2; y++) set(hu, y, cv, Kind.FRAME);
            if (bw > 0) { set(hu, ly, cv - 1, Kind.JUNCTION); set(hu, ly, cv + 1, Kind.JUNCTION); }
            set(hu, top, cv, Kind.JUNCTION);
        }

        /** A cage round one great lens hung over a rune specimen, smaller lenses on its posts turned in on it. */
        void proving() {
            for (int u = a; u <= b; u++) for (int v = 0; v <= V; v++)
                if (u == a || u == b || v == 0 || v == V) p.glowAt(h.at(u, F, v)[0], h.at(u, F, v)[2], Kind.GLOW_INLAY);
            int ring = Math.min(F + 4, top - 1), m = mid();
            for (int u : new int[] {a, b}) for (int v : new int[] {0, V}) {
                post(u, v, F + 1, ring - 1);
                set(u, ring - 1 - r.nextInt(2), v, Kind.LENS);
            }
            for (int u = a; u <= b; u++) { set(u, ring, 0, Kind.BEAM); set(u, ring, V, Kind.BEAM); }
            for (int v = 0; v <= V; v++) { set(a, ring, v, Kind.BEAM); set(b, ring, v, Kind.BEAM); }
            int s = Math.min(V >= 8 ? 2 : 1, cv - 1);
            // The specimen on a stepped plinth, the great lens over it in a housing hung from cross girders.
            fill(m - s, m + s, F + 1, F + 1, cv - s, cv + s, Kind.PLINTH);
            if (s > 1) fill(m - 1, m + 1, F + 2, F + 2, cv - 1, cv + 1, Kind.PLINTH);
            set(m, F + 2 + (s > 1 ? 1 : 0), cv, Kind.RUNE);
            for (int v = 0; v <= V; v++) set(m, ring, v, Kind.BEAM);
            for (int u = a; u <= b; u++) set(u, ring, cv, Kind.BEAM);
            set(m, ring - 1, cv, Kind.LENS);
            if (s > 1) for (int[] d : new int[][] {{-1, 0}, {1, 0}, {0, -1}, {0, 1}}) set(m + d[0], ring - 1, cv + d[1], Kind.JUNCTION);
            post(m, cv, ring + 1, top);
        }

        // --- Linguistics ---------------------------------------------------------------------------------

        /** A plotter: a stone table with a writ drawn on it in light, the paper housing at its head, one bridge and one pen. */
        void plotter() {
            int t0 = b - a >= 9 ? a + 2 : a;
            if (t0 > a) {
                fill(a, a + 1, F + 1, F + 4, 0, V, Kind.FRAME);
                for (int v = 0; v <= V; v++) lit(a + 1, F + 3, v);
                for (int v = 1; v <= V - 1; v++) set(a + 2, F + 3, v, Kind.BEAM);   // (the paper roll)
            }
            for (int u = t0; u <= b; u++) for (int v = 0; v <= V; v++) {
                boolean rim = v == 0 || v == V || u == t0 || u == b;
                if (rim || ((u - t0) % 5 == 0 && v % 5 == 0)) set(u, F + 1, v, Kind.FRAME);
                set(u, F + 2, v, rim ? Kind.FRAME : Kind.PLINTH);
            }
            // The writ on the table: strokes walked from a few points, turning at random.
            int strokes = 2 + (b - t0) * V / 40;
            for (int k = 0; k < strokes; k++) {
                int u = t0 + 1 + r.nextInt(Math.max(1, b - t0 - 1)), v = 1 + r.nextInt(Math.max(1, V - 1)), dir = r.nextInt(4);
                for (int n = 3 + r.nextInt(6); n > 0; n--) {
                    if (u > t0 && u < b && v > 0 && v < V) set(u, F + 2, v, Kind.GLOW_INLAY);
                    if (r.nextInt(3) == 0) dir = (dir + (r.nextInt(2) == 0 ? 1 : 3)) % 4;
                    u += dir == 0 ? 1 : dir == 2 ? -1 : 0;
                    v += dir == 1 ? 1 : dir == 3 ? -1 : 0;
                }
            }
            int rail = Math.min(F + 4, top);
            for (int u : new int[] {t0, b}) for (int v : new int[] {0, V}) set(u, F + 3, v, Kind.FRAME);
            for (int v : new int[] {0, V}) for (int u = t0; u <= b; u++) lit(u, rail, v);
            int bu = t0 + 2 + r.nextInt(Math.max(1, b - t0 - 3)), pv = 1 + r.nextInt(Math.max(1, V - 1));
            for (int v = 0; v <= V; v++) set(bu, rail, v, Kind.BEAM);
            set(bu, F + 3, pv, Kind.LOOM);
            for (int y = rail + 1; y <= top; y++) set(bu, y, pv, Kind.JUNCTION);
        }

        /** A great loom: two towers, a warp of lit threads between them, one shuttle in the warp, the cloth beam and a belt carrying off. */
        void loom() {
            int w = Math.min(2, cv), d = b - a >= 9 ? 1 : 0;
            for (int u0 : new int[] {a, b - d}) {
                fill(u0, u0 + d, F + 1, top, cv - w, cv + w, Kind.FRAME);
                for (int v = cv - w; v <= cv + w; v++) lit(u0 == a ? a + d : b - d, F + 3, v);
            }
            for (int u = a + d + 1; u < b - d; u++) {
                set(u, F + 1, cv, Kind.FRAME);
                set(u, top, cv, Kind.BEAM);
                for (int y = F + 2; y < top; y++) set(u, y, cv, Kind.RAIL);
            }
            int su = a + d + 1 + r.nextInt(Math.max(1, b - a - 2 * d - 1));
            set(su, F + 3, cv, Kind.LOOM);
            set(su, top - 1, cv, Kind.JUNCTION);
            if (cv >= 2) for (int u = a + d + 1; u < b - d; u++) set(u, F + 1, cv - 2, Kind.BEAM);
            int bv = cv + 2 <= V ? cv + 2 : cv + 1;
            for (int u = a + d + 1; u <= b - d - 1; u++) set(u, F + 1, bv, Kind.BELT);
            set(b - d - 1, F + 2, bv, Kind.CHUTE);
        }

        /** A ring of consoles round a lit core that runs up into the ceiling, a gantry ring over the operators. */
        void transcription() {
            int m = mid(), cw = Math.max(0, Math.min((b - a) / 2 - 2, 3)), vw = Math.max(0, Math.min(cv - 2, 2));
            fill(m - cw, m + cw, F + 1, top, cv - vw, cv + vw, Kind.FRAME);
            for (int u = m - cw; u <= m + cw; u++) { lit(u, F + 3, cv - vw); lit(u, F + 3, cv + vw); }
            for (int v = cv - vw; v <= cv + vw; v++) { lit(m - cw, F + 3, v); lit(m + cw, F + 3, v); }
            for (int u = m - cw - 1; u <= m + cw + 1; u++) for (int v = cv - vw - 1; v <= cv + vw + 1; v++) {
                boolean ring = u == m - cw - 1 || u == m + cw + 1 || v == cv - vw - 1 || v == cv + vw + 1;
                boolean gap = (u == m - cw - 1 || u == m + cw + 1) && v == cv;   // (a way in to the core's hatch)
                if (ring && !gap) set(u, F + 1, v, Kind.CONSOLE);
            }
            int gu0 = Math.max(a, m - cw - 3), gu1 = Math.min(b, m + cw + 3), gv0 = Math.max(0, cv - vw - 3), gv1 = Math.min(V, cv + vw + 3);
            for (int u = gu0; u <= gu1; u++) { set(u, top, gv0, Kind.BEAM); set(u, top, gv1, Kind.BEAM); }
            for (int v = gv0; v <= gv1; v++) { set(gu0, top, v, Kind.BEAM); set(gu1, top, v, Kind.BEAM); }
            for (int[] c : new int[][] {{gu0, gv0}, {gu1, gv1}}) post(c[0], c[1], F + 1, top - 1);
        }

        // --- Robotics ------------------------------------------------------------------------------------

        /** One line: a feed vessel, a belt under a rail through three different stations (an arm, a drop, a gate), a grinder in its housing. */
        void line() {
            int v = cv;
            vessel(a, v, 2 + r.nextInt(2));
            int g0 = b - (b - a >= 9 ? 2 : 0);
            for (int u = a + 1; u < g0; u++) set(u, F + 1, v, Kind.BELT);
            fill(g0, b, F + 1, F + 3, Math.max(0, v - 1), Math.min(V, v + 1), Kind.FRAME);
            set(g0, F + 1, v, Kind.GRINDER);
            for (int u = g0; u <= b; u++) lit(u, F + 2, Math.max(0, v - 1));
            post(b, v, F + 4, top);
            for (int u = a + 1; u < g0; u++) { set(u, F, v - 1, u % 2 == 0 ? Kind.HAZARD : Kind.HAZARD_DARK); set(u, F, v + 1, u % 2 == 1 ? Kind.HAZARD : Kind.HAZARD_DARK); }
            for (int u = a; u <= b; u++) if (at(u, top, v) == Kind.AIR) set(u, top, v, Kind.BEAM);
            List<Integer> spots = new ArrayList<>();
            int n = Math.min(3, Math.max(1, (g0 - a - 2) / 4));
            for (int i = 0; i < n; i++) spots.add(a + 2 + (g0 - a - 3) * (2 * i + 1) / (2 * n) + r.nextInt(2));
            List<Integer> kinds = new ArrayList<>(List.of(0, 1, 2));
            int s = v - 1 >= 0 ? v - 1 : v + 1;
            for (int u : spots) switch (kinds.remove(r.nextInt(kinds.size()))) {
                case 0 -> {   // an arm reaching over the belt from its cradle
                    set(u, F + 1, s, Kind.ASSEMBLER);
                    post(u, s, F + 2, F + 3);
                    set(u, F + 3, v, Kind.BEAM);
                    set(u, F + 2, v, Kind.JUNCTION);
                    if (s - 1 >= 0) set(u, F + 1, s - 1, Kind.CONSOLE);
                }
                case 1 -> {   // a hopper on a drop from the rail
                    post(u, v, F + 4, top - 1);
                    set(u, F + 3, v, Kind.CHUTE);
                }
                default -> {   // a gate the work goes through, a lens reading it
                    for (int sv : new int[] {v - 1, v + 1}) post(u, sv, F + 1, F + 3);
                    for (int sv = v - 1; sv <= v + 1; sv++) set(u, F + 4, sv, Kind.BEAM);
                    set(u, F + 3, v, Kind.LENS);
                }
            }
        }

        /** A block of racks of different lengths under a crane, one picker on its bridge. */
        void racks() {
            int rows = Math.max(1, (V + 1) / 4);
            for (int i = 0; i < rows; i++) {
                int v = rows == 1 ? cv : Math.min(V, 1 + i * 4), cut = r.nextInt(Math.max(1, (b - a) / 3));
                for (int u = a + (i % 2 == 0 ? cut : 0); u <= b - (i % 2 == 1 ? cut : 0); u++)
                    for (int y = F + 1; y <= F + 3; y++) set(u, y, v, y == F + 2 && u % 3 == 0 ? Kind.SAMPLES : Kind.CABINET);
            }
            for (int u : new int[] {a, b}) for (int v : new int[] {0, V}) post(u, v, F + 1, top);
            for (int v : new int[] {0, V}) for (int u = a; u <= b; u++) lit(u, top, v);
            int bu = a + 1 + r.nextInt(Math.max(1, b - a - 1));
            for (int v = 0; v <= V; v++) set(bu, top, v, Kind.BEAM);
            int pv = r.nextInt(V + 1);
            set(bu, top - 1, pv, Kind.CHUTE);
        }

        /** A charging dais: a pad on a stepped plinth under an arch with its lamp, a coil standing beside it. */
        void dais() {
            int m = mid(), s = Math.min(3, Math.min((b - a) / 2 - 1, cv));
            fill(m - s, m + s, F, F, cv - s, cv + s, Kind.PLINTH);
            if (s >= 2) fill(m - s + 1, m + s - 1, F + 1, F + 1, cv - s + 1, cv + s - 1, Kind.PLINTH);
            int pad = s >= 2 ? F + 1 : F;
            set(m, pad, cv, Kind.DOCK);
            for (int[] d : new int[][] {{-1, 0}, {1, 0}, {0, -1}, {0, 1}}) if (s >= 1) set(m + d[0], pad, cv + d[1], Kind.HAZARD);
            int ay = Math.min(F + 4, top);
            for (int u : new int[] {m - s, m + s}) for (int v : new int[] {cv - s, cv + s}) post(u, v, F + 1, ay - 1);
            for (int u = m - s; u <= m + s; u++) { set(u, ay, cv - s, Kind.BEAM); set(u, ay, cv + s, Kind.BEAM); }
            for (int v = cv - s; v <= cv + s; v++) { set(m - s, ay, v, Kind.BEAM); set(m + s, ay, v, Kind.BEAM); set(m, ay, v, Kind.BEAM); }
            set(m, ay, cv, Kind.DOCK_LIGHT);
            if (ay < top) post(m, cv - s, ay + 1, top);
            int cu = m + s + 2 <= b ? m + s + 2 : m - s - 2;
            if (cu >= a && cu <= b) {
                set(cu, F, cv, Kind.PLINTH);
                for (int y = F + 1; y <= top; y++) { if (y % 2 == 0) set(cu, y, cv, Kind.JUNCTION); else lit(cu, y, cv); }
                pipe(cu, cv, m + (cu > m ? s : -s), cv, ay);
            }
        }

        // --- Biology -------------------------------------------------------------------------------------

        /** Pods round a chiller (a lit housing, vessels on two of its sides), each pod's cap piped back to it. */
        void pods() {
            int m = mid(), c = V >= 8 && b - a >= 8 ? 1 : 0;
            fill(m - c, m + c, F, F, cv - c, cv + c, Kind.PLINTH);
            if (c > 0) {
                fill(m - 1, m + 1, F + 1, top, cv - 1, cv + 1, Kind.FRAME);
                for (int u = m - 1; u <= m + 1; u++) { lit(u, F + 2, cv - 1); lit(u, F + 2, cv + 1); }
                vessel(m - 2, cv, top - F - 2);
                vessel(m + 2, cv, top - F - 1);
            } else vessel(m, cv, top - F - 1);
            double rad = Math.min(Math.min((b - a) / 2.0, cv) - 0.5, 5.5);
            if (rad < 1.5) rad = 1.5;
            int n = rad >= 4.5 ? 8 : rad >= 3 ? 6 : 4;
            double off = r.nextDouble() * Math.PI;
            for (int i = 0; i < n; i++) {
                double t = off + i * 2 * Math.PI / n;
                int u = m + (int) Math.round(rad * Math.cos(t)), v = cv + (int) Math.round(rad * Math.sin(t));
                if (u < a || u > b || v < 0 || v > V || at(u, F + 1, v) != Kind.AIR) continue;
                set(u, F, v, Kind.PLINTH);
                set(u, F + 1, v, Kind.VAT);
                set(u, F + 2, v, Kind.VAT_TOP);
                set(u, F + 3, v, Kind.JUNCTION);
                pipe(u, v, m, cv, Math.min(top, F + 4 + (i % 2)));
            }
        }

        /** A specimen tower: shelves of jars round an alloy core, a crown at the ceiling, a ladder of light up one side. */
        void tower() {
            int m = mid(), s = Math.min(Math.min(3, cv), (b - a) / 2);
            post(m, cv, F + 1, top);
            for (int u = m - s; u <= m + s; u++) for (int v = cv - s; v <= cv + s; v++) {
                if (u == m && v == cv) continue;
                boolean edge = Math.abs(u - m) == s || Math.abs(v - cv) == s;
                boolean corner = Math.abs(u - m) == s && Math.abs(v - cv) == s;
                for (int y = F + 1; y <= top - 1; y++) {
                    int lvl = y - F;
                    set(u, y, v, corner ? Kind.FRAME : lvl % 2 == 1 ? Kind.DESK : edge ? Kind.SAMPLES : Kind.FRAME);
                }
                set(u, top, v, edge ? Kind.BEAM : Kind.FRAME);
            }
            for (int y = F + 1; y <= top; y++) lit(m - s, y, cv - s);
        }

        // --- the Plant -----------------------------------------------------------------------------------

        /** One boiler: a body with a fire door and gauges, its flue up into the ceiling, a feed vessel piped in. */
        void boiler() {
            int m = mid(), hw = Math.max(1, Math.min(4, (b - a) / 2 - 1)), vw = Math.max(1, Math.min(3, cv - 1));
            int body = Math.min(F + 5, top - 2);
            fill(m - hw, m + hw, F + 1, body, cv - vw, cv + vw, Kind.FRAME);
            for (int u = m - hw; u <= m + hw; u++) lit(u, F + 3, cv - vw);
            set(m, F + 1, cv - vw, Kind.GLOW_RED);
            set(m - hw, F + 2, cv - vw, Kind.JUNCTION);
            set(m + hw, F + 2, cv - vw, Kind.JUNCTION);
            int f = vw > 1 ? 1 : 0;
            for (int y = body + 1; y <= top; y++) fill(m - f, m + f, y, y, cv - f, cv + f, Kind.FRAME);
            for (int y = body + 1; y <= top; y += 2) lit(m - f, y, cv - f);
            for (int u = m - hw - 1; u <= m + hw + 1; u++) for (int v = cv - vw - 1; v <= cv + vw + 1; v++)
                if (Math.abs(u - m) == hw + 1 || Math.abs(v - cv) == vw + 1) set(u, F, v, (u + v) % 2 == 0 ? Kind.HAZARD : Kind.HAZARD_DARK);
            int fu = m + hw + 2 <= b ? m + hw + 2 : m - hw - 2;
            if (fu >= a && fu <= b) {
                vessel(fu, cv + vw, 2 + r.nextInt(3));
                pipe(fu, cv + vw, m, cv + vw, Math.min(top, F + 5));
            }
        }

        /** One sump in grating, a pump housing beside it with its impeller toward the water, a riser to a header. */
        void pump() {
            int m = mid(), s = Math.max(1, Math.min(3, Math.min(cv - 1, (b - a) / 2 - 2)));
            int su = Math.max(a + s + 1, m - 2);
            for (int u = su - s - 1; u <= su + s + 1; u++) for (int v = cv - s - 1; v <= cv + s + 1; v++) {
                boolean in = Math.abs(u - su) <= s && Math.abs(v - cv) <= s;
                set(u, F, v, in ? Kind.WATER : Kind.GRATE);
            }
            int pu = Math.min(su + s + 2, b - 2), pw = Math.min(1, cv);
            fill(pu, pu + 2, F + 1, F + 3, cv - pw, cv + pw, Kind.FRAME);
            set(pu, F + 1, cv, Kind.GRINDER);
            for (int u = pu; u <= pu + 2; u++) lit(u, F + 2, cv - pw);
            set(pu + 1, F + 4, cv, Kind.TANK);
            set(pu + 1, Math.min(top - 1, F + 5), cv, Kind.TANK);
            post(pu + 1, cv, F + 6, top);
            for (int u = a; u <= b; u++) if (at(u, top, cv) == Kind.AIR) lit(u, top, cv);
            set(su, top, cv, Kind.JUNCTION);
            post(su, cv, F + 3, top - 1);
            set(su, F + 2, cv, Kind.CHAIN);
            set(su, F + 1, cv, Kind.CHAIN);
        }
    }
}
