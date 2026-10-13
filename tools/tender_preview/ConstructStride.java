import com.jams.relicforge.core.blight.works.Tender;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * rf328: an overworld Blight construct walking, seen from its side, its legs run on the ground it covers as the game
 * runs them (Tender.construct with the phase from distance walked). Ground ticks every half block show whether a planted
 * foot keeps still. Prints the worst slide of a planted foot.
 *   ConstructStride <outDir> <frames> [blocksPerTick]
 */
public class ConstructStride {
    public static void main(String[] a) throws Exception {
        String dir = a[0];
        int frames = Integer.parseInt(a[1]);
        double v = a.length > 2 ? Double.parseDouble(a[2]) : 0.13;
        new File(dir).mkdirs();
        double walked = 0, worst = 0;
        double[][] planted = new double[2][];
        for (int t = 0; t < frames; t++) {
            walked += v;
            double phase = walked * 2 * Math.PI / Tender.CONSTRUCT_CYCLE;
            List<Tender.Box> boxes = Tender.construct(6, phase, 1, 0, 0);
            // The feet: the lowest boxes either side (star toes); a planted one must keep its world z.
            for (int s = 0; s < 2; s++) {
                double low = 1e9, z = 0;
                for (Tender.Box b : boxes) if ((b.c()[0] > 0) == (s == 1) && b.c()[1] < low) { low = b.c()[1]; z = b.c()[2]; }
                double wz = z + walked;
                if (low < 0.07) {
                    if (planted[s] != null) worst = Math.max(worst, Math.abs(wz - planted[s][0]));
                    else planted[s] = new double[]{wz};
                } else planted[s] = null;
            }
            if (t % 2 == 0) draw(dir + String.format("/f%04d.png", t / 2), boxes, walked, v);
        }
        System.out.printf("worst planted-foot slide %.3f blocks at %.2f blocks a tick%n", worst, v);
    }

    static void draw(String out, List<Tender.Box> boxes, double walked, double v) throws Exception {
        int W = 480, H = 420, S = 120, gx = W / 2, gy = H - 50;
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(22, 20, 30));
        g.fillRect(0, 0, W, H);
        g.setColor(new Color(60, 58, 72));
        g.fillRect(0, gy, W, H - gy);
        g.setColor(new Color(150, 146, 170));
        for (int k = -10; k <= 10; k++) {
            double wz = Math.floor(walked * 2) / 2 + k * 0.5;
            int x = gx + (int) Math.round((wz - walked) * S);
            g.fillRect(x - 1, gy, 2, 10);
        }
        List<Tender.Box> sorted = new ArrayList<>(boxes);
        sorted.sort(Comparator.comparingDouble(b -> b.c()[0])); // far side (-x) first, seen from +x
        for (Tender.Box b : sorted) {
            List<double[]> pts = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                double sx = (i & 1) == 0 ? -1 : 1, sy = (i & 2) == 0 ? -1 : 1, sz = (i & 4) == 0 ? -1 : 1;
                double y = b.c()[1] + b.ax()[1] * sx * b.hx() + b.ay()[1] * sy * b.hy() + b.az()[1] * sz * b.hz();
                double z = b.c()[2] + b.ax()[2] * sx * b.hx() + b.ay()[2] * sy * b.hy() + b.az()[2] * sz * b.hz();
                pts.add(new double[]{gx + z * S, gy - y * S});
            }
            Path2D hull = hull(pts);
            boolean near = b.c()[0] > 0.05;
            g.setColor(switch (b.mat()) {
                case LIT -> new Color(120, 255, 200);
                case DARK -> near ? new Color(40, 38, 52) : new Color(28, 26, 36);
                default -> near ? new Color(78, 74, 96) : new Color(50, 48, 62);
            });
            g.fill(hull);
        }
        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.BOLD, 13));
        g.drawString(String.format("Blight construct, %.2f blocks a tick", v), 10, 20);
        ImageIO.write(img, "png", new File(out));
    }

    static Path2D hull(List<double[]> p) {
        p.sort(Comparator.<double[]>comparingDouble(q -> q[0]).thenComparingDouble(q -> q[1]));
        List<double[]> h = new ArrayList<>();
        for (int pass = 0; pass < 2; pass++) {
            int start = h.size();
            for (double[] q : p) {
                while (h.size() >= start + 2 && cross(h.get(h.size() - 2), h.get(h.size() - 1), q) <= 0) h.remove(h.size() - 1);
                h.add(q);
            }
            h.remove(h.size() - 1);
            java.util.Collections.reverse(p);
        }
        Path2D path = new Path2D.Double();
        for (int i = 0; i < h.size(); i++) {
            if (i == 0) path.moveTo(h.get(i)[0], h.get(i)[1]);
            else path.lineTo(h.get(i)[0], h.get(i)[1]);
        }
        path.closePath();
        return path;
    }

    static double cross(double[] o, double[] a, double[] b) {
        return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0]);
    }
}
