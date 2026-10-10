import com.jams.relicforge.core.alchemy.scene.*;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;
import java.io.File;
import java.nio.file.*;
import java.util.List;
import java.util.regex.*;
import javax.imageio.ImageIO;

/**
 * Renders an alchemy lab stage offline, played by a ghost (rf210): the real scene ({@code core.alchemy.scene}) on the
 * screen's panel, its buttons and the hint strip under it. args: grind|steep|distil outDir frames step [scale].
 * Make a GIF with tools/ui_preview/lab_preview.sh.
 */
public class LabPreview {
    static final int PANEL = 0xF01E1A26, PANEL_EDGE = 0xFF5B4A7A, TEXT = 0xFFD8CFEA, MUTED = 0xFF8E84A3;
    static final List<String> NAMES = List.of("Sugar", "Glowstone Dust", "Nether Wart", "Spider Eye");
    static final List<Icon> ICONS = List.of(Icon.of("minecraft:sugar"), Icon.of("minecraft:glowstone_dust"), Icon.of("minecraft:nether_wart"),
            Icon.of("minecraft:spider_eye"));
    static final int BREW = 0x7A3FB0;

    public static void main(String[] a) throws Exception {
        String json = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Matcher m = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
        while (m.find()) GuidePreview.LANG.put(m.group(1), m.group(2).replace("\\\"", "\""));
        String game = a[0];
        File out = new File(a[1]);
        out.mkdirs();
        int frames = Integer.parseInt(a[2]), step = Integer.parseInt(a[3]), scale = a.length > 4 ? Integer.parseInt(a[4]) : 2;
        Ghost ghost = switch (game) {
            case "grind" -> new GrindGhost();
            case "steep" -> new SteepGhost();
            case "distil" -> new DistilGhost();
            default -> throw new IllegalArgumentException(game);
        };
        for (int f = 0; f < frames; f++) {
            for (int s = 0; s < step; s++) ghost.tick();
            LabScene<?> scene = ghost.scene();
            int pw = LabScene.W, ph = scene.height(), sw = pw + 16, sh = ph + 70;
            GuidePreview.Img c = new GuidePreview.Img(sw, sh, scale);
            c.fill(0, 0, sw, sh, 0xFF20242C);
            c.fill(0, 0, sw, sh, 0x80101010);
            int px = 8, py = 6;
            c.fill(px - 1, py - 1, px + pw + 1, py + ph + 1, PANEL_EDGE);
            c.fill(px, py, px + pw, py + ph, PANEL);
            c.text(ghost.title(), px + 8, py + 7, TEXT);
            scene.draw(c, px, py, 0);
            for (Object[] b : ghost.buttons()) button(c, px, py, (String) b[0], (int[]) b[1]);
            if (scene.done()) card(c, px, py, pw, ph, scene);
            int top = py + ph + 3;
            c.fill(px - 1, top, px + pw + 1, top + 46, 0xC0000000);
            c.paragraph(ghost.hint(), px + 6, top + 4, pw - 12, MUTED);
            int[] mouse = ghost.mouse();
            if (mouse != null) Draw.cursor(c, px + mouse[0], py + mouse[1], mouse[2] != 0);
            ImageIO.write(c.img, "png", new File(out, String.format("f%04d.png", f)));
        }
    }

    static void button(GuidePreview.Img c, int px, int py, String key, int[] r) {
        int x = px + r[0], y = py + r[1];
        c.fill(x, y, x + r[2], y + r[3], 0xFF000000);
        c.fill(x + 1, y + 1, x + r[2] - 1, y + r[3] - 1, 0xFF6F6F6F);
        c.fill(x + 1, y + 1, x + r[2] - 1, y + 2, 0xFF9A9A9A);
        int w = c.width(key);
        c.text(key, x + r[2] / 2 - w / 2, y + (r[3] - 8) / 2, 0xFFFFFFFF);
    }

    /** A plain stand-in for the results card (the real one is drawn by MinigameScreen). */
    static void card(GuidePreview.Img c, int px, int py, int pw, int ph, LabScene<?> scene) {
        var r = scene.report();
        int w = 200, h = 50 + r.lines().size() * 11, x = px + (pw - w) / 2, y = py + (ph - h) / 2;
        c.fill(px, py, px + pw, py + ph, 0x900A080E);
        c.fill(x - 1, y - 1, x + w + 1, y + h + 1, PANEL_EDGE);
        c.fill(x, y, x + w, y + h, 0xF8191520);
        c.scaled("=" + r.grade(), x + 12, y + 8, 3, 0xFFFFD86B);
        c.text("=Score " + Math.round(r.score() * 100) + "%", x + 40, y + 14, TEXT);
        for (int i = 0; i < r.lines().size(); i++) {
            var l = r.lines().get(i);
            int col = switch (l.tone()) { case GOOD -> 0xFF6BE08A; case FAIR -> 0xFFE8D25A; case POOR -> 0xFFE0524D; default -> TEXT; };
            c.fill(x + 10, y + 41 + i * 11, x + 13, y + 44 + i * 11, col);
            c.text("report.relicforge." + l.key(), x + 17, y + 39 + i * 11, TEXT, l.arg());
        }
    }

    interface Ghost {
        void tick();
        LabScene<?> scene();
        String title();
        String hint();
        List<Object[]> buttons();
        int[] mouse();
    }

    /** Grinds steadily, tips the first in the heart, scatters some of the second, lets the third run on into scorching. */
    static final class GrindGhost implements Ghost {
        MortarScene s = new MortarScene(List.of(0.42, 0.62, 0.38, 0.55), 1.1, NAMES, ICONS, BREW);
        double angle;
        int rest, t, pressed = -10;

