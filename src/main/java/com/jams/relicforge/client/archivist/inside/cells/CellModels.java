package com.jams.relicforge.client.archivist.inside.cells;

import com.jams.relicforge.archivist.inside.cells.Engulfer;
import com.jams.relicforge.archivist.inside.cells.Lancer;
import com.jams.relicforge.archivist.inside.cells.Marker;
import com.jams.relicforge.archivist.inside.cells.Mender;
import com.jams.relicforge.archivist.inside.cells.Scribe;
import com.jams.relicforge.archivist.inside.cells.Swarmer;

import java.util.List;

/**
 * The cells' shapes, as the approved roster draws them (blight/archivist-inside/cells.png, tools/inside_preview
 * InsidePreview#cells): boxes in the cell's own frame, feet at y 0, facing +z. Blighted, a cell is pale tissue with the
 * Blight's blue lattice lit through it; gold (its spawner cleansed), its tissue warms and the lattice turns to gold light.
 */
final class CellModels {
    private CellModels() {}

    /** One box: centre, half sizes, a turn round its own vertical (radians, x toward z), colour, lit. */
    record Part(float cx, float cy, float cz, float hx, float hy, float hz, float yaw, int rgb, boolean glow) {}

    /** Facing +z, in the preview's own turn (forward is (cos yaw, sin yaw) in x, z). */
    static final float F = (float) (Math.PI / 2);

    static final int BLUE = 0x2E9BFF, BLUE_TIP = 0x6FC0FF, GOLD_LIGHT = 0xFFD98A, GOLD_SKIN = 0xE6CF96, GOLD_PLATE = 0xA6864C,
            MEMBRANE = 0xE9E4DA, CHITIN = 0x1A1C23, CHITIN_EDGE = 0x2A2D38, NUCLEUS = 0x6E4A7A;

    static int trim(boolean gold) {
        return gold ? GOLD_LIGHT : BLUE;
    }

