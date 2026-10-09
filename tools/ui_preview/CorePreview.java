import com.jams.relicforge.core.ui.ForgeFrame;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * Renders the Spatial Core screen offline with a sample core, laid out as CoreScreen lays it out: the
 * old purple look ("before", rf132 and earlier) and the walnut-and-brass one. args: before.png after.png icons [scale]
 * where icons holds relic_<colour>.png (render them with tools/preview_models.py).
 */
public class CorePreview {
    static final int SW = 427, SH = 240;
    static GuidePreview.Img c;
    static File icons;
    static final String[] CORE = {"violet", "fire", "frost", null, "venom", "gold", null, "blood", "storm", "void"};
    static final int[] TINT = {0xAA6EFF, 0xFF7832, 0x6ED2FF, 0, 0x78E65A, 0xFFD250, 0, 0xE63C46, 0xF0F078, 0x785AC8};

    public static void main(String[] a) throws Exception {
        int s = a.length > 3 ? Integer.parseInt(a[3]) : 3;
        icons = new File(a[2]);
        c = new GuidePreview.Img(SW, SH, s);
        before();
        ImageIO.write(c.img, "png", new File(a[0]));
        c = new GuidePreview.Img(SW, SH, s);
        after();
        ImageIO.write(c.img, "png", new File(a[1]));
    }

    static void backdrop() {
        c.fill(0, 0, SW, SH, 0xFF20242C);
        c.fill(0, 0, SW, SH, 0x80101010);
    }

