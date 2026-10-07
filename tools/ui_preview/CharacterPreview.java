import com.jams.relicforge.core.ui.ForgeFrame;
import java.io.File;
import javax.imageio.ImageIO;

/** Renders the character sheet offline with sample numbers, laid out as CharacterScreen lays it out. args: out.png [scale] */
public class CharacterPreview {
    public static void main(String[] a) throws Exception {
        int SW = 427, SH = 240, W = 360, H = 216, LEFT = 10, LEFT_W = 146, RIGHT = 170, RIGHT_W = W - RIGHT - 12, ROW = 19, STAT_ROW = 11, PLUS = 14;
        GuidePreview.Img c = new GuidePreview.Img(SW, SH, a.length > 1 ? Integer.parseInt(a[1]) : 2);
        c.fill(0, 0, SW, SH, 0xFF20242C);
        c.fill(0, 0, SW, SH, 0x80101010);
        int x = (SW - W) / 2, y = (SH - H) / 2;
        ForgeFrame.window(c::fill, x, y, W, H, 7);
        String title = "=Character";
        c.text(title, x + W / 2 - c.width(title) / 2, y + 9, ForgeFrame.BRASS_LIGHT);
        int tw = c.width(title) / 2 + 8;
        ForgeFrame.rule(c::fill, x + 10, x + W / 2 - tw, y + 13);
        ForgeFrame.rule(c::fill, x + W / 2 + tw, x + W - 10, y + 13);
        c.fill(x + RIGHT - 8, y + 26, x + RIGHT - 7, y + H - 10, ForgeFrame.BRASS_DARK);
        int lx = x + LEFT;
        c.text("=Assimilation: level 12", lx, y + 26, 0xFFC9A0FF);
        ForgeFrame.bar(c::fill, lx + 1, y + 38, LEFT_W - 2, 5, 0.62, 0xFFC9A0FF, 0xFF7A4CC8);
        c.text("=310 / 500", lx + LEFT_W - c.width("=310 / 500"), y + 47, ForgeFrame.MUTED);
        c.text("=Points to spend: 3", lx, y + 47, ForgeFrame.VALUE);
        c.text("=Attributes", lx, y + 60, ForgeFrame.BRASS_LIGHT);
        ForgeFrame.rule(c::fill, lx + c.width("=Attributes") + 4, lx + LEFT_W, y + 64);
        String[] at = {"Might", "Finesse", "Vigour", "Arcana", "Resolve", "Spirit"};
        int[][] val = {{6, 0}, {3, 2}, {8, 0}, {4, 5}, {2, 0}, {5, 1}};
        for (int i = 0; i < 6; i++) {
            int row = y + 72 + i * ROW;
            boolean over = i == 3;
            c.fill(lx, row, lx + LEFT_W, row + ROW - 1, over ? ForgeFrame.PLATE_HOVER : ForgeFrame.PLATE);
            c.fill(lx, row, lx + LEFT_W, row + 1, 0x18FFFFFF);
            c.fill(lx, row + ROW - 2, lx + LEFT_W, row + ROW - 1, 0x40000000);
            c.text("=" + at[i], lx + 5, row + 5, ForgeFrame.INK);
            int px = lx + LEFT_W - PLUS - 2, py = row + 2, vx = px - 4;
            if (val[i][1] > 0) { String e = "=+" + val[i][1]; vx -= c.width(e); c.text(e, vx, row + 5, ForgeFrame.GOOD); vx -= 3; }
            String v = "=" + val[i][0];
            c.text(v, vx - c.width(v), row + 5, ForgeFrame.VALUE);
            c.fill(px, py, px + PLUS, py + PLUS, ForgeFrame.EDGE);
            c.fill(px + 1, py + 1, px + PLUS - 1, py + PLUS - 1, 0xFF3A2C1F);
            int m = PLUS / 2;
            c.fill(px + 3, py + m - 1, px + PLUS - 3, py + m + 1, ForgeFrame.BRASS_LIGHT);
            c.fill(px + m - 1, py + 3, px + m + 1, py + PLUS - 3, ForgeFrame.BRASS_LIGHT);
            c.fill(px + 1, py + 1, px + PLUS - 1, py + 2, 0x30FFFFFF);
        }
        int sx = x + RIGHT, sw = RIGHT_W - 6, sy = y + 40, rows = (H - 40 - 22) / STAT_ROW;
        c.text("=Stats", sx, y + 26, ForgeFrame.BRASS_LIGHT);
        ForgeFrame.rule(c::fill, sx + c.width("=Stats") + 4, sx + RIGHT_W, y + 30);
        String[][] st = {{"Max health", "+12"}, {"Melee damage", "+18%"}, {"Attack speed", "+6%"}, {"Mana", "+40"}, {"Mana regeneration", "+1.5"},
                {"Stamina", "+25"}, {"Spell power", "+22%"}, {"Cooldown reduction", "+8%"}, {"Critical strike chance", "+4%"},
                {"Movement speed", "+3%"}, {"Armour", "+2"}, {"Knockback resistance", "+10%"}, {"Relic resonance", "+5%"}, {"Toxicity tolerance", "+15%"},
                {"Mining speed", "+5%"}, {"Luck", "+1"}};
        for (int i = 0; i < rows && i < st.length; i++) {
            int ly = sy + i * STAT_ROW;
            boolean over = i == 4;
            if (over) c.fill(sx - 2, ly - 1, sx + sw + 2, ly + STAT_ROW - 1, ForgeFrame.PLATE_HOVER);
            else if (i % 2 == 0) c.fill(sx - 2, ly - 1, sx + sw + 2, ly + STAT_ROW - 1, 0x10FFFFFF);
            String v = "=" + st[i][1];
            c.text("=" + st[i][0], sx, ly + 1, over ? ForgeFrame.INK : 0xFFD0C6B0);
            c.text(v, sx + sw - c.width(v), ly + 1, ForgeFrame.GOOD);
        }
        c.text("=Hover a stat to see where it comes from", sx, y + H - 19, 0xFF6A6050);
        int bx = x + W - 9, view = rows * STAT_ROW, h = Math.max(10, view * rows / st.length);
        c.fill(bx, sy - 1, bx + 2, sy - 1 + view, 0x40000000);
        c.fill(bx, sy - 1, bx + 2, sy - 1 + h, ForgeFrame.BRASS);
        int[] b = {lx, y + H - 22, 80, 14};
        c.fill(b[0], b[1], b[0] + b[2], b[1] + b[3], ForgeFrame.PLATE);
        ForgeFrame.outline(c::fill, b[0], b[1], b[2], b[3], ForgeFrame.BRASS_DARK);
        c.text("=Spatial Core", b[0] + b[2] / 2 - c.width("=Spatial Core") / 2, b[1] + 3, ForgeFrame.INK);
        ImageIO.write(c.img, "png", new File(a[0]));
    }
}