        public void tick() {
            t++;
            if (s.done()) {
                s.tick(0);
                if (++rest > 70) { s = new MortarScene(List.of(0.42, 0.62, 0.38, 0.55), 1.1, NAMES, ICONS, BREW); rest = 0; }
                return;
            }
            var g = s.game();
            int i = g.index();
            double f = g.fineness();
            double speed = i == 1 && f > 0.2 && f < 0.34 ? 0.95 : i == 3 && f < 0.15 ? 0.08 : 0.3;
            angle += speed;
            s.tool(true, s.bowlX() + Math.cos(angle) * 22, s.bowlY() + Math.sin(angle) * 14);
            s.tick(speed);
            boolean tip = switch (i) {
                case 0 -> g.zone() == 1 && g.fineness() >= g.target(0);
                case 1 -> g.zone() == 1;
                case 2 -> false;
                default -> g.fineness() >= g.target(3) + g.half * 0.6;
            };
            if (tip && !s.done() && g.index() == i) { s.tip(); pressed = t; }
        }

        public LabScene<?> scene() { return s; }
        public String title() { return "alchemy.relicforge.stage.grind"; }
        public String hint() { return "screen.relicforge.alchemy.hint.grind"; }
        public List<Object[]> buttons() { return List.<Object[]>of(new Object[]{"screen.relicforge.alchemy.tip", MortarScene.TIP}); }
        public int[] mouse() {
            if (s.done()) return null;
            return new int[]{s.bowlX() + (int) (Math.cos(angle) * 22), s.bowlY() + (int) (Math.sin(angle) * 14), 1};
        }
    }

    /** Drops the first in the heart, the second a touch early, the third late; stops stirring for a while and boils over. */
    static final class SteepGhost implements Ghost {
        static final List<Double> BLOOMS = List.of(0.15, 0.55, 0.8, 0.3);
        CrucibleScene s = new CrucibleScene(BLOOMS, 0.5, 1, 1.1, 42, NAMES, ICONS, BREW);
        double angle, speed;
        int rest, t, waitFor = 0;

        public void tick() {
            t++;
            if (s.done()) {
                s.tick(0);
                if (++rest > 70) { s = new CrucibleScene(BLOOMS, 0.5, 1, 1.1, 42 + t, NAMES, ICONS, BREW); rest = 0; t = 0; }
                return;
            }
            var g = s.game();
            speed = t > 60 && t < 230 ? 0.02 : 0.32;
            angle += speed;
            s.tool(speed > 0.1, s.bowlX() + Math.cos(angle) * 20, s.bowlY() + Math.sin(angle) * 14);
            s.tick(speed);
            if (s.done()) return;
            int i = g.index();
            double d = ((g.blooms.get(i) - g.hue()) % 1 + 1) % 1; // how far the pointer still has to go
            boolean drop = switch (i) {
                case 0 -> g.zone() == 1 && t > 30;
                case 1 -> d < g.tolerance * 2.2 && d > g.tolerance * 1.6;
                case 2 -> d > 1 - g.tolerance * 0.8;
                default -> g.zone() == 1;
            };
            if (drop) s.drop();
        }

        public LabScene<?> scene() { return s; }
        public String title() { return "alchemy.relicforge.stage.steep"; }
        public String hint() { return "screen.relicforge.alchemy.hint.steep"; }
        public List<Object[]> buttons() { return List.<Object[]>of(new Object[]{"screen.relicforge.alchemy.drop", CrucibleScene.DROP}); }
        public int[] mouse() {
            if (s.done() || speed < 0.1) return null;
            return new int[]{s.bowlX() + (int) (Math.cos(angle) * 20), s.bowlY() + (int) (Math.sin(angle) * 14), 1};
        }
    }

    /** Turns the flame up to the steady band, swaps when the drips clear, pushes the flame too far once, swaps off at the tails. */
    static final class DistilGhost implements Ghost {
        AlembicScene s = new AlembicScene(0.3, 1.1, 9, BREW);
        int rest, t;
        double lever = AlembicScene.LEVER_BOTTOM - 0.5 * (AlembicScene.LEVER_BOTTOM - AlembicScene.LEVER_TOP);
        boolean dragging;

        public void tick() {
            t++;
            if (s.done()) {
                s.tick();
                dragging = false;
                if (++rest > 70) { s = new AlembicScene(0.3, 1.1, 9 + t, BREW); rest = 0; t = 0; }
                return;
            }
            var g = s.game();
            double want = g.receiver() == 1 && g.volume() > 0.42 && g.volume() < 0.5 ? 1.0 : t < 10 ? 0.5 : 0.75;
            double target = AlembicScene.LEVER_BOTTOM - want * (AlembicScene.LEVER_BOTTOM - AlembicScene.LEVER_TOP);
            dragging = Math.abs(target - lever) > 0.5;
            lever += Math.max(-3, Math.min(3, target - lever));
            s.lever(lever);
            s.tick();
            if (g.receiver() == 0 && g.cloud() < 0.08 && g.volume() > g.heads) s.swap();
            else if (g.receiver() == 1 && g.late() && g.cloud() > 0.3) s.swap();
        }

        public LabScene<?> scene() { return s; }
        public String title() { return "alchemy.relicforge.stage.distil"; }
        public String hint() { return "screen.relicforge.alchemy.hint.distil"; }
        public List<Object[]> buttons() { return List.<Object[]>of(new Object[]{"screen.relicforge.alchemy.swap", AlembicScene.SWAP}); }
        public int[] mouse() {
            return dragging ? new int[]{AlembicScene.LEVER_X + 2, (int) lever, 1} : null;
        }
    }
}
