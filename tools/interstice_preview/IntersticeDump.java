import com.jams.relicforge.core.interstice.IntersticeLayout;
import com.jams.relicforge.core.interstice.Room;
import com.jams.relicforge.core.interstice.SeamPlan;
import com.jams.relicforge.core.interstice.StrandWeb;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.PrintWriter;
import java.util.HashMap;
import java.util.Map;

/**
 * Offline dumps of the Interstice (Nether/End expansion step 4) for the previews (render.sh):
 * <pre>
 *   seams &lt;seed&gt; [cells]                    every Seam within that many cells of the Knot: room, island middle, facing
 *   box   &lt;seed&gt; &lt;x0&gt; &lt;z0&gt; &lt;x1&gt; &lt;z1&gt; &lt;out&gt;  every block the Interstice puts in those columns, "x y z block[props]"
 *   map   &lt;seed&gt; &lt;radius&gt; &lt;out.png&gt; [front]   the web from above, round the Knot, a pixel per 8 blocks; with a
 *                                              plating front (step 6), plated stretches in the Annex's grey
 *   box   ... &lt;out&gt; &lt;front&gt;                     as box, with the plating at that front built (step 6)
 * </pre>
 * Blocks go down as in a fresh End with no islands of its own: soft blocks only where nothing (or end stone) is.
 */
