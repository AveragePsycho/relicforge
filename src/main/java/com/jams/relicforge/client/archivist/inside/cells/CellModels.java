package com.jams.relicforge.client.archivist.inside.cells;

import static com.jams.relicforge.client.archivist.inside.cells.CellMesh.GLOW;
import static com.jams.relicforge.client.archivist.inside.cells.CellMesh.MEMBRANE;
import static com.jams.relicforge.client.archivist.inside.cells.CellMesh.PI;
import static com.jams.relicforge.client.archivist.inside.cells.CellMesh.TAU;
import static com.jams.relicforge.client.archivist.inside.cells.CellMesh.TISSUE;
import static com.jams.relicforge.client.archivist.inside.cells.CellMesh.cos;
import static com.jams.relicforge.client.archivist.inside.cells.CellMesh.sin;

/**
 * The cells' bodies (blight/archivist-inside-design.md I4A), built into a {@link CellMesh} in the cell's own frame: feet
 * at y 0, facing +z, inside their hitboxes as they stand. Plain Java with no game classes, so the offline roster
 * (tools/inside_preview/CellSheet, {@code render.sh cells2}) draws exactly what the game draws.
 *
 * <p>Blighted, a cell is pale tissue with the Blight's Annex-blue lattice lit through it (strips over it, a blue cast in
 * its tissue along them, lit nodes where they cross) and dark Blight shards grown out of it; gold (its spawner
 * cleansed), its tissue warms, the shards are gone and the lattice is gold light.
 *
 * <p>Every builder takes the cell's age in ticks ({@code t}) and a {@code seed} (its entity id) so no two move in step;
 * the pose arguments ({@code gulp}, {@code lunge}, {@code sit}, {@code write}) run 0..1, eased by the cell
 * ({@code Cell#pose}).
 */
public final class CellModels {
    private CellModels() {}

    public static final int BLUE = 0x2E9BFF, BLUE_TIP = 0x6FC0FF, GOLD_LIGHT = 0xFFD98A, GOLD_TIP = 0xFFF0C4, GOLD_SKIN = 0xE6CF96,
            GOLD_PLATE = 0xA6864C, MEMBRANE_RGB = 0xE9E4DA, CHITIN = 0x1A1C23, CHITIN_EDGE = 0x2A2D38, NUCLEUS = 0x6E4A7A;

    /** Everything a cell is painted with, blighted or gold: made once each. */
    static final class Look {
        final boolean gold;
        final int trim, tip;
        final CellMesh.Skin engulfer, engulferThin, pod, nucleus, granule, shard, swarmer, swarmerLeg, marker, markerTip, lancer, lancerLeg, plate,
                mender, scribe, scribeFoot;
        final int fin;

        Look(boolean gold) {
            this.gold = gold;
            trim = gold ? GOLD_LIGHT : BLUE;
            tip = gold ? GOLD_TIP : BLUE_TIP;
            int lit = gold ? GOLD_LIGHT : BLUE;
            engulfer = new CellMesh.Skin(skin(gold, MEMBRANE_RGB), skin(gold, 0xB9AF9E), 0.62f, lit, 0.55f, 7, 1.7f);
            engulferThin = new CellMesh.Skin(skin(gold, MEMBRANE_RGB), skin(gold, 0xB9AF9E), 0.45f, lit, 0.55f, 7, 1.7f);
            pod = new CellMesh.Skin(skin(gold, 0xE2DBCD), skin(gold, 0xAFA392), 0.8f, lit, 0.6f, 0, 0);
            nucleus = new CellMesh.Skin(gold ? 0x8A6A6E : NUCLEUS, gold ? 0x5C3F3E : 0x3A2346, 1, lit, gold ? 0.15f : 0.3f, 3, 2.0f);
            granule = new CellMesh.Skin(skin(gold, 0xB8AC98), skin(gold, 0x857A69), 1);
            shard = new CellMesh.Skin(CHITIN_EDGE, CHITIN, 1, BLUE, 0.5f, 0, 0);
            swarmer = new CellMesh.Skin(skin(gold, 0xEDE6D8), skin(gold, 0xB3A893), 1, lit, 0.5f, 3, 1.2f);
            swarmerLeg = new CellMesh.Skin(skin(gold, 0xD8CFBF), skin(gold, 0x9F947F), 1);
            marker = new CellMesh.Skin(skin(gold, 0xE6DCCB), skin(gold, 0xA99C86), 1, lit, 0.8f, 0, 0);
            markerTip = new CellMesh.Skin(gold ? GOLD_TIP : 0xA8DBFF, lit, 1);
            lancer = new CellMesh.Skin(skin(gold, 0xDCD3C3), skin(gold, 0x9E9380), 1, lit, 0.55f, 3, 2.2f);
            lancerLeg = new CellMesh.Skin(gold ? GOLD_PLATE : CHITIN_EDGE, gold ? 0x6E5530 : CHITIN, 1, lit, 0.7f, 0, 0);
            plate = new CellMesh.Skin(gold ? GOLD_PLATE : 0x3C4252, gold ? 0x6E5530 : CHITIN, 1, lit, 0.35f, 0, 0);
            mender = new CellMesh.Skin(skin(gold, 0xD9B8A0), skin(gold, 0x9C7764), 1, lit, 0.45f, 2, 0.6f);
            scribe = new CellMesh.Skin(skin(gold, 0xE4DACB), skin(gold, 0xA89C88), 0.55f, lit, 0.55f, 4, 1.8f);
            scribeFoot = new CellMesh.Skin(skin(gold, 0xD6CAB6), skin(gold, 0x948670), 1);
            fin = skin(gold, 0xEFE8DC);
        }
    }

