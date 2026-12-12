import com.jams.relicforge.core.assembly.Gesture;
import com.jams.relicforge.core.workshop.view.AssemblyView;
import java.io.File;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.*;
import javax.imageio.ImageIO;

/**
 * Assemblies step 3: the Assembly Bench screen offline, in three states (browsing with a ghost on the numbers,
 * winding a grip, peening a pommel). args: outDir [scale] [w h]. Each state is two layers, {state}_under.png (backdrop
 * and vise) and {state}_over.png (everything drawn over the piece), so a render of the piece can be put between them
 * where the game draws the real held model; piece.txt gives that box (x y w h scale).
 */
public class AssemblyBenchPreview {
    public static void main(String[] a) throws Exception {
        String json = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Matcher m = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
        while (m.find()) GuidePreview.LANG.put(m.group(1), m.group(2).replace("\\\"", "\""));
        File out = new File(a[0]);
        out.mkdirs();
        int scale = a.length > 1 ? Integer.parseInt(a[1]) : 4;
        int sw = a.length > 3 ? Integer.parseInt(a[2]) : 480, sh = a.length > 3 ? Integer.parseInt(a[3]) : 270;
        List<AssemblyView.Line> record = List.of(new AssemblyView.Line("screen.relicforge.bench.rec.cast", 0.86),
                new AssemblyView.Line("screen.relicforge.bench.rec.shape", 0.72), new AssemblyView.Line("screen.relicforge.bench.rec.quench", 0.8),
                new AssemblyView.Line("screen.relicforge.bench.rec.soul", 0.64), new AssemblyView.Line("screen.relicforge.bench.rec.integrity", 0.9));
        String[][] states = {{"browse", "", "grip"}, {"wind", "WIND", "grip"}, {"peen", "PEEN", "pommel"}};
        for (String[] st : states) {
            boolean grip = st[2].equals("grip"), browse = st[0].equals("browse");
            List<AssemblyView.Slot> slots = List.of(
                    new AssemblyView.Slot("fitting.relicforge.slot.guard", "Swept Copper Guard", "snug", 0, false, false, false),
                    new AssemblyView.Slot("fitting.relicforge.slot.grip", "Walnut Grip", "fair", 0, grip, browse, false),
                    new AssemblyView.Slot("fitting.relicforge.slot.gem", "Ice-cut Topaz", "", 0, false, false, false),
                    new AssemblyView.Slot("fitting.relicforge.slot.wrap", "Leather Wrap", "snug", 0, false, false, false),
                    new AssemblyView.Slot("fitting.relicforge.slot.inlay", "Gold Inlay", "", 0, false, false, false),
                    new AssemblyView.Slot("fitting.relicforge.slot.pommel", grip ? "Wheel Pommel" : null, "loose", 0, !grip, false, false));
            List<AssemblyView.Cand> cands = grip
                    ? List.of(new AssemblyView.Cand("Walnut Grip", "Dark Oak", true, false), new AssemblyView.Cand("Bone Grip", "Bone", true, browse),
                    new AssemblyView.Cand("Red Wool Grip", "Red Wool", true, false), new AssemblyView.Cand("Oak Grip", "Oak", false, false))
                    : List.of(new AssemblyView.Cand("Wheel Pommel", "Iron", true, false), new AssemblyView.Cand("Block Pommel", "Iron", true, false),
                    new AssemblyView.Cand("Lobed Pommel", "Brass", true, false));
            List<AssemblyView.Bar> bars = List.of(
                    new AssemblyView.Bar("damage", 11, browse ? 11 : Double.NaN, 15), new AssemblyView.Bar("speed", 0.9, browse ? 1.05 : Double.NaN, 1.6),
                    new AssemblyView.Bar("crit_chance", 0.06, browse ? 0.06 : Double.NaN, 0.12), new AssemblyView.Bar("crit_damage", 0.3, browse ? 0.25 : Double.NaN, 0.5),
                    new AssemblyView.Bar("resistance", 0.02, browse ? 0.02 : Double.NaN, 0.05), new AssemblyView.Bar("durability", 1210, browse ? 1210 : Double.NaN, 1600));
            AssemblyView.Seating seat = null;
            if (!st[1].isEmpty()) {
                Gesture g = Gesture.valueOf(st[1]);
                seat = g == Gesture.WIND ? new AssemblyView.Seating(g, 7, 22, 8.2, true, 0, 0, false)
                        : new AssemblyView.Seating(g, 7, 26, 0, false, 0, 2, false);
            }
            List<double[]> hot = new ArrayList<>();
            for (int i = 0; i < slots.size(); i++) hot.add(AssemblyView.spread(sw, sh, i, slots.size()));
            int idx = grip ? 1 : 5;
            AssemblyView.State state = new AssemblyView.State("Iron Greatsword", record, slots.get(idx).label(), cands,
                    "Pack and 2 Parts Racks", slots, bars, !browse, browse ? 0.32 : 0.41, browse ? Double.NaN : 0.82, seat);
            GuidePreview.Img under = new GuidePreview.Img(sw, sh, scale);
            AssemblyView.backdrop(under, sw, sh);
            AssemblyView.stand(under, sw, sh);
            ImageIO.write(under.img, "png", new File(out, st[0] + "_under.png"));
            GuidePreview.Img over = new GuidePreview.Img(sw, sh, scale);
            AssemblyView.draw(over, sw, sh, state, hot, seat == null ? null : hot.get(idx), 0);
            ImageIO.write(over.img, "png", new File(out, st[0] + "_over.png"));
        }
        // a Lockwork gun: nine component slots, exact numbers, a barrel under the cursor that tightens spread
        String[][] gs = {{"chamber", "Iron Chamber"}, {"barrel", "Long Steel Barrel"}, {"lock", "Bolt Lock"}, {"feed", "Box Magazine"},
                {"muzzle", null}, {"under", null}, {"stock", "Walnut Stock"}, {"grip", "Pistol Grip"}, {"sight", "Mini Reflex"}};
        List<AssemblyView.Slot> gslots = new ArrayList<>();
        for (int i = 0; i < gs.length; i++)
            gslots.add(new AssemblyView.Slot("assembly.relicforge.kind." + gs[i][0], gs[i][1], gs[i][1] == null ? "" : "snug", 0, i == 1, false, false));
        List<AssemblyView.Bar> gbars = List.of(new AssemblyView.Bar("damage", 7.5, 8, 20), new AssemblyView.Bar("rate", 1.5, 1.5, 20),
                new AssemblyView.Bar("range", 64, 80, 96), new AssemblyView.Bar("spread", 1.2, 0.8, 6), new AssemblyView.Bar("recoil", 1.1, 1.3, 3),
                new AssemblyView.Bar("capacity", 5, 5, 100), new AssemblyView.Bar("zoom", 1, 1, 8));
        List<AssemblyView.Cand> gc = List.of(new AssemblyView.Cand("Long Steel Barrel", "Steel", true, false),
                new AssemblyView.Cand("Heavy Iron Barrel", "Iron", true, true), new AssemblyView.Cand("Short Copper Barrel", "Copper", true, false));
        List<double[]> ghot = new ArrayList<>();
        for (int i = 0; i < gslots.size(); i++) ghot.add(AssemblyView.spread(sw, sh, i, gslots.size()));
        AssemblyView.State gstate = new AssemblyView.State("Standard Bolt Rifle", record, gslots.get(1).label(), gc,
                "Pack", gslots, gbars, true, 0.4, Double.NaN, null);
        GuidePreview.Img gu = new GuidePreview.Img(sw, sh, scale);
        AssemblyView.backdrop(gu, sw, sh);
        AssemblyView.stand(gu, sw, sh);
        ImageIO.write(gu.img, "png", new File(out, "gun_under.png"));
        GuidePreview.Img go = new GuidePreview.Img(sw, sh, scale);
        AssemblyView.draw(go, sw, sh, gstate, ghot, null, 0);
        ImageIO.write(go.img, "png", new File(out, "gun_over.png"));
        int[] p = AssemblyView.pieceArea(sw, sh);
        Files.writeString(Path.of(out.getPath(), "piece.txt"), p[0] + " " + p[1] + " " + p[2] + " " + p[3] + " " + scale);
    }
}