public class IntersticeDump {
    public static void main(String[] a) throws Exception {
        long seed = Long.parseLong(a[1]);
        StrandWeb web = StrandWeb.of(seed);
        switch (a[0]) {
            case "seams" -> {
                int cells = a.length > 2 ? Integer.parseInt(a[2]) : 2;
                int r = cells * StrandWeb.CELL;
                for (SeamPlan.Seam s : IntersticeLayout.seamsIn(web, -r, -r, r, r)) {
                    System.out.printf("%s %d %d %d %s %d %d %d %d%n", s.room().id(), s.ix(), s.top(), s.iz(), s.facingName(), s.strand().width,
                            s.sx(), s.sy(), s.sz());
                }
            }
            case "box" -> {
                int x0 = Integer.parseInt(a[2]), z0 = Integer.parseInt(a[3]), x1 = Integer.parseInt(a[4]), z1 = Integer.parseInt(a[5]);
                Map<String, String> world = new HashMap<>();
                IntersticeLayout.Sink sink = new IntersticeLayout.Sink() {
                    @Override
                    public void cell(int x, int y, int z, int code) {
                        String state = (StrandWeb.kind(code) == StrandWeb.BINDING
                                ? "relicforge:strand_binding[axis=" + (StrandWeb.alongZ(code) ? "z" : "x") + ",room=" + StrandWeb.room(code).id() + "]"
                                : "relicforge:strand_bundle[axis=" + (StrandWeb.alongZ(code) ? "z" : "x") + ",room=" + StrandWeb.room(code).id()
                                + ",twist=" + StrandWeb.twist(code) + "]");
                        block(x, y, z, state, true);
                    }

                    @Override
                    public void block(int x, int y, int z, String state, boolean soft) {
                        if (x < x0 || x > x1 || z < z0 || z > z1) return;
                        String k = x + " " + y + " " + z;
                        String was = world.get(k);
                        if (soft && was != null && !was.equals(SeamPlan.END_STONE)) return;
                        if (state == null) world.remove(k);
                        else world.put(k, state);
                    }
                };
                for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) IntersticeLayout.drawChunk(web, cx, cz, sink);
                if (a.length > 7) plate(web, Double.parseDouble(a[7]), x0, z0, x1, z1, world);
                try (PrintWriter w = new PrintWriter(a[6])) {
                    for (Map.Entry<String, String> e : world.entrySet()) w.println(e.getKey() + " " + e.getValue());
                }
                System.out.println(world.size() + " blocks");
            }
            case "map" -> {
                int r = Integer.parseInt(a[2]), px = 8, n = 2 * r / px;
                BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB);
                for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) img.setRGB(i, j, 0x0B0912);
                double front = a.length > 4 ? Double.parseDouble(a[4]) : -1;
                Map<Long, com.jams.relicforge.core.interstice.Plating.Reach> reaches = com.jams.relicforge.core.interstice.Plating.reaches(web);
                for (StrandWeb.Strand s : web.strandsIn(-r, -r, r, r, 0)) {
                    com.jams.relicforge.core.interstice.Plating.Reach reach = reaches.get(s.id);
                    double plated = front < 0 || reach == null ? 0 : com.jams.relicforge.core.interstice.Plating.fraction(reach.hop(), front);
                    for (double t = 0; t <= 1; t += 1.0 / 2000) {
                        double[] p = s.point(t);
                        double from = reach == null || reach.fromLow() ? t : 1 - t;
                        int rgb = from < plated ? 0x8FA4C8 : s.room.fibre;
                        if (StrandWeb.cleared((int) p[0], (int) p[2])) continue;
                        int i = (int) ((p[0] + r) / px), j = (int) ((p[2] + r) / px);
                        for (int w = 0; w < (s.width >= 5 ? 2 : 1); w++)
                            if (i + w >= 0 && i + w < n && j >= 0 && j < n) img.setRGB(i + w, j, rgb);
                    }
                    SeamPlan.Seam seam = SeamPlan.of(s);
                    dot(img, (seam.ix() + r) / px, (seam.iz() + r) / px, 2, s.room.glow, n);
                }
                for (int ci = -r / StrandWeb.CELL - 1; ci <= r / StrandWeb.CELL + 1; ci++)
                    for (int cj = -r / StrandWeb.CELL - 1; cj <= r / StrandWeb.CELL + 1; cj++) {
                        StrandWeb.Node nd = web.node(ci, cj);
                        dot(img, (nd.x() + r) / px, (nd.z() + r) / px, nd.knot() ? 30 : 2, nd.knot() ? 0x3A3550 : 0xE0E0E0, n);
                    }
                ImageIO.write(img, "png", new File(a[3]));
            }
            default -> throw new IllegalArgumentException(a[0]);
        }
    }

    /** The plating at {@code front} over the Strands in the box: outer blocks to plating (ribs at bindings), knots on top. */
    static void plate(StrandWeb web, double front, int x0, int z0, int x1, int z1, Map<String, String> world) {
        var P = com.jams.relicforge.core.interstice.Plating.class;
        Map<Long, com.jams.relicforge.core.interstice.Plating.Reach> reaches = com.jams.relicforge.core.interstice.Plating.reaches(web);
        for (StrandWeb.Strand s : web.strandsIn(x0, z0, x1, z1, 0)) {
            var r = reaches.get(s.id);
            if (r == null) continue;
            s.draw(x0, z0, x1, z1, (x, y, z, code) -> {
                int u = s.alongZ ? z : x, v = s.alongZ ? x : z;
                int k = com.jams.relicforge.core.interstice.Plating.segAt(s, u);
                if (k < 0 || !com.jams.relicforge.core.interstice.Plating.plated(s, r, k, front)) return;
                int[] c = s.corner(u);
                int g = s.binding(u) ? 1 : 0;
                if (!(v == c[0] - g || v == c[0] + s.width - 1 + g || y == c[1] - g || y == c[1] + s.width - 1 + g)) return;
                world.put(x + " " + y + " " + z, s.binding(u) ? "relicforge:blight_pillar[axis=" + (s.alongZ ? "z" : "x") + ",aspect=0]"
                        : "relicforge:blight_plating[aspect=0]");
            });
            for (int k = 0; k < com.jams.relicforge.core.interstice.Plating.segments(s); k++) {
                if (!com.jams.relicforge.core.interstice.Plating.plated(s, r, k, front)) continue;
                for (int u : com.jams.relicforge.core.interstice.Plating.knots(s, k)) {
                    if (s.binding(u)) u++;
                    int[] c = s.corner(u);
                    int v = c[0] + s.width / 2, y = c[1] + s.width, x = s.alongZ ? v : u, z = s.alongZ ? u : v;
                    if (x < x0 || x > x1 || z < z0 || z > z1 || StrandWeb.cleared(x, z)) continue;
                    world.put(x + " " + y + " " + z, "relicforge:blight_conduit[lit=true,aspect=0]");
                }
            }
        }
    }

    static void dot(BufferedImage img, int cx, int cy, int r, int rgb, int n) {
        for (int dx = -r; dx <= r; dx++)
            for (int dy = -r; dy <= r; dy++)
                if (dx * dx + dy * dy <= r * r && cx + dx >= 0 && cx + dx < n && cy + dy >= 0 && cy + dy < n) img.setRGB(cx + dx, cy + dy, rgb);
    }
}
