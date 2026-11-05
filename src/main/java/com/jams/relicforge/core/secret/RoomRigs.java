package com.jams.relicforge.core.secret;

import com.jams.relicforge.core.secret.ResearchPlan.Kind;

/**
 * Jams 2026-11-05 ("the old non-multiblock machinery needs to be either removed or updated"): the department rooms
 * that used to stand single pieces of House equipment about on the floor now each hold one rig, built of alloy and
 * filling the room's furnishing box, with the equipment mounted in it as its working parts. Runics: an etching bed
 * under a travelling gantry of lathes, a proving cage hung with lenses. Linguistics: a plotter table under its pen
 * bridges, spines of word looms, banks of transcription consoles. Robotics: assembly lines under their feed rails, parts
 * racks under a picking crane, charging bays under a bus. Biology: cold store pod banks on a manifold, specimen racks.
 * Plant: boilers headed together, pumps over their sumps. Each works in the furnishing box's own frame (u along its
 * long side, v across), so every one scales from a single cell to a 3x2 room. Pure.
 */
final class RoomRigs {
    private RoomRigs() {}

    static final int F = ResearchPlan.FLOOR;

    /** Builds {@code template}'s rig in the furnishing box; false if it isn't one of these. */
    static boolean build(ResearchPlan p, String template, int ix0, int iz0, int ix1, int iz1, int ceil) {
        Rig r = new Rig(p, new ProductionHalls.Hall(ix0, iz0, ix1, iz1, ceil), ceil);
        switch (template) {
            case "etching_lab" -> r.etching();
            case "test_bench" -> r.proving();
            case "drafting" -> r.plotter();
            case "glyph_board" -> r.looms();
            case "typing_pool" -> r.transcription();
            case "assembly" -> r.assembly();
            case "parts_racks" -> r.racks();
            case "charging" -> r.charging();
            case "cold_store" -> r.pods();
            case "jars" -> r.specimens();
            case "boilers" -> r.boilers();
            case "pumps" -> r.pumps();
            default -> { return false; }
        }
        return true;
    }

    private static final class Rig {
        final ResearchPlan p;
        final ProductionHalls.Hall h;
        final int U, V, cu, cv, top;   // (top: the last air layer under the ceiling)

        Rig(ResearchPlan p, ProductionHalls.Hall h, int ceil) {
            this.p = p;
            this.h = h;
            U = h.U;
            V = h.V;
            cu = U / 2;
            cv = V / 2;
            top = ceil - 1;
        }

        void set(int u, int y, int v, Kind k) {
            if (u < 0 || u > U || v < 0 || v > V) return;
            h.set(p, u, y, v, k);
        }

        /** A lit conduit (a strip only goes on something solid). */
        void lit(int u, int y, int v) {
            set(u, y, v, Kind.FRAME);
            set(u, y, v, Kind.STRIP);
        }

        void post(int u, int v, int y0, int y1) {
            for (int y = y0; y <= y1; y++) set(u, y, v, Kind.FRAME);
        }

        void beamU(int u0, int u1, int y, int v) {
            for (int u = u0; u <= u1; u++) set(u, y, v, Kind.BEAM);
        }

        void beamV(int u, int y, int v0, int v1) {
            for (int v = v0; v <= v1; v++) set(u, y, v, Kind.BEAM);
        }

        void litU(int u0, int u1, int y, int v) {
            for (int u = u0; u <= u1; u++) lit(u, y, v);
        }

        /** Rows across the box: the middle, then every {@code step} out from it while they stay {@code margin} in. */
        int[] rows(int step, int margin) {
            java.util.List<Integer> out = new java.util.ArrayList<>();
            out.add(cv);
            for (int k = step; cv - k >= margin || cv + k <= V - margin; k += step) {
                if (cv - k >= margin) out.add(cv - k);
                if (cv + k <= V - margin) out.add(cv + k);
            }
            return out.stream().mapToInt(Integer::intValue).sorted().toArray();
        }

