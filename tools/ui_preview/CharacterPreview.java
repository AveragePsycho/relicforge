import com.jams.relicforge.core.stats.Attribute;
import com.jams.relicforge.core.stats.StatRules;
import com.jams.relicforge.core.stats.StatSheet;
import com.jams.relicforge.core.stats.Stats;
import com.jams.relicforge.core.ui.CharacterSheetArt;
import java.io.File;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * Renders the character sheet offline through {@link CharacterSheetArt}, the screen's own drawing, with sample numbers.
 * args: out.png [scale] [unspent] [mouseX mouseY] [scroll] [shift]
 */
public class CharacterPreview {
    public static void main(String[] a) throws Exception {
        String json = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        var m = java.util.regex.Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
        while (m.find()) GuidePreview.LANG.put(m.group(1), m.group(2).replace("\\\"", "\""));
        int SW = 427, SH = 240;
        GuidePreview.Img c = new GuidePreview.Img(SW, SH, a.length > 1 ? Integer.parseInt(a[1]) : 2);
        int unspent = a.length > 2 ? Integer.parseInt(a[2]) : 3;
        int x = (SW - CharacterSheetArt.W) / 2, y = (SH - CharacterSheetArt.H) / 2;
        if (a.length > 4) {
            c.mx = x + Integer.parseInt(a[3]);
            c.my = y + Integer.parseInt(a[4]);
        }
        int scroll = a.length > 5 ? Integer.parseInt(a[5]) : 0;
        boolean shift = a.length > 6 && a[6].equals("shift");
        c.fill(0, 0, SW, SH, 0xFF20242C);
        c.fill(0, 0, SW, SH, 0x80101010);

        // Jams's level-35 sheet from the 2026-10-22 screenshot: points spent, then what gear adds.
        int[][] pts = {{39, 22}, {48, 36}, {6, 24}, {0, 9}, {3, 17}, {3, 10}};
        Map<Attribute, Double> attrs = new EnumMap<>(Attribute.class);
        List<CharacterSheetArt.Attr> rows = new ArrayList<>();
        for (Attribute at : Attribute.values()) {
            int[] p = pts[at.ordinal()];
            attrs.put(at, (double) (p[0] + p[1]));
            rows.add(new CharacterSheetArt.Attr(at, name(at.id()), p[0], p[0] + p[1]));
        }
        Map<String, Double> values = new java.util.HashMap<>(StatRules.fromAttributes(attrs));
        values.merge(Stats.CRIT_CHANCE, 0.15, Double::sum);
        values.merge(Stats.MANA_REGEN, 2.5, Double::sum);
        values.merge(Stats.MAX_STAMINA, 120.0, Double::sum);
        values.merge(Stats.HEALING_POWER, 0.15, Double::sum);
        values.merge(Stats.power("fire"), 0.12, Double::sum);
        values.merge(Stats.resistance("ice"), 0.08, Double::sum);
        values.put(Stats.CRIT_DAMAGE, 0.5);
        List<CharacterSheetArt.Line> lines = new ArrayList<>();
        for (StatSheet.Line l : StatSheet.of(attrs, values)) {
            double actual = switch (l.stat()) {
                case Stats.MAX_MANA, Stats.MAX_STAMINA -> CharacterSheetArt.base(l.stat()) + l.raw();
                case Stats.MANA_REGEN, Stats.STAMINA_REGEN -> CharacterSheetArt.base(l.stat()) * (1 + l.raw());
                default -> Double.NaN;
            };
            lines.add(new CharacterSheetArt.Line(l, GuidePreview.LANG.getOrDefault("stat.relicforge." + l.stat(), l.stat()), actual));
        }
        var sheet = new CharacterSheetArt.Sheet(35, 104, 1529, 104 / 1529.0, unspent, rows, lines);
        CharacterSheetArt.draw(c, sheet, x, y, 7, scroll, shift, 400);
        ImageIO.write(c.img, "png", new File(a[0]));
    }

    private static String name(String id) {
        return GuidePreview.LANG.getOrDefault("attribute.name.relicforge." + id, id);
    }
}
