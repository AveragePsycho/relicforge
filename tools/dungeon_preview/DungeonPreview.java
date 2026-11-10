import com.jams.relicforge.core.withheld.dungeon.DungeonKit;
import com.jams.relicforge.core.withheld.dungeon.DungeonPlan;
import com.jams.relicforge.core.withheld.dungeon.DungeonPlanner;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Map;

/**
 * Vault dungeons step 3: a grown wing from above, offline, so layouts can be judged before rooms are built.
 * Rooms are filled by kind (corridors drawn by code are pale), the main path is numbered, locked joins are red with
 * their key's number, secret joins purple, loops blue; sealed sockets are short grey ticks.
 *
 * <p>Usage: java DungeonPreview out.png seed [seed...]   (one picture per seed, side by side)
 */
public class DungeonPreview {
    static final int SCALE = 5, PAD = 12, PANEL = 640;
    static final Map<DungeonKit.Kind, Color> FILL = Map.ofEntries(
            Map.entry(DungeonKit.Kind.ENTRY, new Color(90, 170, 90)), Map.entry(DungeonKit.Kind.CORRIDOR, new Color(205, 200, 190)),
            Map.entry(DungeonKit.Kind.JUNCTION, new Color(150, 145, 135)), Map.entry(DungeonKit.Kind.PUZZLE, new Color(215, 175, 70)),
            Map.entry(DungeonKit.Kind.KEY, new Color(240, 220, 60)), Map.entry(DungeonKit.Kind.LOCK, new Color(200, 80, 60)),
            Map.entry(DungeonKit.Kind.CONSERVATOR, new Color(150, 90, 200)), Map.entry(DungeonKit.Kind.FONT, new Color(90, 200, 220)),
            Map.entry(DungeonKit.Kind.REST, new Color(120, 160, 200)), Map.entry(DungeonKit.Kind.ARENA, new Color(130, 40, 40)),
            Map.entry(DungeonKit.Kind.CABINET, new Color(60, 60, 70)), Map.entry(DungeonKit.Kind.CACHE, new Color(235, 150, 40)));

    /** The stand-in kit, or a suite's room files when KIT names their folder (needs the game's jars on the class path). */
    static DungeonKit kit() throws Exception {
        String dir = System.getenv("KIT");
        if (dir == null || dir.isEmpty()) return DungeonKit.standIn();
        DungeonKit kit = new DungeonKit();
        java.io.File[] files = new java.io.File(dir).listFiles((d, n) -> n.endsWith(".nbt"));
        java.util.Arrays.sort(files);
        for (java.io.File f : files) {
            String name = f.getName().replace(".nbt", "");
            try (java.io.InputStream in = new java.io.FileInputStream(f)) {
                kit.add(com.jams.relicforge.withheld.stacks.KitFiles.room(net.minecraft.nbt.NbtIo.readCompressed(in), name, name));
            }
        }
        return kit;
    }

    public static void main(String[] a) throws Exception {
        int n = a.length - 1;
        int cols = Math.min(n, 2), rows = (n + 1) / 2;
        BufferedImage img = new BufferedImage(cols * (PANEL + PAD), rows * (PANEL + 24), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(28, 27, 34));
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        for (int i = 0; i < n; i++) {
            long seed = Long.parseLong(a[i + 1]);
            DungeonPlan p = DungeonPlanner.grow(kit(), seed, DungeonPlanner.Shape.WING);
            int ox = (i % 2) * (PANEL + PAD), oy = (i / 2) * (PANEL + 24);
            g.setColor(Color.WHITE);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
            if (p == null) {
                g.drawString("seed " + seed + ": none", ox + 8, oy + 16);
                continue;
            }
            g.drawString("seed " + seed + ": " + p.roomCount() + " rooms, main " + p.main().size() + ", locks " + p.keys().size(), ox + 8, oy + 16);
            draw(g, p, ox, oy + 24);
        }
        ImageIO.write(img, "png", new File(a[0]));
    }

    static void draw(Graphics2D g, DungeonPlan p, int ox, int oy) {
        int[] b = p.bounds();
        int cx = (b[0] + b[3]) / 2, cz = (b[2] + b[5]) / 2;
        int half = PANEL / 2;
        java.util.function.IntUnaryOperator px = x -> ox + half + (x - cx) * SCALE;
        java.util.function.IntUnaryOperator pz = z -> oy + half + (z - cz) * SCALE;
        for (DungeonPlan.Placed r : p.rooms()) {
            g.setColor(FILL.get(r.kind()));
            int x0 = px.applyAsInt(r.x()), z0 = pz.applyAsInt(r.z());
            int w = r.sx() * SCALE, d = r.sz() * SCALE;
            g.fillRect(x0, z0, Math.max(1, w), Math.max(1, d));
            g.setColor(new Color(20, 20, 24));
            g.drawRect(x0, z0, Math.max(1, w), Math.max(1, d));
        }
        g.setStroke(new BasicStroke(2f));
        for (DungeonPlan.Link l : p.links()) {
            int[] c = p.room(l.a()).cell(l.socketA());
            g.setColor(l.lock() != null ? Color.RED : l.secret() ? new Color(200, 120, 255) : new Color(250, 250, 250));
            g.fillOval(px.applyAsInt(c[0]) - 3, pz.applyAsInt(c[2]) - 3, 7, 7);
            if (l.lock() != null) g.drawString(l.lock().replace("key_", "L"), px.applyAsInt(c[0]) + 4, pz.applyAsInt(c[2]) - 4);
        }
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
        for (int i = 0; i < p.main().size(); i++) {
            DungeonPlan.Placed r = p.room(p.main().get(i));
            g.setColor(Color.BLACK);
            g.drawString(String.valueOf(i), px.applyAsInt(r.x() + r.sx() / 2) - 3, pz.applyAsInt(r.z() + r.sz() / 2) + 4);
        }
        for (Map.Entry<String, Integer> k : p.keys().entrySet()) {
            DungeonPlan.Placed r = p.room(k.getValue());
            g.setColor(Color.BLACK);
            g.drawString(k.getKey().replace("key_", "K"), px.applyAsInt(r.x() + r.sx() / 2) - 4, pz.applyAsInt(r.z() + r.sz() / 2) + 4);
        }
    }
}