        /** Positions along u every {@code step}, both ends included. */
        int[] along(int step) {
            int n = Math.max(1, Math.round(U / (float) step));
            int[] out = new int[n + 1];
            for (int i = 0; i <= n; i++) out[i] = Math.round(i * U / (float) n);
            return out;
        }

        // --- Runics ----------------------------------------------------------------------------------------

        /** A rune bed (bars of House rune stock on a plate) inside a rail, a gantry over it with lathe heads hung on its bridges. */
        void etching() {
            for (int u = 0; u <= U; u++) for (int v = 0; v <= V; v++) {
                boolean rim = v == 0 || v == V || u == 0 || u == U;
                set(u, F, v, Kind.RUNE_PLATE);
                if (rim) set(u, F + 1, v, Kind.FRAME);
            }
            int[] bars = rows(3, 2);
            for (int v : bars) for (int u = 1; u <= U - 1; u++) set(u, F + 1, v, Kind.RUNE);
            for (int u : along(8)) for (int v : new int[] {0, V}) post(u, v, F + 2, top);
            for (int v : new int[] {0, V}) litU(0, U, top, v);
            for (int u = 2; u <= U - 2; u += 5) {
                beamV(u, top - 1, 0, V);
                set(u, top, cv, Kind.JUNCTION);
                for (int v : bars) set(u, top - 2, v, Kind.LATHE);
            }
        }

        /** A cage of posts and a ring girder hung with lenses, all turned on rune stock on plinths down the middle; a desk at one end. */
        void proving() {
            for (int u = 0; u <= U; u++) { p.glowAt(h.at(u, F, 0)[0], h.at(u, F, 0)[2], Kind.GLOW_INLAY); p.glowAt(h.at(u, F, V)[0], h.at(u, F, V)[2], Kind.GLOW_INLAY); }
            for (int v = 0; v <= V; v++) { p.glowAt(h.at(0, F, v)[0], h.at(0, F, v)[2], Kind.GLOW_INLAY); p.glowAt(h.at(U, F, v)[0], h.at(U, F, v)[2], Kind.GLOW_INLAY); }
            int ring = F + 4;
            for (int u : along(5)) for (int v : new int[] {0, V}) post(u, v, F + 1, ring - 1);
            if (V >= 8) for (int v = 0; v <= V; v += Math.max(4, V / 2)) { post(0, v, F + 1, ring - 1); post(U, v, F + 1, ring - 1); }
            beamU(0, U, ring, 0);
            beamU(0, U, ring, V);
            beamV(0, ring, 0, V);
            beamV(U, ring, 0, V);
            for (int u = 2; u <= U - 2; u += 3) { set(u, ring - 1, 0, Kind.LENS); set(u, ring - 1, V, Kind.LENS); }
            for (int v : rows(4, 2)) for (int u = 2; u <= U - 2; u++) {
                set(u, F + 1, v, Kind.PLINTH);
                if (u % 2 == 0) set(u, F + 2, v, Kind.RUNE);
            }
            // The reading desk across the near end, cabled up to the ring.
            for (int v = 1; v <= V - 1; v++) set(1, F + 1, v, Kind.CONSOLE);
            for (int y = ring + 1; y <= top; y++) set(0, y, cv, y == ring + 1 ? Kind.JUNCTION : Kind.FRAME);
        }

        // --- Linguistics ----------------------------------------------------------------------------------

        /** One long drafting table on drawer pedestals, pen bridges riding lit rails over it (looms for pens), the console bank at its head. */
        void plotter() {
            for (int u = 0; u <= U; u++) for (int v = 0; v <= V; v++) {
                boolean rim = v == 0 || v == V || u == 0 || u == U;
                set(u, F + 1, v, rim || (u % 4 == 0 && v % 4 == 0) ? Kind.FRAME : u % 4 == 2 && (v == 1 || v == V - 1) ? Kind.CABINET : Kind.AIR);
                set(u, F + 2, v, rim ? Kind.FRAME : Kind.DESK);
            }
            int rail = F + 4;
            for (int u : along(6)) for (int v : new int[] {0, V}) set(u, F + 3, v, Kind.FRAME);
            for (int v : new int[] {0, V}) litU(0, U, rail, v);
            int[] pens = rows(4, 2);
            for (int u = 3; u <= U - 2; u += 6) {
                beamV(u, rail, 0, V);
                for (int v : pens) set(u, F + 3, v, Kind.LOOM);
                for (int y = rail + 1; y <= top; y++) set(u, y, cv, Kind.JUNCTION);
            }
            for (int v = 1; v <= V - 1; v++) set(0, F + 3, v, Kind.CONSOLE);
        }