    private static final Look BLIGHTED = new Look(false), GOLD = new Look(true);

    static Look look(boolean gold) {
        return gold ? GOLD : BLIGHTED;
    }

    /** Its tissue, warmed toward gold once cleansed. */
    static int skin(boolean gold, int own) {
        return gold ? mix(own, GOLD_SKIN, 0.45f) : own;
    }

    static int mix(int a, int b, float t) {
        int r = Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t);
        int g = Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t);
        int bl = Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
        return r << 16 | g << 8 | bl;
    }

    /** A steady 0..1 from a seed and a salt. */
    static float hash(int seed, int salt) {
        int h = seed * 0x9E3779B1 + salt * 0x85EBCA6B;
        h ^= h >>> 15;
        h *= 0x2C1B3C6D;
        h ^= h >>> 12;
        return (h & 0xFFFFFF) / (float) 0x1000000;
    }

    private static final float NONE = Float.NaN;

    // ---- Engulfer -------------------------------------------------------------------------------------------------

    /**
     * An Engulfer (a macrophage): a great heaving mass of milky membrane, its dark nucleus and vacuoles seen through it,
     * the lattice wound over it, five pseudopods feeling over the ground. Holding someone ({@code gulp}), it swells,
     * thins (the one inside shows through), heaves faster and draws its pseudopods in.
     */
    public static void engulfer(CellMesh m, boolean gold, float t, float gulp, int seed) {
        Look l = look(gold);
        float heave = sin(t * (0.07f + 0.15f * gulp) + seed) * (0.035f + 0.05f * gulp);
        float sw = 1 + heave + 0.06f * gulp, sh = 1 - heave * 0.7f;
        // inside: the nucleus, kept to the back so whoever it holds shows in front of it, and its vacuoles
        m.blob(TISSUE, l.nucleus, 9, 12, -0.5f, 3.0f + 0.12f * sin(t * 0.05f + seed), -0.85f, 0.95f, 0.7f, 0.8f, 0.24f, t * 0.02f, seed + 3, NONE);
        for (int i = 0; i < 6; i++) {
            float a = i * 2.39f + seed + t * 0.004f, r = 1.4f + 0.3f * sin(i * 1.7f);
            float y = 1.0f + (i % 3) * 0.95f + 0.15f * sin(t * 0.03f + i);
            float s = 0.2f + 0.07f * hash(seed, i);
            m.blob(TISSUE, l.granule, 4, 6, cos(a) * r, y, sin(a) * r, s, s * 0.9f, s, 0.2f, t * 0.03f, seed + i, NONE);
        }
        m.blob(MEMBRANE, gulp > 0.5f ? l.engulferThin : l.engulfer, 18, 26, 0, 2.25f, 0, 2.2f * sw, 2.2f * sh, 2.2f * sw, 0.14f, t * 0.025f, seed, 0.1f);
        m.lattice(GLOW, l.trim, 7, 1.7f, -1.15f, 1.32f, 14, 0.085f, 0.04f, 0, gold ? 0 : 0.08f);
        // a cluster of Blight shards grown out of its shoulder
        if (!gold) {
            for (int i = 0; i < 4; i++) {
                float a = 0.9f + (i - 1.5f) * 0.32f, r = 1.25f + 0.25f * (i & 1);
                float x = sin(a) * r, z = cos(a) * r, y = 2.25f + 2.1f * sh * (float) Math.sqrt(Math.max(0, 1 - r * r / 4.84f));
                float h = 0.55f + 0.25f * hash(i, 41);
                float ex = x * (1.2f + h * 0.3f), ey = y + h, ez = z * (1.2f + h * 0.3f);
                m.shard(TISSUE, l.shard, x * 0.92f, y - 0.25f, z * 0.92f, ex, ey, ez, 0.15f);
                m.gem(GLOW, BLUE_TIP, ex, ey, ez, 0.05f, 0.08f, 0.05f);
            }
        }
        // pseudopods, creeping out over the ground, their tips lifting to feel about
        for (int i = 0; i < 5; i++) {
            float a = i * TAU / 5 + 0.35f + seed * 0.7f;
            float reach = 0.5f + 0.5f * sin(t * 0.045f + i * 1.9f + seed);
            float len = (1.4f + 1.2f * reach) * (1 - 0.55f * gulp);
            float tipLift = 0.35f * (0.5f + 0.5f * sin(t * 0.08f + i * 2.7f + seed));
            int n = 8;
            for (int k = 0; k < n; k++) {
                float s = k / (n - 1f), q = 1 - s;
                float ang = a + 0.35f * sin(s * 2.5f + t * 0.03f + i) * s;
                float r = 1.5f + len * s;
                m.path[k * 3] = sin(ang) * r;
                m.path[k * 3 + 1] = 0.22f + 0.75f * q * q + tipLift * s * s * s * s;
                m.path[k * 3 + 2] = cos(ang) * r;
                m.rad[k] = (0.5f - 0.12f * gulp) * (float) Math.pow(q, 1.2) + 0.08f;
            }
            m.tube(MEMBRANE, l.pod, n, 8, 0.6f);
            int e = (n - 1) * 3;
            m.blob(MEMBRANE, l.pod, 4, 7, m.path[e], m.path[e + 1], m.path[e + 2], 0.17f, 0.13f, 0.17f, 0.3f, t * 0.05f, seed + 9 + i, NONE);
        }
    }

    // ---- Swarmer --------------------------------------------------------------------------------------------------

    /**
     * A Swarmer (a neutrophil): a small grainy cell skittering on six stubby legs, feelers twitching ahead, two sticky
     * threads trailing (the net it bursts into). {@code walk} and {@code speed} are its walk cycle.
     */
    public static void swarmer(CellMesh m, boolean gold, float t, float walk, float speed, int seed) {
        Look l = look(gold);
        float sk = Math.min(1, speed * 2.5f);
        float by = 0.5f + Math.abs(sin(walk * 1.8f)) * 0.07f * sk + 0.02f * sin(t * 0.3f + seed);
        m.blob(TISSUE, l.swarmer, 7, 11, 0, by, 0, 0.4f, 0.33f, 0.44f, 0.2f, t * 0.08f, seed, NONE);
        m.lattice(GLOW, l.trim, 3, 1.2f, -0.6f, 1.15f, 6, 0.055f, 0.02f, seed, gold ? 0 : 0.05f);
        // legs, in two tripods
        for (int i = 0; i < 6; i++) {
            float side = i < 3 ? -1 : 1;
            int idx = i % 3;
            float cyc = walk * 1.8f + ((idx + (side > 0 ? 1 : 0)) % 2) * PI + 0.3f * sin(t * 0.2f + i) * (1 - sk);
            float lift = Math.max(0, sin(cyc)) * 0.12f * sk;
            float zz = (idx - 1) * 0.22f;
            m.path[0] = side * 0.2f;
            m.path[1] = by - 0.12f;
            m.path[2] = zz;
            m.path[3] = side * 0.42f;
            m.path[4] = by + 0.05f + lift;
            m.path[5] = zz * 1.3f + cos(cyc) * 0.08f * sk;
            m.path[6] = side * 0.58f;
            m.path[7] = lift;
            m.path[8] = zz * 1.6f + cos(cyc) * 0.16f * sk;
            m.rad[0] = 0.075f;
            m.rad[1] = 0.055f;
            m.rad[2] = 0.015f;
            m.tube(TISSUE, l.swarmerLeg, 3, 4, 0);
        }
        // feelers
        for (int s = -1; s <= 1; s += 2) {
            float tw = 0.08f * sin(t * 0.7f + s + seed);
            m.path[0] = s * 0.12f;
            m.path[1] = by + 0.08f;
            m.path[2] = 0.36f;
            m.path[3] = s * 0.24f + tw * 0.5f;
            m.path[4] = by + 0.24f;
            m.path[5] = 0.66f;
            m.path[6] = s * 0.34f + tw;
            m.path[7] = by + 0.12f + tw;
            m.path[8] = 0.9f;
            m.rad[0] = 0.05f;
            m.rad[1] = 0.03f;
            m.rad[2] = 0;
            m.tube(TISSUE, l.swarmerLeg, 3, 4, 0);
        }
        // sticky threads trailing
        for (int s = -1; s <= 1; s += 2) {
            for (int k = 0; k < 5; k++) {
                float u = k / 4f;
                m.path[k * 3] = s * (0.1f + 0.12f * u) + 0.06f * sin(t * 0.25f + u * 4 + s);
                m.path[k * 3 + 1] = by - 0.05f - 0.3f * u * u;
                m.path[k * 3 + 2] = -0.38f - 0.55f * u;
                m.rad[k] = 0.045f * (1 - u * 0.6f);
            }
            m.ribbon(GLOW, l.trim, 1, 5, 0, 1, 0);
        }
        if (gold) m.gem(GLOW, l.tip, 0, by + 0.38f, -0.02f, 0.07f, 0.1f, 0.07f);
        else {
            m.shard(TISSUE, l.shard, 0, by + 0.2f, 0, 0.02f, by + 0.6f, -0.14f, 0.1f);
            m.gem(GLOW, BLUE_TIP, 0.02f, by + 0.6f, -0.14f, 0.04f, 0.05f, 0.04f);
        }
    }

    // ---- Marker ---------------------------------------------------------------------------------------------------

    /**
     * A Marker (an antibody): a living Y adrift, turning slowly, two lit binding tips on its arms (what tags you), fins
     * along its stem rippling to keep it up.
     */
    public static void marker(CellMesh m, boolean gold, float t, int seed) {
        Look l = look(gold);
        float y0 = 1.25f + sin(t * 0.08f + seed) * 0.08f;
        m.frame(0, y0, 0, t * 0.03f + seed, 0.12f * sin(t * 0.05f + seed), 0.1f * sin(t * 0.037f + seed));
        // the stem
        for (int k = 0; k < 5; k++) {
            float s = k / 4f;
            m.path[k * 3] = 0.06f * sin(s * 3 + t * 0.1f);
            m.path[k * 3 + 1] = -1.0f + s;
            m.path[k * 3 + 2] = 0;
            m.rad[k] = 0.13f + 0.06f * s;
        }
        m.tube(TISSUE, l.marker, 5, 7, 0.7f);
        m.blob(TISSUE, l.marker, 4, 7, m.path[0], -1.02f, 0, 0.17f, 0.15f, 0.17f, 0.15f, t * 0.05f, seed, NONE);
        m.blob(TISSUE, l.marker, 5, 8, 0, 0.02f, 0, 0.25f, 0.2f, 0.23f, 0.15f, t * 0.05f, seed + 1, NONE);
        // the arms (heavy chains), opening and closing, each with its light chain alongside, lit binding tips at the ends
        float open = 0.7f + 0.1f * sin(t * 0.06f + seed);
        float pulse = 1 + 0.12f * sin(t * 0.3f + seed);
        for (int side = -1; side <= 1; side += 2) {
            float dx = side * sin(open), dy = cos(open), len = 1.05f;
            float sway = 0.04f * sin(t * 0.07f + side);
            for (int k = 0; k < 5; k++) {
                float s = k / 4f, bend = 0.1f * sin(s * PI);
                m.path[k * 3] = side * 0.08f + dx * len * s + side * bend;
                m.path[k * 3 + 1] = 0.05f + dy * len * s - bend * 0.4f;
                m.path[k * 3 + 2] = sway * s;
                m.rad[k] = 0.16f - 0.04f * s;
            }
            m.tube(TISSUE, l.marker, 5, 7, 0.7f);
            float tx = m.path[12], ty = m.path[13], tz = m.path[14];
            m.blob(GLOW, l.markerTip, 5, 8, tx + dx * 0.08f, ty + dy * 0.08f, tz, 0.19f * pulse, 0.17f * pulse, 0.19f * pulse, 0.18f, t * 0.1f,
                    seed + side, NONE);
            // the light chain: shorter, outside the arm
            float ox = side * cos(open) * 0.2f, oy = -sin(open) * 0.2f;
            for (int k = 0; k < 4; k++) {
                float s = 0.35f + 0.65f * k / 3f, bend = 0.06f * sin((s - 0.35f) / 0.65f * PI);
                m.path[k * 3] = side * 0.08f + dx * len * s + ox + side * bend;
                m.path[k * 3 + 1] = 0.05f + dy * len * s + oy;
                m.path[k * 3 + 2] = sway * s;
                m.rad[k] = 0.1f - 0.02f * k / 3f;
            }
            m.tube(TISSUE, l.marker, 4, 6, 0.4f);
            m.gem(GLOW, l.tip, m.path[9] + dx * 0.08f, m.path[10] + dy * 0.08f, m.path[11], 0.09f, 0.09f, 0.09f);
        }
        // fins down the stem, front and back, rippling
        for (int f = -1; f <= 1; f += 2) {
            for (int k = 0; k < 9; k++) {
                float s = k / 8f, w = 0.42f * sin(s * PI) * (0.7f + 0.3f * s) + 0.03f;
                m.path[k * 3] = 0.06f * sin(s * 3 + t * 0.1f) + 0.09f * sin(s * 7 - t * 0.25f + f);
                m.path[k * 3 + 1] = -1.1f + s * 1.05f;
                m.path[k * 3 + 2] = f * (0.12f + w * 0.5f);
                m.rad[k] = w;
            }
            m.ribbon(MEMBRANE, l.fin, 0.72f, 9, 1, 0, 0);
        }
        m.identity();
    }

    // ---- Lancer ---------------------------------------------------------------------------------------------------

    /**
     * A Lancer (a killer T cell): a tall lean hunter on four chitin legs, a plated hood with a lit eye-slit, hooked arms
     * and a long chitin lance. Lunging ({@code lunge}), it pitches forward, the lance levelled and thrust long, arms swept
     * back and legs flung wide; {@code attack} is its stab's swing.
     */
    public static void lancer(CellMesh m, boolean gold, float t, float walk, float speed, float lunge, float attack, int seed) {
        Look l = look(gold);
        float sk = Math.min(1, speed * 2.5f);
        float hipY = 1.55f + 0.05f * sin(walk * 1.6f) * sk - 0.25f * lunge;
        float[] legA = {0.65f, -0.65f, 2.35f, -2.35f};
        for (int i = 0; i < 4; i++) {
            float a = legA[i];
            float cyc = walk * 0.8f + (i == 0 || i == 3 ? 0 : PI);
            float lift = Math.max(0, sin(cyc)) * 0.25f * sk * (1 - lunge);
            float back = i >= 2 ? 1 : -1;
            float reach = 1.05f + 0.25f * lunge;
            float fx = sin(a) * reach, fz = cos(a) * reach + cos(cyc) * 0.3f * sk * (1 - lunge) + back * 0.35f * lunge;
            float kx = sin(a) * 0.72f, kz = cos(a) * 0.72f + back * 0.15f * lunge;
            m.path[0] = sin(a) * 0.22f;
            m.path[1] = hipY;
            m.path[2] = cos(a) * 0.22f;
            m.path[3] = kx;
            m.path[4] = hipY + 0.5f;
            m.path[5] = kz;
            m.path[6] = (kx + fx) * 0.5f + sin(a) * 0.12f;
            m.path[7] = (hipY + 0.5f + lift) * 0.5f;
            m.path[8] = (kz + fz) * 0.5f;
            m.path[9] = fx;
            m.path[10] = lift;
            m.path[11] = fz;
            m.rad[0] = 0.12f;
            m.rad[1] = 0.085f;
            m.rad[2] = 0.06f;
            m.rad[3] = 0.015f;
            m.tube(TISSUE, l.lancerLeg, 4, 5, 0.5f);
        }
        float pitch = 0.08f + 0.55f * lunge;
        m.frame(0, hipY, 0, 0, pitch, 0.04f * sin(walk * 0.8f) * sk);
        m.blob(TISSUE, l.lancer, 11, 14, 0, 0.95f, 0, 0.5f, 1.05f, 0.46f, 0.1f, t * 0.04f, seed, NONE);
        m.lattice(GLOW, l.trim, 3, 2.2f, -1.1f, 1.2f, 10, 0.07f, 0.02f, 0, gold ? 0 : 0.05f);
        // the hood, its eye-slit and crest
        m.blob(TISSUE, l.plate, 7, 12, 0, 2.05f, 0.1f, 0.42f, 0.34f, 0.56f, 0.12f, t * 0.02f, seed + 5, NONE);
        for (int k = 0; k < 6; k++) {
            float th = -0.75f + 1.5f * k / 5f;
            m.path[k * 3] = 0.44f * sin(th);
            m.path[k * 3 + 1] = 2.06f;
            m.path[k * 3 + 2] = 0.1f + 0.585f * cos(th);
            m.nrm[k * 3] = sin(th);
            m.nrm[k * 3 + 1] = 0;
            m.nrm[k * 3 + 2] = cos(th);
            m.rad[k] = 0.085f * (1 - 0.5f * Math.abs(th));
        }
        m.ribbon(GLOW, l.tip, 1, 6, 0, 0, 0);
        for (int i = 0; i < 3; i++) m.shard(TISSUE, l.plate, (i - 1) * 0.16f, 2.25f, -0.1f, (i - 1) * 0.3f, 2.55f - Math.abs(i - 1) * 0.12f, -0.75f, 0.1f);
        // the lance, from its chest: lowered at rest, levelled and thrust long in the lunge
        float dy = -0.42f + (0.55f + 0.42f) * lunge, dz = 0.9f;
        float dl = (float) Math.sqrt(dy * dy + dz * dz);
        dy /= dl;
        dz /= dl;
        float len = 1.5f + 1.0f * lunge + 0.3f * attack;
        for (int k = 0; k < 6; k++) {
            float s = k / 5f;
            m.path[k * 3] = 0;
            m.path[k * 3 + 1] = 1.35f + dy * len * s + 0.08f * sin(s * PI);
            m.path[k * 3 + 2] = 0.35f + dz * len * s;
            m.rad[k] = 0.2f * (1 - s) + 0.01f;
        }
        m.tube(TISSUE, l.lancerLeg, 6, 6, 0.9f);
        m.gem(GLOW, l.tip, m.path[15], m.path[16], m.path[17] + 0.06f, 0.05f, 0.05f, 0.12f);
        // hooked arms
        for (int s = -1; s <= 1; s += 2) {
            m.path[0] = s * 0.42f;
            m.path[1] = 1.6f;
            m.path[2] = 0.1f;
            m.path[3] = s * 0.78f;
            m.path[4] = 1.15f - 0.2f * lunge;
            m.path[5] = 0.35f - 0.6f * lunge;
            m.path[6] = s * 0.7f;
            m.path[7] = 0.75f;
            m.path[8] = 0.72f - 0.95f * lunge;
            m.path[9] = s * 0.5f;
            m.path[10] = 0.85f + 0.08f * sin(t * 0.1f + s);
            m.path[11] = 0.9f - 1.0f * lunge;
            m.rad[0] = 0.1f;
            m.rad[1] = 0.075f;
            m.rad[2] = 0.05f;
            m.rad[3] = 0;
            m.tube(TISSUE, l.lancerLeg, 4, 5, 0.3f);
        }
        m.identity();
    }

    // ---- Mender ---------------------------------------------------------------------------------------------------

    /**
     * Menders (platelets): three flat lumpy discs strung together by lit fibrin threads, rippling through the air, each
     * with a lit ring of granules and spiny filopodia round its rim. Latched on ({@code sit}: sealing a door, draining a
     * battery), they bunch up and flatten and their filopodia reach out long.
     */
    public static void mender(CellMesh m, boolean gold, float t, float sit, int seed) {
        Look l = look(gold);
        float speed = 0.1f + 0.15f * sit;
        float px = 0, py = 0, pz = 0;
        for (int i = 0; i < 3; i++) {
            float along = (i - 1) * 0.95f * (1 - 0.3f * sit);
            float ph = i * 1.3f + t * speed + seed;
            float y = 0.42f + 0.16f * sin(ph) * (1 - 0.6f * sit);
            m.frame(0, y, along, i * 0.7f + t * 0.01f, 0.25f * cos(ph) * (1 - sit), 0.15f * sin(t * 0.07f + i));
            m.blob(TISSUE, l.mender, 6, 14, 0, 0, 0, 0.6f, 0.2f, 0.6f, 0.16f, t * 0.05f, seed + i, NONE);
            for (int k = 0; k <= 10; k++) {
                float a = TAU * k / 10;
                m.path[k * 3] = cos(a) * 0.26f;
                m.path[k * 3 + 1] = 0.17f;
                m.path[k * 3 + 2] = sin(a) * 0.26f;
                m.rad[k] = 0.08f;
            }
            m.ribbon(GLOW, l.trim, 1, 11, 0, 1, 0);
            m.gem(GLOW, l.tip, 0, 0.18f, 0, 0.09f, 0.05f, 0.09f);
            for (int j = 0; j < 7; j++) {
                float a = j * TAU / 7 + i, len = 0.16f + 0.32f * sit + 0.05f * sin(t * 0.2f + j + i);
                float ca = cos(a), sa = sin(a), wig = 0.05f * sin(t * 0.15f + j * 2);
                m.path[0] = ca * 0.5f;
                m.path[1] = 0;
                m.path[2] = sa * 0.5f;
                m.path[3] = ca * (0.52f + len * 0.6f) - sa * wig;
                m.path[4] = 0.04f;
                m.path[5] = sa * (0.52f + len * 0.6f) + ca * wig;
                m.path[6] = ca * (0.52f + len) - sa * wig * 2;
                m.path[7] = -0.02f - 0.08f * sit;
                m.path[8] = sa * (0.52f + len) + ca * wig * 2;
                m.rad[0] = 0.05f;
                m.rad[1] = 0.03f;
                m.rad[2] = 0;
                m.tube(TISSUE, l.mender, 3, 4, 0);
            }
            // fibrin to the one before
            float[] here = m.path;
            m.at(0, 0.02f, 0, scratch, 0);
            float hx = scratch[0], hy = scratch[1], hz = scratch[2];
            if (i > 0) {
                m.identity();
                for (int s = -1; s <= 1; s += 2) {
                    for (int k = 0; k < 6; k++) {
                        float u = k / 5f;
                        here[k * 3] = s * 0.12f + (px + (hx - px) * u) + 0.03f * sin(t * 0.2f + u * 5 + s);
                        here[k * 3 + 1] = py + (hy - py) * u - 0.08f * sin(u * PI);
                        here[k * 3 + 2] = pz + (hz - pz) * u;
                        m.rad[k] = 0.035f;
                    }
                    m.ribbon(GLOW, l.trim, 1, 6, 0, 1, 0);
                }
            }
            px = hx;
            py = hy;
            pz = hz;
        }
        m.identity();
    }

    private static final float[] scratch = new float[3];

    // ---- Scribe ---------------------------------------------------------------------------------------------------

    /**
     * A Scribe (a B cell): a round cell on a squat foot, belted in plates, its great nucleus and the antibodies it is
     * making seen through its membrane; two quill arms write lit glyphs (little Ys, the antibodies it writes against what
     * has hurt the cells) in the air before it. Writing ({@code write}), the quills scratch fast and the glyphs burn.
     */
    public static void scribe(CellMesh m, boolean gold, float t, float write, int seed) {
        Look l = look(gold);
        m.blob(TISSUE, l.scribeFoot, 6, 14, 0, 0.3f, 0, 0.85f, 0.3f, 0.85f, 0.15f, t * 0.02f, seed + 2, 0.03f);
        m.blob(TISSUE, l.nucleus, 9, 12, 0, 1.45f, -0.12f, 0.62f, 0.58f, 0.58f, 0.12f, t * 0.02f, seed + 3, NONE);
        for (int j = 0; j < 5; j++) {
            float a = j * TAU / 5 + t * 0.02f, y = 1.45f + 0.35f * sin(j * 2 + t * 0.03f);
            m.gem(GLOW, l.tip, sin(a) * 0.78f, y, cos(a) * 0.78f - 0.05f, 0.06f, 0.08f, 0.06f);
        }
        m.blob(MEMBRANE, l.scribe, 12, 18, 0, 1.4f, 0, 1.0f, 0.98f, 1.0f, 0.07f, t * 0.03f, seed, NONE);
        m.lattice(GLOW, l.trim, 4, 1.8f, -1.0f, 1.2f, 10, 0.08f, 0.03f, 0.3f, gold ? 0 : 0.06f);
        // plates: a crown, and a belt round its waist open at the front for the arms
        m.blob(TISSUE, l.plate, 5, 12, 0, 2.38f, 0, 0.5f, 0.13f, 0.5f, 0.15f, t * 0.02f, seed + 4, NONE);
        for (int j = 1; j < 6; j++) {
            float a = j * TAU / 6;
            m.frame(sin(a) * 0.97f, 1.2f, cos(a) * 0.97f, a, -0.28f, 0);
            m.blob(TISSUE, l.plate, 4, 8, 0, 0, 0, 0.38f, 0.24f, 0.08f, 0.15f, t * 0.02f, seed + 5 + j, NONE);
        }
        m.identity();
        // the quill arms
        float wr = write;
        for (int s = -1; s <= 1; s += 2) {
            float wx = wr * 0.11f * sin(t * 0.9f + s), wy = wr * 0.08f * sin(t * 1.7f + s * 2);
            float nx = s * (0.22f + 0.18f * (1 - wr)) + wx, ny = 2.2f + 0.4f * (1 - wr) + wy + 0.04f * sin(t * 0.05f + s);
            float nz = 1.5f - 0.35f * (1 - wr);
            float ax = s * 0.42f, ay = 1.95f, az = 0.72f, cx = s * 0.62f, cy = 2.55f, cz = 1.0f;
            for (int k = 0; k < 6; k++) {
                float u = k / 5f, a = (1 - u) * (1 - u), b = 2 * u * (1 - u), c = u * u;
                m.path[k * 3] = a * ax + b * cx + c * nx;
                m.path[k * 3 + 1] = a * ay + b * cy + c * ny;
                m.path[k * 3 + 2] = a * az + b * cz + c * nz;
                m.rad[k] = 0.085f * (1 - u) + 0.012f;
            }
            m.tube(TISSUE, l.scribeFoot, 6, 5, 0);
            m.gem(GLOW, l.tip, nx, ny, nz + 0.03f, 0.05f, 0.07f, 0.05f);
        }
        // the glyphs it writes: three little Ys, the newest still being drawn
        if (wr > 0.05f) {
            int cur = Math.floorMod((int) (t / 30), 3);
            float frac = (t / 30) - (float) Math.floor(t / 30);
            float sc = 1.3f + 0.3f * wr;
            for (int g = 0; g < 3; g++) {
                float gx = (g - 1) * 0.5f, gy = 2.3f + 0.06f * sin(g * 2.1f + t * 0.04f), gz = 1.65f;
                float done = g == cur ? frac : 1;
                int rgb = g == cur ? l.tip : l.trim;
                // stem, then the two arms
                stroke(m, rgb, gx, gy - 0.16f * sc, gz, gx, gy, gz, Math.min(1, done * 3));
                if (done > 0.33f) stroke(m, rgb, gx, gy, gz, gx - 0.11f * sc, gy + 0.14f * sc, gz, Math.min(1, (done - 0.33f) * 3));
                if (done > 0.66f) stroke(m, rgb, gx, gy, gz, gx + 0.11f * sc, gy + 0.14f * sc, gz, Math.min(1, (done - 0.66f) * 3));
            }
        }
    }

    /** One lit stroke of a glyph, drawn {@code part} of the way. */
    private static void stroke(CellMesh m, int rgb, float x0, float y0, float z0, float x1, float y1, float z1, float part) {
        m.path[0] = x0;
        m.path[1] = y0;
        m.path[2] = z0;
        m.path[3] = x0 + (x1 - x0) * part;
        m.path[4] = y0 + (y1 - y0) * part;
        m.path[5] = z0 + (z1 - z0) * part;
        m.rad[0] = m.rad[1] = 0.06f;
        m.ribbon(GLOW, rgb, 1, 2, 0, 0, 1);
    }
}
