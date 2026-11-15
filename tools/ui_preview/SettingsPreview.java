import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.core.ui.SettingsArt;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;

/**
 * Renders the settings screen (plan 08) offline through {@link SettingsArt}, the screen's own drawing, with the real
 * option list from {@link ClientConfig#OPTIONS} at its defaults. One PNG per tab, the mouse over the second row so its
 * footer line shows, plus the Defaults confirm. Run with tools/ui_preview/settings_preview.sh.
 * args: outDir [scale]
 */
public class SettingsPreview {
    public static void main(String[] a) throws Exception {
        String json = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        var m = java.util.regex.Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
        while (m.find()) GuidePreview.LANG.put(m.group(1), m.group(2).replace("\\\"", "\""));
        File out = new File(a[0]);
        out.mkdirs();
        int scale = a.length > 1 ? Integer.parseInt(a[1]) : 2;
        for (SettingsArt.Tab tab : SettingsArt.Tab.values()) render(tab, false, scale, new File(out, (tab.ordinal() + 1) + "_" + tab.id() + ".png"));
        render(SettingsArt.Tab.EFFECTS, true, scale, new File(out, "6_defaults_confirm.png"));
    }

    static void render(SettingsArt.Tab tab, boolean confirm, int scale, File file) throws Exception {
        int SW = SettingsArt.W + 24, SH = SettingsArt.H + 20;
        GuidePreview.Img c = new GuidePreview.Img(SW, SH, scale);
        c.fill(0, 0, SW, SH, 0xFF20242C);
        c.fill(0, 0, SW, SH, 0x80101010);
        int x = (SW - SettingsArt.W) / 2, y = (SH - SettingsArt.H) / 2;
        List<SettingsArt.Row> rows = new ArrayList<>();
        for (ClientConfig.Option o : ClientConfig.options(tab)) rows.add(o.row(o.row(0).on() ? 1 : 0));
        int hovered = Math.min(1, rows.size() - 1);
        int[] cb = SettingsArt.controlBox(x, y, rows.get(hovered), hovered, 0);
        int mx = cb[0] + cb[2] / 2, my = cb[1] + cb[3] / 2;
        if (confirm) {
            int[][] boxes = SettingsArt.confirmBoxes(x, y);
            mx = boxes[2][0] + 6;
            my = boxes[2][1] + 6;
        }
        SettingsArt.draw(c, new SettingsArt.View(tab, rows, 0, -1, confirm, mx, my), x, y, 11);
        // The pointer, so a still shows what is hovered.
        c.fill(mx, my, mx + 1, my + 7, 0xFFFFFFFF);
        c.fill(mx + 1, my + 1, mx + 2, my + 5, 0xFFFFFFFF);
        c.fill(mx + 2, my + 2, mx + 3, my + 4, 0xFFFFFFFF);
        ImageIO.write(c.img, "png", file);
        System.out.println(file);
    }
}
