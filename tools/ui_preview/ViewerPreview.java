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

    public static void main(String[] a) throws Exception {
        String json = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Matcher m = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
        while (m.find()) GuidePreview.LANG.put(m.group(1), m.group(2).replace("\\\"", "\""));
        ICONS = Path.of(System.getProperty("vanilla", "build/viewer_preview/icons"));
        File out = new File(a[0]);
        out.mkdirs();
        int frames = Integer.parseInt(a[1]), step = Integer.parseInt(a[2]), scale = a.length > 3 ? Integer.parseInt(a[3]) : 3;

        List<PoolLoader.RawFile> files = new ArrayList<>();
        Path root = Path.of("src/main/resources/data/relicforge/relicforge");
        try (var walk = Files.walk(root.resolve("process"))) {
            for (Path p : walk.filter(f -> f.toString().endsWith(".json")).sorted().toList())
                files.add(new PoolLoader.RawFile("relicforge", root.relativize(p).toString().replace('\\', '/'), Files.readString(p)));
        }
        ProcessBook book = ProcessBook.load(files).book();
        List<ViewerRecipes.WorksRecipe> rows = new ArrayList<>();
        rows.addAll(ViewerRecipes.oreCrush(List.of("minecraft:raw_iron", "minecraft:iron_ore", "minecraft:deepslate_iron_ore"), "minecraft:iron_ingot"));
        for (ViewerRecipes.WorksRecipe r : ViewerRecipes.works(book, "crush"))
            if (r.inputs().get(0).endsWith("blaze_rod") || r.inputs().get(0).endsWith("netherrack")) rows.add(r);

        int maxOut = rows.stream().mapToInt(r -> r.outputs().size()).max().orElse(1), cw = ViewerCard.width(maxOut);
        int gap = 4, head = 26, sw = cw + 16, sh = head + rows.size() * (ViewerCard.H + gap) + 6;
        for (int f = 0; f < frames; f++) {
            int tick = f * step;
            GuidePreview.Img c = new GuidePreview.Img(sw, sh, scale);
            // A recipe viewer's own backdrop (EMI's dark panel), then its tab: the station, its name, its catalysts.
            c.fill(0, 0, sw, sh, 0xFF1C1C22);
            c.fill(1, 1, sw - 1, sh - 1, 0xFF2A2A33);
            item(c, "minecraft:stone_bricks", "", 6, 5);
            c.str(GuidePreview.LANG.getOrDefault("jei.relicforge.works_crush", "?"), 26, 9, 1, 0xFFE0E0E0);
            item(c, "relicforge:artifact_awl", "", sw - 24, 5);
            int y = head;
            for (ViewerRecipes.WorksRecipe r : rows) {
                int x0 = 8, y0 = y;
                List<String> chances = new ArrayList<>();
                for (ViewerRecipes.Out o : r.outputs()) chances.add(o.chanceLabel());
                ViewerCard.Painter p = new ViewerCard.Painter() {
                    public void fill(int x1, int y1, int x2, int y2, int argb) { c.fill(x0 + x1, y0 + y1, x0 + x2, y0 + y2, argb); }
                    public void text(String s, int x, int yy, int argb) { c.str(s, x0 + x, y0 + yy, 1, argb); }
                    public int width(String s) { return GuidePreview.widthOf(s); }
                };
                ViewerCard.works(p, cw, chances, r.rich(), tick);
                // The items, as the viewer draws them in the slots (the input cycles through its list).
                String in = r.inputs().get((tick / 20) % r.inputs().size());
                item(c, in, "", x0 + ViewerCard.IN_X, y0 + ViewerCard.IN_Y);
                if (r.count() > 1) c.str(String.valueOf(r.count()), x0 + ViewerCard.IN_X + 10, y0 + ViewerCard.IN_Y + 9, 1, 0xFFFFFFFF);
                for (int i = 0; i < r.outputs().size(); i++) {
                    ViewerRecipes.Out o = r.outputs().get(i);
                    int ox = x0 + ViewerCard.outX(i), oy = y0 + ViewerCard.OUT_Y;
                    item(c, o.item(), o.source(), ox, oy);
                    if (o.count() > 1) c.str(String.valueOf(o.count()), ox + 10, oy + 9, 1, 0xFFFFFFFF);
                }
                y += ViewerCard.H + gap;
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