    static void item(String name, int x, int y) {
        try {
            File f = name.startsWith("empty_") ? new File("src/main/resources/assets/relicforge/textures/item/" + name + ".png")
                    : new File(icons, "relic_" + name + ".png");
            BufferedImage im = ImageIO.read(f);
            c.g.drawImage(im, x * c.S, y * c.S, 16 * c.S, 16 * c.S, null);
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    static int[] ringPos(int i, int rx, int ry, int r) {
        double an = -Math.PI / 2 + i * (Math.PI * 2 / 10);
        return new int[] {(int) Math.round(rx + Math.cos(an) * r) - 8, (int) Math.round(ry + Math.sin(an) * r) - 8};
    }

    static void ring(int cx, int cy, int r, int argb, int size) {
        int steps = Math.max(24, r * 6);
        for (int i = 0; i < steps; i++) {
            double an = i * Math.PI * 2 / steps;
            int px = cx + (int) Math.round(Math.cos(an) * r), py = cy + (int) Math.round(Math.sin(an) * r);
            c.fill(px, py, px + size, py + size, argb);
        }
    }

    static void disc(int cx, int cy, int r, int argb) {
        for (int dy = -r; dy <= r; dy++) {
            int dx = (int) Math.sqrt(r * r - dy * dy);
            c.fill(cx - dx, cy + dy, cx + dx + 1, cy + dy + 1, argb);
        }
    }

    static int lerp(int a, int b, float t) {
        return ForgeFrame.mix(0xFF000000 | a, 0xFF000000 | b, t) & 0xFFFFFF;
    }

    static void centered(String s, int cx, int y, int argb) {
        c.text("=" + s, cx - c.width("=" + s) / 2, y, argb);
    }

    // --- before: the rf132 screen --------------------------------------------------------------

    static void before() {
        backdrop();
        int W = 230, H = 144 + 58 + 24, x = (SW - W) / 2, y = (SH - H) / 2 + 8;
        int SLOT_BG = 0xFF0E0C14, SLOT_EDGE = 0xFF3A3150;
        c.fill(x, y, x + W, y + H, 0xFF4E4270);
        c.fill(x + 1, y + 1, x + W - 1, y + H - 1, 0xFF1A1724);
        c.fill(x + 124, y + 18, x + 125, y + 136, SLOT_EDGE);
        int cx = x + 64, cy = y + 70;
        ring(cx, cy, 44, 0xFF2A2440, 1);
        ring(cx, cy, 24, 0xFF2A2440, 1);
        for (int r = 14; r > 0; r--) {
            float k = (14 - r) / 14f;
            disc(cx, cy, r, ((int) (40 + 160 * k * 0.8f) << 24) | lerp(0x1A1724, TINT[0], k));
        }
        disc(cx, cy, 3, 0xFFFFFFFF);
        for (int i = 0; i < 10; i++) {
            int[] p = ringPos(i, 64, 70, 44);
            int sx = x + p[0], sy = y + p[1], e = i == 0 ? 0xFFE8C860 : i == 2 ? 0xFF5BC0DE : SLOT_EDGE;
            c.fill(sx - 1, sy - 1, sx + 17, sy + 17, e);
            c.fill(sx, sy, sx + 16, sy + 16, SLOT_BG);
            if (CORE[i] != null) item(CORE[i], sx, sy);
        }
        int ax = x + 167, ay = y + 34;
        c.fill(ax - 3, ay - 3, ax + 19, ay + 19, 0xFFB08A2E);
        c.fill(ax - 2, ay - 2, ax + 18, ay + 18, SLOT_BG);
        item("fire", ax, ay);
        for (int i = 0; i < 8; i++) {
            int sx = x + 140 + (i % 4) * 18, sy = y + 80 + (i / 4) * 18;
            c.fill(sx - 1, sy - 1, sx + 17, sy + 17, 0xFF6B2A2A);
            c.fill(sx, sy, sx + 16, sy + 16, SLOT_BG);
            if (i < 3) item(new String[] {"frost", "venom", "storm"}[i], sx, sy);
        }
        for (int i = 0; i < 4; i++) {
            int sx = x + 10 + i * 18, sy = y + 124;
            c.fill(sx - 1, sy - 1, sx + 17, sy + 17, 0xFF3F7F8F);
            c.fill(sx, sy, sx + 16, sy + 16, SLOT_BG);
            item(i < 2 ? "empty_ring" : i == 2 ? "empty_amulet" : "empty_charm", sx, sy);
        }
        invSlots(x + 35, y + 144, SLOT_EDGE, SLOT_BG, false);
        c.text("=Spatial Core", x + 8, y + 6, 0xFFD8CFEA);
        centered("Altar", x + 175, y + 6, 0xFF8E84A3);
        int bx = x + 140, by = y + 34 + 23;
        c.fill(bx, by, bx + 70, by + 3, SLOT_BG);
        c.fill(bx + 26, by, bx + 52, by + 3, 0x80FF7832);
        c.fill(bx, by, bx + 26, by + 3, 0xFFFF7832);
        centered("Lv 4 · 6/16", x + 175, by + 6, 0xFFD8CFEA);
        vanillaButton(x + 140, y + 120, 70, 16, "Sacrifice");
        vanillaButton(x + W - 70, y - 18, 70, 16, "Character");
    }

    static void vanillaButton(int x, int y, int w, int h, String t) {
        c.fill(x, y, x + w, y + h, 0xFF000000);
        c.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF6F6F6F);
        c.fill(x + 1, y + 1, x + w - 1, y + 2, 0xFFA8A8A8);
        c.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, 0xFF4A4A4A);
        centered(t, x + w / 2, y + (h - 8) / 2, 0xFFFFFFFF);
    }

    static void invSlots(int ix, int iy, int edge, int bg, boolean forge) {
        for (int row = 0; row < 4; row++) {
            for (int col = 0; col < 9; col++) {
                int sx = ix + col * 18, sy = iy + (row < 3 ? row * 18 : 58);
                if (forge) slotFrame(sx, sy, edge);
                else {
                    c.fill(sx - 1, sy - 1, sx + 17, sy + 17, edge);
                    c.fill(sx, sy, sx + 16, sy + 16, bg);
                }
                if (row == 3 && col == 2) item("gold", sx, sy);
                if (row == 1 && col == 5) item("frost", sx, sy);
            }
        }
    }

    // --- after: the walnut and brass screen ----------------------------------------------------