    static int tip(boolean gold) {
        return gold ? GOLD_LIGHT : BLUE_TIP;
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

    static void box(List<Part> out, float x, float y, float z, float hx, float hy, float hz, float yaw, int rgb, boolean glow) {
        out.add(new Part(x, y, z, hx, hy, hz, yaw, rgb, glow));
    }

    /** An Engulfer: a great pale mass reaching out arms, its nucleus dark inside, the lattice in bands round it. */
    static void engulfer(List<Part> out, Engulfer e, float t) {
        boolean gold = e.gold();
        int m = skin(gold, MEMBRANE), d = skin(gold, 0xC9C2B4);
        float yaw = F, s = 0.85f;
        // it heaves; faster and fuller with someone inside
        float heave = (float) Math.sin(t * (e.holding() ? 0.25 : 0.08)) * (e.holding() ? 0.12f : 0.05f);
        float k = s * (1 + heave);
        box(out, 0, 2.6f * s, 0, 2.6f * k, 2.2f * s, 2.6f * k, yaw, m, false);
        box(out, 0, 2.6f * s, 0, 2.9f * k, 1.6f * s, 2.0f * k, yaw + 0.5f, d, false);
        box(out, 0, 4.7f * s, 0, 1.8f * k, 0.8f * s, 1.8f * k, yaw + 0.2f, m, false);
        // pseudopods reaching, slowly
        for (int i = 0; i < 4; i++) {
            float a = yaw + (float) (Math.PI / 2 * i + 0.3f);
            float reach = 3.6f + 0.25f * (float) Math.sin(t * 0.06 + i * 1.7);
            float px = (float) Math.cos(a) * reach * s, pz = (float) Math.sin(a) * reach * s;
            box(out, px, (1.2f + 0.6f * (i % 2)) * s, pz, 1.3f * s, 0.6f * s, 0.6f * s, a, d, false);
        }
        box(out, (float) Math.cos(yaw - 1.2f) * 2.0f * s, 3.1f * s, (float) Math.sin(yaw - 1.2f) * 2.0f * s, 1.0f * s, 0.9f * s, 1.0f * s, yaw,
                skin(gold, NUCLEUS), false);
        for (int i = 0; i < 3; i++) box(out, 0, (1.4f + i * 1.2f) * s, 0, 2.65f * k, 0.1f * s, 2.65f * k, yaw, trim(gold), true);
        if (!gold) box(out, -1.0f * s, 3.6f * s, 1.4f * s, 1.2f * s, 1.0f * s, 1.3f * s, yaw + 0.3f, CHITIN, false);
    }

    /** A Swarmer: small, quick, many; its knobs lit. */
    static void swarmer(List<Part> out, Swarmer e, float t, float walk) {
        boolean gold = e.gold();
        int m = skin(gold, 0xEDE6D8);
        float yaw = F, hop = Math.abs((float) Math.sin(walk * 0.9f)) * 0.18f;
        box(out, 0, 0.55f + hop, 0, 0.5f, 0.45f, 0.5f, yaw, m, false);
        for (int i = 0; i < 4; i++) {
            float a = yaw + (float) (Math.PI / 2 * i) + t * 0.05f;
            box(out, (float) Math.cos(a) * 0.6f, 0.55f + hop, (float) Math.sin(a) * 0.6f, 0.15f, 0.15f, 0.15f, a, trim(gold), true);
        }
        box(out, 0, 1.05f + hop, 0, 0.2f, 0.12f, 0.2f, yaw, gold ? GOLD_LIGHT : CHITIN, gold);
    }

    /** A Marker: a Y of three limbs, drifting and turning, its tips lit. */
    static void marker(List<Part> out, Marker e, float t) {
        boolean gold = e.gold();
        int m = skin(gold, 0xE6DCCB);
        float yaw = F + t * 0.03f, y = 1.2f + (float) Math.sin(t * 0.08) * 0.08f;
        box(out, 0, y - 0.6f, 0, 0.18f, 0.6f, 0.18f, yaw, m, false);
        float c = (float) Math.cos(yaw), sn = (float) Math.sin(yaw);
        float glowK = 0.22f + 0.04f * (float) Math.sin(t * 0.3);
        for (int s = -1; s <= 1; s += 2) {
            float ox = c * s * 0.45f, oz = sn * s * 0.45f;
            box(out, ox, y + 0.45f, oz, 0.16f, 0.5f, 0.16f, yaw, m, false);
            box(out, ox * 1.9f, y + 1.05f, oz * 1.9f, glowK, glowK, glowK, yaw, tip(gold), true);
        }
    }

    /** A Lancer: tall and lean, its lance of chitin forward (thrust out in a lunge). */
    static void lancer(List<Part> out, Lancer e, float t) {
        boolean gold = e.gold();
        int m = skin(gold, 0xDCD3C3), h = gold ? GOLD_PLATE : CHITIN;
        float yaw = F, thrust = e.dashing() ? 0.6f : 0;
        box(out, 0, 1.6f, 0, 0.6f, 1.6f, 0.6f, yaw, m, false);
        box(out, 0, 3.5f, 0, 0.75f, 0.45f, 0.75f, yaw, h, false);
        float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
        for (int i = 1; i <= 3; i++)
            box(out, c * (0.6f + i * 0.7f + thrust), 2.4f, s * (0.6f + i * 0.7f + thrust), 0.4f - i * 0.08f, 0.15f, 0.15f, yaw, h, false);
        box(out, c * (3.2f + thrust), 2.4f, s * (3.2f + thrust), 0.25f, 0.1f, 0.1f, yaw, trim(gold), true);
        // its eye-slit
        box(out, c * 0.62f, 3.5f, s * 0.62f, 0.05f, 0.12f, 0.4f, yaw, trim(gold), true);
    }

    /** A Mender: a string of flat discs, rippling; lit centres. */
    static void mender(List<Part> out, Mender e, float t) {
        boolean gold = e.gold();
        int m = skin(gold, 0xD9B8A0);
        float yaw = F, c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
        float speed = e.sitting() ? 0.25f : 0.1f;
        for (int i = 0; i < 4; i++) {
            float along = (i - 1.5f) * 0.9f;
            float py = 0.45f + (float) Math.sin(i * 1.3f + t * speed) * 0.3f;
            float turn = yaw + i * 0.4f + t * 0.02f;
            box(out, c * along, py, s * along, 0.55f, 0.12f, 0.55f, turn, m, false);
            box(out, c * along, py + 0.13f, s * along, 0.25f, 0.02f, 0.25f, turn, trim(gold), true);
        }
    }

    /** A Scribe: a round cell in plates, a tendril up and the lit glyphs it writes in the air. */
    static void scribe(List<Part> out, Scribe e, float t) {
        boolean gold = e.gold();
        int m = skin(gold, 0xE4DACB), p = gold ? GOLD_PLATE : CHITIN_EDGE;
        float yaw = F - 0.6f;
        box(out, 0, 1.3f, 0, 1.0f, 1.0f, 1.0f, yaw, m, false);
        box(out, 0, 2.4f, 0, 0.7f, 0.25f, 0.7f, yaw + 0.4f, p, false);
        box(out, 0, 0.35f, 0, 0.7f, 0.25f, 0.7f, yaw + 0.4f, p, false);
        float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
        // the tendril: from its side up to the glyphs
        float ax = c, ay = 1.6f, az = s, bx = c * 1.6f, by = 3.2f, bz = s * 1.6f;
        int n = 5;
        for (int i = 0; i < n; i++) {
            float u = (i + 0.5f) / n;
            box(out, ax + (bx - ax) * u, ay + (by - ay) * u, az + (bz - az) * u, 0.08f, 0.2f, 0.08f, yaw, trim(gold), true);
        }
        boolean writing = e.writing();
        for (int i = 0; i < 4; i++) {
            float gx = c * 1.8f - s * (i - 1.5f) * 0.55f, gz = s * 1.8f + c * (i - 1.5f) * 0.55f;
            float flick = writing ? 0.06f * (float) Math.sin(t * 1.3f + i * 2.1f) : 0;
            box(out, gx, 3.5f + (i % 2) * 0.25f + flick, gz, 0.04f, 0.2f + (writing ? 0.05f : 0), 0.18f, yaw, writing ? tip(gold) : trim(gold), true);
        }
    }
}
