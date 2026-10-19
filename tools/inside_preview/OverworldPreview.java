import com.jams.relicforge.client.archivist.DomeTear;
import com.jams.relicforge.client.archivist.WitnessMesh;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * The overworld's sky during the Return's INSIDE piece, as {@code ArchivistSky} now sets it: the body over the tear
 * with its three inner rings as ring worlds ({@code Look.worlds = 1}) and ring one's districts and great eyes as the
 * fight inside has them. Drawn with tools/archivist_preview's renderer (the game's draw order). Run through ingame.sh.
 */
public class OverworldPreview {
    public static void main(String[] args) throws Exception {
        int W = ArchivistPreview.W, H = ArchivistPreview.H;
        ArchivistPreview.setHour(0.08f);
        double tick = DomeTear.OPENED + 2400;
        String[] names = {"before (other pieces): six plain rings", "INSIDE, all held: the inner three as ring worlds",
                "INSIDE, won back: ring one's districts 1-2 gold, eye 1 open", "INSIDE, ring one all won: every district gold, all six eyes open"};
        // under the hole looking up
        float[][] cams = {{2200, 30, 1600, 0, 7600, 0, 92}, {2200, 30, 1600, 0, 7600, 0, 92}, {2200, 30, 1600, 0, 7600, 0, 92},
                {2200, 30, 1600, 0, 7600, 0, 92}};
        BufferedImage sheet = new BufferedImage(W * 2, H * 2, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        for (int i = 0; i < 4; i++) {
            ArchivistPreview.act1(tick);
            WitnessMesh.Look l = ArchivistPreview.look;
            l.worlds = i == 0 ? 0 : 1;
            l.cleansed = new int[3];
            l.eyesOpen = new int[3];
            if (i == 2) {
                l.cleansed[2] = 0b000110;
                l.eyesOpen[2] = 0b000010;
            } else if (i == 3) {
                l.cleansed[2] = 0b111111;
                l.eyesOpen[2] = 0b111111;
            }
            float[] c = cams[i];
            ArchivistPreview.lookToward(c[0], c[1], c[2], c[3], c[4], c[5], c[6]);
            BufferedImage img = ArchivistPreview.frame(tick);
            g.drawImage(img, (i % 2) * W, (i / 2) * H, null);
            InsidePreview.label(g, names[i], (i % 2) * W, (i / 2) * H);
        }
        g.dispose();
        ImageIO.write(sheet, "png", new File(args[0]));
    }
}
