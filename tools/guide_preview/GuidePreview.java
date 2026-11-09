import com.jams.relicforge.core.guide.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.regex.*;
import javax.imageio.ImageIO;

/** Renders guide pages into PNG frames, for stills and GIFs. args: chapter page frames step out [scale] */
public class GuidePreview {
    static Map<String, String> LANG = new HashMap<>();
    static Path ICONS = Path.of(System.getProperty("icons", "tools/guide_preview/icons"));

    static final int[] CODES = {0xFF000000, 0xFF0000AA, 0xFF00AA00, 0xFF00AAAA, 0xFFAA0000, 0xFFAA00AA, 0xFFFFAA00, 0xFFAAAAAA,
            0xFF555555, 0xFF5555FF, 0xFF55FF55, 0xFF55FFFF, 0xFFFF5555, 0xFFFF55FF, 0xFFFFFF55, 0xFFFFFFFF};

    /** Width of a line, skipping formatting codes. */
    static int widthOf(String s) {
        int w = 0;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == '\u00a7') { i++; continue; }
            w += glyph(s.charAt(i));
        }
        return w;
    }

    static int glyph(char ch) {
        if ("i!.,:;'|".indexOf(ch) >= 0) return 2;
        if (ch == 'l' || ch == '`') return 3;
        if ("It[] ".indexOf(ch) >= 0) return 4;
        if ("fk<>\"()*{}".indexOf(ch) >= 0) return 5;
        if ("@~".indexOf(ch) >= 0) return 7;
        return 6;
    }

    static final class Img implements com.jams.relicforge.core.guide.Canvas {
        /** -Dscene=true: a stand-in scene (a striped box, a line of text, beats on the bar) to lay out ScenePlayer's controls. */
        @Override
        public Scene scene(String id) {
            if (System.getProperty("scene") == null) return null;
            return new Scene() {
                int t = 140;
                public void tick() { t++; }
                public int time() { return t; }
                public int length() { return 600; }
                public int[] keyframes() { return new int[]{25, 110, 200, 290, 380, 470}; }
                public void seek(int time) { t = time; }
                public void turn(int q) {}
                public String caption() { return "Walls around an enclosed space of air make the kiln. The more air inside, the more metal it holds, and this kiln holds 4 blocks of air."; }
            };
        }

        @Override
        public boolean scene(Scene s, int x, int y, int w, int h, float partial) {
            if (System.getProperty("scene") == null) return false;
            for (int i = 0; i < h; i += 8) fill(x, y + i, x + w, y + Math.min(h, i + 4), 0xFF2A3440);
            return true;
        }

        final BufferedImage img;
        final Graphics2D g;
        final int S;
        Img(int w, int h, int s) {
            S = s;
            img = new BufferedImage(w * s, h * s, BufferedImage.TYPE_INT_ARGB);
            g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 8 * s));
        }
        static final java.util.Map<String, String> KEYS = java.util.Map.ofEntries(java.util.Map.entry("key.relicforge.radial", "R"),
                java.util.Map.entry("key.relicforge.cast", "X"), java.util.Map.entry("key.relicforge.core", "K"),
                java.util.Map.entry("key.relicforge.character", "O"), java.util.Map.entry("key.relicforge.panel", "Y"),
                java.util.Map.entry("key.relicforge.pocket", "I"), java.util.Map.entry("key.relicforge.unleash", "U"),
                java.util.Map.entry("key.relicforge.ascend", "N"), java.util.Map.entry("key.relicforge.next_in_emblem", "H"),
                java.util.Map.entry("key.relicforge.invoke_sigil", "Z"), java.util.Map.entry("key.relicforge.quiet", "M"),
                java.util.Map.entry("key.sneak", "Shift"), java.util.Map.entry("key.use", "Right Button"));

        String resolve(String key, Object... args) {
            if (key.startsWith("=")) return key.substring(1);
            String v = LANG.getOrDefault(key, key);
            // A key name, as the player has it bound (rf313): the mod's defaults here (rf558), else "B".
            Matcher km = java.util.regex.Pattern.compile("\\{(key\\.[a-z0-9_.]+)\\}").matcher(v);
            StringBuilder kb = new StringBuilder();
            while (km.find()) km.appendReplacement(kb, Matcher.quoteReplacement(KEYS.getOrDefault(km.group(1), "B")));
            km.appendTail(kb);
            v = kb.toString();
            for (Object a : args) v = v.replaceFirst("%s", Matcher.quoteReplacement(String.valueOf(a)));
            return v.replace("%%", "%");
        }
        /** The game's soft-edged shapes, drawn anti-aliased. */
        @Override
        public void shapes(java.util.List<com.jams.relicforge.core.rune.works.GlyphArt.Prim> prims) {
            Object was = g.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            for (var p : prims) {
                g.setColor(new Color(p instanceof com.jams.relicforge.core.rune.works.GlyphArt.Line l ? l.argb()
                        : p instanceof com.jams.relicforge.core.rune.works.GlyphArt.Disc d ? d.argb()
                        : ((com.jams.relicforge.core.rune.works.GlyphArt.Annulus) p).argb(), true));
                if (p instanceof com.jams.relicforge.core.rune.works.GlyphArt.Line l) {
                    g.setStroke(new java.awt.BasicStroke((float) (l.width() * S), java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
                    g.draw(new java.awt.geom.Line2D.Double(l.x0() * S, l.y0() * S, l.x1() * S, l.y1() * S));
                } else if (p instanceof com.jams.relicforge.core.rune.works.GlyphArt.Disc d) {
                    g.fill(new java.awt.geom.Ellipse2D.Double((d.cx() - d.r()) * S, (d.cy() - d.r()) * S, d.r() * 2 * S, d.r() * 2 * S));
                } else if (p instanceof com.jams.relicforge.core.rune.works.GlyphArt.Annulus a) {
                    java.awt.geom.Area ring = new java.awt.geom.Area(new java.awt.geom.Ellipse2D.Double((a.cx() - a.r1()) * S, (a.cy() - a.r1()) * S, a.r1() * 2 * S, a.r1() * 2 * S));
                    ring.subtract(new java.awt.geom.Area(new java.awt.geom.Ellipse2D.Double((a.cx() - a.r0()) * S, (a.cy() - a.r0()) * S, a.r0() * 2 * S, a.r0() * 2 * S)));
                    g.fill(ring);
                }
            }
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, was);
        }

        public void fill(int a, int b, int c, int d, int argb) {
            g.setColor(new Color(argb, true));
            g.fillRect(Math.min(a, c) * S, Math.min(b, d) * S, Math.abs(c - a) * S, Math.abs(d - b) * S);
        }
        void str(String s, float x, float y, float sc, int argb) {
            g.setColor(new Color(argb | 0xFF000000, true));
            Font f = g.getFont();
            g.setFont(f.deriveFont(8f * S * sc));
            float cx = x * S;
            for (int i = 0; i < s.length(); i++) {
                char ch = s.charAt(i);
                if (ch == '\u00a7' && i + 1 < s.length()) {
                    // Formatting codes, as the game reads them: a colour, or r for the line's own colour.
                    int k = "0123456789abcdef".indexOf(Character.toLowerCase(s.charAt(++i)));
                    g.setColor(new Color(k >= 0 ? CODES[k] : argb | 0xFF000000, true));
                    continue;
                }
                g.drawString(String.valueOf(ch), cx, (y + 7.5f * sc) * S);
                cx += glyph(ch) * S * sc;
            }
            g.setFont(f);
        }
        public int text(String key, int x, int y, int argb, Object... args) {
            String s = resolve(key, args);
            str(s, x, y, 1, argb);
            return width(key, args);
        }
        public int width(String key, Object... args) {
            return widthOf(resolve(key, args));
        }
        public void scaled(String key, float x, float y, float scale, int argb, Object... args) {
            str(resolve(key, args), x, y, scale, argb);
        }
        public String words(String key) {
            return key.startsWith("=") ? key.substring(1) : LANG.getOrDefault(key, key);
        }
        public int paragraph(String key, int x, int y, int w, int argb) {
            return paragraph(key, x, y, w, argb, 1f);
        }
        public int paragraph(String key, int x, int y, int w, int argb, float sc) {
            String text = resolve(key);
            List<String> lines = new ArrayList<>();
            StringBuilder line = new StringBuilder();
            for (String word : text.split(" ")) {
                String cand = line.length() == 0 ? word : line + " " + word;
                int cw = Math.round(widthOf(cand) * sc);
                if (cw > w && line.length() > 0) { lines.add(line.toString()); line = new StringBuilder(word); } else line = new StringBuilder(cand);
            }
            lines.add(line.toString());
            int lh = Math.round(10 * sc);
            for (int i = 0; i < lines.size(); i++) str(lines.get(i), x, y + i * lh, sc, argb);
            return lines.size() * lh;
        }
        public void icon(Icon icon, int x, int y, float scale) {
            String path = icon.item().substring(icon.item().indexOf(':') + 1);
            String det = icon.detail().replace(':', '_');
            File f = ICONS.resolve(path + (det.isEmpty() ? "" : "_" + det) + ".png").toFile();
            if (!f.exists()) f = ICONS.resolve(path + ".png").toFile();
            if (!f.exists()) f = Path.of("src/main/resources/assets/relicforge/textures/item/" + path + ".png").toFile();
            int size = Math.round(16 * scale * S);
            try {
                if (f.exists()) {
                    BufferedImage im = ImageIO.read(f);
                    Object hint = RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR;
                    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, im.getWidth() > 32 ? RenderingHints.VALUE_INTERPOLATION_BILINEAR : hint);
                    g.drawImage(im, x * S, y * S, size, size, null);
                } else {
                    int h = path.hashCode();
                    g.setColor(new Color(0x60 + (h & 0x7F), 0x60 + ((h >> 8) & 0x7F), 0x60 + ((h >> 16) & 0x7F)));
                    g.fillRect(x * S + S, y * S + S, size - 2 * S, size - 2 * S);
                    g.setColor(Color.WHITE);
                    Font fo = g.getFont();
                    g.setFont(fo.deriveFont(5f * S));
                    g.drawString(path.length() > 5 ? path.substring(0, 5) : path, x * S + S, y * S + size / 2);
                    g.setFont(fo);
                }
            } catch (Exception e) { throw new RuntimeException(e); }
            if (icon.count() > 1) str(String.valueOf(icon.count()), x + 16 * scale - 7, y + 16 * scale - 8, 1, 0xFFFFFFFF);
        }
        int mx = -1000, my = -1000;
        public boolean hovering(int x, int y, int w, int h) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
        public void tip(int x, int y, int w, int h, String key, Object... args) {}
        public void clip(int x, int y, int w, int h) { g.setClip(x * S, y * S, w * S, h * S); }
        public void unclip() { g.setClip(null); }
    }

    public static void main(String[] a) throws Exception {
        String json = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Matcher m = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
        while (m.find()) LANG.put(m.group(1), m.group(2).replace("\\\"", "\""));
        // Writs' pictures read the shipped words.
        java.util.List<com.jams.relicforge.core.data.PoolLoader.RawFile> data = new java.util.ArrayList<>();
        for (String dir : new String[] {"rune", "writ", "writ_mark", "glyph"}) {
            try (var list = Files.list(Path.of("src/main/resources/data/relicforge/relicforge", dir))) {
                for (Path f : list.sorted().toList()) data.add(new com.jams.relicforge.core.data.PoolLoader.RawFile("relicforge", dir + "/" + f.getFileName(), Files.readString(f)));
            }
        }
        var runeBook = com.jams.relicforge.core.rune.RuneData.load(data).book();
        var writBook = com.jams.relicforge.core.rune.works.WritBook.load(data).book();
        com.jams.relicforge.core.guide.visual.WritDemo.source(() -> runeBook, () -> writBook);
        // A world's lost words (seed 0), so the grand writ page shows them scratched out as a joined player sees it.
        StringBuilder lost = new StringBuilder();
        for (var k : com.jams.relicforge.core.rune.works.ModuleKind.values()) {
            if (!k.grand()) continue;
            java.util.List<String> at = new java.util.ArrayList<>();
            for (var l : com.jams.relicforge.core.rune.works.GrandWrits.lost(k, 0, writBook)) at.add(l.writ() + "." + l.chamber());
            if (lost.length() > 0) lost.append(';');
            lost.append(k.id).append(':').append(String.join(",", at));
        }
        com.jams.relicforge.core.guide.visual.WritDemo.lostPlaces(lost.toString());
        String chapter = a[0];
        int page = Integer.parseInt(a[1]), frames = Integer.parseInt(a[2]), step = Integer.parseInt(a[3]);
        String out = a[4];
        int S = a.length > 5 ? Integer.parseInt(a[5]) : 2;
        GuideBook book = GuideBook.fresh();
        // -Dlocked=true shows a new reader's book (rf393): every page that waits on an advancement left out.
        if (Boolean.getBoolean("locked")) book = book.shownTo(id -> false);
        GuideChapter ch = book.chapters().stream().filter(c -> c.id.equals(chapter)).findFirst().orElseThrow();
        GuidePage p = ch.pages().get(page);
        new File(out).mkdirs();
        if (Boolean.getBoolean("spread")) {
            // -Dspread=true draws the whole open book (tabs, page, caption, dots), as the game does.
            GuideView view = new GuideView(book, book.chapters().indexOf(ch), page);
            for (int f = 0; f < frames; f++) {
                Img c = new Img(GuideView.W + 2, GuideView.H + 2, S);
                c.fill(0, 0, GuideView.W + 2, GuideView.H + 2, 0xFF101014);
                view.draw(c, 1, 1, -100, -100, 0);
                ImageIO.write(c.img, "png", new File(out, String.format("f%04d.png", f)));
                for (int t = 0; t < step; t++) view.tick();
            }
            return;
        }
        Visual v = p.visual().get();
        // -Dclick="x,y;x,y" clicks the picture (its own coordinates) before the first frame, as a reader would.
        for (String at : System.getProperty("click", "").split(";")) {
            if (at.isBlank()) continue;
            String[] xy = at.split(",");
            Img scratch = new Img(GuideBook.VISUAL_W + 8, GuideBook.VISUAL_H + 8, 1);
            v.draw(scratch, 4, 4, GuideBook.VISUAL_W, GuideBook.VISUAL_H, 0);
            v.click(Integer.parseInt(xy[0].trim()), Integer.parseInt(xy[1].trim()));
        }
        int W = GuideBook.VISUAL_W + 8, H = GuideBook.VISUAL_H + 8 + 46;
        for (int f = 0; f < frames; f++) {
            Img c = new Img(W, H, S);
            c.fill(0, 0, W, H, 0xFF1C1822);
            c.fill(2, 2, W - 2, 4 + GuideBook.VISUAL_H + 2, 0xFF141118);
            // -Dmouse="x,y;x,y;..." (page coordinates, -1,-1 for none) with -DmouseEvery=<frames> walks a pointer.
            String[] path = System.getProperty("mouse", "").isEmpty() ? new String[0] : System.getProperty("mouse").split(";");
            if (path.length > 0) {
                String[] mp = path[(f / Integer.getInteger("mouseEvery", 20)) % path.length].split(",");
                c.mx = 4 + Integer.parseInt(mp[0].trim());
                c.my = 4 + Integer.parseInt(mp[1].trim());
            }
            v.draw(c, 4, 4, GuideBook.VISUAL_W, GuideBook.VISUAL_H, 0);
            if (c.mx > 0) {
                int[] rows = {1, 2, 3, 4, 5, 6, 7, 4, 2};
                for (int i = 0; i < rows.length; i++) c.fill(c.mx - 1, c.my + i - 1, c.mx + rows[i] + 1, c.my + i + 1, 0xFF000000);
                for (int i = 0; i < rows.length; i++) c.fill(c.mx, c.my + i, c.mx + rows[i], c.my + i + 1, 0xFFFFFFFF);
            }
            c.paragraph(p.caption(), 6, GuideBook.VISUAL_H + 10, GuideBook.VISUAL_W - 4, 0xFFE4DCF2);
            ImageIO.write(c.img, "png", new File(out, String.format("f%04d.png", f)));
            for (int t = 0; t < step; t++) v.tick();
        }
    }
}
