import com.jams.relicforge.client.archivist.SkyQuads;
import com.jams.relicforge.client.archivist.WitnessMesh;
import com.jams.relicforge.client.archivist.inside.InsideView;
import com.jams.relicforge.core.archivist.inside.Bands;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * The sky as the game paints it standing on ring two (the Stacks) or three, from the game's own {@link InsideView}: four
 * looks (along the band, up along it, across, straight up). No blocks; a flat floor line only. Run through ingame.sh
 * two|three (the ring is the second argument, two by default).
 */
public class RingTwoSky {
    static final int W = ArchivistPreview.W, H = ArchivistPreview.H;

    public static void main(String[] args) throws Exception {
        ArchivistPreview.setHour(0.08f);
        int ring = args.length > 1 ? Integer.parseInt(args[1]) : 2, mesh = Bands.meshRing(ring);
        double x = Bands.offset(ring) + 300;
        float f = Bands.meshF(ring, x), eyeH = 1.62f + 13, camZ = 0;
        double tick = 1200;
        float[][] cams = {{0, eyeH, camZ, 200, 30, 0, 80}, {0, eyeH, camZ, 160, 200, 0, 95}, {0, eyeH, camZ, 0, 120, 200, 95}, {0, eyeH, camZ, 1, 200, 0.5f, 110}};
        String n = ring == 3 ? "ring three" : "ring two";
        String[] names = {n + ": along the band", n + ": up along the band", n + ": across", n + ": straight up"};
        BufferedImage sheet = new BufferedImage(W * 2, H * 2, BufferedImage.TYPE_INT_RGB);
        Graphics2D gr = sheet.createGraphics();
        for (int i = 0; i < cams.length; i++) {
            float[] c = cams[i];
            ArchivistPreview.lookToward(c[0], c[1], c[2], c[3], c[4], c[5], c[6]);
            WitnessMesh.Look l = InsideView.look(tick, 0, 0);
            sky(l, mesh, f, eyeH, camZ, InsideView.FOG1);
            gr.drawImage(ArchivistPreview.image(), (i % 2) * W, (i / 2) * H, null);
            InsidePreview.label(gr, names[i], (i % 2) * W, (i / 2) * H);
        }
        gr.dispose();
        ImageIO.write(sheet, "png", new File(args[0]));
    }

    static void sky(WitnessMesh.Look l, int ring, float f, float eyeH, float camZ, float cut) {
        int w = ArchivistPreview.w, h = ArchivistPreview.h;
        ArchivistPreview.buf = new float[w * h * 3];
        for (int py = 0; py < h; py++) {
            for (int px = 0; px < w; px++) {
                float[] d = ArchivistPreview.ray(px, py);
                // the floor, flat, under the horizon
                ArchivistPreview.put(px, py, d[1] < 0 ? new float[] {0.55f, 0.5f, 0.4f} : InsideView.background(d[0], d[1], d[2]));
            }
        }
        InsideView.paint(l, ring, f, eyeH, camZ, cut, new SkyQuads(), ArchivistPreview::raster);
        for (int py = 0; py < h; py++) {
            for (int px = 0; px < w; px++) {
                float[] d = ArchivistPreview.ray(px, py);
                float el = (float) Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, d[1]))));
                float m = InsideView.haze(el);
                if (m > 0) ArchivistPreview.blend(px, py, InsideView.HAZE, m);
            }
        }
    }
}