        /** Spines of word looms two high in an alloy frame, a belt at each one's foot carrying off to a chute. */
        void looms() {
            for (int v : rows(6, 2)) {
                for (int u = 0; u <= U; u++) {
                    boolean postHere = u % 4 == 0 || u == U;
                    if (postHere) { post(u, v, F + 1, top); continue; }
                    set(u, F + 1, v, Kind.CABINET);
                    set(u, F + 2, v, Kind.LOOM);
                    set(u, F + 3, v, Kind.FRAME);
                    set(u, F + 4, v, Kind.LOOM);
                    set(u, top, v, Kind.BEAM);
                }
                int b = v + 1 <= V ? v + 1 : v - 1;
                for (int u = 0; u < U; u++) set(u, F + 1, b, Kind.BELT);
                set(U, F + 1, b, Kind.CHUTE);
                set(U, F + 2, b, Kind.FRAME);
            }
        }

        /** Back-to-back banks of consoles on a cabinet spine, a lit bus along each spine and junctions up into the ceiling. */
        void transcription() {
            for (int v : rows(5, 1)) {
                post(0, v, F + 1, top);
                post(U, v, F + 1, top);
                for (int u = 1; u <= U - 1; u++) {
                    set(u, F + 1, v, Kind.CABINET);
                    set(u, F + 2, v, Kind.CABINET);
                    lit(u, F + 3, v);
                    set(u, top, v, Kind.BEAM);
                    if (u % 4 == 2) set(u, F + 4, v, Kind.JUNCTION);
                    if (v - 1 >= 0) set(u, F + 1, v - 1, Kind.CONSOLE);
                    if (v + 1 <= V) set(u, F + 1, v + 1, Kind.CONSOLE);
                }
            }
        }

        // --- Robotics -------------------------------------------------------------------------------------

        /** Lines five apart: a belt, cradles down one side on hazard strips, a feed rail overhead with chutes, a grinder in its housing at the end. */
        void assembly() {
            for (int v : rows(5, 1)) {
                post(0, v, F + 1, top);
                for (int u = 1; u <= U; u++) {
                    set(u, F + 1, v, u == U ? Kind.GRINDER : Kind.BELT);
                    if (u < U) set(u, top, v, u % 3 == 1 ? Kind.CHUTE : Kind.BEAM);
                    for (int side : new int[] {-1, 1}) set(u, F, v + side, (u + (side > 0 ? 1 : 0)) % 2 == 0 ? Kind.HAZARD : Kind.HAZARD_DARK);
                    if (u % 3 == 0 && u < U) {
                        int s = v - 1 >= 0 ? v - 1 : v + 1;
                        set(u, F + 1, s, Kind.ASSEMBLER);
                        set(u, F + 2, s, Kind.FRAME);
                        set(u, F + 3, s, Kind.BEAM);
                        set(u, F + 3, v, Kind.BEAM);
                    }
                }
                for (int y = F + 2; y <= top; y++) set(U, y, v, Kind.FRAME);
            }
        }

        /** Racks three high, a crane over them on rails at both ends, a bridge with picker heads down every aisle. */
        void racks() {
            for (int u = 0; u <= U; u += 3) for (int v = 0; v <= V; v++) {
                for (int y = F + 1; y <= F + 3; y++) set(u, y, v, y == F + 2 && v % 2 == 0 ? Kind.SAMPLES : Kind.CABINET);
                if (v == 0 || v == V) set(u, F + 4, v, Kind.FRAME);
            }
            for (int v : new int[] {0, V}) litU(0, U, top, v);
            beamV(0, top, 0, V);
            beamV(U, top, 0, V);
            for (int u = 0; u <= U; u++) set(u, top, cv, Kind.BEAM);
            for (int u = 1; u <= U; u += 3) set(u, top - 1, cv, Kind.CHUTE);
        }

