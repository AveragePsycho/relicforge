package com.jams.relicforge.client.archivist.beyond;

import com.jams.relicforge.client.archivist.DomeTear;
import com.jams.relicforge.client.archivist.SkyQuads;
import com.jams.relicforge.client.archivist.SkySink;
import com.jams.relicforge.client.archivist.WitnessMesh;

/**
 * The Archivist and the torn screens as the dark between sees them (Act 2): the overworld sky's own body
 * ({@link WitnessMesh}, the Witness) and torn pieces ({@link DomeTear}: the strips its hands peel back and hold, the
 * shards and the burning debris), shrunk into this dimension by {@link BeyondView}. Far off until the dome is opened,
 * then down to the hole a lurch on each beat, its hands on the flaps, exactly as from inside.
 */
final class ArchivistFigure {
    private ArchivistFigure() {}

    /** Everything of the body and the tear for this tick, in blocks out here, into {@code out} (unsorted). */
    static void build(BeyondView v, long tick, SkyQuads out) {
        SkySink mine = (x, y, z, r, g, b, a) -> {
            double[] p = BeyondView.mine(x, y, z);
            out.v((float) p[0], (float) p[1], (float) p[2], r, g, b, a);
        };
        if (v.tear != null && v.tear.burst()) {
            double t = v.tear.t;
            // the pieces move on the tick, as the mesh is kept
            v.tear.t = Math.floor(t);
            DomeTear.build(v.tear, mine);
            v.tear.t = t;
        }
        if (v.look == null || v.core == null) return;
        float[] c = v.core;
        double time = v.look.time;
        v.look.time = tick;
        WitnessMesh.build(v.look, (x, y, z, r, g, b, a) -> mine.v(c[0] + x, c[1] + y, c[2] + z, r, g, b, a));
        v.look.time = time;
    }

    /** Replays {@code built}, farthest first from (ex, ey, ez), into {@code m} (the camera's frame). */
    static void draw(SkyQuads built, double ex, double ey, double ez, BeyondSky.Mesh m) {
        built.drawSorted(ex, ey, ez, (x, y, z, r, g, b, a) -> m.sink.vertex((float) (x - m.ox), (float) (y - m.oy), (float) (z - m.oz), r, g, b, a));
    }
}
