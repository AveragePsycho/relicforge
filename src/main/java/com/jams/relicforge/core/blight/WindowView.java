package com.jams.relicforge.core.blight;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * A Hold window's far view (E2, mid-game plan): in each Hold's Knot chamber a lattice pane looks out onto the Annex,
 * long before anyone can reach it. Nothing explains it. Its districts on the hex-paved plain under the Lattice (a
 * Convergence Spire, the Index Cloisters, Refinery tanks, Foundry pads, Siphon bores, the Grid's pylons), a Mast forest
 * near with signals arcing between the crowns on the Blight's beat, the caged light hanging where the sun would be.
 *
 * <p>The view is a real scene behind the pane, in pane units: {@code s} across (0 at the pane's left edge as you face
 * it, rightward), {@code u} up (0 at the pane's foot), {@code d} back (0 on the pane, deeper behind it). Each frame
 * every shape is projected from the eye onto the pane's plane and clipped to the pane ({@link #draw}), so it stands
 * at its depth as you walk about the chamber: the Masts slide across the districts, the far Spire barely moves. Flat-coloured
 * polygons, painter's order, nothing textured; it is the same for everyone standing there (seeded from the pane's
 * place: a place beat, P1a).
 *
 * <p>Pure: the client draws it ({@code client.blight.HoldWindowRenderer}), the preview rasterises it
 * (tools/hold_window_preview).
 */
public final class WindowView {
    private WindowView() {}

    /** What a shape does on the beat. */
    public static final int PLAIN = 0, SEAM = 1, LIT = 2;

    /** The ground lies this far below the pane's foot, the Lattice this far over it; how far back the world reaches. */
    public static final float GROUND = -90, SHELL = 260, FAR = 6000;
    /** The Annex's blue (Aspect.ANNEX) and its fog. */
    public static final int BLUE = Aspect.ANNEX.colour, FOG = 0x123A5C, DARK = 0x06080D;

    /** One shape: its corners as (s, u, d) triples, colour already fogged, and how it beats. */
    public record Prim(float[] p, int rgb, float a, int kind) {}

    /** A Mast's lens, where signals arc from. */
    public record Crown(float s, float u, float d) {}

    /** A pane's whole view: its shapes back to front, the Masts' crowns, where the caged light hangs. */
    public record Scene(List<Prim> prims, List<Crown> crowns, float lightS, float lightU, float lightD, long seed) {}

    /** Where each clipped polygon goes: {@code n} corners as (s, u) pairs on the pane. */
    public interface Sink {
        void poly(float[] su, int n, float r, float g, float b, float a);
    }

    // ---- the scene ------------------------------------------------------------------------------------------------

    /** The view through a pane {@code w} wide, from its place's seed. */
    public static Scene scene(long seed, float w) {
        Random rng = new Random(seed * 0x5DEECE66DL + 11);
        List<Prim> out = new ArrayList<>();
        float mid = w / 2;
        // Where the caged light hangs: off to one side, low under the shell.
        float lightS = mid + (rng.nextBoolean() ? 1 : -1) * (500 + rng.nextFloat() * 700), lightU = 215 + rng.nextFloat() * 25, lightD = 1800;

        backdrop(out, mid);
        shell(out, mid, rng);
        light(out, lightS, lightU, lightD);
        ground(out, mid, rng);
        // the city's pieces, each (depth, first shape, end), drawn far pieces first with each piece's shapes together
        List<Prim> city = new ArrayList<>();
        List<float[]> pieces = new ArrayList<>();
        districts(city, pieces, mid, rng);
        List<Crown> crowns = new ArrayList<>();
        masts(city, pieces, crowns, mid, rng);
        pieces.sort((a, b) -> Float.compare(b[0], a[0]));
        for (float[] pc : pieces) {
            for (int k = (int) pc[1]; k < (int) pc[2]; k++) out.add(city.get(k));
        }
        return new Scene(List.copyOf(out), List.copyOf(crowns), lightS, lightU, lightD, seed);
    }

    private static void piece(List<float[]> pieces, List<Prim> city, float d, int from) {
        pieces.add(new float[] {d, from, city.size()});
    }

    /** The far wall of the world: fog brightest at the horizon, darker up toward the shell and down to the ground. */
    private static void backdrop(List<Prim> out, float mid) {
        float d = FAR, x0 = mid - 40000, x1 = mid + 40000;
        float[] us = {-40000, -1200, -300, -60, 0, 50, 220, 700, 1800, 40000};
        int[] cs = {0x04070C, 0x081626, 0x0E2C48, 0x1B4F7A, 0x2A6E9E, 0x1B4F7A, 0x0F3050, 0x081A2E, 0x050B14, 0x030509};
        for (int i = 0; i + 1 < us.length; i++) {
            // a band per pair of stops, its colour the mean (the bands are thin where it matters)
            out.add(quad(x0, us[i], d, x1, us[i], d, x1, us[i + 1], d, x0, us[i + 1], d, mix(cs[i], cs[i + 1], 0.5f), 1, PLAIN));
        }
    }

    /** The Lattice: a ribbed shell over everything in big hex cells, plates near-black, seams lit faintly. */
    private static void shell(List<Prim> out, float mid, Random rng) {
        float y = SHELL, cell = 160;
        // the plates, in strips going back, fogging into the far wall
        float[] ds = {10, 60, 140, 300, 600, 1100, 1900, 3000, 4400, FAR - 1};
        for (int i = 0; i + 1 < ds.length; i++) {
            float k = 0.7f + 0.3f * rng.nextFloat();
            int c = fog(scale(0x0A0F1A, k), (ds[i] + ds[i + 1]) / 2);
            out.add(quad(mid - 40000, y, ds[i], mid + 40000, y, ds[i], mid + 40000, y, ds[i + 1], mid - 40000, y, ds[i + 1], c, 1, PLAIN));
        }
        int n = (int) (FAR / (cell * 1.5f)) + 2;
        for (int q = -n; q <= n; q++) {
            for (int r = -n; r <= n; r++) {
                float cs = mid + cell * 1.5f * q, cd = cell * (float) Math.sqrt(3) * (r + q / 2f);
                if (cd < -cell || cd > FAR - 200) continue;
                // only what a pane could show: within a wide wedge
                if (Math.abs(cs - mid) > Math.max(cd, 0) * 2.2f + 400) continue;
                for (int e = 0; e < 3; e++) {
                    double a0 = Math.PI / 3 * e, a1 = Math.PI / 3 * (e + 1);
                    float s0 = cs + cell * (float) Math.cos(a0), d0 = cd + cell * (float) Math.sin(a0);
                    float s1 = cs + cell * (float) Math.cos(a1), d1 = cd + cell * (float) Math.sin(a1);
                    if (Math.min(d0, d1) < 8) continue;
                    float dm = (d0 + d1) / 2, wid = 2.2f + dm * 0.0015f;
                    float ds0 = d1 - d0, ss = s1 - s0, len = (float) Math.hypot(ss, ds0);
                    float ns = -ds0 / len * wid, nd = ss / len * wid;
                    int c = fog(scale(BLUE, 0.45f), dm * 0.6f);
                    out.add(quad(s0 - ns, y - 0.5f, d0 - nd, s0 + ns, y - 0.5f, d0 + nd, s1 + ns, y - 0.5f, d1 + nd, s1 - ns, y - 0.5f, d1 - nd, c, 1, SEAM));
                }
            }
        }
    }

    /** The caged light: a halo, a white core, three rings round it. */
    private static void light(List<Prim> out, float s, float u, float d) {
        disc(out, s, u, d - 2, 150, scale(BLUE, 0.5f), 0.25f, LIT);
        disc(out, s, u, d - 1, 70, scale(BLUE, 1.2f), 0.45f, LIT);
        disc(out, s, u, d, 30, 0xFFFFFF, 1, PLAIN);
        for (int ring = 0; ring < 3; ring++) {
            float rad = 50 + ring * 20, tilt = 0.35f + ring * 0.25f;
            ellipse(out, s, u, d - 3, rad, rad * tilt, 4, mix(BLUE, 0xFFFFFF, 0.4f), 0.85f);
        }
    }

    /** The ground far below: hex-paved, dark, fogging out, with conduits running away toward the heart. */
    private static void ground(List<Prim> out, float mid, Random rng) {
        float y = GROUND;
        float[] ds = {10, 60, 140, 300, 600, 1100, 1900, 3000, 4400, FAR - 1};
        for (int i = 0; i + 1 < ds.length; i++) {
            int c = fog(0x07090F, (ds[i] + ds[i + 1]) / 2);
            out.add(quad(mid - 40000, y, ds[i], mid + 40000, y, ds[i], mid + 40000, y, ds[i + 1], mid - 40000, y, ds[i + 1], c, 1, PLAIN));
        }
        // the paving: hex cells, their seams barely lit
        float cell = 60;
        int n = (int) (2400 / (cell * 1.5f)) + 2;
        for (int q = -n; q <= n; q++) {
            for (int r = -n; r <= n; r++) {
                float cs = mid + cell * 1.5f * q, cd = cell * (float) Math.sqrt(3) * (r + q / 2f);
                if (cd < 200 || cd > 2400 || Math.abs(cs - mid) > cd * 1.6f + 200) continue;
                for (int e = 0; e < 3; e++) {
                    double a0 = Math.PI / 3 * e, a1 = Math.PI / 3 * (e + 1);
                    float s0 = cs + cell * (float) Math.cos(a0), d0 = cd + cell * (float) Math.sin(a0);
                    float s1 = cs + cell * (float) Math.cos(a1), d1 = cd + cell * (float) Math.sin(a1);
                    float wid = 0.6f + cd * 0.0008f, ds0 = d1 - d0, ss = s1 - s0, len = (float) Math.hypot(ss, ds0);
                    float ns = -ds0 / len * wid, nd = ss / len * wid;
                    out.add(quad(s0 - ns, y + 0.1f, d0 - nd, s0 + ns, y + 0.1f, d0 + nd, s1 + ns, y + 0.1f, d1 + nd, s1 - ns, y + 0.1f, d1 - nd,
                            fog(scale(BLUE, 0.3f), cd), 0.7f, PLAIN));
                }
            }
        }
        // conduits the width of rivers, running in toward the world's heart
        for (int i = 0; i < 5; i++) {
            float s0 = mid + (rng.nextFloat() - 0.5f) * 1400, s1 = mid + (rng.nextFloat() - 0.5f) * 500;
            float d0 = 40 + rng.nextFloat() * 200, d1 = 2400;
            int steps = 8;
            for (int k = 0; k < steps; k++) {
                float f0 = (float) k / steps, f1 = (float) (k + 1) / steps;
                float a0 = s0 + (s1 - s0) * f0, a1 = s0 + (s1 - s0) * f1, e0 = d0 + (d1 - d0) * f0, e1 = d0 + (d1 - d0) * f1;
                float wid = 2.5f + e0 * 0.003f;
                int c = fog(scale(BLUE, 0.7f), (e0 + e1) / 2 * 0.7f);
                out.add(quad(a0 - wid, y + 0.2f, e0, a0 + wid, y + 0.2f, e0, a1 + wid, y + 0.2f, e1, a1 - wid, y + 0.2f, e1, c, 0.8f, LIT));
            }
        }
    }

    /**
     * The districts, as the Annex grows them (blight-annex-design 2.3): the ground is one hex-paved plain and nothing on
     * it is a building. A Convergence Spire far off, its lattice wound with lit seams; the Index Cloisters low and wide,
     * glyph walls and rows of membrane cases; Refinery tanks lying open on the plain, ichor under membrane rims, vents
     * round them; Foundry pads with print frames and half-printed bodies; Siphon bores lifting stacked rings on a
     * thread; and the Grid's causeways, Ward pylons in lines with membrane between them.
     */
    private static void districts(List<Prim> city, List<float[]> pieces, float mid, Random rng) {
        spire(city, pieces, mid + (rng.nextFloat() - 0.5f) * 900, 2400 + rng.nextFloat() * 600, rng);
        cloister(city, pieces, mid + (rng.nextFloat() - 0.5f) * 500, 1700 + rng.nextFloat() * 500, rng);
        for (int i = 0; i < 3; i++) {
            float d = 700 + rng.nextFloat() * 2400;
            tank(city, pieces, mid + (rng.nextFloat() - 0.5f) * d * 2.2f, d, rng);
        }
        for (int i = 0; i < 4; i++) {
            float d = 600 + rng.nextFloat() * 2600;
            foundry(city, pieces, mid + (rng.nextFloat() - 0.5f) * d * 2.2f, d, rng);
        }
        for (int i = 0; i < 2; i++) {
            float d = 1200 + rng.nextFloat() * 2400;
            bore(city, pieces, mid + (rng.nextFloat() - 0.5f) * d * 2f, d, rng);
        }
        for (int i = 0; i < 3; i++) causeway(city, pieces, mid, rng);
    }

    /** A Convergence Spire: a tapering lattice from the plain nearly to the shell, lit seams wound up it. */
    private static void spire(List<Prim> city, List<float[]> pieces, float s, float d, Random rng) {
        int from = city.size();
        float top = SHELL - 20, base = 150, tip = 10;
        int dark = fog(0x080C16, d), lit = fog(mix(BLUE, 0xFFFFFF, 0.3f), d * 0.45f);
        city.add(quad(s - base / 2, GROUND, d, s + base / 2, GROUND, d, s + tip / 2, top, d, s - tip / 2, top, d, dark, 1, PLAIN));
        // the plinth it breaks the ground with
        city.add(quad(s - base, GROUND, d - 2, s + base, GROUND, d - 2, s + base * 0.6f, GROUND + 14, d - 2, s - base * 0.6f, GROUND + 14, d - 2, dark, 1, PLAIN));
        // seams wound up it: a helix seen side on, segments crossing the face
        int turns = 7, steps = 18;
        for (int k = 0; k < 2; k++) {
            for (int i = 0; i < turns * steps; i++) {
                float f0 = (float) i / (turns * steps), f1 = (float) (i + 1) / (turns * steps);
                float a0 = (float) (f0 * turns * Math.PI * 2 + k * Math.PI), a1 = (float) (f1 * turns * Math.PI * 2 + k * Math.PI);
                if (Math.cos((a0 + a1) / 2) < 0) continue; // round the back
                float u0 = GROUND + (top - GROUND) * f0, u1 = GROUND + (top - GROUND) * f1;
                float r0 = (base + (tip - base) * f0) / 2, r1 = (base + (tip - base) * f1) / 2;
                float x0 = s + r0 * (float) Math.sin(a0), x1 = s + r1 * (float) Math.sin(a1), t = 3;
                city.add(quad(x0, u0 - t, d - 3, x1, u1 - t, d - 3, x1, u1 + t, d - 3, x0, u0 + t, d - 3, lit, 0.9f, LIT));
            }
        }
        piece(pieces, city, d, from);
    }

    /** The Index Cloisters: low, wide, stepped; glyph walls in broken lines of light, membrane cases along the front. */
    private static void cloister(List<Prim> city, List<float[]> pieces, float s, float d, Random rng) {
        int from = city.size();
        float base = GROUND, half = 420;
        int dark = fog(0x0A101C, d);
        for (int i = 0; i < 3; i++) {
            float h = 22 + i * 6, top = base + h, sd = d + i * 50;
            city.add(quad(s - half, base, sd, s + half, base, sd, s + half, top, sd, s - half, top, sd, fog(0x0A101C, sd), 1, PLAIN));
            // glyph bands
            for (int band = 0; band < 2; band++) {
                float bu = base + h * (0.35f + band * 0.35f), x = s - half + 8;
                while (x < s + half - 14) {
                    float len = 6 + rng.nextFloat() * 30;
                    if (rng.nextFloat() < 0.65f) {
                        city.add(quad(x, bu, sd - 1, x + len, bu, sd - 1, x + len, bu + 2.5f, sd - 1, x, bu + 2.5f, sd - 1,
                                fog(mix(BLUE, 0xFFFFFF, 0.45f), sd * 0.3f), 1, LIT));
                    }
                    x += len + 4 + rng.nextFloat() * 10;
                }
            }
            base = top;
            half *= 0.62f;
        }
        // the membrane cases: pale lit panes in a row before the walls, each with a dark specimen in it
        int cases = 9 + rng.nextInt(5);
        float span = 840, cw = span / cases;
        for (int i = 0; i < cases; i++) {
            float x = s - span / 2 + i * cw + cw * 0.15f, wc = cw * 0.7f, hc = 26 + rng.nextFloat() * 10, cd = d - 60;
            city.add(quad(x, GROUND, cd, x + wc, GROUND, cd, x + wc, GROUND + hc, cd, x, GROUND + hc, cd, fog(scale(BLUE, 0.75f), cd * 0.5f), 0.85f, LIT));
            float bw = wc * (0.3f + 0.3f * rng.nextFloat()), bh = hc * (0.4f + 0.4f * rng.nextFloat()), bx = x + (wc - bw) / 2;
            city.add(quad(bx, GROUND + 3, cd - 1, bx + bw, GROUND + 3, cd - 1, bx + bw, GROUND + 3 + bh, cd - 1, bx, GROUND + 3 + bh, cd - 1, dark, 1, PLAIN));
        }
        piece(pieces, city, d, from);
    }

    /** A Refinery tank lying open on the plain: a hex of ichor under a membrane rim, vent stacks round it. */
    private static void tank(List<Prim> city, List<float[]> pieces, float s, float d, Random rng) {
        int from = city.size();
        float r = 90 + rng.nextFloat() * 90, y = GROUND + 0.4f;
        city.add(flatHex(s, y + 6, d, r + 14, fog(scale(BLUE, 0.6f), d * 0.5f), 1, LIT));
        city.add(flatHex(s, y + 6.5f, d, r, fog(0xC2581C, d * 0.5f), 1, LIT));
        // its rim's wall, the side facing the pane
        city.add(quad(s - r - 14, GROUND, d - (r + 14) * 0.87f, s + r + 14, GROUND, d - (r + 14) * 0.87f, s + r + 14, y + 6, d - (r + 14) * 0.87f,
                s - r - 14, y + 6, d - (r + 14) * 0.87f, fog(0x0A101C, d), 1, PLAIN));
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3 + Math.PI / 6;
            float vs = s + (r + 30) * (float) Math.cos(a), vd = d + (r + 30) * (float) Math.sin(a), vh = 24 + rng.nextFloat() * 14;
            int from2 = city.size();
            city.add(quad(vs - 3, GROUND, vd, vs + 3, GROUND, vd, vs + 3, GROUND + vh, vd, vs - 3, GROUND + vh, vd, fog(0x070A12, vd), 1, PLAIN));
            city.add(quad(vs - 2, GROUND + vh, vd - 1, vs + 2, GROUND + vh, vd - 1, vs + 2, GROUND + vh + 3, vd - 1, vs - 2, GROUND + vh + 3, vd - 1,
                    fog(mix(BLUE, 0xFFFFFF, 0.4f), vd * 0.4f), 1, LIT));
            if (vd < d) piece(pieces, city, vd, from2);
        }
        piece(pieces, city, d + r, from);
    }

    /** A Foundry pad: a low round yard, print frames standing on it, half-printed bodies climbing them. */
    private static void foundry(List<Prim> city, List<float[]> pieces, float s, float d, Random rng) {
        int from = city.size();
        float r = 60 + rng.nextFloat() * 40;
        city.add(flatHex(s, GROUND + 5, d, r, fog(0x0C1424, d), 1, PLAIN));
        city.add(quad(s - r, GROUND, d - r * 0.87f, s + r, GROUND, d - r * 0.87f, s + r, GROUND + 5, d - r * 0.87f, s - r, GROUND + 5, d - r * 0.87f,
                fog(0x080C16, d), 1, PLAIN));
        int frames = 2 + rng.nextInt(3);
        int dark = fog(0x05070B, d * 0.9f), lit = fog(scale(BLUE, 0.9f), d * 0.45f);
        for (int i = 0; i < frames; i++) {
            float fs = s - r * 0.6f + i * (r * 1.2f / Math.max(1, frames - 1)), fd = d + (rng.nextFloat() - 0.5f) * r * 0.6f;
            float fw = 14 + rng.nextFloat() * 6, fh = 34 + rng.nextFloat() * 18, b = GROUND + 5, t = 1.6f;
            city.add(quad(fs - fw / 2 - t, b, fd, fs - fw / 2 + t, b, fd, fs - fw / 2 + t, b + fh, fd, fs - fw / 2 - t, b + fh, fd, dark, 1, PLAIN));
            city.add(quad(fs + fw / 2 - t, b, fd, fs + fw / 2 + t, b, fd, fs + fw / 2 + t, b + fh, fd, fs + fw / 2 - t, b + fh, fd, dark, 1, PLAIN));
            city.add(quad(fs - fw / 2 - t, b + fh - t * 2, fd, fs + fw / 2 + t, b + fh - t * 2, fd, fs + fw / 2 + t, b + fh, fd, fs - fw / 2 - t, b + fh, fd, dark, 1, PLAIN));
            // the print head's line, and the body as far as it has got: blocks stacked up from the pad
            float got = fh * (0.25f + rng.nextFloat() * 0.6f);
            city.add(quad(fs - fw / 2, b + got, fd - 1, fs + fw / 2, b + got, fd - 1, fs + fw / 2, b + got + 1.2f, fd - 1, fs - fw / 2, b + got + 1.2f, fd - 1, lit, 1, LIT));
            for (float y = b; y < b + got - 3; y += 5) {
                float bw = fw * (0.25f + 0.35f * rng.nextFloat());
                city.add(quad(fs - bw / 2, y, fd - 0.5f, fs + bw / 2, y, fd - 0.5f, fs + bw / 2, y + 4.5f, fd - 0.5f, fs - bw / 2, y + 4.5f, fd - 0.5f,
                        fog(0x111A2C, fd), 1, PLAIN));
            }
        }
        piece(pieces, city, d, from);
    }

    /** A Siphon bore: a dark pit's lip on the plain, a lit thread up out of it with rings lifted along it. */
    private static void bore(List<Prim> city, List<float[]> pieces, float s, float d, Random rng) {
        int from = city.size();
        float r = 40 + rng.nextFloat() * 30;
        city.add(flatHex(s, GROUND + 0.6f, d, r + 10, fog(0x0E1626, d), 1, PLAIN));
        city.add(flatHex(s, GROUND + 0.8f, d, r, 0x010203, 1, PLAIN));
        int lit = fog(mix(BLUE, 0xFFFFFF, 0.35f), d * 0.4f);
        city.add(quad(s - 1, GROUND, d, s + 1, GROUND, d, s + 1, SHELL, d, s - 1, SHELL, d, lit, 0.7f, LIT));
        int rings = 5 + rng.nextInt(4);
        for (int i = 0; i < rings; i++) {
            float u = GROUND + 20 + i * (SHELL - GROUND - 60) / rings + rng.nextFloat() * 10, rr = r * (0.9f - i * 0.06f);
            ellipse(city, s, u, d - 1, rr, rr * 0.22f, 2.2f, fog(scale(BLUE, 0.8f), d * 0.5f), 0.9f);
        }
        piece(pieces, city, d, from);
    }

    /** A causeway of the Grid: Ward pylons in a line across the plain, lit at their tips, membrane faint between them. */
    private static void causeway(List<Prim> city, List<float[]> pieces, float mid, Random rng) {
        float d0 = 250 + rng.nextFloat() * 400, d1 = d0 + 1200 + rng.nextFloat() * 1600;
        float s0 = mid + (rng.nextFloat() - 0.5f) * d0 * 3, s1 = mid + (rng.nextFloat() - 0.5f) * d1 * 2;
        int n = 14;
        float prevS = 0, prevD = 0, prevH = 0;
        for (int i = 0; i <= n; i++) {
            float f = (float) i / n, s = s0 + (s1 - s0) * f, d = d0 + (d1 - d0) * f, h = 16;
            int from = city.size();
            city.add(quad(s - 1.5f, GROUND, d, s + 1.5f, GROUND, d, s + 1.5f, GROUND + h, d, s - 1.5f, GROUND + h, d, fog(0x05070B, d), 1, PLAIN));
            city.add(quad(s - 2, GROUND + h, d - 0.5f, s + 2, GROUND + h, d - 0.5f, s + 2, GROUND + h + 3, d - 0.5f, s - 2, GROUND + h + 3, d - 0.5f,
                    fog(mix(BLUE, 0xFFFFFF, 0.5f), d * 0.35f), 1, LIT));
            if (i > 0) {
                city.add(new Prim(new float[] {prevS, GROUND, prevD, s, GROUND, d, s, GROUND + h, d, prevS, GROUND + prevH, prevD},
                        fog(scale(BLUE, 0.7f), d * 0.5f), 0.12f, PLAIN));
            }
            piece(pieces, city, d, from);
            prevS = s;
            prevD = d;
            prevH = h;
        }
    }

    /** A hexagon lying flat on the plain, {@code r} to its corners. */
    private static Prim flatHex(float s, float u, float d, float r, int rgb, float a, int kind) {
        float[] p = new float[18];
        for (int i = 0; i < 6; i++) {
            double t = i * Math.PI / 3;
            p[i * 3] = s + r * (float) Math.cos(t);
            p[i * 3 + 1] = u;
            p[i * 3 + 2] = d + r * (float) Math.sin(t);
        }
        return new Prim(p, rgb, a, kind);
    }

    /** The Mast forest, nearer: trusses up to the shell, a lens at each crown. */
    private static void masts(List<Prim> city, List<float[]> pieces, List<Crown> crowns, float mid, Random rng) {
        int n = 7 + rng.nextInt(4);
        for (int i = 0; i < n; i++) {
            float d = 110 + rng.nextFloat() * 820;
            // off to either side, so the middle of the pane looks out over the plain
            float side = rng.nextBoolean() ? 1 : -1, s = mid + side * (0.25f + 0.75f * rng.nextFloat()) * Math.max(80, d * 0.95f);
            float half = 3.2f + d * 0.004f, rail = 0.9f + d * 0.0012f;
            int from = city.size();
            int dark = fog(0x05070B, d * 0.8f), seam = fog(scale(BLUE, 0.85f), d * 0.5f);
            // two rails from the ground to the shell
            city.add(quad(s - half - rail, GROUND, d, s - half + rail, GROUND, d, s - half + rail, SHELL, d, s - half - rail, SHELL, d, dark, 1, PLAIN));
            city.add(quad(s + half - rail, GROUND, d, s + half + rail, GROUND, d, s + half + rail, SHELL, d, s + half - rail, SHELL, d, dark, 1, PLAIN));
            // zigzag braces
            float step = half * 3;
            boolean left = true;
            for (float y = GROUND; y + step <= SHELL; y += step, left = !left) {
                float a = left ? s - half : s + half, b = left ? s + half : s - half, t = rail * 0.7f;
                city.add(quad(a, y - t, d, a, y + t, d, b, y + step + t, d, b, y + step - t, d, dark, 1, PLAIN));
            }
            // a lit seam up one rail
            city.add(quad(s - half - rail * 0.2f, GROUND, d - 0.5f, s - half + rail * 0.2f, GROUND, d - 0.5f, s - half + rail * 0.2f, SHELL, d - 0.5f,
                    s - half - rail * 0.2f, SHELL, d - 0.5f, seam, 0.8f, LIT));
            // the lens: a lit disc in a dark ring, somewhere high up the truss
            float lu = 120 + rng.nextFloat() * 100, lr = half * 1.1f;
            disc(city, s, lu, d - 1, lr * 1.3f, 0x05070B, 1, PLAIN);
            disc(city, s, lu, d - 2, lr, fog(mix(BLUE, 0xFFFFFF, 0.55f), d * 0.4f), 1, LIT);
            disc(city, s, lu, d - 3, lr * 2.2f, fog(BLUE, d * 0.4f), 0.12f, LIT);
            crowns.add(new Crown(s, lu, d - 3));
            piece(pieces, city, d, from);
        }
    }

    // ---- each frame ------------------------------------------------------------------------------------------------

    /** How many signals are in the air at once, and how long one takes to cross (ticks). */
    static final int SIGNALS = 4;
    static final float SIGNAL_TICKS = 40;

    /**
     * The view on a pane {@code w} by {@code h} from an eye at ({@code es}, {@code eu}, {@code ed}) in the pane's units
     * ({@code ed} below 0: in front of the pane). {@code beat} 0 to 1 (the Blight's swell), {@code phase} where in the
     * beat, {@code time} ticks (for the signals).
     */
    public static void draw(Scene scene, float w, float h, float es, float eu, float ed, double beat, double phase, double time, Sink out) {
        if (ed > -0.05f) return;
        float[] buf = new float[64], tmp = new float[64];
        float swell = (float) beat;
        float ls = scene.lightS, ld = scene.lightD;
        for (Prim pr : scene.prims) {
            float k = 1, a = pr.a;
            if (pr.kind == LIT) k = 0.8f + 0.35f * swell;
            else if (pr.kind == SEAM) {
                // a pulse running out across the shell from under the light, once a beat
                float[] p = pr.p;
                float ds = p[0] - ls, dd = p[2] - ld;
                float far = (float) Math.min(1, Math.hypot(ds, dd) / 5000);
                float wave = (float) Math.max(0, 1 - Math.abs(far - phase) * 7);
                k = 0.5f + 0.2f * swell + 1.2f * wave;
            }
            emit(pr.p, pr.p.length / 3, pr.rgb, k, a, w, h, es, eu, ed, buf, tmp, out);
        }
        signals(scene, w, h, es, eu, ed, time, buf, tmp, out);
    }

    /** Signals arcing between the Masts' crowns: a faint trail and a bright head, a new pair every crossing. */
    private static void signals(Scene scene, float w, float h, float es, float eu, float ed, double time, float[] buf, float[] tmp, Sink out) {
        List<Crown> cr = scene.crowns;
        if (cr.size() < 2) return;
        int bright = mix(Aspect.ANNEX.colour, 0xFFFFFF, 0.6f);
        for (int k = 0; k < SIGNALS; k++) {
            double t = time / SIGNAL_TICKS + k * (1.0 / SIGNALS);
            long round = (long) Math.floor(t);
            float f = (float) (t - round);
            Random rng = new Random(scene.seed * 31 + round * 7919 + k);
            Crown a = cr.get(rng.nextInt(cr.size())), b = cr.get(rng.nextInt(cr.size()));
            if (a == b) continue;
            float lift = 30 + rng.nextFloat() * 50;
            int steps = 14;
            for (int i = 0; i < steps; i++) {
                float f0 = (float) i / steps, f1 = (float) (i + 1) / steps;
                if (f0 > f) break;
                float[] p0 = arc(a, b, f0, lift), p1 = arc(a, b, Math.min(f, f1), lift);
                float fade = (1 - (f - f1)) * (1 - f * 0.4f);
                float wid = 0.8f + p0[2] * 0.002f;
                float[] q = {p0[0], p0[1] - wid, p0[2], p1[0], p1[1] - wid, p1[2], p1[0], p1[1] + wid, p1[2], p0[0], p0[1] + wid, p0[2]};
                emit(q, 4, bright, 1, Math.max(0, Math.min(1, fade)) * 0.7f, w, h, es, eu, ed, buf, tmp, out);
            }
            float[] head = arc(a, b, f, lift);
            float hr = 2.4f + head[2] * 0.004f;
            float[] q = {head[0] - hr, head[1] - hr, head[2], head[0] + hr, head[1] - hr, head[2], head[0] + hr, head[1] + hr, head[2], head[0] - hr, head[1] + hr, head[2]};
            emit(q, 4, 0xFFFFFF, 1, 1, w, h, es, eu, ed, buf, tmp, out);
        }
    }

    private static float[] arc(Crown a, Crown b, float f, float lift) {
        return new float[] {a.s + (b.s - a.s) * f, a.u + (b.u - a.u) * f + lift * 4 * f * (1 - f), a.d + (b.d - a.d) * f};
    }

    /** Projects a shape onto the pane from the eye, clips it to the pane and hands it on. */
    static void emit(float[] p, int n, int rgb, float k, float a, float w, float h, float es, float eu, float ed, float[] buf, float[] tmp, Sink out) {
        if (n * 2 > buf.length / 2) return;
        float minS = Float.MAX_VALUE, maxS = -Float.MAX_VALUE, minU = Float.MAX_VALUE, maxU = -Float.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            float d = Math.max(0, p[i * 3 + 2]);
            float t = -ed / (d - ed);
            float s = es + (p[i * 3] - es) * t, u = eu + (p[i * 3 + 1] - eu) * t;
            buf[i * 2] = s;
            buf[i * 2 + 1] = u;
            minS = Math.min(minS, s);
            maxS = Math.max(maxS, s);
            minU = Math.min(minU, u);
            maxU = Math.max(maxU, u);
        }
        if (maxS <= 0 || minS >= w || maxU <= 0 || minU >= h) return;
        int m = n;
        if (minS < 0 || maxS > w || minU < 0 || maxU > h) {
            m = clip(buf, m, tmp, 0, 0, 1);
            m = clip(tmp, m, buf, 0, w, -1);
            m = clip(buf, m, tmp, 1, 0, 1);
            m = clip(tmp, m, buf, 1, h, -1);
            if (m < 3) return;
        }
        float r = ((rgb >> 16) & 255) / 255f * k, g = ((rgb >> 8) & 255) / 255f * k, b = (rgb & 255) / 255f * k;
        out.poly(buf, m, Math.min(1, r), Math.min(1, g), Math.min(1, b), a);
    }

    /**
     * One Sutherland-Hodgman pass: keeps the side of the line {@code axis = at} that {@code sign} points to (1: at and
     * above, -1: at and below). Returns how many corners went into {@code out}.
     */
    static int clip(float[] in, int n, float[] out, int axis, float at, int sign) {
        int m = 0;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float ai = (in[i * 2 + axis] - at) * sign, aj = (in[j * 2 + axis] - at) * sign;
            boolean inI = ai >= 0, inJ = aj >= 0;
            if (inI && m * 2 + 1 < out.length) {
                out[m * 2] = in[i * 2];
                out[m * 2 + 1] = in[i * 2 + 1];
                m++;
            }
            if (inI != inJ && m * 2 + 1 < out.length) {
                float t = ai / (ai - aj);
                out[m * 2] = in[i * 2] + (in[j * 2] - in[i * 2]) * t;
                out[m * 2 + 1] = in[i * 2 + 1] + (in[j * 2 + 1] - in[i * 2 + 1]) * t;
                m++;
            }
        }
        return m;
    }

    // ---- the pane itself -------------------------------------------------------------------------------------------

    /**
     * The pane over the view, flat on its plane: a faint sheen, a diamond lattice of dark mullions each with a lit
     * hairline in the Hold's colour, and a dark frame with a lit inner seam. {@code beat} swells the light.
     */
    public static void pane(float w, float h, int colour, double beat, Sink out) {
        float[] v = new float[16], t = new float[16];
        // the sheen: a little light toward the top
        rect(0, 0, w, h, 0x9FD4FF, 0.04f, v, out);
        rect(0, h * 0.6f, w, h, 0x9FD4FF, 0.05f, v, out);
        float glow = 0.4f + 0.3f * (float) beat;
        float bar = 0.045f, line = 0.012f, cell = w / 3;
        // diamonds a third of the pane across: lines rising one way and the other, clipped to the pane
        for (int dir = -1; dir <= 1; dir += 2) {
            for (float c = -h - cell; c < w + h + cell; c += cell) {
                float s0 = c, u0 = 0, s1 = c + dir * h, u1 = h;
                strip(s0, u0, s1, u1, bar, DARK, 1, w, h, v, t, out);
                strip(s0, u0, s1, u1, line, colour, glow, w, h, v, t, out);
            }
        }
        // the frame
        float f = 0.14f;
        rect(0, 0, w, f, DARK, 1, v, out);
        rect(0, h - f, w, h, DARK, 1, v, out);
        rect(0, 0, f, h, DARK, 1, v, out);
        rect(w - f, 0, w, h, DARK, 1, v, out);
        float in = f, l = 0.025f;
        int lit = scale(colour, glow);
        rect(in, in, w - in, in + l, lit, 1, v, out);
        rect(in, h - in - l, w - in, h - in, lit, 1, v, out);
        rect(in, in, in + l, h - in, lit, 1, v, out);
        rect(w - in - l, in, w - in, h - in, lit, 1, v, out);
    }

    private static void rect(float s0, float u0, float s1, float u1, int rgb, float a, float[] v, Sink out) {
        v[0] = s0; v[1] = u0; v[2] = s1; v[3] = u0; v[4] = s1; v[5] = u1; v[6] = s0; v[7] = u1;
        out.poly(v, 4, ((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f, a);
    }

    /** A straight bar {@code wid} wide from (s0, u0) to (s1, u1), clipped to the pane. */
    private static void strip(float s0, float u0, float s1, float u1, float wid, int rgb, float k, float w, float h, float[] v, float[] t, Sink out) {
        float ds = s1 - s0, du = u1 - u0, len = (float) Math.hypot(ds, du);
        float ns = -du / len * wid / 2, nu = ds / len * wid / 2;
        v[0] = s0 - ns; v[1] = u0 - nu; v[2] = s0 + ns; v[3] = u0 + nu; v[4] = s1 + ns; v[5] = u1 + nu; v[6] = s1 - ns; v[7] = u1 - nu;
        int m = clip(v, 4, t, 0, 0, 1);
        m = clip(t, m, v, 0, w, -1);
        m = clip(v, m, t, 1, 0, 1);
        m = clip(t, m, v, 1, h, -1);
        if (m < 3) return;
        out.poly(v, m, Math.min(1, ((rgb >> 16) & 255) / 255f * k), Math.min(1, ((rgb >> 8) & 255) / 255f * k), Math.min(1, (rgb & 255) / 255f * k), 1);
    }

    // ---- small shapes and colours ----------------------------------------------------------------------------------

    private static Prim quad(float s0, float u0, float d0, float s1, float u1, float d1, float s2, float u2, float d2, float s3, float u3, float d3,
                             int rgb, float a, int kind) {
        return new Prim(new float[] {s0, u0, d0, s1, u1, d1, s2, u2, d2, s3, u3, d3}, rgb, a, kind);
    }

    /** A disc facing the pane, as a 12-sided polygon. */
    private static void disc(List<Prim> out, float s, float u, float d, float r, int rgb, float a, int kind) {
        int n = 12;
        float[] p = new float[n * 3];
        for (int i = 0; i < n; i++) {
            double t = i * Math.PI * 2 / n;
            p[i * 3] = s + r * (float) Math.cos(t);
            p[i * 3 + 1] = u + r * (float) Math.sin(t);
            p[i * 3 + 2] = d;
        }
        out.add(new Prim(p, rgb, a, kind));
    }

    /** A thin elliptical ring facing the pane, {@code wid} thick. */
    private static void ellipse(List<Prim> out, float s, float u, float d, float rs, float ru, float wid, int rgb, float a) {
        int n = 32;
        for (int i = 0; i < n; i++) {
            double t0 = i * Math.PI * 2 / n, t1 = (i + 1) * Math.PI * 2 / n;
            float c0 = (float) Math.cos(t0), s0 = (float) Math.sin(t0), c1 = (float) Math.cos(t1), s1 = (float) Math.sin(t1);
            out.add(quad(s + (rs - wid) * c0, u + (ru - wid) * s0, d, s + (rs + wid) * c0, u + (ru + wid) * s0, d,
                    s + (rs + wid) * c1, u + (ru + wid) * s1, d, s + (rs - wid) * c1, u + (ru - wid) * s1, d, rgb, a, LIT));
        }
    }

    /** The colour {@code d} deep, gone that far into the fog. */
    static int fog(int rgb, float d) {
        float f = 1 - (float) Math.exp(-d / 2200);
        return mix(rgb, FOG, Math.min(0.92f, f));
    }

    static int mix(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
        int g = Math.round(((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
        int bl = Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
        return (r << 16) | (g << 8) | bl;
    }

    static int scale(int rgb, float k) {
        int r = Math.min(255, Math.round(((rgb >> 16) & 255) * k)), g = Math.min(255, Math.round(((rgb >> 8) & 255) * k));
        int b = Math.min(255, Math.round((rgb & 255) * k));
        return (r << 16) | (g << 8) | b;
    }
}