        /** Bays four apart, each a pad under an arch with its lamp and a junction; a lit bus runs the bays together. */
        void charging() {
            for (int v : rows(4, 0)) {
                for (int u = 1; u <= U - 1; u += 4) {
                    set(u, F, v, Kind.DOCK);
                    post(u - 1, v, F + 1, F + 3);
                    post(u + 1, v, F + 1, F + 3);
                    set(u - 1, F + 4, v, Kind.BEAM);
                    set(u, F + 4, v, Kind.DOCK_LIGHT);
                    set(u + 1, F + 4, v, Kind.JUNCTION);
                }
                litU(0, U, top, v);
            }
        }

        // --- Biology --------------------------------------------------------------------------------------

        /** Banks of pods on a plinth, a manifold over each bank joining their caps, a chiller tank at the end. */
        void pods() {
            for (int v : rows(4, 0)) {
                for (int u = 0; u <= U; u++) {
                    boolean pod = u % 2 == 1 && u < U;
                    set(u, F, v, Kind.PLINTH);
                    if (u == U) {
                        set(u, F + 1, v, Kind.TANK);
                        set(u, F + 2, v, Kind.TANK);
                        set(u, F + 3, v, Kind.FRAME);
                    } else if (pod) {
                        set(u, F + 1, v, Kind.VAT);
                        set(u, F + 2, v, Kind.VAT_TOP);
                        set(u, F + 3, v, Kind.JUNCTION);
                    } else {
                        set(u, F + 1, v, Kind.FRAME);
                        set(u, F + 2, v, Kind.FRAME);
                        lit(u, F + 3, v);
                    }
                    if (u % 4 == 0) post(u, v, F + 4, top);
                }
            }
        }

        /** Specimen racks: uprights every three, two shelves of jars between, a girder along the top. */
        void specimens() {
            for (int v : rows(3, 0)) for (int u = 0; u <= U; u++) {
                if (u % 3 == 0 || u == U) { post(u, v, F + 1, top); continue; }
                set(u, F + 1, v, Kind.DESK);
                set(u, F + 2, v, Kind.SAMPLES);
                set(u, F + 3, v, Kind.DESK);
                set(u, F + 4, v, Kind.SAMPLES);
                set(u, top, v, Kind.BEAM);
            }
        }

        // --- the Plant ------------------------------------------------------------------------------------

        /** Boilers five apart, a feed tank piped into each, every flue run up into a lit header under the ceiling. */
        void boilers() {
            int[] vs = rows(5, 1);
            for (int v : vs) for (int u = 1; u + 1 <= U - 1; u += 5) {
                for (int a = u - 1; a <= u + 1; a++) for (int b = v - 1; b <= v + 1; b++) for (int y = F + 1; y <= F + 5; y++) set(a, y, b, Kind.FRAME);
                for (int y = F + 6; y < top; y++) set(u, y, v, Kind.FRAME);
                if (u + 2 <= U) { set(u + 2, F + 1, v, Kind.TANK); set(u + 2, F + 2, v, Kind.TANK); set(u + 2, F + 3, v, Kind.FRAME); }
            }
            for (int v : vs) litU(0, U, top, v);
        }

        /** Sumps four apart in grating, a pump tank over each with its riser up into a header along the row. */
        void pumps() {
            for (int v : rows(4, 1)) {
                for (int u = 1; u <= U - 1; u += 4) {
                    set(u, F, v, Kind.WATER);
                    for (int[] d : new int[][] {{-1, 0}, {1, 0}, {0, -1}, {0, 1}}) set(u + d[0], F, v + d[1], Kind.GRATE);
                    int t = u + 1;
                    set(t, F + 1, v, Kind.TANK);
                    set(t, F + 2, v, Kind.TANK);
                    set(t, F + 3, v, Kind.JUNCTION);
                    post(t, v, F + 4, top - 1);
                }
                litU(0, U, top, v);
            }
        }
    }
}
