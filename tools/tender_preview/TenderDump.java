import com.jams.relicforge.core.blight.works.Tender;

import java.io.PrintWriter;

/**
 * rf211: writes Tender bodies as boxes for render.py, one per line:
 * "frame cx cy cz axx axy axz ayx ayy ayz azx azy azz hx hy hz MAT"; frames are named on "# frame name tilt".
 *
 * <p>Usage: java TenderDump out.txt
 */
public class TenderDump {
    public static void main(String[] a) throws Exception {
        try (PrintWriter out = new PrintWriter(a[0])) {
            // The unfold, as a Mender with five arms.
            double[] steps = {0, 0.25, 0.5, 0.75, 1};
            String[] names = {"folded in the wall", "seams part", "petals lift", "legs down", "standing"};
            for (int i = 0; i < steps.length; i++) frame(out, names[i], Tender.Kind.MENDER, new Tender.Pose(5, steps[i], 0, 0, 0));
            for (Tender.Kind k : Tender.Kind.values()) frame(out, k.name().toLowerCase(), k, new Tender.Pose(k.ordinal() % 5 + 3, 1, 0.8, 0.1, 0.4));
            frame(out, "lancet striking", Tender.Kind.LANCET, new Tender.Pose(3, 1, 2.2, 0, 1));
            frame(out, "mender mending", Tender.Kind.MENDER, new Tender.Pose(6, 1, 0, 0, 0.5));
            frame(out, "seven arms", Tender.Kind.MENDER, new Tender.Pose(7, 1, 1.4, 0, 0));
            frame(out, "three arms", Tender.Kind.MENDER, new Tender.Pose(3, 1, 1.4, 0, 0));
            // The construct six or more Lancets fold into.
            boxes(out, "C:construct, six arms", Tender.construct(6, 0, 0, 0, 0));
            boxes(out, "C:walking", Tender.construct(6, 1.2, 1, 0.5, 0));
            boxes(out, "C:striking", Tender.construct(6, 0, 0, 0, 1));
            boxes(out, "C:five arms", Tender.construct(5, 2.4, 1, 0, 0.3));
            // rf214: the defences' moving bodies.
            boxes(out, "D:sentry, circling", com.jams.relicforge.core.blight.works.Defence.sentry(0.4, 0, 0.5));
            boxes(out, "D:sentry, locked on", com.jams.relicforge.core.blight.works.Defence.sentry(1.1, 1, 0));
            boxes(out, "D:turret head, idle", com.jams.relicforge.core.blight.works.Defence.turretHead(-0.15, 0));
            boxes(out, "D:turret head, charging", com.jams.relicforge.core.blight.works.Defence.turretHead(0.35, 0.8));
            boxes(out, "D:mortar shard", com.jams.relicforge.core.blight.works.Defence.shard(0.6));
            // rf216: a conduit pulse, heading along x and climbing.
            boxes(out, "D:conduit pulse", com.jams.relicforge.core.blight.works.Flow.body(new double[]{1, 0, 0}, 0.5));
            boxes(out, "D:pulse climbing", com.jams.relicforge.core.blight.works.Flow.body(new double[]{0, 1, 0}, 0));
        }
    }

    static void frame(PrintWriter out, String name, Tender.Kind k, Tender.Pose p) {
        out.println("# " + name + "|" + Tender.tilt(p.unfold()));
        write(out, Tender.body(k, p));
    }

    static void boxes(PrintWriter out, String name, java.util.List<Tender.Box> boxes) {
        out.println("# " + name + "|1");
        write(out, boxes);
    }

    static void write(PrintWriter out, java.util.List<Tender.Box> boxes) {
        for (Tender.Box b : boxes) {
            StringBuilder s = new StringBuilder();
            for (double[] v : new double[][]{b.c(), b.ax(), b.ay(), b.az()}) for (double d : v) s.append(d).append(' ');
            s.append(b.hx()).append(' ').append(b.hy()).append(' ').append(b.hz()).append(' ').append(b.mat());
            out.println(s);
        }
    }
}