    static void slotFrame(int sx, int sy, int edge) {
        c.fill(sx - 1, sy - 1, sx + 17, sy + 17, edge);
        c.fill(sx, sy, sx + 16, sy + 16, ForgeFrame.FIELD);
        c.fill(sx, sy, sx + 16, sy + 1, 0x60000000);
        c.fill(sx - 1, sy + 17, sx + 17, sy + 18, 0x18FFFFFF);
    }

    static void plate(int x, int y, int w, int h, String t, boolean enabled, boolean over) {
        c.fill(x, y, x + w, y + h, !enabled ? 0xFF241A12 : over ? ForgeFrame.PLATE_HOVER : ForgeFrame.PLATE);
        if (enabled) c.fill(x + 1, y + 1, x + w - 1, y + 2, 0x18FFFFFF);
        ForgeFrame.outline(c::fill, x, y, w, h, !enabled ? 0xFF3A2C1F : over ? ForgeFrame.BRASS : ForgeFrame.BRASS_DARK);
        centered(t, x + w / 2, y + 3, !enabled ? 0xFF5A5048 : over ? ForgeFrame.BRASS_LIGHT : ForgeFrame.INK);
    }

    static void heading(String t, int x, int y, int w) {
        c.text("=" + t, x, y, ForgeFrame.BRASS_LIGHT);
        ForgeFrame.rule(c::fill, x + c.width("=" + t) + 4, x + w, y + 4);
    }

