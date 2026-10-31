package com.jams.relicforge.client.sky;

import com.jams.relicforge.client.secret.SkyGlyphRender;
import com.jams.relicforge.core.secret.HouseScript;
import com.jams.relicforge.network.SkyGlyphsPacket;
import com.jams.relicforge.secret.SkyGlyphs;
import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

import static com.jams.relicforge.client.sky.IndoorSky.*;
import static com.jams.relicforge.client.sky.SkyScreens.*;

/**
 * rf666: a sky clue drawn on one of the dome's own screens (Jams: the floating panel didn't tile with the others). The
 * screen whose middle lies nearest the line's direction from where you stand goes dark and shows the line, laid out
 * the way you see it (left to right, upright) whichever way that screen's angle and radius run.
 */
final class SkyGlyphScreens {
    private SkyGlyphScreens() {}

    static final float[] PANEL = {0.08f, 0.09f, 0.11f}, INK = {0.82f, 0.94f, 1f};

    /** Draws the lines showing now onto their screens; whether any were. Called inside the screens' colour pass. */
    static boolean draw(BufferBuilder b, Matrix4f pose, ClientLevel level, double now) {
        List<SkyGlyphsPacket.Line> lines = SkyGlyphRender.showing(level);
        if (lines.isEmpty()) return false;
        long t = level.getGameTime();
        for (int li = 0; li < lines.size(); li++) {
            SkyGlyphsPacket.Line l = lines.get(li);
            if (SkyGlyphRender.droppedOut(t, li)) continue;
            Vec3 d = SkyGlyphs.dir(l.yaw(), l.elevation());
            int[] best = nearest(d);
            if (best == null) continue;
            screen(b, pose, best[0], best[1], l.glyphs());
        }
        return true;
    }

    /** The screen (ring, seg) whose middle is nearest direction {@code d} from the viewer. */
    static int[] nearest(Vec3 d) {
        float sp = spread();
        double bestDot = -2;
        int[] best = null;
        for (int ring = 0; ring < RINGS_P; ring++) {
            float r = Math.min(WALL, (ring + 0.5f) * PANEL_STEP);
            for (int seg = 0; seg < SEGS; seg++) {
                if (holedPanel(ring, seg)) continue;
                double th = th(seg, 0.5f);
                double x = r * sp * Math.cos(th) - viewX, y = vaultY(r) - viewY, z = r * sp * Math.sin(th) - viewZ;
                double len = Math.sqrt(x * x + y * y + z * z);
                if (len < 1) continue;
                double dot = (x * d.x + y * d.y + z * d.z) / len;
                if (dot > bestDot) {
                    bestDot = dot;
                    best = new int[] {ring, seg};
                }
            }
        }
        return best;
    }

    /** Screen (ring, seg) dark, with {@code glyphs} across it as the viewer reads it. */
    static void screen(BufferBuilder b, Matrix4f pose, int ring, int seg, int[] glyphs) {
        float sp = spread();
        float r0 = ring * PANEL_STEP, r1 = Math.min(WALL, r0 + PANEL_STEP), r = (r0 + r1) / 2;
        float th = th(seg, 0.5f);
        // The screen's two directions (angle, radius) and their lengths, and the viewer's right and up toward it.
        Vector3f tTh = new Vector3f((float) -Math.sin(th), 0, (float) Math.cos(th));
        float dy = (vaultY(r1) - vaultY(r0)) / Math.max(r1 - r0, 1);
        Vector3f tR = new Vector3f(sp * (float) Math.cos(th), dy, sp * (float) Math.sin(th));
        float lenTh = r * sp * (float) (Math.PI * 2 / SEGS), lenR = (r1 - r0) * tR.length();
        tR.normalize();
        Vector3f f = new Vector3f(r * sp * (float) Math.cos(th) - viewX, vaultY(r) - viewY, r * sp * (float) Math.sin(th) - viewZ).normalize();
        Vector3f right = new Vector3f(f).cross(0, 1, 0);
        if (right.lengthSquared() < 1e-6f) right.set(tTh);
        right.normalize();
        Vector3f up = new Vector3f(right).cross(f).normalize();
        // Which of the screen's directions runs across the viewer's line, and which way.
        boolean xAngle = Math.abs(right.dot(tTh)) >= Math.abs(right.dot(tR));
        float sx = Math.signum(xAngle ? right.dot(tTh) : right.dot(tR)), sy = Math.signum(xAngle ? up.dot(tR) : up.dot(tTh));
        if (sx == 0) sx = 1;
        if (sy == 0) sy = 1;
        float lx = xAngle ? lenTh : lenR, ly = xAngle ? lenR : lenTh;

        flat(b, pose, 0, ring, seg, 0, 1, 0, 1, PANEL, 0.9f);
        int n = glyphs.length;
        // One glyph's cell: as large as both lengths allow, three wide to four high.
        float cw = Math.min(lx * 0.86f / n, ly * 0.62f * 0.75f), ch = cw / 0.75f;
        float x0 = -n * cw / 2;
        for (int i = 0; i < n; i++) {
            int g = glyphs[i];
            if (g < 0) continue;
            float gx = x0 + i * cw + cw * 0.2f, gy = -ch / 2, sw = cw * 0.6f / 2, sh = ch / 2, w = cw * 0.08f;
            for (int[] s : HouseScript.strokes(g)) {
                float ax = gx + s[0] * sw, ay = gy + (2 - s[1]) * sh, bx = gx + s[2] * sw, by = gy + (2 - s[3]) * sh;
                rect(b, pose, ring, seg, xAngle, sx, sy, lx, ly, Math.min(ax, bx) - w, Math.min(ay, by) - w, Math.max(ax, bx) + w, Math.max(ay, by) + w);
            }
        }
    }

    /** A rectangle in the viewer's terms (x right, y up, from the screen's middle) onto the screen's angle and radius. */
    private static void rect(BufferBuilder b, Matrix4f pose, int ring, int seg, boolean xAngle, float sx, float sy, float lx, float ly,
                             float x0, float y0, float x1, float y1) {
        float a0 = 0.5f + sx * x0 / lx, a1 = 0.5f + sx * x1 / lx, b0 = 0.5f + sy * y0 / ly, b1 = 0.5f + sy * y1 / ly;
        float u0 = Math.min(a0, a1), u1 = Math.max(a0, a1), v0 = Math.min(b0, b1), v1 = Math.max(b0, b1);
        if (xAngle) flat(b, pose, 0, ring, seg, u0, u1, v0, v1, INK, 0.95f);
        else flat(b, pose, 0, ring, seg, v0, v1, u0, u1, INK, 0.95f);
    }
}
