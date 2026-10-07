import com.jams.relicforge.core.shape.Shape;
import com.jams.relicforge.core.shape.ShapeRules;
import com.jams.relicforge.core.ui.ForgeFrame;
import com.jams.relicforge.core.ui.RadialArt;
import java.io.File;
import java.nio.file.*;
import java.util.List;
import java.util.regex.*;
import javax.imageio.ImageIO;

/**
 * Renders the Metamorph shape wheel offline (rf135; the same RadialArt and layout ShapeWheelScreen uses, its text placed
 * as the screen places it). args: width height hovered out.png [scale] [biomass]; hovered is a shape's index, 4 for the
 * hub (the full body), -1 for nothing. Shows a Mythic relic with claws, carapace, many eyes and blade, claws and eyes out.
 */
public class ShapeWheelPreview {
    static final List<Shape> SHAPES = List.of(Shape.CLAWS, Shape.CARAPACE, Shape.MANY_EYES, Shape.BLADE);
    static final List<Shape> WORN = List.of(Shape.CLAWS, Shape.MANY_EYES);

    static int slotColor(Shape.Slot s) {
        return switch (s) {
            case ARMS -> 0xFFFF8A70;
            case HIDE -> 0xFFD8C8A8;
            case SENSES -> 0xFFE8D060;
        };
    }

    public static void main(String[] a) throws Exception {
        String json = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Matcher m = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
        while (m.find()) GuidePreview.LANG.put(m.group(1), m.group(2).replace("\\\"", "\"").replace("\\u00b7", "·"));
        int W = Integer.parseInt(a[0]), H = Integer.parseInt(a[1]), hovered = Integer.parseInt(a[2]);
        double biomass = a.length > 5 ? Double.parseDouble(a[5]) : 62;
        GuidePreview.Img c = new GuidePreview.Img(W, H, a.length > 4 ? Integer.parseInt(a[4]) : 2);
        c.fill(0, 0, W, H * 11 / 20, 0xFF7FA6D8);
        c.fill(0, H * 11 / 20, W, H, 0xFF5E8A3E);
        c.fill(W / 2 - 91, H - 22, W / 2 + 91, H, 0xC0303030);

        int n = SHAPES.size();
        RadialArt.Layout l = RadialArt.layout(W, H);
        RadialArt.Slot[] slots = new RadialArt.Slot[n];
        float[] p = new float[n];
        for (int i = 0; i < n; i++) {
            slots[i] = new RadialArt.Slot(true, slotColor(SHAPES.get(i).slot) & 0xFFFFFF, WORN.contains(SHAPES.get(i)), false, false, 0);
            p[i] = i == hovered ? 1 : 0;
        }
        RadialArt.draw(c::fill, l, slots, hovered < n ? hovered : -1, p);
        for (int i = 0; i < n; i++) {
            Shape s = SHAPES.get(i);
            int[] q = RadialArt.at(l, i, n, l.iconRadius() + RadialArt.PUSH * p[i]);
            String name = c.resolve("shape.relicforge." + s.id + ".short"), slot = c.resolve("screen.relicforge.shape_wheel.slot." + s.slot.name().toLowerCase());
            c.text("=" + name, q[0] - c.width("=" + name) / 2, q[1] - 8, i == hovered ? 0xFFFFFFFF : slotColor(s.slot));
            c.text("=" + slot, q[0] - c.width("=" + slot) / 2, q[1] + 2, ForgeFrame.MUTED);
            int[] r = RadialArt.at(l, i, n, l.numberRadius() + RadialArt.PUSH * p[i]);
            String num = "=" + (i + 1);
            c.text(num, r[0] - c.width(num) / 2 + 1, r[1] - 4, slots[i].selected() ? 0xFFFFD24A : i == hovered ? 0xFFFFFFFF : 0xFFB8AE9C);
        }
        boolean can = biomass >= ShapeRules.APEX_BIOMASS, hot = hovered == n;
        if (hot) c.fill(l.cx() - l.hub() + 4, l.cy() - 6, l.cx() + l.hub() - 4, l.cy() + 7, 0x60601010);
        String apex = "=" + c.resolve("shape.relicforge.apex.short");
        c.text(apex, l.cx() - c.width(apex) / 2, l.cy() - 4, !can ? 0xFF6A4040 : hot ? 0xFFFFFFFF : 0xFFFF6A5A);
        c.text("=" + (n + 1), l.cx() - c.width("=" + (n + 1)) / 2 + 1, l.cy() + 6, 0xFF8A7A6A);

        String[] lines;
        int accent;
        if (hovered >= 0 && hovered < n) {
            Shape s = SHAPES.get(hovered);
            lines = new String[] {"=" + c.resolve("shape.relicforge." + s.id), "=" + c.resolve("shape.relicforge." + s.id + ".desc")};
            accent = slotColor(s.slot) & 0xFFFFFF;
        } else if (hovered == n) {
            String d = c.resolve("shape.relicforge.apex.desc").replaceFirst("%s", String.valueOf((int) ShapeRules.APEX_BIOMASS))
                    .replaceFirst("%s", String.valueOf(ShapeRules.APEX_TICKS / 20)).replaceFirst("%s", String.valueOf(ShapeRules.APEX_BURNOUT / 20));
            lines = new String[] {"=" + c.resolve("shape.relicforge.apex"), "=" + d};
            accent = 0x9A1A1A;
        } else {
            lines = new String[] {"=" + c.resolve("screen.relicforge.shape_wheel")};
            accent = ForgeFrame.BRASS_DARK & 0xFFFFFF;
        }
        String[] hint = {c.resolve("screen.relicforge.shape_wheel.hint"), c.resolve("screen.relicforge.shape_wheel.apex_hint")};
        int w = 140;
        for (String s : lines) w = Math.max(w, c.width(s));
        for (String s : hint) w = Math.max(w, c.width("=" + s));
        w = Math.min(W - 8, w + 16);
        int h = lines.length * 10 + 10 + 14 + hint.length * 10 + 2, x = l.cx() - w / 2, y = l.plaqueY();
        ForgeFrame.plaque(c::fill, x, y, w, h, accent);
        int ty = y + 5;
        for (int i = 0; i < lines.length; i++, ty += 10) {
            c.text(lines[i], l.cx() - c.width(lines[i]) / 2, ty, i == 0 ? 0xFFFF5555 : ForgeFrame.INK);
        }
        int bw = Math.min(110, w - 70), bx = x + 8, by = ty + 2;
        ForgeFrame.bar(c::fill, bx, by, bw, 5, biomass / ShapeRules.BIOMASS_MAX, 0xFFC03030, 0xFF6A1010);
        int mark = bx + (int) Math.round(bw * ShapeRules.APEX_BIOMASS / ShapeRules.BIOMASS_MAX);
        c.fill(mark, by - 2, mark + 1, by + 7, ForgeFrame.BRASS_LIGHT);
        String bio = "=" + c.resolve("screen.relicforge.shape_wheel.biomass").replace("%s", String.valueOf((int) biomass));
        c.text(bio, bx + bw + 6, by - 1, 0xFFCC8888);
        ty += 14;
        ForgeFrame.rule(c::fill, x + 8, x + w - 8, ty + 1);
        ty += 5;
        for (String s : hint) { c.text("=" + s, l.cx() - c.width("=" + s) / 2, ty, ForgeFrame.MUTED); ty += 10; }
        ImageIO.write(c.img, "png", new File(a[3]));
    }
}
