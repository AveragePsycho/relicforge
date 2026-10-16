import com.jams.relicforge.core.guide.Icon;
import com.jams.relicforge.core.ui.EmblemFan;
import com.jams.relicforge.core.ui.ForgeFrame;
import com.jams.relicforge.core.ui.RadialArt;
import java.awt.geom.AffineTransform;
import java.io.File;
import java.nio.file.*;
import java.util.regex.*;
import javax.imageio.ImageIO;

/**
 * Renders the radial menu with an emblem's fan open offline (Emblems step 4; same RadialArt and EmblemFan the screen
 * uses). args: width height emblemSlot members lastUsed hoveredMember(-1 hub) out.png [scale]
 */
public class FanPreview {
    static final String[] RANK = {"rare", "common", "fabled", "", "uncommon", "rare", "mythic", "", "common", "uncommon"};
    static final int[] RGB = {0x55FFFF, 0xFFFFFF, 0xFF55FF, 0, 0x55FF55, 0x55FFFF, 0xFFAA00, 0, 0xFFFFFF, 0x55FF55};
    static final String[] M_RANK = {"rare", "epic", "uncommon", "fabled", "common", "mythic"};
    static final int[] M_RGB = {0x55FFFF, 0xAA00AA, 0x55FF55, 0xFF55FF, 0xFFFFFF, 0xFFAA00};
    static final String[] M_NAME = {"Glacial Lance", "Riven Spear", "Ember Mote", "Hollow Choir", "Kindling", "Static Domain"};

