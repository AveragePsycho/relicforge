import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.facsimile.*;

import java.nio.file.*;
import java.util.*;
import java.util.stream.*;

/**
 * Abyss step 3: dumps Sunken Facsimile bodies of each form, posed by core's own animator and kinematics, as JSON
 * (each bone's world matrix in blocks, its stretch and cubes) for tools/sea_preview/render.py to draw.
 *   java SeaDump out.json form:seed[:age] ...
 */
public class SeaDump {
    public static void main(String[] a) throws Exception {
        Path data = Paths.get("src/main/resources/data/relicforge/relicforge");
        List<PoolLoader.RawFile> files = new ArrayList<>();
        try (Stream<Path> s = Files.walk(data.resolve("facsimile"))) {
            for (Path p : s.filter(f -> f.toString().endsWith(".json")).sorted().toList())
                files.add(new PoolLoader.RawFile("relicforge", data.relativize(p).toString().replace('\\', '/'), Files.readString(p)));
        }
        BodyPool.Result r = BodyPool.load(files);
        if (!r.errors().isEmpty()) throw new IllegalStateException(r.errors().toString());
        BodyPool pool = r.pool();
        StringBuilder out = new StringBuilder("[");
        for (int k = 1; k < a.length; k++) {
            String[] spec = a[k].split(":");
            SeaForm form = SeaForm.of(spec[0]);
            long seed = Long.parseLong(spec[1]);
            float age = spec.length > 2 ? Float.parseFloat(spec[2]) : 20;
            BodyGenome g = BodyGenerator.sea(pool, seed, 99, form, true);
            BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
            BodyAnimator.Input in = new BodyAnimator.Input(age * 0.4f, 0.3f, age, 0, 0, false, false, false, false, 0, seed, g.gait(), false,
                    0, false, true, null, FacsimileKit.Phase.NONE, 0);
            double[][] off = BodyAnimator.pose(body, in);
            BodyPose.Frames fr = BodyPose.fk(body, off);
            String skin = pool.get(BodyPart.Slot.SKIN, g.skin()).map(p -> p.skin().material()).orElse("skin_waxy");
            if (k > 1) out.append(',');
            out.append("{\"title\":\"").append(form.id()).append(' ').append(seed).append(" (").append(g.head()).append(", x")
                    .append(String.format("%.1f", g.scale())).append(")\",\"skin\":\"").append(skin).append("\",\"tint\":").append(g.tint())
                    .append(",\"scale\":").append(g.scale()).append(",\"bones\":[");
            for (int i = 0; i < body.bones().size(); i++) {
                BodyAssembly.Placed p = body.bones().get(i);
                Mat4 m = fr.world()[i];
                if (i > 0) out.append(',');
                out.append("{\"m\":[");
                for (int rr = 0; rr < 4; rr++) for (int c = 0; c < 4; c++) out.append(rr + c > 0 ? "," : "").append(m.get(rr, c));
                out.append("],\"stretch\":").append(p.stretch()).append(",\"cubes\":[");
                for (int c = 0; c < p.cubes().size(); c++) {
                    BodyPart.Cube cu = p.cubes().get(c);
                    if (c > 0) out.append(',');
                    out.append("{\"from\":").append(Arrays.toString(cu.from())).append(",\"to\":").append(Arrays.toString(cu.to()))
                            .append(",\"mat\":\"").append(cu.mat()).append("\",\"faces\":{");
                    int f = 0;
                    for (Map.Entry<String, String> e : cu.faces().entrySet())
                        out.append(f++ > 0 ? "," : "").append('"').append(e.getKey()).append("\":\"").append(e.getValue()).append('"');
                    out.append("}}");
                }
                out.append("]}");
            }
            out.append("]}");
        }
        Files.writeString(Paths.get(a[0]), out.append("]").toString());
    }
}
