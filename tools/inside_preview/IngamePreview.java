import com.jams.relicforge.client.archivist.SkyQuads;
import com.jams.relicforge.client.archivist.WitnessMesh;
import com.jams.relicforge.client.archivist.inside.InsideView;
import com.jams.relicforge.core.archivist.inside.RingPlan;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * What a player sees standing in ring one's district 1 near its great eye, with the sky painted by the game's own
 * {@link InsideView} (the code path {@code client.archivist.inside.InsideSky} draws), and the blocks round you as
 * tools/inside_preview draws them, laid out from {@link RingPlan}. Run through ingame.sh.
 *
 *   held <png>   everything still the Blight's
 *   won <png>    districts 1 and 2 cleansed, district 1's great eye open
 */
public class IngamePreview {
    static final int W = ArchivistPreview.W, H = ArchivistPreview.H;

    public static void main(String[] args) throws Exception {
        ArchivistPreview.setHour(0.08f);
        boolean won = args[0].equals("won");
        int clean = won ? 0b000110 : 0, eyes = won ? 0b000010 : 0;
        double tick = 1200;
        // standing 70 blocks short of district 1's great eye, a little off the middle
        int d = 1;
        double camR = RingPlan.heart(d) - 70;
        float f = RingPlan.meshF(camR);
        float eyeH = 1.62f, camZ = -8;
        int s = RingPlan.start(d);
        // the plan's local positions, as blocks round the floor point under you
        Blocks b = new Blocks(s - (int) camR);
        InsidePreview.Blocks g = InsidePreview.ringGround(-200, 220, true);
        InsidePreview.socket(g, b.x(RingPlan.eyeAt(d)), 0, RingPlan.SOCKET_R, (eyes >> d & 1) != 0);
        InsidePreview.bulkhead(g, b.x(1), RingPlan.HALF, RingPlan.BULKHEAD, RingPlan.DOOR_R, 0.85f, true);
        for (RingPlan.Feature w : of(d, RingPlan.Kind.WELL)) InsidePreview.well(g, b.x(w.r() - s), w.z(), RingPlan.WELL_R, 0.8f);
        String[] names = won
                ? new String[] {"in game, district 1 won back: its great eye open ahead, district 2 gold beyond, ring one arching up",
                        "looking up along the band: district 2 gold as ring one arches up ahead, rings two and three still the Blight's"}
                : new String[] {"in game, district 1 near its great eye: the band rises out of the haze ahead, the sky the game's InsideView",
                        "looking up along the band: ring one arching up ahead, the sun-eye, rings two and three (all the Blight's)"};
        BufferedImage sheet = new BufferedImage(W, H * 2, BufferedImage.TYPE_INT_RGB);
        Graphics2D gr = sheet.createGraphics();
        float[][] cams = {{0, eyeH, camZ, 140, 16, 0, 80}, {0, eyeH, camZ, 200, 150, 0, 95}};
        for (int i = 0; i < 2; i++) {
            float[] c = cams[i];
            ArchivistPreview.lookToward(c[0], c[1], c[2], c[3], c[4], c[5], c[6]);
            WitnessMesh.Look l = InsideView.look(tick, clean, eyes);
            sky(l, f, eyeH, camZ, InsideView.FOG1);
            ReturnPreview.worldBegin();
            g.draw();
            for (RingPlan.Feature w : of(d, RingPlan.Kind.WELL)) InsidePreview.wellLight(b.x(w.r() - s), w.z(), RingPlan.WELL_R, 0.8f);
            float[] charge = {1, 0, 0.6f};
            for (RingPlan.Feature k : of(d, RingPlan.Kind.BATTERY)) InsidePreview.battery(b.x(k.r() - s), k.z(), charge[k.index()]);
            for (RingPlan.Feature k : of(d, RingPlan.Kind.SPAWNER)) InsidePreview.spawner(b.x(k.r() - s), k.z(), (clean >> d & 1) != 0, k.index() + 1);
            InsidePreview.person(6, 0, -4, 0x3A8F5A);
            gr.drawImage(ArchivistPreview.image(), 0, i * H, null);
            InsidePreview.label(gr, names[i], 0, i * H);
        }
        gr.dispose();
        ImageIO.write(sheet, "png", new File(args[1]));
    }

    /** District d's organs of one kind, from the seeded layout (as the generator places them). */
    static java.util.List<RingPlan.Feature> of(int d, RingPlan.Kind kind) {
        return RingPlan.features().stream().filter(f -> f.district() == d && f.kind() == kind).toList();
    }

    /** Local positions along the district to x round the floor point under you. */
    record Blocks(int off) {
        int x(int along) {
            return off + along;
        }
    }

    /** The sky as InsideSky draws it: the dark, the painted body, then the haze low over the horizon. */
    static void sky(WitnessMesh.Look l, float f, float eyeH, float camZ, float cut) {
        int w = ArchivistPreview.w, h = ArchivistPreview.h;
        ArchivistPreview.buf = new float[w * h * 3];
        for (int py = 0; py < h; py++) {
            for (int px = 0; px < w; px++) {
                float[] d = ArchivistPreview.ray(px, py);
                ArchivistPreview.put(px, py, InsideView.background(d[0], d[1], d[2]));
            }
        }
        InsideView.paint(l, f, eyeH, camZ, cut, new SkyQuads(), ArchivistPreview::raster);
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
