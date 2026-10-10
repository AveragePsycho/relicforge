import com.jams.relicforge.core.blight.Rot;
import com.jams.relicforge.core.blight.Strain;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * rf217: paints vanilla skins at Hollowed and the three Salvaged stages with the game's own core.blight.Rot, writing
 * each stage's rot and seam layers as PNGs ("name_stage_rot.png", "name_stage_seams.png") for render.py.
 *
 * <p>Usage: java SalvageDump out_dir skin.png...
 */
public class SalvageDump {
    public static void main(String[] a) throws Exception {
        File out = new File(a[0]);
        out.mkdirs();
        int[] stages = {Strain.HOLLOWED, Strain.SALVAGED, Strain.SALVAGED_PLATE, Strain.SALVAGED_SPECIMEN};
        for (int f = 1; f < a.length; f++) {
            BufferedImage img = ImageIO.read(new File(a[f]));
            int w = img.getWidth(), h = img.getHeight();
            int[] argb = img.getRGB(0, 0, w, h, null, 0, w);
            String name = new File(a[f]).getName().replace(".png", "");
            for (int st : stages) {
                Rot.Layers l = Rot.paint(argb, w, h, st, name.hashCode());
                write(l.rot(), w, h, new File(out, name + "_" + st + "_rot.png"));
                write(l.seams(), w, h, new File(out, name + "_" + st + "_seams.png"));
            }
        }
    }

    static void write(int[] px, int w, int h, File f) throws Exception {
        BufferedImage o = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        o.setRGB(0, 0, w, h, px, 0, w);
        ImageIO.write(o, "png", f);
    }
}
