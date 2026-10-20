import com.jams.relicforge.core.archivist.inside.InsidePlan.Fill;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Link;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Spot;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Thing;
import com.jams.relicforge.core.archivist.inside.layout.Ground;
import com.jams.relicforge.core.archivist.inside.layout.StacksLayout;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Inside ring two's seeded shelf maze, ray cast with {@link StacksView}'s renderer: the layout's floors stood up as
 * blocks (vellum floors, bookcases on the maze walls, gallery decks and rails, lit reading lamps, ladders), from the
 * Stacks' own looks. A cutaway from above with the galleries lifted off, and a view down an aisle of the nave maze.
 */
public class Region5View {
    static final int F = RingPlan.FLOOR, TOP = RingPlan.FLOOR + RingPlan.WALL;

    static void render(String file, long seed, int d) throws Exception {
        DistrictLayout L = StacksLayout.build(seed, d);
        // the aisle view: from a corridor in the nave maze looking along it toward an organ on the nave floor
        Spot target = null;
        for (Spot s : L.spots) if (s.floor() == 0 && (s.thing() == Thing.BATTERY || s.thing() == Thing.WELL || s.thing() == Thing.SPAWNER)) { target = s; break; }
        if (target == null) target = L.spot(Thing.INDEX, 0);
        float[] aisle = aisle(L, target);
        // the cutaway's stretch: round the target
        int cx = (int) aisle[0] + 30;
        BufferedImage sheet = new BufferedImage(StacksView.W, StacksView.H * 2, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        String[] names = {
                "the nave floor's shelf maze from above, galleries lifted off (seed " + seed + ", district " + d + "): aisles 3 wide between bookcases 12 high",
                "down the longest aisle of the nave maze: bookcases either side, lamps set in them, the first gallery's plate deck overhead",
        };
        for (int v = 0; v < 2; v++) {
            build(L, v == 0 ? 0 : 3, cx - 70, 140);
            float[] cam = v == 0
                    ? new float[] {cx - 40, F + 46, -40, 38, -44, 70}
                    : aisle;
            g.drawImage(StacksView.render(cam), 0, v * StacksView.H, null);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
            g.setColor(new Color(0, 0, 0, 160));
            g.fillRect(0, v * StacksView.H, StacksView.W, 24);
            g.setColor(new Color(0xEBE1CD));
            g.drawString(names[v], 8, v * StacksView.H + 17);
        }
        g.dispose();
        ImageIO.write(sheet, "png", new File(file));
    }

    /** A camera at one end of the longest straight aisle of the nave maze under the first gallery, looking down it. */
    static float[] aisle(DistrictLayout L, Spot t) {
        int bestLen = -1;
        float[] best = null;
        for (int s = 0; s < 2; s++) {
            for (int J = 1; J < StacksLayout.NJ; J++) {
                int z = StacksLayout.zOf(s, StacksLayout.cellU(J));
                int run = 0;
                for (int l = 4; l < L.len - 4; l++) {
                    boolean open = L.walk(0, l, z - 1, true) && L.walk(0, l, z, true) && L.walk(0, l, z + 1, true);
                    run = open ? run + 1 : 0;
                    // prefer aisles nearer the target
                    int score = run * 4 - Math.abs(l - t.l()) / 8;
                    if (run > 0 && score > bestLen) {
                        bestLen = score;
                        best = new float[] {l - run + 1.3f, F + 2.62f, z + 0.5f, 0, 9, 78};
                    }
                }
            }
        }
        return best;
    }

    /** The layout's floors as blocks into StacksView's grid; floors over {@code upTo} left off (the cutaway). */
    static void build(DistrictLayout L, int upTo, int l0, int len) {
        StacksView.x0 = l0;
        StacksView.nx = len;
        StacksView.y0 = F - 1;
        StacksView.ny = RingPlan.WALL + 4;
        StacksView.z0 = -L.half - 3;
        StacksView.nz = L.half * 2 + 6;
        StacksView.fill = new Fill[StacksView.nx * StacksView.ny * StacksView.nz];
        StacksView.tag = new byte[StacksView.fill.length];
        StacksView.lights.clear();
        for (int x = l0; x < l0 + len; x++) {
            int l = Math.floorMod(x, L.len);
            for (int z = -L.half - 3; z < L.half + 3; z++) {
                if (Math.abs(z + 0.5) > L.half) {
                    // the shelving walls, lamps in them at each floor
                    for (int y = F; y <= TOP; y++) {
                        boolean lamp = Math.floorMod(l, 16) == 8 && Math.abs(z + 0.5) < L.half + 1.5 && (y == F + 4 || y == F + 17 || y == F + 31);
                        put(x, y, z, lamp ? Fill.LAMP : Math.abs(z + 0.5) < L.half + 1.5 ? (Math.floorMod(y - F, 4) == 0 ? Fill.SHELF : Fill.BOOKS) : Fill.TISSUE_DEEP,
                                (int) (RingPlan.hash(x, y * 7 + z, 5) * 4));
                    }
                    continue;
                }
                put(x, F - 1, z, Fill.TISSUE_DEEP, 0);
                for (int f = 0; f <= Math.min(upTo, 3); f++) column(L, f, x, l, z);
            }
        }
        for (Spot s : L.spots) if (s.floor() <= upTo) organ(L, s, l0, len);
        for (Link k : L.links) {
            if (k.floorB() > upTo || k.floorA() > upTo) continue;
            int y0 = F + StacksLayout.HEIGHT[k.floorA()], y1 = F + StacksLayout.HEIGHT[k.floorB()];
            // a rolling ladder (or the stair's rail, or the lift's frame) up the cell's edge
            for (int y = y0 + 1; y <= y1; y++) {
                put(k.la() - 1, y, k.za(), k.way() == DistrictLayout.Way.LIFT ? Fill.PLATE_RIB : Fill.RAIL, 1);
                if (k.way() == DistrictLayout.Way.LIFT && (y - y0) % 13 == 3) put(k.la(), y, k.za(), Fill.LAMP, 0);
            }
        }
    }

    static int top(int f) {
        return f == 0 ? 12 : f == 3 ? 7 : 8;
    }

    static void column(DistrictLayout L, int f, int x, int l, int z) {
        Ground g = L.ground(f, l, z);
        int y = F + StacksLayout.HEIGHT[f];
        switch (g) {
            case VOID, HOLE -> { }
            case WALL -> { for (int k = y; k <= y + top(f); k++) put(x, k, z, Fill.PLATE, 0); }
            case SHELF -> {
                put(x, y, z, f == 0 ? Fill.VELLUM : Fill.PLATE, 0);
                for (int k = 1; k <= top(f); k++) {
                    boolean board = k == top(f) || k % 4 == 0;
                    float h = RingPlan.hash(x, z * 31 + k / 4, 43);
                    boolean lamp = k == 6 && f == 0 && RingPlan.hash(x, z, 47) > 0.985f;
                    put(x, y + k, z, lamp ? Fill.LAMP : board ? Fill.SHELF : h > 0.95f ? Fill.SPECIMEN : Fill.BOOKS, board ? 0 : (int) (RingPlan.hash(x, z + k, 44) * 4));
                }
            }
            case RAIL -> {
                put(x, y, z, Fill.PLATE, 0);
                put(x, y + 1, z, Fill.RAIL, 1);
            }
            case STACKFALL -> {
                put(x, y, z, Fill.VELLUM, 0);
                for (int k = 1; k <= 2; k++) put(x, y + k, z, Fill.BOOKS, (int) (RingPlan.hash(x, z + k, 46) * 4));
            }
            case LOCK -> {
                put(x, y, z, Fill.VELLUM, 0);
                put(x, y + 4, z, Fill.INDEX, 1);
                put(x, y + 5, z, Fill.SHELF, 0);
            }
            case PULL -> put(x, y, z, Fill.SHELF, 0);
            default -> {
                boolean ink = Math.floorMod(z, 3) == 0 && RingPlan.hash(l / 5, z, 41 + f) > 0.55f;
                put(x, y, z, f > 0 ? Fill.PLATE : ink ? Fill.INK : Fill.VELLUM, 0);
            }
        }
    }

    static void organ(DistrictLayout L, Spot s, int l0, int len) {
        int base = F + StacksLayout.HEIGHT[s.floor()];
        for (int x = l0; x < l0 + len; x++) {
            int l = Math.floorMod(x, L.len);
            for (int z = s.z() - s.radius(); z <= s.z() + s.radius(); z++) {
                double q = Math.hypot(l - s.l(), z - s.z());
                if (q > s.radius() + 0.4) continue;
                switch (s.thing()) {
                    case BATTERY -> {
                        put(x, base + 1, z, Fill.PLATE_DARK, 0);
                        if (q < 1.6) for (int y = base + 2; y <= base + 6; y++) put(x, y, z, q < 0.8 ? Fill.BATTERY_CORE : Fill.BATTERY_SHELL, 3);
                    }
                    case SPAWNER -> {
                        int top = q < 0.8 ? base + 4 : base + (q < 2 ? 2 : 1);
                        for (int y = base + 1; y <= top; y++) put(x, y, z, q < 0.8 ? Fill.MARROW_CORE : y == top ? Fill.DESK : Fill.MARROW, 0);
                    }
                    case WELL -> put(x, base + 1, z, q >= s.radius() - 0.5 ? Fill.WELL_RIM : Fill.FONT, 0);
                    case INDEX -> { if (q < 0.5) for (int y = base + 1; y <= base + 2; y++) put(x, y, z, Fill.INDEX, 1); }
                    case PAD -> put(x, base, z, q > s.radius() - 1 ? Fill.PAD_RING : Fill.PAD, 0);
                    case EYE -> put(x, base, z, q > s.radius() - 1 ? Fill.SOCKET_RIM : Math.abs(z) < 1 ? Fill.SOCKET_SEAM : Fill.SOCKET_LID, 0);
                    default -> { }
                }
            }
        }
    }

    static void put(int x, int y, int z, Fill f, int t) {
        int i = StacksView.idx(x - StacksView.x0, y - StacksView.y0, z - StacksView.z0);
        if (i < 0) return;
        StacksView.fill[i] = f;
        StacksView.tag[i] = (byte) t;
        float[] c = StacksView.glow(f, t);
        if (c != null && c[3] > 0) StacksView.lights.add(new float[] {x + 0.5f, y + 0.5f, z + 0.5f, c[0], c[1], c[2], c[3]});
    }
}