    public static void main(String[] a) throws Exception {
        String json = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Matcher m = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
        while (m.find()) GuidePreview.LANG.put(m.group(1), m.group(2).replace("\\\"", "\""));
        int W = Integer.parseInt(a[0]), H = Integer.parseInt(a[1]), slot = Integer.parseInt(a[2]), k = Integer.parseInt(a[3]);
        int last = Integer.parseInt(a[4]), hov = Integer.parseInt(a[5]);
        int S = a.length > 7 ? Integer.parseInt(a[7]) : 2;
        GuidePreview.Img c = new GuidePreview.Img(W, H, S);
        c.fill(0, 0, W, H * 11 / 20, 0xFF7FA6D8);
        c.fill(0, H * 11 / 20, W, H, 0xFF5E8A3E);
        c.fill(W / 2 - 91, H - 22, W / 2 + 91, H, 0xC0303030);

        int n = 10;
        RadialArt.Layout l = RadialArt.layout(W, H);
        EmblemFan.Geometry f = EmblemFan.of(l, slot, n, k, last, W, H);
        RadialArt.Slot[] slots = new RadialArt.Slot[n];
        float[] p = new float[n];
        for (int i = 0; i < n; i++) {
            boolean filled = i == slot || !RANK[i].isEmpty();
            slots[i] = filled ? new RadialArt.Slot(true, i == slot ? M_RGB[last] : RGB[i], i == slot, false, false, 0)
                    : RadialArt.Slot.EMPTY;
        }
        // The wheel, shrunk and slid away.
        AffineTransform keep = c.g.getTransform();
        c.g.translate(f.wheelX() * S, f.wheelY() * S);
        c.g.scale(f.wheelScale(), f.wheelScale());
        c.g.translate(-l.cx() * S, -l.cy() * S);
        RadialArt.draw(c::fill, l, slots, slot, p);
        for (int i = 0; i < n; i++) {
            int[] q = RadialArt.at(l, i, n, l.iconRadius());
            if (i == slot) {
                c.icon(Icon.of("relicforge:emblem"), q[0] - 8, q[1] - 8, 1);
                int x0 = q[0] - (k * 4 - 1) / 2;
                for (int j = 0; j < k; j++) c.fill(x0 + j * 4, q[1] + 10, x0 + j * 4 + 3, q[1] + 13, 0xFF000000 | M_RGB[j]);
            } else if (!RANK[i].isEmpty()) c.icon(Icon.relic(RANK[i]), q[0] - 8, q[1] - 8, 1);
            int[] r = RadialArt.at(l, i, n, l.numberRadius());
            String num = "=" + (i + 1) % 10;
            c.text(num, r[0] - c.width(num) / 2 + 1, r[1] - 4, i == slot ? 0xFFFFD24A : 0xFFB8AE9C);
        }
        c.g.setTransform(keep);

        // The fan.
        RadialArt.Layout fl = f.fan();
        RadialArt.Slot[] ms = new RadialArt.Slot[k];
        float[] fp = new float[k];
        for (int j = 0; j < k; j++) {
            ms[j] = new RadialArt.Slot(true, M_RGB[j], j == last, j == 2, j == 4, j == 1 ? 0.5 : 0);
            fp[j] = j == hov ? 1 : 0;
        }
        double sx = f.wheelX() - fl.cx(), sy = f.wheelY() - fl.cy(), len = Math.hypot(sx, sy);
        for (double d = fl.rOut() + RadialArt.PUSH; d < len - l.rOut() * f.wheelScale(); d++) {
            int x = fl.cx() + (int) Math.round(sx / len * d), y = fl.cy() + (int) Math.round(sy / len * d);
            c.fill(x - 1, y - 1, x + 1, y + 1, 0xC0C8463C);
        }
        RadialArt.draw(c::fill, fl, ms, hov, fp, f.turn());
        RadialArt.resonance(c::fill, fl, 0xC8463C, com.jams.relicforge.core.emblem.EmblemRules.ringLight(k), 1);
        for (int j = 0; j < k; j++) {
            int[] q = RadialArt.at(fl, j, k, fl.iconRadius() + RadialArt.PUSH * fp[j], f.turn());
            c.icon(Icon.relic(M_RANK[j]), q[0] - 10, q[1] - 10, 1.25f);
            int[] r = RadialArt.at(fl, j, k, fl.numberRadius() + RadialArt.PUSH * fp[j], f.turn());
            String num = "=" + (j + 1);
            c.text(num, r[0] - c.width(num) / 2 + 1, r[1] - 4, j == last ? 0xFFFFD24A : j == hov ? 0xFFFFFFFF : 0xFFB8AE9C);
        }
        int info = hov >= 0 ? hov : last;
        float s = Math.min(2f, (fl.hub() - 4) / 9f);
        c.icon(Icon.relic(M_RANK[info]), Math.round(fl.cx() - 8 * s), Math.round(fl.cy() - 8 * s), s);

        // The plaque: under the fan, or over it when the wheel sits below.
        java.util.List<String> lines = java.util.List.of("=" + M_NAME[info], "=Instant · 12 Mana · 3s cooldown", "=Assault Emblem  ·  relic " + (info + 1) + " of " + k + "  ·  +" + (3 * (k - 1)) + ".0% resonance");
        java.util.List<String> hints = java.util.List.of("=" + c.resolve("screen.relicforge.radial_hint.fan_pick", k), "=" + c.resolve("screen.relicforge.radial_hint.fan_unequip"));
        java.util.List<String> top = lines, hint = hints;
        int w = width(c, top, hint, W), h = (top.size() + hint.size()) * 10 + 12;
        int[] at = EmblemFan.spot(f, l, w, h, W, H);
        int narrow = Math.max(120, EmblemFan.sideRoom(f, W)) - 16;
        // As the screen does: wrap narrow, then narrow without the key hints.
        for (int tries = 0; at == null && tries < 2; tries++) {
            java.util.List<String> nTop = wrap(c, lines, narrow), nHint = tries == 0 ? wrap(c, hints, narrow) : java.util.List.of();
            int nw = width(c, nTop, nHint, W), nh = nTop.size() * 10 + (nHint.isEmpty() ? 0 : 10 + nHint.size() * 10) + 2;
            at = EmblemFan.spot(f, l, nw, nh, W, H);
            if (at != null) { top = nTop; hint = nHint; w = nw; h = nh; }
        }
        if (at == null) at = EmblemFan.plaque(f, l, w, h, W, H);
        int x = at[0], y = at[1];
        ForgeFrame.plaque(c::fill, x, y, w, h, M_RGB[info]);
        int ty = y + 5;
        for (int i = 0; i < top.size(); i++, ty += 10) c.text(top.get(i), x + w / 2 - c.width(top.get(i)) / 2, ty, i == 0 ? 0xFF000000 | M_RGB[info] : ForgeFrame.INK);
        if (!hint.isEmpty()) ForgeFrame.rule(c::fill, x + 8, x + w - 8, ty + 1);
        ty += 5;
        for (String t : hint) { c.text(t, x + w / 2 - c.width(t) / 2, ty, ForgeFrame.MUTED); ty += 10; }
        ImageIO.write(c.img, "png", new File(a[6]));
    }

    private static int width(GuidePreview.Img c, java.util.List<String> a, java.util.List<String> b, int W) {
        int w = 0;
        for (String t : a) w = Math.max(w, c.width(t));
        for (String t : b) w = Math.max(w, c.width(t));
        return Math.min(W - 8, w + 16);
    }

    /** Word-wraps "="-prefixed literal lines to a width. */
    private static java.util.List<String> wrap(GuidePreview.Img c, java.util.List<String> in, int width) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String t : in) {
            String line = "=";
            for (String word : t.substring(1).split(" ")) {
                String next = line.equals("=") ? "=" + word : line + " " + word;
                if (c.width(next) > width && !line.equals("=")) { out.add(line); line = "=" + word; } else line = next;
            }
            out.add(line);
        }
        return out;
    }
}
