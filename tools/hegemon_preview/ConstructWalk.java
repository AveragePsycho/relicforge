import com.jams.relicforge.core.blight.annex.ConstructGait;
import com.jams.relicforge.core.blight.annex.ConstructPlan;
import com.jams.relicforge.core.blight.hegemon.*;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome.Locomotion;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;
import java.util.List;

/**
 * Offline Construct walk (rf327): a Construct walking a curving path, posed by core's ConstructGait as the game poses it,
 * drawn with HegemonPreview's voxels (scaled up K times so a small body has detail) over a checker floor fixed in the
 * world, so feet that slide or a wheel that skids show. "old" poses it as before rf327 (rest legs, roll about the wrong
 * axis) for a before/after.
 *   ConstructWalk <outDir> <loco> <strain> <frames> <new|old>
 * Also prints, for a Roller, how fast its lowest rim point moves over the ground (0 = rolling without slipping).
 */
public class ConstructWalk {
    static final double K = 3;
    static final List<V3> TRAIL = new ArrayList<>();
    static int MARK = -1;

    public static void main(String[] a) throws Exception {
        String dir = a[0];
        Locomotion want = Locomotion.valueOf(a[1].toUpperCase());
        int strain = Integer.parseInt(a[2]), frames = Integer.parseInt(a[3]);
        boolean old = a[4].equals("old");
        ConstructPlan.Plan plan = null;
        for (long seed = 1; plan == null; seed++) {
            ConstructPlan.Plan p = ConstructPlan.of(seed * 7919, strain);
            if (p.genome().locomotion() == want) plan = p;
        }
        HegemonGenome g = plan.genome();
        ConstructGait gait = new ConstructGait(g, plan.span());
        double speed = 0.13, x = 0, z = 0, heading = 0, oldRolled = 0;
        new File(dir).mkdirs();
        V3 lastLow = null;
        double slip = 0, travel = 0;
        int counted = 0, lowPart = 0, steps = 0;
        double miss = 0;
        for (long t = 0; t < frames; t++) {
            // A path that walks, curves, stops a moment and walks on.
            double v = (t % 120) < 95 ? speed : 0;
            heading += (t % 240) < 120 ? 0.012 : -0.016;
            double dx = -Math.sin(heading) * v, dz = Math.cos(heading) * v;
            x += dx;
            z += dz;
            double yaw = Math.toDegrees(heading);
            V3 at = new V3(x, 0, z);
            gait.tick(at, yaw, t, (px, pz) -> 0.0);
            if (t % 3 == 0) TRAIL.add(at);
            if (MARK < 0) for (HegemonPart q : g.parts()) if (MARK < 0 && (q.has(HegemonPart.RIM) || q.has(HegemonPart.FOOT))) MARK = g.parts().indexOf(q);
            oldRolled += Math.hypot(dx, dz) / (plan.span() * 0.3 + 0.5);
            HegemonPose.Stance stance = old
                    ? new HegemonPose.Stance(Map.of(), V3.X, 0, g.locomotion() == Locomotion.ROLLER ? oldRolled : Double.NaN, v > 0 ? 1 : 0)
                    : gait.stance(at, yaw, t, 1);
            double bodyYaw = old ? yaw : ConstructGait.bodyYaw(g, yaw);
            List<HegemonPose.Posed> posed = HegemonPose.at(g, HegemonPose.Act.REST, 0, t, stance);
            if (g.locomotion() == Locomotion.ROLLER) {
                // The rim part that was lowest last tick: if it rolls, it barely moves over the ground.
                if (lastLow != null && v > 0 && t > 5) {
                    V3 w = HegemonGait.toWorld(posed.get(lowPart).at(), at, bodyYaw);
                    slip += Math.hypot(w.x() - lastLow.x(), w.z() - lastLow.z());
                    travel += v;
                    counted++;
                }
                lastLow = null;
                for (HegemonPose.Posed p : posed) {
                    if (!p.part().has(HegemonPart.RIM)) continue;
                    V3 w = HegemonGait.toWorld(p.at(), at, bodyYaw);
                    if (lastLow == null || w.y() < lastLow.y()) {
                        lastLow = w;
                        lowPart = p.index();
                    }
                }
            }
            if (!old && g.locomotion() == Locomotion.STRIDER && t > 5) {
                // A posed foot that misses where its foot stands is a foot the leg can't reach (it would slide).
                for (ConstructGait.Foot f : gait.feet()) {
                    V3 w = HegemonGait.toWorld(posed.get(f.part()).end(), at, bodyYaw), aim = f.at(t, 0);
                    double m = Math.hypot(w.x() - aim.x(), w.z() - aim.z());
                    if (m > 0.2 && System.getenv("WHY") != null) System.out.printf("t %d foot %d miss %.2f stepping %b v %.2f%n", t, f.part(), m, f.stepping(t), v);
                    miss = Math.max(miss, m);
                    steps += f.start() == t ? 1 : 0;
                }
            }
            if (t % 2 == 0) frame(dir + String.format("/f%04d.png", t / 2), g, posed, at, bodyYaw, (old ? "before: " : "after: ") + g.name()
                    + " (" + g.locomotion().name().toLowerCase() + ", " + String.format("%.1f", plan.span()) + " blocks)");
        }
        if (!old && g.locomotion() == Locomotion.STRIDER) System.out.printf("%d steps over %d ticks; worst foot miss %.3f blocks%n", steps, frames, miss);
        if (counted > 0) System.out.printf("rim contact moved %.3f blocks a tick while the body moved %.3f (%s)%n", slip / counted, travel / counted, old ? "old" : "new");
    }

