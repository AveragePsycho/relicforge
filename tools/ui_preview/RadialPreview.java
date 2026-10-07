import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Icon;
import com.jams.relicforge.core.ui.ForgeFrame;
import com.jams.relicforge.core.ui.RadialArt;
import java.io.File;
import java.nio.file.*;
import java.util.regex.*;
import javax.imageio.ImageIO;

/**
 * Renders the radial menu offline (same RadialArt the screen uses; items, numbers and text placed as
 * RadialMenuScreen places them). args: width height hoveredSlot out.png [scale]
 */
public class RadialPreview {
    static final String[] RANK = {"rare", "common", "fabled", "", "uncommon", "rare", "mythic", "", "common", "uncommon"};
    static final int[] RGB = {0x55FFFF, 0xFFFFFF, 0xFF55FF, 0, 0x55FF55, 0x55FFFF, 0xFFAA00, 0, 0xFFFFFF, 0x55FF55};
    static final String[] NAME = {"Glacial Lance", "Ember Mote", "Hollow Choir", "", "Thornwake", "Tidecaller", "Static Domain", "", "Kindling", "Briar Ward"};
    static final String[] LINE = {"Instant · 12 Mana · 3s cooldown", "Instant · 4 Stamina · 1s cooldown", "Toggle · 2 Mana/s", "",
            "Reacts when struck · on", "Channel (hold) · 6 Mana/s", "Instant · 80 Mana · 60s cooldown", "", "Passive: Ember Skin · on", "Off"};

    public static void main(String[] a) throws Exception {
        String json = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Matcher m = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
        while (m.find()) GuidePreview.LANG.put(m.group(1), m.group(2).replace("\\\"", "\""));
        int W = Integer.parseInt(a[0]), H = Integer.parseInt(a[1]), hovered = Integer.parseInt(a[2]);
        float push = a.length > 5 ? Float.parseFloat(a[5]) : 1f;
        GuidePreview.Img c = new GuidePreview.Img(W, H, a.length > 4 ? Integer.parseInt(a[4]) : 2);
        // A stand-in world: sky, grass, the hotbar.
        c.fill(0, 0, W, H * 11 / 20, 0xFF7FA6D8);
        c.fill(0, H * 11 / 20, W, H, 0xFF5E8A3E);
        c.fill(W / 2 - 91, H - 22, W / 2 + 91, H, 0xC0303030);

        int n = 10, selected = 2;
        RadialArt.Layout l = RadialArt.layout(W, H);
        RadialArt.Slot[] slots = new RadialArt.Slot[n];
        float[] p = new float[n];
        for (int i = 0; i < n; i++) {
            boolean filled = !RANK[i].isEmpty();
            slots[i] = filled ? new RadialArt.Slot(true, RGB[i], i == selected, i == 2 || i == 5, i == 9, i == 6 ? 0.6 : 0)
                    : new RadialArt.Slot(false, 0xFFFFFF, i == selected, false, false, 0);
            p[i] = i == hovered ? push : 0;
        }
        RadialArt.draw(c::fill, l, slots, hovered, p);
        for (int i = 0; i < n; i++) {
            int[] q = RadialArt.at(l, i, n, l.iconRadius() + RadialArt.PUSH * p[i]);
            if (!RANK[i].isEmpty()) {
                c.icon(Icon.relic(RANK[i]), q[0] - 8, q[1] - 8, 1);
                if (slots[i].muted()) for (int k = -7; k < 7; k++) c.fill(q[0] + k, q[1] - k - 1, q[0] + k + 1, q[1] - k + 1, 0xD0FF5050);
            }
            int[] r = RadialArt.at(l, i, n, l.numberRadius() + RadialArt.PUSH * p[i]);
            String num = "=" + (i + 1) % 10;
            int colour = slots[i].selected() ? 0xFFFFD24A : i == hovered ? 0xFFFFFFFF : RANK[i].isEmpty() ? 0xFF6A6058 : 0xFFB8AE9C;
            c.text(num, r[0] - c.width(num) / 2 + 1, r[1] - 4, colour);
        }
        int info = hovered >= 0 ? hovered : selected;
        if (!RANK[info].isEmpty()) {
            float s = Math.min(2f, (l.hub() - 4) / 9f);
            c.icon(Icon.relic(RANK[info]), Math.round(l.cx() - 8 * s), Math.round(l.cy() - 8 * s), s);
        } else c.scaled("=" + (info + 1) % 10, l.cx() - c.width("=" + (info + 1) % 10) + 1, l.cy() - 8, 2, 0xFF5A4E44);

        String[] lines = RANK[info].isEmpty() ? new String[] {"=Slot " + (info + 1) + " is empty"} : new String[] {"=" + NAME[info], "=" + LINE[info]};
        java.util.List<String> hint = new java.util.ArrayList<>();
        int wrap = Math.min(W - 24, RadialArt.HINT_W);
        String rightClick = RANK[info].isEmpty() ? null : info == 4 || info == 8 || info == 9
                ? "screen.relicforge.radial_hint.switch" : "screen.relicforge.radial_hint.unequip";
        for (String key : rightClick == null ? new String[] {"screen.relicforge.radial_hint.pick"}
                : new String[] {"screen.relicforge.radial_hint.pick", rightClick}) {
            String line = "";
            for (String word : c.resolve(key).split(" ")) {
                String cand = line.isEmpty() ? word : line + " " + word;
                if (c.width("=" + cand) > wrap && !line.isEmpty()) { hint.add(line); line = word; } else line = cand;
            }
            hint.add(line);
        }
        int w = 0;
        for (String s : lines) w = Math.max(w, c.width(s));
        for (String s : hint) w = Math.max(w, c.width("=" + s));
        w = Math.min(W - 8, w + 16);
        int h = lines.length * 10 + 10 + hint.size() * 10 + 2, x = l.cx() - w / 2, y = l.plaqueY();
        ForgeFrame.plaque(c::fill, x, y, w, h, RANK[info].isEmpty() ? ForgeFrame.BRASS_DARK & 0xFFFFFF : RGB[info]);
        int ty = y + 5;
        for (int i = 0; i < lines.length; i++, ty += 10) {
            int col = i == 0 ? (RANK[info].isEmpty() ? 0xFFAAAAAA : 0xFF000000 | RGB[info]) : ForgeFrame.INK;
            c.text(lines[i], l.cx() - c.width(lines[i]) / 2, ty, col);
        }
        ForgeFrame.rule(c::fill, x + 8, x + w - 8, ty + 1);
        ty += 5;
        for (String s : hint) { c.text("=" + s, l.cx() - c.width("=" + s) / 2, ty, ForgeFrame.MUTED); ty += 10; }
        ImageIO.write(c.img, "png", new File(a[3]));
    }
}
