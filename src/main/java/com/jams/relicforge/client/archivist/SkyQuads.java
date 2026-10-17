package com.jams.relicforge.client.archivist;

import java.util.Arrays;

/**
 * A pile of coloured quads in world units, for the Archivist's sky (finale step 2). The sky is drawn painter's-order
 * with no depth test (and over a shader pack its depth is pinned to the far plane), so a body made of rings in front of
 * and behind each other has to be sorted by hand: {@link #drawSorted} replays the quads farthest first.
 *
 * <p>Plain Java on purpose: the meshes that fill it ({@link WitnessMesh}, {@link DomeTear}) know nothing of Minecraft,
 * so tools/archivist_preview draws exactly what the game draws, and the beyond-the-wall sky can reuse the body.
 */
public final class SkyQuads implements SkySink {
    static final int STRIDE = 7;
    private float[] d = new float[STRIDE * 4 * 2048];
    private int n;
    private long[] order = new long[0];
    /** Where the quads land: added to every vertex as it comes in. */
    private float ox, oy, oz;

    @Override
    public void v(float x, float y, float z, float r, float g, float b, float a) {
        if (n * STRIDE + STRIDE > d.length) d = Arrays.copyOf(d, d.length * 2);
        int i = n * STRIDE;
        d[i] = x + ox;
        d[i + 1] = y + oy;
        d[i + 2] = z + oz;
        d[i + 3] = r;
        d[i + 4] = g;
        d[i + 5] = b;
        d[i + 6] = a;
        n++;
    }

    /** Moves where the next quads land (world units added to each vertex). */
    public SkyQuads at(float x, float y, float z) {
        ox = x;
        oy = y;
        oz = z;
        return this;
    }

    public void clear() {
        n = 0;
        ox = oy = oz = 0;
    }

    public int quads() {
        return n / 4;
    }

    public boolean isEmpty() {
        return n < 4;
    }

    /** The quad's centre. */
    public float cx(int q) {
        int i = q * 4 * STRIDE;
        return (d[i] + d[i + STRIDE] + d[i + 2 * STRIDE] + d[i + 3 * STRIDE]) / 4;
    }

    public float cy(int q) {
        int i = q * 4 * STRIDE + 1;
        return (d[i] + d[i + STRIDE] + d[i + 2 * STRIDE] + d[i + 3 * STRIDE]) / 4;
    }

    public float cz(int q) {
        int i = q * 4 * STRIDE + 2;
        return (d[i] + d[i + STRIDE] + d[i + 2 * STRIDE] + d[i + 3 * STRIDE]) / 4;
    }

    /** Which quads to replay. */
    public interface Pick {
        boolean test(SkyQuads quads, int q);
    }

    /** Replays every quad as it was added. */
    public void draw(SkySink out) {
        for (int i = 0; i < n; i++) put(out, i);
    }

    /** Replays the quads {@code pick} takes, farthest from the eye first. */
    public void drawSorted(double ex, double ey, double ez, Pick pick, SkySink out) {
        int qs = quads();
        if (order.length < qs) order = new long[Math.max(qs, order.length * 2)];
        int m = 0;
        for (int q = 0; q < qs; q++) {
            if (pick != null && !pick.test(this, q)) continue;
            double dx = cx(q) - ex, dy = cy(q) - ey, dz = cz(q) - ez;
            float dist = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            // a positive float's bits sort as its value: nearest first, so replayed backwards
            order[m++] = ((long) Float.floatToIntBits(dist) << 32) | q;
        }
        Arrays.sort(order, 0, m);
        for (int k = m - 1; k >= 0; k--) {
            int q = (int) order[k];
            for (int j = 0; j < 4; j++) put(out, q * 4 + j);
        }
    }

    /** Copies the quads {@code pick} takes into {@code yes} and the rest into {@code no}, in order. */
    public void split(Pick pick, SkyQuads yes, SkyQuads no) {
        int qs = quads();
        for (int q = 0; q < qs; q++) {
            SkyQuads to = pick.test(this, q) ? yes : no;
            for (int j = 0; j < 4; j++) put(to, q * 4 + j);
        }
    }

    public void drawSorted(double ex, double ey, double ez, SkySink out) {
        drawSorted(ex, ey, ez, null, out);
    }

    private void put(SkySink out, int v) {
        int i = v * STRIDE;
        out.v(d[i], d[i + 1], d[i + 2], d[i + 3], d[i + 4], d[i + 5], d[i + 6]);
    }
}
