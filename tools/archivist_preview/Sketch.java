import com.jams.relicforge.client.archivist.WitnessMesh;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * The Under-Archivists' rough sketch of the Archivist as it was before the Blight: the body ({@link WitnessMesh}, all
 * its own, arms folded) rendered as the previews do, then redrawn as pen and ink on old paper: outlines from its
 * edges, hatching for its shadows, notes in the margins. The page a drop from an Under-Archivist would show.
 */
final class Sketch {
    private Sketch() {}

    static final int INK = 0x2D2018, PAPER = 0xECDFC4;

    static void draw(String out) throws Exception {
        ArchivistPreview.W = 900;
        ArchivistPreview.H = 1150;
        ArchivistPreview.SS = 2;
        ArchivistPreview.plainBack = true;
        ArchivistPreview.screenSun = false;
        ArchivistPreview.tear.t = -1;
        WitnessMesh.Look look = ArchivistPreview.look;
        look.blight = 0;
        look.open = 0.5f;
        look.eyes = 0.55f;
        look.reach = 0;
        look.reachTo = null;
        look.grip = 0.3f;
        look.dim = 0;
        look.glare = false;
        ArchivistPreview.core = new float[] {0, 12000, 0};
        ArchivistPreview.lookToward(-16500, 7000, 10000, 0, 9900, 0, 58);
        double tick = System.getenv("SKT") != null ? Double.parseDouble(System.getenv("SKT")) : 420;
        ArchivistPreview.frameNoDome(tick);
        int w = ArchivistPreview.w, h = ArchivistPreview.h;
        float[] buf = ArchivistPreview.buf;

        float[] lum = new float[w * h];
        for (int i = 0; i < w * h; i++) lum[i] = (float) Math.sqrt(0.3f * buf[i * 3] + 0.59f * buf[i * 3 + 1] + 0.11f * buf[i * 3 + 2]);
        float[] ink = new float[w * h];
        for (int y = 1; y < h - 1; y++) {
            for (int x = 1; x < w - 1; x++) {
                int i = y * w + x;
                boolean in = lum[i] > 0.06f;
                // a wobble, as a hand would draw it
                float jx = 2.2f * (float) Math.sin(y * 0.031f + x * 0.007f), jy = 2.2f * (float) Math.cos(x * 0.027f - y * 0.006f);
                int sx = clampI(Math.round(x + jx), 1, w - 2), sy = clampI(Math.round(y + jy), 1, h - 2);
                float gx = sample(lum, w, sx + 1, sy - 1) + 2 * sample(lum, w, sx + 1, sy) + sample(lum, w, sx + 1, sy + 1)
                        - sample(lum, w, sx - 1, sy - 1) - 2 * sample(lum, w, sx - 1, sy) - sample(lum, w, sx - 1, sy + 1);
                float gy = sample(lum, w, sx - 1, sy + 1) + 2 * sample(lum, w, sx, sy + 1) + sample(lum, w, sx + 1, sy + 1)
                        - sample(lum, w, sx - 1, sy - 1) - 2 * sample(lum, w, sx, sy - 1) - sample(lum, w, sx + 1, sy - 1);
                float g = (float) Math.sqrt(gx * gx + gy * gy);
                float a = 0;
                if (g > 0.32f) a = Math.min(0.95f, (g - 0.32f) * 2.2f + 0.45f);
                if (in) {
                    // hatching: one way for shade, crossed for deeper shade, a third pass for the darkest
                    float tone = 1 - smooth((lum[i] - 0.18f) / 0.7f);
                    float sp = 9;
                    float uA = (x + y + 6 * (float) Math.sin(y * 0.013f)) / sp, uB = (x - y + 6 * (float) Math.sin(x * 0.011f)) / sp, uC = (y + 4 * (float) Math.sin(x * 0.02f)) / sp;
                    a = Math.max(a, hatch(uA, (x - y) / 50f, tone, 0.18f) * 0.6f);
                    a = Math.max(a, hatch(uB, (x + y) / 50f, tone, 0.5f) * 0.55f);
                    a = Math.max(a, hatch(uC, x / 50f, tone, 0.78f) * 0.5f);
                }
                ink[i] = a;
            }
        }

        // the paper: mottled, darker to its torn edges, a fold across it, a stain or two
        BufferedImage img = new BufferedImage(ArchivistPreview.W, ArchivistPreview.H, BufferedImage.TYPE_INT_RGB);
        int W = ArchivistPreview.W, H = ArchivistPreview.H, SS = 2;
        float[] paper = ArchivistPreview.rgb(PAPER), inkC = ArchivistPreview.rgb(INK), table = ArchivistPreview.rgb(0x241A14);
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                float a = 0;
                for (int j = 0; j < SS; j++) for (int i = 0; i < SS; i++) a += ink[(y * SS + j) * w + x * SS + i];
                a /= SS * SS;
                float mott = 0.6f * ArchivistPreview.tileNoise(x * 256f / W, y * 256f / H, 6, 31) + 0.4f * ArchivistPreview.tileNoise(x * 256f / W, y * 256f / H, 23, 32);
                float edge = Math.min(Math.min(x, W - 1 - x), Math.min(y, H - 1 - y));
                // torn edges: ragged along whichever side is nearest
                float along = (edge == x || edge == W - 1 - x) ? y + (x > W / 2 ? 2000 : 0) : x + (y > H / 2 ? 4000 : 6000);
                float torn = 6 + 12 * ArchivistPreview.tileNoise(along * 0.9f % 256, along * 0.9f / 256 * 7 % 256, 24, 33) + 4 * ArchivistPreview.hash((int) along / 3, 0, 35);
                float k = 0.88f + 0.12f * mott - 0.16f * (float) Math.exp(-edge / 45f);
                float fold = Math.abs(y - H * 0.47f);
                if (fold < 3) k -= 0.07f * (1 - fold / 3);
                else if (y > H * 0.47f && fold < 14) k -= 0.025f * (1 - fold / 14);
                float stain = ArchivistPreview.tileNoise(x * 256f / W + 40, y * 256f / H + 90, 4, 34);
                float[] c = {paper[0] * k, paper[1] * k, paper[2] * k};
                if (stain > 0.8f) {
                    float s = (stain - 0.8f) * 2.5f;
                    c = new float[] {c[0] * (1 - 0.18f * s), c[1] * (1 - 0.24f * s), c[2] * (1 - 0.34f * s)};
                }
                c = ArchivistPreview.mix(c, inkC, a);
                if (edge < torn) c = table;
                img.setRGB(x, y, (ArchivistPreview.to8(c[0]) << 16) | (ArchivistPreview.to8(c[1]) << 8) | ArchivistPreview.to8(c[2]));
            }
        }

        // the notes
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        Color pen = new Color(0x2D, 0x20, 0x18, 225);
        g.setColor(pen);
        note(g, "The Archivist", 60, 92, 44, -0.02f, Font.BOLD | Font.ITALIC);
        g.setStroke(new BasicStroke(2f));
        wobbly(g, 58, 104, 400, 100, 1);
        note(g, "as it was. as it is not", 62, 136, 21, -0.015f, Font.ITALIC);
        scribble(g, 330, 136, 170, 11);

        float[] core = ArchivistPreview.core;
        float[] sun = project(core);
        note(g, "the noon we had was its lid", 540, 196, 21, 0.02f, Font.ITALIC);
        note(g, "under the lid, the reader", 565, 222, 21, 0.02f, Font.ITALIC);
        leader(g, 640, 232, sun[0] + 20, sun[1] - 30);

        // the topmost point of the outer wheels, for its note
        float[] top = null;
        for (int r = 3; r < 6; r++) {
            for (int k = 0; k < 64; k++) {
                float[] q = project(add(core, WitnessMesh.ringPoint(look, r, k / 64f)));
                if (q[0] < 400 && (top == null || q[1] < top[1])) top = q;
            }
        }
        note(g, "turning, and turning against", 70, 200, 21, -0.02f, Font.ITALIC);
        note(g, "count them. you will not", 80, 226, 21, -0.02f, Font.ITALIC);
        leader(g, 200, 236, top[0], top[1] + 4);

        // the hub furthest right, the hand furthest left
        float[] hp = null, hdp = null;
        for (int j = 0; j < WitnessMesh.ARMS; j++) {
            float[] q = project(add(core, WitnessMesh.hubPoint(look, j)));
            if (hp == null || q[0] > hp[0]) hp = q;
            float[] q2 = project(add(core, WitnessMesh.reachPoint(look, j)));
            if (hdp == null || q2[0] < hdp[0]) hdp = q2;
        }
        note(g, "six. there were seven", 590, 910, 21, -0.02f, Font.ITALIC);
        strike(g, 640, 904, 815);
        leader(g, 700, 892, hp[0], hp[1] + 30);
        note(g, "it has not needed its hands", 60, 930, 21, 0.01f, Font.ITALIC);
        leader(g, 170, 912, hdp[0], hdp[1]);

        note(g, "it reads by looking", 360, 1000, 21, 0.015f, Font.ITALIC);
        note(g, "it looked here first", 372, 1026, 21, 0.015f, Font.ITALIC);
        // marginalia: the Under-Archivists' own marks, and whatever they would not write plainly
        glyph(g, 790, 1040, 34);
        glyph(g, 120, 1060, 22);
        for (int i = 0; i < 4; i++) scribble(g, 560 + 8 * i, 1072 + 15 * i, 150 - 20 * i, 6);
        tally(g, 40, 300, 23);
        g.setColor(new Color(0x2D, 0x20, 0x18, 150));
        note(g, "it is behind the screens", 300, 1118, 18, 0.0f, Font.ITALIC);
        strike(g, 340, 1112, 396);
        note(g, "above", 348, 1096, 16, -0.05f, Font.ITALIC);
        g.dispose();
        ImageIO.write(img, "png", new File(out));
    }

    /** Ink for one family of hatch lines: dashes along the line, thicker as the tone deepens past {@code from}. */
    static float hatch(float u, float along, float tone, float from) {
        if (tone <= from) return 0;
        float d = Math.abs((u - (float) Math.floor(u)) - 0.5f);
        float width = 0.06f + 0.32f * (tone - from) / (1 - from);
        // strokes, with gaps where the pen lifted
        if (ArchivistPreview.hash((int) Math.floor(u), (int) Math.floor(along), 77) < 0.18f) return 0;
        return d < width ? 1 : 0;
    }

    static float[] project(float[] p) {
        float[] c = ArchivistPreview.cam;
        float dx = p[0] - c[0], dy = p[1] - c[1], dz = p[2] - c[2];
        float[] r = ArchivistPreview.right, u = ArchivistPreview.up, f = ArchivistPreview.fwd;
        float x = dx * r[0] + dy * r[1] + dz * r[2], y = dx * u[0] + dy * u[1] + dz * u[2], z = dx * f[0] + dy * f[1] + dz * f[2];
        float sx = ArchivistPreview.w / 2f + ArchivistPreview.focal * x / z, sy = ArchivistPreview.h / 2f - ArchivistPreview.focal * y / z;
        return new float[] {sx / ArchivistPreview.SS, sy / ArchivistPreview.SS};
    }

    static void note(Graphics2D g, String s, float x, float y, int size, float tilt, int style) {
        AffineTransform keep = g.getTransform();
        g.rotate(tilt, x, y);
        g.setFont(new Font("Serif", style, size));
        g.drawString(s, x, y);
        g.setTransform(keep);
    }

    /** A pen line that wanders a little and ends in a small tick. */
    static void leader(Graphics2D g, float x0, float y0, float x1, float y1) {
        g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        wobbly(g, x0, y0, x1, y1, 3);
        g.fill(new java.awt.geom.Ellipse2D.Float(x1 - 3, y1 - 3, 6, 6));
    }

    static void wobbly(Graphics2D g, float x0, float y0, float x1, float y1, float amp) {
        Path2D.Float p = new Path2D.Float();
        p.moveTo(x0, y0);
        int n = 12;
        float nx = -(y1 - y0), ny = x1 - x0;
        float l = (float) Math.hypot(nx, ny);
        nx /= l;
        ny /= l;
        for (int i = 1; i <= n; i++) {
            float t = (float) i / n;
            float o = i == n ? 0 : amp * (float) Math.sin(t * 9 + x0 * 0.1f);
            p.lineTo(x0 + (x1 - x0) * t + nx * o, y0 + (y1 - y0) * t + ny * o);
        }
        g.draw(p);
    }

    /** A line of hand nobody can read: loops along a wandering baseline. */
    static void scribble(Graphics2D g, float x, float y, float w, int seed) {
        g.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Path2D.Float p = new Path2D.Float();
        p.moveTo(x, y);
        for (float t = 0; t < w; t += 1.5f) {
            float h = 6 + 5 * ArchivistPreview.hash((int) (t / 9), seed, 80);
            if (ArchivistPreview.hash((int) (t / 9), seed, 81) < 0.12f) {
                p.moveTo(x + t + 4, y);
                t += 4;
                continue;
            }
            float yy = y - h * (0.5f + 0.5f * (float) Math.sin(t * 0.75f + seed)) + 1.5f * (float) Math.sin(t * 0.05f);
            p.lineTo(x + t + 2.2f * (float) Math.cos(t * 0.75f + seed), yy);
        }
        g.draw(p);
    }

    /** A struck-out word. */
    static void strike(Graphics2D g, float x0, float y, float x1) {
        g.setStroke(new BasicStroke(1.8f));
        wobbly(g, x0, y - 6, x1, y - 7, 1);
    }

    /** An eye in rings, with ticks round it: the mark they put by it. */
    static void glyph(Graphics2D g, float cx, float cy, float r) {
        g.setStroke(new BasicStroke(1.4f));
        g.draw(new java.awt.geom.Ellipse2D.Float(cx - r, cy - r, 2 * r, 2 * r));
        g.draw(new java.awt.geom.Ellipse2D.Float(cx - r * 0.7f, cy - r * 0.7f, 1.4f * r, 1.4f * r));
        g.draw(new java.awt.geom.Arc2D.Float(cx - r * 0.5f, cy - r * 0.3f, r, r * 0.6f, 0, 360, java.awt.geom.Arc2D.OPEN));
        g.fill(new java.awt.geom.Ellipse2D.Float(cx - r * 0.12f, cy - r * 0.12f, r * 0.24f, r * 0.24f));
        for (int k = 0; k < 12; k++) {
            double a = Math.PI * 2 * k / 12;
            float l = k % 3 == 0 ? 0.35f : 0.18f;
            g.draw(new java.awt.geom.Line2D.Float(cx + r * (float) Math.cos(a), cy + r * (float) Math.sin(a), cx + r * (1 + l) * (float) Math.cos(a), cy + r * (1 + l) * (float) Math.sin(a)));
        }
    }

    /** Tally marks down the margin, in fives, the last group unfinished. */
    static void tally(Graphics2D g, float x, float y, int n) {
        g.setStroke(new BasicStroke(1.4f));
        for (int i = 0; i < n; i++) {
            int group = i / 5, k = i % 5;
            float gy = y + group * 30;
            if (k < 4) g.draw(new java.awt.geom.Line2D.Float(x + k * 5, gy, x + k * 5 + 1, gy + 20));
            else g.draw(new java.awt.geom.Line2D.Float(x - 3, gy + 16, x + 21, gy + 4));
        }
    }

    static float[] add(float[] a, float[] b) {
        return new float[] {a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    static float sample(float[] a, int w, int x, int y) {
        return a[y * w + x];
    }

    static int clampI(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    static float smooth(float x) {
        return ArchivistPreview.smooth(x);
    }
}
