import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.rune.works.ProcessBook;
import com.jams.relicforge.core.ui.ForgeFrame;
import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.viewer.ViewerCard;
import com.jams.relicforge.core.viewer.ViewerRecipes;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.regex.*;
import javax.imageio.ImageIO;

/**
 * Renders the recipe viewer's Crushing Wheel category offline (create-tier plan 02): the real card
 * (core.viewer.ViewerCard) for real rows (core.viewer.ViewerRecipes over the shipped process data), laid out the way
 * a recipe viewer stacks them, with the items drawn from their textures. args: outDir frames step [scale].
 * Run through tools/ui_preview/viewer_preview.sh, which unpacks the vanilla item textures first.
 */
public class ViewerPreview {
    static Path ICONS;

    /** One card on the sheet: its category's title, its width and height, and how it draws itself at a tick. */
    interface Card {
        String title();
        int w();
        int h();
        void draw(GuidePreview.Img c, int x0, int y0, int tick) throws Exception;
    }

    static ViewerCard.Painter painter(GuidePreview.Img c, int x0, int y0) {
        return new ViewerCard.Painter() {
            public void fill(int x1, int y1, int x2, int y2, int argb) { c.fill(x0 + x1, y0 + y1, x0 + x2, y0 + y2, argb); }
            public void text(String s, int x, int yy, int argb) { c.str(s, x0 + x, y0 + yy, 1, argb); }
            public int width(String s) { return GuidePreview.widthOf(s); }
        };
    }

    static List<PoolLoader.RawFile> data(String folder) throws Exception {
        List<PoolLoader.RawFile> files = new ArrayList<>();
        Path root = Path.of("src/main/resources/data/relicforge/relicforge");
        try (var walk = Files.walk(root.resolve(folder))) {
            for (Path p : walk.filter(f -> f.toString().endsWith(".json")).sorted().toList())
                files.add(new PoolLoader.RawFile("relicforge", root.relativize(p).toString().replace('\\', '/'), Files.readString(p)));
        }
        return files;
    }

    static String lang(String key) {
        return GuidePreview.LANG.getOrDefault(key, key);
    }

    static Card works(String op, ViewerRecipes.WorksRecipe r) {
        int w = ViewerCard.width(r.outputs().size());
        return new Card() {
            public String title() { return lang("works.relicforge.module." + op); }
            public int w() { return w; }
            public int h() { return ViewerCard.H; }
            public void draw(GuidePreview.Img c, int x0, int y0, int tick) throws Exception {
                List<String> chances = new ArrayList<>();
                for (ViewerRecipes.Out o : r.outputs()) chances.add(o.chanceLabel());
                ViewerCard.works(painter(c, x0, y0), w, chances, r.rich(), tick);
                String in = r.inputs().get((tick / 20) % r.inputs().size());
                item(c, in, r.source(), x0 + ViewerCard.IN_X, y0 + ViewerCard.IN_Y);
                if (r.count() > 1) c.str(String.valueOf(r.count()), x0 + ViewerCard.IN_X + 10, y0 + ViewerCard.IN_Y + 9, 1, 0xFFFFFFFF);
                for (int i = 0; i < r.outputs().size(); i++) {
                    ViewerRecipes.Out o = r.outputs().get(i);
                    int ox = x0 + ViewerCard.outX(i), oy = y0 + ViewerCard.OUT_Y;
                    item(c, o.item(), o.source(), ox, oy);
                    if (o.count() > 1) c.str(String.valueOf(o.count()), ox + 10, oy + 9, 1, 0xFFFFFFFF);
                }
            }
        };
    }

