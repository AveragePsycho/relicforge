import com.jams.relicforge.core.backrooms.boss.LeviathanBody;
import com.jams.relicforge.core.backrooms.boss.LeviathanChain;
import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.facsimile.*;

import java.nio.file.*;
import java.util.*;
import java.util.stream.*;

/**
 * Abyss step 5: dumps Leviathans from core's real body code, laid along a swum path as the game lays them
 * (LeviathanChain, LeviathanBody.linkFrames), as JSON for tools/leviathan_preview/render.py.
 *   java LeviathanDump out.json seed[:mouth[:bend]] ...      mouth 0..1 (jaw), bend 0..1 (how hard it was turning)
 */
public class LeviathanDump {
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
            long seed = Long.parseLong(spec[0]);
            double mouth = spec.length > 1 ? Double.parseDouble(spec[1]) : 0.15;
            double bend = spec.length > 2 ? Double.parseDouble(spec[2]) : 0.5;
            BodyGenome g = LeviathanBody.roll(pool, seed);
            BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
            LeviathanBody.Shape shape = LeviathanBody.shape(body, g.segments());
            // Swum along a lazy curve: the head turning one way then the other, rising a little.
            LeviathanChain c = new LeviathanChain(LeviathanBody.gaps(shape.links()));
            c.lay(0, 0, 0, 0, 0, 1);
            double x = 0, y = 0, z = 0, swum = 0;
            for (int t = 0; t < 300; t++) {
                double h = Math.sin(t * 0.02) * bend * 1.6;
                x += Math.sin(h) * 0.45;
                z -= Math.cos(h) * 0.45;
                y += Math.sin(t * 0.013) * 0.08;
                swum += 0.45;
                c.follow(x, y, z);
            }
            double[] pts = c.save();
            for (int i = 0; i < pts.length; i++) pts[i] -= i % 3 == 0 ? x : i % 3 == 1 ? y : z;
            Mat4[] links = LeviathanBody.linkFrames(shape, pts, swum * 0.22, LeviathanBody.SWAY);
            Mat4[] rest = LeviathanBody.jawFrames(body, shape, mouth);
            String skin = pool.get(BodyPart.Slot.SKIN, g.skin()).map(p -> p.skin().material()).orElse("skin_waxy");
            if (k > 1) out.append(',');
            out.append("{\"title\":\"Leviathan ").append(seed).append(" (").append(g.head()).append(", ").append(g.segments())
                    .append(" links, ").append(String.format(Locale.ROOT, "%.0f", c.length())).append(" blocks)\",\"skin\":\"").append(skin)
                    .append("\",\"tint\":").append(g.tint()).append(",\"bones\":[");
            for (int i = 0; i < body.bones().size(); i++) {
                BodyAssembly.Placed p = body.bones().get(i);
                Mat4 m = links[shape.link()[i]].mul(rest[i]);
                if (i > 0) out.append(',');
                out.append("{\"m\":[");
                for (int rr = 0; rr < 4; rr++) for (int cc = 0; cc < 4; cc++) out.append(rr + cc > 0 ? "," : "").append(m.get(rr, cc));
                out.append("],\"stretch\":").append(p.stretch()).append(",\"cubes\":[");
                for (int ci = 0; ci < p.cubes().size(); ci++) {
                    BodyPart.Cube cu = p.cubes().get(ci);
                    if (ci > 0) out.append(',');
                    out.append("{\"from\":").append(Arrays.toString(cu.from())).append(",\"to\":").append(Arrays.toString(cu.to()))
                            .append(",\"mat\":\"").append(cu.mat()).append("\",\"faces\":{");
                    int f = 0;
                    for (Map.Entry<String, String> e : cu.faces().entrySet())
                        out.append(f++ > 0 ? "," : "").append('"').append(e.getKey()).append("\":\"").append(e.getValue()).append('"');
                    out.append("},\"tex\":{");
                    f = 0;
                    for (String face : new String[] {"north", "south", "west", "east", "up", "down"}) {
                        String t = cu.texOf(face);
                        if (t == null) continue;
                        out.append(f++ > 0 ? "," : "").append('"').append(face).append("\":\"").append(t).append(cu.glow().contains(face) ? "*" : "").append('"');
                    }
                    out.append("}}");
                }
                out.append("]}");
            }
            out.append("]}");
        }
        Files.writeString(Paths.get(a[0]), out.append("]").toString());
    }
}
