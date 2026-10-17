import com.jams.relicforge.core.archivist.writing.*;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.artifact.DefaultArtifactPool;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.relic.RelicGenome;

import java.io.File;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import javax.imageio.ImageIO;

/**
 * The Archivist's writing screen drawn offline (run by render.sh with the guide preview's canvas): a Mythic relic half
 * written, the same relic finished with its signature line picked, and a Vellum artifact on one of its rolls.
 */
public class WritingPreview {
    public static void main(String[] a) throws Exception {
        String json = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Matcher m = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
        while (m.find()) GuidePreview.LANG.put(m.group(1), m.group(2).replace("\\\"", "\""));
        String out = a[0];
        new File(out).mkdirs();
        AxisPool pool = DefaultAxisPool.create();
        WritingWords words = new WritingWords(GuidePreview.LANG::get, DefaultArtifactPool.create());
        RelicWriting relics = new RelicWriting(pool);

        // Half written: a Mythic active relic, its delivery and first payload chosen.
        WritingDraft d = WritingDraft.blank(WritingDraft.Kind.RELIC, 0x5EEDL).with("rank", "mythic").with("role:0", "active");
        d = relics.resolve(d).draft();
        d = d.with("delivery", relics.resolve(d).line("delivery").options().get(0));
        d = relics.resolve(d).draft();
        WritingSheet.Line p0 = relics.resolve(d).line("payload:0");
        d = relics.resolve(d.with("payload:0", p0.options().get(Math.min(3, p0.options().size() - 1)))).draft();
        shot(out, "relic_half.png", relics, words, d, "payload:1", 1);

        // Finished: every required line filled with its first option, then the signature line picked.
        for (int i = 0; i < 40; i++) {
            WritingSheet s = relics.resolve(d);
            WritingSheet.Line next = null;
            for (WritingSheet.Line l : s.lines()) if (l.required() && !l.filled() && !l.options().isEmpty()) { next = l; break; }
            if (next == null) break;
            d = s.draft().with(next.id(), next.options().get(i % next.options().size()));
        }
        d = relics.resolve(d.with("signature", "6")).draft();
        shot(out, "relic_signature.png", relics, words, d, "signature", 3);
        shot(out, "relic_potency.png", relics, words, d, "potency", 3);

        ArtifactWriting arts = new ArtifactWriting(DefaultArtifactPool.create());
        WritingDraft v = WritingDraft.blank(WritingDraft.Kind.ARTIFACT, 0xA11CEL).with("rank", "mythic").with("kind", "greatsword");
        for (int i = 0; i < 20; i++) {
            WritingSheet s = arts.resolve(v);
            WritingSheet.Line next = null;
            for (WritingSheet.Line l : s.lines()) if (l.required() && !l.filled() && !l.options().isEmpty()) { next = l; break; }
            if (next == null) break;
            String pick = next.id().equals("quality") ? "perfect" : next.options().get((i * 5) % next.options().size());
            v = s.draft().with(next.id(), pick);
        }
        String roll = arts.resolve(v).lines().stream().map(WritingSheet.Line::id).filter(id -> id.startsWith("roll:affix")).findFirst().orElseThrow();
        v = arts.resolve(v.with(roll, "0.640")).draft();
        WritingView view = new WritingView(WritingDraft.Kind.ARTIFACT, words, arts.resolve(v), 2);
        view.select("affix:2");
        view.defaultName(arts.defaultName(v));
        ArtifactGenome g = arts.preview(v).orElseThrow();
        view.preview(List.of(new WritingView.PreviewLine(g.name(), 0xFFAA00), new WritingView.PreviewLine("Mythic Greatsword, Perfect", 0xFFAA00),
                new WritingView.PreviewLine("Made of " + g.material(), 0xAAAAAA), new WritingView.PreviewLine("In the Archivist's hand", 0x55FFFF)));
        draw(out, "artifact_affix.png", view);
        view.select(roll);
        draw(out, "artifact_roll.png", view);
    }

    static void shot(String out, String file, RelicWriting relics, WritingWords words, WritingDraft d, String select, int ink) throws Exception {
        WritingView view = new WritingView(WritingDraft.Kind.RELIC, words, relics.resolve(d), ink);
        view.select(select);
        view.defaultName(relics.defaultName(d));
        relics.signature(d, (int) d.number("signature", 0)).ifPresent(s -> view.signatureName(s.name()));
        RelicGenome g = relics.preview(d).orElse(null);
        List<WritingView.PreviewLine> lines = new ArrayList<>();
        if (g != null) {
            lines.add(new WritingView.PreviewLine(g.name(), 0xFFAA00));
            lines.add(new WritingView.PreviewLine("Mythic, level 1", 0xFFAA00));
            lines.add(new WritingView.PreviewLine("Delivery: " + g.delivery(), 0xAAAAAA));
            for (String p : g.payloads()) lines.add(new WritingView.PreviewLine("Payload: " + p, 0xAAAAAA));
            for (String p : g.motifs()) lines.add(new WritingView.PreviewLine("Motif: " + p, 0xAAAAAA));
            for (String p : g.modifiers()) lines.add(new WritingView.PreviewLine("Modifier: " + p, 0xAAAAAA));
            for (String p : g.elements()) lines.add(new WritingView.PreviewLine("Element: " + p, 0xAAAAAA));
            lines.add(new WritingView.PreviewLine(g.signature().name(), 0xFF55FF));
            lines.add(new WritingView.PreviewLine("In the Archivist's hand", 0x55FFFF));
        }
        view.preview(lines);
        draw(out, file, view);
    }

    static void draw(String out, String file, WritingView view) throws Exception {
        int S = 2;
        GuidePreview.Img c = new GuidePreview.Img(WritingView.W + 8, WritingView.H + 8, S);
        c.fill(0, 0, WritingView.W + 8, WritingView.H + 8, 0xFF101014);
        view.draw(c, 3, 3, -100, -100);
        ImageIO.write(c.img, "png", new File(out, file));
    }
}