    public static void main(String[] a) throws Exception {
        String json = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Matcher m = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
        while (m.find()) GuidePreview.LANG.put(m.group(1), m.group(2).replace("\\\"", "\""));
        ICONS = Path.of(System.getProperty("vanilla", "build/viewer_preview/icons"));
        File out = new File(a[0]);
        out.mkdirs();
        int frames = Integer.parseInt(a[1]), step = Integer.parseInt(a[2]), scale = a.length > 3 ? Integer.parseInt(a[3]) : 3;

        List<PoolLoader.RawFile> pf = new ArrayList<>(data("process"));
        pf.addAll(data("byproduct"));
        ProcessBook book = ProcessBook.load(pf).book();
        com.jams.relicforge.core.artifact.ArtifactPool pool = com.jams.relicforge.core.artifact.ArtifactPool.load(data("artifact")).pool();
        com.jams.relicforge.core.alchemy.ReagentBook reagents = com.jams.relicforge.core.alchemy.ReagentBook.load(data("reagent")).book();
        Set<String> hidden = Set.of("relicforge:blight_ichor", "relicforge:blight_chitin", "relicforge:blight_comb",
                "relicforge:hegemon_kernel", "relicforge:lattice_ingot", "relicforge:regalia_annex", "relicforge:regalia_index");
        String iron = "minecraft:iron_ingot";

        List<Card> cards = new ArrayList<>();
        cards.add(works("crush", ViewerRecipes.oreCrush(List.of("minecraft:raw_iron"), iron).get(0)));
        cards.add(works("wash", ViewerRecipes.oreWash(iron).get(0)));
        cards.add(works("sift", ViewerRecipes.oreSift(book, iron)));
        cards.add(works("mill", ViewerRecipes.oreMill(iron)));
        cards.add(works("press", ViewerRecipes.works(book, "press").get(0)));
        cards.add(works("chill", ViewerRecipes.works(book, "chill").stream().filter(r -> r.inputs().get(0).contains("lava")).findFirst().orElseThrow()));

        List<ViewerRecipes.MeltRecipe> melts = ViewerRecipes.withOres(ViewerRecipes.melts(pool, hidden), pool,
                List.of("minecraft:raw_iron", "minecraft:iron_ore", "minecraft:deepslate_iron_ore"));
        for (String want : new String[] {"iron", "netherite", ViewerRecipes.ESSENCE + "rare"}) {
            ViewerRecipes.MeltRecipe r = melts.stream().filter(x -> x.material().equals(want)).findFirst().orElseThrow();
            cards.add(new Card() {
                public String title() { return lang("jei.relicforge.kiln_melt"); }
                public int w() { return ViewerCard.MELT_W; }
                public int h() { return ViewerCard.MELT_H; }
                public void draw(GuidePreview.Img c, int x0, int y0, int tick) throws Exception {
                    ViewerCard.melt(painter(c, x0, y0), r.tint(), r.heat(), ViewerRecipes.MAX_HEAT, tick);
                    item(c, r.items().get((tick / 20) % r.items().size()), "", x0 + ViewerCard.IN_X, y0 + ViewerCard.IN_Y);
                }
            });
        }

        List<ViewerRecipes.AlloyRecipe> alloys = ViewerRecipes.alloys(pool, hidden);
        if (!alloys.isEmpty()) {
            ViewerRecipes.AlloyRecipe al = alloys.stream().max(Comparator.comparingInt(x -> x.parts().size())).orElseThrow();
            cards.add(new Card() {
                public String title() { return lang("jei.relicforge.kiln_alloy"); }
                public int w() { return ViewerCard.alloyWidth(al.parts().size()); }
                public int h() { return ViewerCard.ALLOY_H; }
                public void draw(GuidePreview.Img c, int x0, int y0, int tick) throws Exception {
                    List<Integer> tints = new ArrayList<>();
                    List<String> shares = new ArrayList<>();
                    for (ViewerRecipes.AlloyPart p : al.parts()) { tints.add(p.tint()); shares.add(p.share()); }
                    ViewerCard.alloy(painter(c, x0, y0), al.name(), al.tint(), tints, shares, tick);
                    for (int i = 0; i < al.parts().size(); i++) {
                        List<String> items = al.parts().get(i).items();
                        item(c, items.get((tick / 20) % items.size()), "", x0 + ViewerCard.alloyX(i), y0 + ViewerCard.ALLOY_SLOT_Y);
                    }
                }
            });
        }

        for (String[] cast : new String[][] {{"relicforge:ingot_mold", "minecraft:iron_ingot", "1"}, {"relicforge:mold", "relicforge:artifact_blade", "4"}}) {
            cards.add(new Card() {
                public String title() { return lang("block.relicforge.casting_table"); }
                public int w() { return ViewerCard.CAST_W; }
                public int h() { return ViewerCard.CAST_H; }
                public void draw(GuidePreview.Img c, int x0, int y0, int tick) throws Exception {
                    ViewerCard.cast(painter(c, x0, y0), ViewerRecipes.MOLTEN, Integer.parseInt(cast[2]), tick);
                    item(c, cast[0], "", x0 + ViewerCard.CAST_MOLD_X, y0 + ViewerCard.IN_Y);
                    item(c, cast[1], "", x0 + ViewerCard.CAST_OUT_X, y0 + ViewerCard.IN_Y);
                }
            });
        }

        List<ViewerRecipes.ReagentRecipe> rs = ViewerRecipes.reagents(reagents, hidden);
        for (String[] want : new String[][] {{"minecraft:blaze_powder", "known"}, {"minecraft:amethyst_shard", "unknown"}}) {
            ViewerRecipes.ReagentRecipe r = rs.stream().filter(x -> x.item().equals(want[0])).findFirst().orElseThrow();
            boolean known = want[1].equals("known");
            cards.add(new Card() {
                public String title() { return lang("block.relicforge.athanor") + (known ? "" : " (not yet used)"); }
                public int w() { return ViewerCard.REAGENT_W; }
                public int h() { return ViewerCard.REAGENT_H; }
                public void draw(GuidePreview.Img c, int x0, int y0, int tick) throws Exception {
                    List<ViewerCard.AspectRow> rows = new ArrayList<>();
                    for (ViewerRecipes.AspectLine l : r.aspects()) rows.add(new ViewerCard.AspectRow(l.title(), Math.min(1, l.value() / ViewerRecipes.FULL_ASPECT)));
                    int el = r.element().isEmpty() ? -1 : com.jams.relicforge.core.element.ElementBook.color(r.element()) & 0xFFFFFF;
                    ViewerCard.reagent(painter(c, x0, y0), rows, known, el, (int) Math.round(r.toxicity()), ViewerRecipes.MAX_TOXICITY, tick);
                    item(c, r.item(), "", x0 + ViewerCard.IN_X, y0 + ViewerCard.IN_Y);
                }
            });
        }

        cards.add(new Card() {
            public String title() { return lang("jei.relicforge.grit"); }
            public int w() { return ViewerCard.GRIT_W; }
            public int h() { return ViewerCard.GRIT_H; }
            public void draw(GuidePreview.Img c, int x0, int y0, int tick) throws Exception {
                ViewerCard.grit(painter(c, x0, y0), tick);
                item(c, ViewerRecipes.SMELTS.get((tick / 20) % ViewerRecipes.SMELTS.size()), iron, x0 + ViewerCard.IN_X, y0 + ViewerCard.IN_Y);
                item(c, iron, "", x0 + ViewerCard.GRIT_OUT_X, y0 + ViewerCard.IN_Y);
            }
        });

        // Two columns, each card under its category's title, on a recipe viewer's dark backdrop.
        int colW = 0;
        for (Card k : cards) colW = Math.max(colW, k.w());
        int gap = 6, titleH = 11, cols = 2, sw = 8 + cols * (colW + 10);
        int[] colY = new int[cols];
        int[][] at = new int[cards.size()][];
        for (int i = 0; i < cards.size(); i++) {
            int col = colY[0] <= colY[1] ? 0 : 1;
            at[i] = new int[] {8 + col * (colW + 10), 6 + colY[col]};
            colY[col] += titleH + cards.get(i).h() + gap;
        }
        int sh = 6 + Math.max(colY[0], colY[1]) + 2;
        for (int f = 0; f < frames; f++) {
            int tick = f * step;
            GuidePreview.Img c = new GuidePreview.Img(sw, sh, scale);
            c.fill(0, 0, sw, sh, 0xFF1C1C22);
            c.fill(1, 1, sw - 1, sh - 1, 0xFF2A2A33);
            for (int i = 0; i < cards.size(); i++) {
                Card k = cards.get(i);
                c.str(k.title(), at[i][0], at[i][1], 1, 0xFFE0E0E0);
                k.draw(c, at[i][0], at[i][1] + titleH, tick);
            }
            ImageIO.write(c.img, "png", new File(out, String.format("f%04d.png", f)));
        }
    }