    static void after() {
        backdrop();
        int W = 240, H = 238, x = (SW - W) / 2, y = (SH - H) / 2;
        int DIV = 136, BY = 92 + 38;
        ForgeFrame.window(c::fill, x, y, W, H, 11);
        c.fill(x + DIV, y + 22, x + DIV + 1, y + BY + 14, ForgeFrame.BRASS_DARK);
        c.fill(x + DIV + 1, y + 22, x + DIV + 2, y + BY + 14, 0x14FFFFFF);
        ForgeFrame.rule(c::fill, x + 10, x + W - 10, y + 156 - 7);

        // The core.
        int cx = x + 68, cy = y + 72;
        for (int i = 0; i < 10; i++) {
            double an = -Math.PI / 2 + i * (Math.PI * 2 / 10);
            for (int r = 27; r < 42 - 12; r += 2) {
                int px = cx + (int) Math.round(Math.cos(an) * r), py = cy + (int) Math.round(Math.sin(an) * r);
                c.fill(px, py, px + 1, py + 1, 0x705A4630);
            }
        }
        ring(cx, cy, 42, 0xFF3A2C1F, 2);
        ring(cx, cy, 43, 0x305A4630, 1);
        ring(cx, cy, 24, ForgeFrame.BRASS_DARK, 1);
        ring(cx, cy, 26, 0x305A4630, 1);
        for (int r = 16; r > 0; r--) {
            float k = (16 - r) / 16f;
            disc(cx, cy, r, ((int) (30 + 170 * k * 0.8f) << 24) | lerp(0x241A12, TINT[0], k));
        }
        disc(cx, cy, 3, 0xFFFFF4D8);
        c.fill(cx - 1, cy - 2, cx + 1, cy - 1, 0xFFFFFFFF);
        for (int i = 0; i < 10; i++) {
            int[] p = ringPos(i, 68, 72, 42);
            int sx = x + p[0], sy = y + p[1];
            if (i == 0) ForgeFrame.outline(c::fill, sx - 3, sy - 3, 22, 22, 0x60E8C860);
            slotFrame(sx, sy, i == 0 ? 0xFFE8C860 : i == 2 ? 0xFF5BC0DE : ForgeFrame.BRASS_DARK);
            if (CORE[i] != null) item(CORE[i], sx, sy);
        }
        String[] kinds = {"empty_ring", "empty_ring", "empty_amulet", "empty_charm"};
        for (int i = 0; i < 4; i++) {
            int dx = i == 0 || i == 2 ? -56 : 40, dy = i < 2 ? 34 : -50;
            int sx = x + 68 + dx, sy = y + 72 + dy;
            slotFrame(sx, sy, 0xFF4F807A);
            for (int[] k : new int[][] {{sx - 3, sy - 3, 1, 1}, {sx + 18, sy - 3, -1, 1}, {sx - 3, sy + 18, 1, -1}, {sx + 18, sy + 18, -1, -1}}) {
                c.fill(Math.min(k[0], k[0] + k[2] * 3), k[1], Math.max(k[0], k[0] + k[2] * 3) + 1, k[1] + 1, ForgeFrame.BRASS);
                c.fill(k[0], Math.min(k[1], k[1] + k[3] * 3), k[0] + 1, Math.max(k[1], k[1] + k[3] * 3) + 1, ForgeFrame.BRASS);
            }
            item(kinds[i], sx, sy);
        }

        // The altar, its halo, the offerings.
        int ax = x + 179, ay = y + 36, acx = ax + 8, acy = ay + 8;
        for (int r = 22; r > 13; r--) disc(acx, acy, r, ((int) ((22 - r) * 2.9f) << 24) | TINT[1]);
        c.fill(ax - 4, ay - 4, ax + 20, ay + 20, ForgeFrame.EDGE);
        c.fill(ax - 3, ay - 3, ax + 19, ay + 19, ForgeFrame.BRASS);
        c.fill(ax - 3, ay - 3, ax + 19, ay - 2, ForgeFrame.BRASS_LIGHT);
        c.fill(ax - 2, ay - 2, ax + 18, ay + 18, ForgeFrame.FIELD);
        c.fill(ax - 2, ay - 2, ax + 18, ay - 1, 0x60000000);
        for (int[] k : new int[][] {{ax - 4, ay - 4}, {ax + 18, ay - 4}, {ax - 4, ay + 18}, {ax + 18, ay + 18}}) {
            c.fill(k[0], k[1], k[0] + 2, k[1] + 2, ForgeFrame.BRASS_LIGHT);
            c.fill(k[0] + 1, k[1] + 1, k[0] + 2, k[1] + 2, ForgeFrame.BRASS_DARK);
        }
        c.fill(ax - 4, ay + 21, ax + 20, ay + 22, 0x18FFFFFF);
        item("fire", ax, ay);
        for (int i = 0; i < 8; i++) {
            int sx = x + 152 + (i % 4) * 18, sy = y + 92 + (i / 4) * 18;
            slotFrame(sx, sy, 0xFF7A3A22);
            if (i < 3) item(new String[] {"frost", "venom", "storm"}[i], sx, sy);
        }
        invSlots(x + 40, y + 156, 0xFF2A1F15, 0, true);

        // Labels.
        String title = "=Spatial Core";
        c.text(title, x + W / 2 - c.width(title) / 2, y + 8, ForgeFrame.BRASS_LIGHT);
        int tw = c.width(title) / 2 + 8;
        ForgeFrame.rule(c::fill, x + 10, x + W / 2 - tw, y + 12);
        ForgeFrame.rule(c::fill, x + W / 2 + tw, x + W - 10, y + 12);
        int colX = x + DIV + 8, colW = W - 10 - DIV - 8;
        heading("Altar", colX, y + 22, colW);
        heading("Offerings", colX, y + 81, colW);
        int bx = x + 153, by = y + 36 + 25, color = 0xFF000000 | TINT[1];
        ForgeFrame.bar(c::fill, bx, by, 68, 4, 6 / 16.0, color, ForgeFrame.mix(color, 0xFF000000, 0.45));
        c.fill(bx + 26, by, bx + 51, by + 4, 0x80000000 | TINT[1]);
        centered("Lv 4 · 12/16", acx, by + 8, ForgeFrame.VALUE);
        plate(x + 152, y + BY, 70, 14, "Sacrifice", true, true);
        plate(x + 68 - 35, y + BY, 70, 14, "Character", true, false);
    }
}
