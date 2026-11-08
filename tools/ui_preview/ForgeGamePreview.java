import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.workshop.bench.BenchFrame;
import java.io.File;
import java.nio.file.*;
import java.util.regex.*;
import javax.imageio.ImageIO;

/**
 * Renders a forge minigame offline (minigame visual pass), played by a ghost: the real panel ({@link BenchFrame}),
 * the real view from core.workshop.view driven by the real core game, and the strip under it.
 * args: game outDir frames step [scale]. Make a GIF with tools/ui_preview/forge_game_preview.sh.
 */
public class ForgeGamePreview {
    /** One game played by a ghost. */
    interface Ghost {
        String title();
        String hint();
        int panelH();
        default int panelW() { return 260; }
        void tick();
        void draw(GuidePreview.Img c, int[] scene, float partial, float time);
        /** The ghost's mouse in panel space, and whether it's pressed, or null. */
        default int[] mouse() { return null; }
    }

    public static void main(String[] a) throws Exception {
        String json = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Matcher m = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
        while (m.find()) GuidePreview.LANG.put(m.group(1), m.group(2).replace("\\\"", "\""));
        String game = a[0];
        File out = new File(a[1]);
        out.mkdirs();
        int frames = Integer.parseInt(a[2]), step = Integer.parseInt(a[3]), scale = a.length > 4 ? Integer.parseInt(a[4]) : 2;
        Ghost ghost = ForgeGhosts.of(game);
        int pw = ghost.panelW(), ph = ghost.panelH();
        for (int f = 0; f < frames; f++) {
            for (int s = 0; s < step; s++) ghost.tick();
            int sw = pw + 16, sh = ph + 56;
            GuidePreview.Img c = new GuidePreview.Img(sw, sh, scale);
            c.fill(0, 0, sw, sh, 0xFF2A2E36);
            c.fill(0, 0, sw, sh, 0x80101010);
            int px = 8, py = 6;
            BenchFrame.panel(c, px, py, pw, ph, ghost.title(), px + pw - 10, ghost.title().hashCode());
            int[] scene = BenchFrame.scene(px, py, pw, ph);
            c.clip(scene[0], scene[1], scene[2], scene[3]);
            ghost.draw(c, scene, 0, f * step);
            c.unclip();
            BenchFrame.bezelShade(c, scene);
            int top = py + ph + 3;
            com.jams.relicforge.core.ui.ForgeFrame.plaque(c::fill, px, top, pw, 40, com.jams.relicforge.core.ui.ForgeFrame.BRASS_DARK);
            c.paragraph(ghost.hint(), px + 6, top + 4, pw - 12, Draw.MUTED);
            int[] mouse = ghost.mouse();
            if (mouse != null) Draw.cursor(c, px + mouse[0], py + mouse[1], mouse[2] != 0);
            ImageIO.write(c.img, "png", new File(out, String.format("f%04d.png", f)));
        }
    }
}