    /**
     * An item as the viewer draws it: a Relicforge model from its JSON (cuboids, textured, in its GUI pose); a vanilla
     * item from its texture; a vanilla block as a textured cube in the block pose. Grit and dust take their metal's colour.
     */
    static void item(GuidePreview.Img c, String id, String source, int x, int y) throws Exception {
        String ns = id.substring(0, id.indexOf(':')), path = id.substring(id.indexOf(':') + 1);
        int tint = source.isEmpty() ? 0xFFFFFFFF : metalColour(source);
        if (ns.equals("relicforge")) {
            Path model = Path.of("src/main/resources/assets/relicforge/models/item/" + path + ".json");
            if (Files.exists(model)) { ModelIcon.draw(c, model, tint, x, y); return; }
        }
        File it = ICONS.resolve("item").resolve(path + ".png").toFile();
        if (it.exists()) {
            BufferedImage im = ImageIO.read(it);
            if (im.getHeight() > im.getWidth()) im = im.getSubimage(0, 0, im.getWidth(), im.getWidth());
            c.g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            c.g.drawImage(im, x * c.S, y * c.S, 16 * c.S, 16 * c.S, null);
            return;
        }
        File bl = ICONS.resolve("block").resolve(path + ".png").toFile();
        if (bl.exists()) { ModelIcon.cube(c, ImageIO.read(bl), x, y); return; }
        c.fill(x + 2, y + 2, x + 14, y + 14, 0xFFFF00FF);
    }

