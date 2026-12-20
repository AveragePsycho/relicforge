import com.jams.relicforge.core.bake.*;
import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.facsimile.*;
import com.jams.relicforge.core.infected.*;

import java.nio.file.*;
import java.util.*;
import java.util.stream.*;

/**
 * Animation thread A2 preview: one clip played over a loop for a few Bloomed, posed by core.bake.Pose from the real
 * bake, as JSON frames for tools/anim_preview/anim.py. Per body and frame: posed quads (BakeDump's format) and how far
 * the ground has moved under it (pixels), measured from the clip's own lowest point so the ground scrolls as the
 * planted foot (or hand) sweeps it.
 *   java AnimDump out.json clip frames strain:stage:biome[:seed] ...
 *   clip may be "a+b@w" (clip a blended with b by w), or "a/shot" (a looped with one-shot shot laid over at weight 1).
 */
public class AnimDump {
    static boolean leg(byte r) {
        return r >= BakedBody.LEG_UPPER_L && r <= BakedBody.LEG_LOWER_R;
    }

    public static void main(String[] a) throws Exception {
        Path data = Paths.get("src/main/resources/data/relicforge/relicforge");
        List<PoolLoader.RawFile> files = new ArrayList<>();
        try (Stream<Path> s = Files.walk(data.resolve("facsimile"))) {
            for (Path p : s.filter(f -> f.toString().endsWith(".json")).sorted().toList())
                files.add(new PoolLoader.RawFile("relicforge", data.relativize(p).toString().replace('\\', '/'), Files.readString(p)));
        }
        BodyPool pool = BodyPool.load(files).pool();
        String spec = a[1];
        int frames = Integer.parseInt(a[2]);
        String shotName = null;
        if (spec.contains("/")) { shotName = spec.substring(spec.indexOf('/') + 1); spec = spec.substring(0, spec.indexOf('/')); }
        float w = 0;
        String bName = null;
        if (spec.contains("+")) {
            bName = spec.substring(spec.indexOf('+') + 1, spec.indexOf('@'));
            w = Float.parseFloat(spec.substring(spec.indexOf('@') + 1));
            spec = spec.substring(0, spec.indexOf('+'));
        }
        List<String> names = Arrays.asList(ClipSet.NAMES);
        int clip = names.indexOf(spec), clipB = bName == null ? clip : names.indexOf(bName);
        int shot = shotName == null ? -1 : names.indexOf(shotName);
        StringBuilder out = new StringBuilder("[");
        for (int k = 3; k < a.length; k++) {
            String[] sp = a[k].split(":");
            boolean noLegs = a[k].endsWith(":legless");
            if (noLegs) sp = Arrays.copyOf(sp, sp.length - 1);
            long seed = new BloomKind(BloomStrain.valueOf(sp[0].toUpperCase()), Integer.parseInt(sp[1]), Integer.parseInt(sp[2]))
                    .stamp(sp.length > 3 ? Long.parseLong(sp[3]) : 7);
            BodyGenome g = BloomBodies.genome(seed);
            BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
            String skin = pool.get(BodyPart.Slot.SKIN, g.skin()).map(p -> p.skin().material()).orElse("skin_waxy");
            BakedBody b = BodyBaker.bake(body, g, skin, true);
            float[][] world = new float[frames][b.parts * 12];
            boolean loops = b.clips.loops(clip);
            for (int f = 0; f < frames; f++) {
                float ph = loops ? f / (float) frames : f / (float) (frames - 1);
                float sp2 = shot >= 0 ? f / (float) (frames - 1) : 0;
                float sw = shot >= 0 ? (float) Math.min(1, Math.min(sp2 * 8, (1 - sp2) * 5)) : 0;
                Pose.compute(b, b.clips, clip, ph, clipB, ph, w, shot, sp2, sw, 0, 0, world[f]);
            }
            // Ground travel: the lowest vertex each frame; while the same part stays lowest, the ground moves with it.
            double[] lowZ = new double[frames], lowY = new double[frames];
            int[] lowP = new int[frames];
            for (int f = 0; f < frames; f++) {
                lowY[f] = 1e9;
                for (int p = 0; p < b.parts; p++) {
                    BakedMesh m = b.full[p];
                    if (noLegs && leg(b.role[p])) continue;
                    int o = p * 12;
                    for (int q = 0; q < m.quads; q++) {
                        int at = q * BakedMesh.STRIDE;
                        for (int c4 = 0; c4 < 4; c4++) {
                            int c = at + 3 + c4 * 5;
                            float x = m.q[c], y = m.q[c + 1], z = m.q[c + 2];
                            float wy = world[f][o + 4] * x + world[f][o + 5] * y + world[f][o + 6] * z + world[f][o + 7];
                            float wz = world[f][o + 8] * x + world[f][o + 9] * y + world[f][o + 10] * z + world[f][o + 11];
                            if (wy < lowY[f] - 0.05) { lowY[f] = wy; lowZ[f] = wz; lowP[f] = p; }
                        }
                    }
                }
            }
            double[] shift = new double[frames];
            double step = 0, total = 0;
            for (int f = 1; f <= frames; f++) {
                int f0 = f - 1, f1 = f % frames;
                if (lowP[f0] == lowP[f1]) step = Math.max(0, lowZ[f1] - lowZ[f0]);
                if (f < frames) shift[f] = shift[f - 1] + step;
                total += step;
            }
            double minY = Arrays.stream(lowY).min().orElse(0);
            System.err.printf("%s %s: loop %.2f blocks (%.1f px), lowest %.1f px%n", a[k], a[1], total / 16, total, minY);
            if (!loops || shot >= 0) Arrays.fill(shift, 0);
            for (int f = 0; f < frames; f++) {
                if (k > 3 || f > 0) out.append(',');
                out.append("{\"body\":").append(k - 3).append(",\"frame\":").append(f).append(",\"shift\":").append(shift[f])
                        .append(",\"loop\":").append(total).append(",\"low\":").append(minY).append(",\"b\":");
                BakedMesh[] level = b.full;
                if (noLegs) {
                    level = b.full.clone();
                    for (int p = 0; p < b.parts; p++) if (leg(b.role[p])) level[p] = BakedMesh.EMPTY;
                }
                BakeDump.baked(out, a[k].split(":")[0] + (noLegs ? " (legless)" : ""), b, level, world[f]);
                out.append('}');
            }
        }
        Files.writeString(Paths.get(a[0]), out.append("]").toString());
    }
}
