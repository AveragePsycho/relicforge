import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.leaf.margin.*;

import java.io.File;
import java.nio.file.Files;
import java.util.regex.*;
import javax.imageio.ImageIO;

/**
 * New Leaf: the Margin's screen drawn offline (render.sh) with a made-up three-page reader: their first page written
 * in Bloodcaster ink, the second in Tidebound, the third in Iron Hands, the newest strokes still in pencil.
 */
public class MarginPreview {
    static final int W = 560, H = 315;

    public static void main(String[] a) throws Exception {
        String json = Files.readString(java.nio.file.Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Matcher m = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
        while (m.find()) GuidePreview.LANG.put(m.group(1), m.group(2).replace("\\\"", "\""));
        String out = a[0];
        new File(out).mkdirs();
        MarginWeb web = MarginWeb.standard();
        MarginBook b = new MarginBook();
        Margins.open(b, 0, 1);
        write(web, b, "g.anvil_hands", 1, true);
        write(web, b, "g.quench", 1, true);
        Margins.open(b, 3, 2);
        write(web, b, "r.plain_strokes", 2, true);
        write(web, b, "h.might.0", 2, true);
        Margins.choose(web, b, "h.might.0", 0);
        Margins.open(b, 1, 3);
        write(web, b, "g.kindling", 3, true);
        write(web, b, "g.keen_edge", 3, true);
        write(web, b, "g.static", 3, false);
        int[] inks = {Path.BLOODCASTER.ink, Path.TIDEBOUND.ink, Path.IRON_HANDS.ink};
        System.out.println("written " + b.plan().size() + " pencil " + b.pencil().size());
        MarginView.Data d = new MarginView.Data(b, 34, 3, inks, false, true, 0);

        shot(new MarginView(d), out, "overview", null, 0.17, null, null);
        shot(new MarginView(d), out, "might", "s.might.c1.e", 0.65, "g.anvil_hands", null);
        shot(new MarginView(d), out, "hand", "h.might.0", 1.2, "h.might.0", null);
        shot(new MarginView(d), out, "rubric", "r.plain_strokes", 0.9, "r.plain_strokes", null);
        shot(new MarginView(d), out, "seal", "x.spellblade_pommel", 1.0, "x.spellblade_pommel", null);
        shot(new MarginView(d), out, "search", null, 0.3, "g.kindling", "fire");

        // The Illumination (step 5): a Bloodcaster two trials in, a third worn half away, three places gilded.
        var asc = new com.jams.relicforge.core.leaf.ascend.AscendBook();
        asc.restore(java.util.List.of("thin_blood", "open_wound", "clotted_spear"), java.util.Map.of("blood_casts", 120),
                new java.util.LinkedHashSet<>(java.util.List.of("blood_low_cast", "blood_dry_boss")), java.util.Set.of());
        MarginView il = new MarginView(new MarginView.Data(b, 34, 3, inks, false, true, 0, asc, "bloodcaster"));
        il.ascending(true);
        il.focusAscend("arterial");
        shot(il, out, "illumination", null, 0.5, null, null);

        // Step 6: a Large Quire stitched in Might's Binding, two of its Glosses written; a named stone in Might's Well.
        MarginBook qb = new MarginBook();
        Margins.open(qb, 0, 5);
        write(web, qb, "b.might", 5, true);
        com.jams.relicforge.core.leaf.margin.Quire q = new com.jams.relicforge.core.leaf.margin.Quire(
                com.jams.relicforge.core.relic.Rarity.FABLED, 3, "storm", java.util.List.of("thunderhead", "static_skin", "eye_of_the_storm"));
        Margins.stitch(web, qb, "b.might", q);
        Margins.socket(web, qb, "w.might", new com.jams.relicforge.core.leaf.margin.Inkstone(com.jams.relicforge.core.relic.Rarity.RARE,
                "margin_note", "", java.util.Map.of()));
        write(web, qb, "q.might.n0", 5, true);
        write(web, qb, "q.might.n1", 5, false);
        com.jams.relicforge.core.leaf.margin.Quire carried = new com.jams.relicforge.core.leaf.margin.Quire(
                com.jams.relicforge.core.relic.Rarity.RARE, 2, "night", java.util.List.of("moonlit", "lone_wolf"));
        MarginView.Data qd = new MarginView.Data(qb, 12, 5, inks, true, true, 2, null, null,
                java.util.List.of(MarginView.Data.stoneEntry(5, carried.encode())));
        shot(new MarginView(qd), out, "quire", "q.might.1", 0.75, "b.might", null);
        shot(new MarginView(qd), out, "quire_gloss", "q.might.1", 0.75, "q.might.n0", null);
        shot(new MarginView(qd), out, "well", "w.might", 0.75, "w.might", null);
    }

    static void write(MarginWeb web, MarginBook b, String key, int pages, boolean board) {
        for (String k : Margins.road(web, b, key)) {
            Margins.Result r = Margins.write(web, b, k, pages, board);
            if (r != Margins.Result.OK) throw new IllegalStateException(k + " " + r);
        }
    }

    static void shot(MarginView v, String out, String name, String at, double zoom, String focus, String search) throws Exception {
        int S = 2;
        GuidePreview.Img c = new GuidePreview.Img(W, H, S);
        v.lookAt(at, zoom);
        if (focus != null) v.focus(focus);
        if (search != null) v.searchFor(search);
        v.draw(c, 0, 0, W, H, -100, -100, 0);
        ImageIO.write(c.img, "png", new File(out, name + ".png"));
    }
}