    /** The metal's colour, as the game's WorksColours takes it: the average of its item's opaque pixels. */
    static int metalColour(String id) throws Exception {
        String path = id.substring(id.indexOf(':') + 1);
        File f = ICONS.resolve("item").resolve(path + ".png").toFile();
        if (!f.exists()) return 0xFFC0C0C0;
        BufferedImage im = ImageIO.read(f);
        long r = 0, g = 0, b = 0, n = 0;
        for (int yy = 0; yy < im.getHeight(); yy++) for (int xx = 0; xx < im.getWidth(); xx++) {
            int p = im.getRGB(xx, yy);
            if ((p >>> 24) < 128) continue;
            r += p >> 16 & 255; g += p >> 8 & 255; b += p & 255; n++;
        }
        return n == 0 ? 0xFFC0C0C0 : 0xFF000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
    }

    static BufferedImage tint(BufferedImage im, int rgb) {
        BufferedImage o = new BufferedImage(im.getWidth(), im.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int yy = 0; yy < im.getHeight(); yy++) for (int xx = 0; xx < im.getWidth(); xx++) {
            int p = im.getRGB(xx, yy);
            int r = (p >> 16 & 255) * (rgb >> 16 & 255) / 255, g = (p >> 8 & 255) * (rgb >> 8 & 255) / 255, b = (p & 255) * (rgb & 255) / 255;
            o.setRGB(xx, yy, (p & 0xFF000000) | r << 16 | g << 8 | b);
        }
        return o;
    }

    @SuppressWarnings("unused")
    private static final int[] PALETTE_CHECK = {ForgeKit.TEXT, ForgeFrame.FIELD};
}