    static void frame(String out, HegemonGenome g, List<HegemonPose.Posed> posed, V3 at, double yaw, String label) throws Exception {
        int RES = HegemonPreview.RES, s = 4;
        // Everything in world voxels, scaled K, shifted so the body's voxel is the origin (tiles stay fixed in the world).
        int sx = (int) Math.floor(at.x() * K * RES), sz = (int) Math.floor(at.z() * K * RES);
        V3 shift = new V3(sx / (double) RES, 0, sz / (double) RES);
        HegemonPreview.Grid grid = new HegemonPreview.Grid();
        List<HegemonPose.Posed> world = new ArrayList<>();
        for (HegemonPose.Posed p : posed) {
            V3 wa = HegemonGait.toWorld(p.at(), at, yaw).mul(K).sub(shift), we = HegemonGait.toWorld(p.end(), at, yaw).mul(K).sub(shift);
            V3 ax = HegemonGait.toWorld(p.axis(), V3.ZERO, yaw);
            HegemonPart q = p.part();
            HegemonPart big = new HegemonPart(q.kind(), q.parent(), q.at(), q.dir(), q.size() * K, q.copy(), q.depth(), q.flags());
            world.add(new HegemonPose.Posed(p.index(), big, wa, we, ax));
        }
        for (HegemonPose.Posed p : world) HegemonPreview.part(grid, p, p.part().parent() >= 0 ? world.get(p.part().parent()).at() : null);
        // One rim plate (a Roller) or one foot (a Strider) picked out in orange, so its turn or its planting shows.
        for (HegemonPose.Posed p : world) {
            if (p.index() != MARK) continue;
            V3 m = p.part().has(HegemonPart.FOOT) ? p.end() : p.at();
            HegemonPreview.line(grid, m, m, 0.5 * K, 7);
        }
        for (V3 w : TRAIL) {
            int tx = (int) Math.floor(w.x() * K * RES) - sx, tz = (int) Math.floor(w.z() * K * RES) - sz;
            grid.put(tx, -1, tz, 7);
        }
        int fr = (int) (5 * K * RES);
        for (int x = -fr; x <= fr; x++)
            for (int z = -fr; z <= fr; z++) {
                if (x * x + z * z > fr * fr) continue;
                int wx = Math.floorDiv(x + sx, (int) (K * RES)), wz = Math.floorDiv(z + sz, (int) (K * RES));
                grid.put(x, -1, z, ((wx + wz) & 1) == 0 ? 5 : 6);
            }
        BufferedImage img = new BufferedImage(640, 520, BufferedImage.TYPE_INT_RGB);
        Graphics2D gr = img.createGraphics();
        gr.setColor(new Color(0x12, 0x11, 0x16));
        gr.fillRect(0, 0, img.getWidth(), img.getHeight());
        HegemonPreview.drawGrid(gr, grid, new Color(g.aspect().colour), 320, 300, s);
        gr.setColor(Color.WHITE);
        gr.setFont(new Font("SansSerif", Font.BOLD, 14));
        gr.drawString(label, 10, 20);
        ImageIO.write(img, "png", new File(out));
    }
}
