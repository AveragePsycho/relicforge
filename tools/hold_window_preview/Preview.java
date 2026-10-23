import com.jams.relicforge.core.blight.WindowView;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Offline look at a Hold window (E2): the pane's view rasterised from a few eyes in the Knot chamber, beside a frame of
 * the chamber wall. Usage: java Preview out.png [seed]
 */
public class Preview {
    static final float W = 5, H = 3;
    static final int PX = 150;

    public static void main(String[] args) throws Exception {
        long seed = args.length > 1 ? Long.parseLong(args[1]) : 12345L;
        WindowView.Scene scene = WindowView.scene(seed, W);
        // eyes: (across, up, out in front); the eye stands 1.62 over the floor, the pane's foot 1 over it
        float[][] eyes = {{2.5f, 0.62f, 5}, {0.5f, 0.62f, 3}, {4.5f, 0.62f, 3}, {2.5f, 0.62f, 1.5f}, {2.5f, 2.6f, 6}, {-2f, 0.62f, 4}};
        String[] names = {"centre, 5 out", "left, 3 out", "right, 3 out", "close, 1.5 out", "up on the pedestal, 6 out", "off to the side"};
        int pad = 30, cols = 2, rows = (eyes.length + 1) / 2;
        int cw = (int) (W * PX) + 2 * pad, ch = (int) (H * PX) + 2 * pad + 20;
        BufferedImage img = new BufferedImage(cols * cw, rows * ch, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(0x15171c));
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        for (int i = 0; i < eyes.length; i++) {
            int ox = (i % cols) * cw + pad, oy = (i / cols) * ch + pad;
            // the wall round it
            g.setColor(new Color(0x101218));
            g.fillRect(ox - pad + 4, oy - pad + 4, cw - 8, ch - 28);
            WindowView.Sink sink = (su, n, r, gg, b, a) -> {
                Path2D.Float p = new Path2D.Float();
                for (int k = 0; k < n; k++) {
                    float x = ox + su[k * 2] * PX, y = oy + (H - su[k * 2 + 1]) * PX;
                    if (k == 0) p.moveTo(x, y);
                    else p.lineTo(x, y);
                }
                p.closePath();
                g.setColor(new Color(r, gg, b, Math.max(0, Math.min(1, a))));
                g.fill(p);
            };
            float[] e = eyes[i];
            WindowView.draw(scene, W, H, e[0], e[1], -e[2], 0.6, 0.3, 17.0, sink);
            WindowView.pane(W, H, 0x46FFC8, 0.6, sink);
            g.setColor(Color.LIGHT_GRAY);
            g.drawString(names[i], ox, oy + (int) (H * PX) + 22);
        }
        ImageIO.write(img, "png", new File(args[0]));
    }
}
