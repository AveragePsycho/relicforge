import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.facsimile.*;

import java.nio.file.*;
import java.util.*;
import java.util.stream.*;

/**
 * Bloomed bodies (outbreak thread A), from tools/sea_preview's SeaDump: dumps bodies of each strain:stage:biome, posed by core's own animator and kinematics, as JSON
 * (each bone's world matrix in blocks, its stretch and cubes) for tools/sea_preview/render.py to draw.
 *   java BloomDump out.json strain:stage:biome[:seed[:age]] ...
 */
public class BloomDump {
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
            // strain:stage:biome[:seed[:age[:gait]]] (gait sprint: legs swinging at a run; gore_crawl: down on its front)
            com.jams.relicforge.core.infected.BloomStrain strain = com.jams.relicforge.core.infected.BloomStrain.valueOf(spec[0].toUpperCase());
            com.jams.relicforge.core.infected.BloomKind kind = new com.jams.relicforge.core.infected.BloomKind(strain,
                    Integer.parseInt(spec[1]), Integer.parseInt(spec[2]));
            long seed = kind.stamp(spec.length > 3 ? Long.parseLong(spec[3]) : 7);
            float age = spec.length > 4 ? Float.parseFloat(spec[4]) : 20;
            BodyGenome g = com.jams.relicforge.core.infected.BloomBodies.genome(seed);
            BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
            String gait = spec.length > 5 ? spec[5] : g.gait();
            boolean run = gait.equals("sprint");
            BodyAnimator.Input in = new BodyAnimator.Input(age * (run ? 0.9f : 0.4f), run ? 0.9f : 0.3f, age, 0, 0, false, false, false, false, 0, seed, gait, false,
                    0, false, false, null, FacsimileKit.Phase.NONE, 0);
            double[][] off = BodyAnimator.pose(body, in);
            BodyPose.Frames fr = gait.equals("gore_crawl") ? BodyPose.fk(body, off, com.jams.relicforge.core.facsimile.Mat4.identity().rotate(-70, 0, 0)) : BodyPose.fk(body, off);
            String skin = pool.get(BodyPart.Slot.SKIN, g.skin()).map(p -> p.skin().material()).orElse("skin_waxy");
            if (k > 1) out.append(',');
            out.append("{\"title\":\"").append(kind.key()).append(" (").append(g.head()).append(", x")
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
