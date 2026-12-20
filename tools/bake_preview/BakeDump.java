import com.jams.relicforge.core.bake.*;
import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.facsimile.*;
import com.jams.relicforge.core.infected.*;

import java.nio.file.*;
import java.util.*;
import java.util.stream.*;

/**
 * Horde rework W1 preview: dumps baked bodies (posed by core.bake.Pose) beside today's bodies (BodyAnimator + BodyPose,
 * as tools/bloom_preview/BloomDump does) as JSON for tools/bake_preview/render.py.
 *   java BakeDump out.json tiers     8 reference kinds x (today, full, mid, far) in a walk keyframe
 *   java BakeDump out.json clips     the 15 clips at mid-clip for one Dweller
 *   java BakeDump out.json grid [b]  every strain x stage (biome b): full, mid, far (tools/bake_preview/real.py)
 *   java BakeDump out.json lineup s  24 seeds of strain s standing (postures)
 */
public class BakeDump {
    static final BloomKind[] KINDS = {
            new BloomKind(BloomStrain.DWELLER, 1, 0), new BloomKind(BloomStrain.DWELLER, 2, 0), new BloomKind(BloomStrain.DWELLER, 3, 0),
            new BloomKind(BloomStrain.WARD, 2, 0), new BloomKind(BloomStrain.STACK, 3, 0), new BloomKind(BloomStrain.BULWARK, 3, 0),
            new BloomKind(BloomStrain.QUILLGUNNER, 2, 0), new BloomKind(BloomStrain.BLIND, 3, 1)};
    static final float WALK_PHASE = 0.25f;

    public static void main(String[] a) throws Exception {
        Path data = Paths.get("src/main/resources/data/relicforge/relicforge");
        List<PoolLoader.RawFile> files = new ArrayList<>();
        try (Stream<Path> s = Files.walk(data.resolve("facsimile"))) {
            for (Path p : s.filter(f -> f.toString().endsWith(".json")).sorted().toList())
                files.add(new PoolLoader.RawFile("relicforge", data.relativize(p).toString().replace('\\', '/'), Files.readString(p)));
        }
        BodyPool pool = BodyPool.load(files).pool();
        StringBuilder out = new StringBuilder("[");
        boolean first = true;
        if (a[1].equals("tiers")) {
            for (BloomKind k : KINDS) {
                long seed = k.stamp(7);
                BodyGenome g = BloomBodies.genome(seed);
                BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
                String skin = pool.get(BodyPart.Slot.SKIN, g.skin()).map(p -> p.skin().material()).orElse("skin_waxy");
                BakedBody b = BodyBaker.bake(body, g, skin, true);
                float[] w = new float[b.parts * 12];
                Pose.compute(b, b.clips, ClipSet.WALK, WALK_PHASE, w);
                int cubes = 0;
                for (BodyAssembly.Placed p : body.bones()) cubes += p.cubes().size();
                first = sep(out, first);
                today(out, k.key() + " today (" + cubes * 24 + " v)", body, g, skin,
                        BodyPose.fk(body, BodyAnimator.pose(body, ClipLibrary.input(body, ClipSet.WALK, WALK_PHASE))).world());
                out.append(',');
                baked(out, "full (" + b.vertsFull + " v)", b, b.full, w);
                out.append(',');
                baked(out, "mid (" + b.vertsMid + " v)", b, b.mid, w);
                out.append(',');
                baked(out, "far (" + b.vertsFar + " v)", b, b.far, w);
            }
        } else if (a[1].equals("grid")) {
            // Every strain x stage (biome a[2], default overgrown): full, mid, far standing, for the real-size sheet.
            int biome = a.length > 2 ? Integer.parseInt(a[2]) : 0;
            for (BloomStrain st : BloomStrain.values()) {
                for (int stage = 1; stage <= 3; stage++) {
                    long seed = new BloomKind(st, stage, biome).stamp(7);
                    BakedBody b = bake(pool, seed);
                    float[] w = new float[b.parts * 12];
                    Pose.compute(b, b.clips, ClipSet.WALK, WALK_PHASE, w);
                    String k = st.name().toLowerCase() + stage;
                    first = sep(out, first);
                    baked(out, k + " full (" + b.vertsFull + " v)", b, b.full, w);
                    out.append(',');
                    baked(out, k + " mid (" + b.vertsMid + " v)", b, b.mid, w);
                    out.append(',');
                    baked(out, k + " far (" + b.vertsFar + " v)", b, b.far, w);
                }
            }
        } else if (a[1].equals("list")) {
            // Bodies given as strain:stage:biome[:seed], standing still, full mesh (R6 plain-body mockups).
            for (int k = 2; k < a.length; k++) {
                String[] sp = a[k].split(":");
                long seed = new BloomKind(BloomStrain.valueOf(sp[0].toUpperCase()), Integer.parseInt(sp[1]), Integer.parseInt(sp[2]))
                        .stamp(sp.length > 3 ? Long.parseLong(sp[3]) : 7);
                BakedBody b = bake(pool, seed);
                float[] w = new float[b.parts * 12];
                Pose.compute(b, b.clips, ClipSet.IDLE_STAND, 0.3f, w);
                first = sep(out, first);
                baked(out, sp[0] + sp[1] + " (" + b.vertsFull + " v, mid " + b.vertsMid + ")", b, b.full, w);
            }
        } else if (a[1].equals("lineup")) {
            // 12 seeds of one strain (a[2]), stages mixed, standing still: postures side by side; a[3] full (default) or mid.
            BloomStrain st = BloomStrain.valueOf(a[2].toUpperCase());
            boolean mid = a.length > 3 && a[3].equals("mid");
            int idle = a.length > 4 ? java.util.Arrays.asList(ClipSet.NAMES).indexOf(a[4]) : ClipSet.IDLE_STAND;   // e.g. idle_slump
            for (int i = 0; i < 12; i++) {
                long seed = new BloomKind(st, 1 + i % 3, (i / 3) % 2).stamp(1000 + i * 7919L);
                BakedBody b = bake(pool, seed);
                float[] w = new float[b.parts * 12];
                Pose.compute(b, b.clips, idle, 0.3f, w);
                Posture.Pick pk = Posture.of(seed);
                first = sep(out, first);
                baked(out, (1 + i % 3) + " " + Posture.NAMES[pk.kind()].replace("_", "") + "/" + Posture.CARRIAGE_NAMES[pk.arms()].replace("one_forward", "one"),
                        b, mid ? b.mid : b.full, w);
            }
        } else {
            long seed = KINDS[1].stamp(7);
            BodyGenome g = BloomBodies.genome(seed);
            BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
            String skin = pool.get(BodyPart.Slot.SKIN, g.skin()).map(p -> p.skin().material()).orElse("skin_waxy");
            BakedBody b = BodyBaker.bake(body, g, skin, false);
            float[] w = new float[b.parts * 12];
            for (int c = 0; c < ClipSet.COUNT; c++) {
                // Mid-clip; the twitches peak early in their loop, a one-shot's middle is its strongest moment.
                float ph = c == ClipSet.TWITCH_HEAD || c == ClipSet.TWITCH_ARM ? 0.15f : c == ClipSet.HIT ? 0.15f : c == ClipSet.FALL ? 1f : 0.5f;
                Pose.compute(b, b.clips, c, ph, w);
                first = sep(out, first);
                baked(out, ClipSet.NAMES[c] + " @" + ph, b, b.mid, w);
            }
        }
        Files.writeString(Paths.get(a[0]), out.append("]").toString());
    }

    static BakedBody bake(BodyPool pool, long seed) {
        BodyGenome g = BloomBodies.genome(seed);
        BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
        String skin = pool.get(BodyPart.Slot.SKIN, g.skin()).map(p -> p.skin().material()).orElse("skin_waxy");
        return BodyBaker.bake(body, g, skin, true);
    }

    static boolean sep(StringBuilder out, boolean first) {
        if (!first) out.append(',');
        return false;
    }

    /** Today's body: bones and cubes as tools/sea_preview/render.py draws them. */
    static void today(StringBuilder out, String title, BodyAssembly.Assembled body, BodyGenome g, String skin, Mat4[] fr) {
        out.append("{\"title\":\"").append(title).append("\",\"skin\":\"").append(skin).append("\",\"tint\":").append(g.tint())
                .append(",\"dyes\":").append(Arrays.toString(BloomDress.of(g.seed()).dyes())).append(",\"bones\":[");
        for (int i = 0; i < body.bones().size(); i++) {
            BodyAssembly.Placed p = body.bones().get(i);
            Mat4 m = fr[i];
            if (i > 0) out.append(',');
            out.append("{\"m\":[");
            for (int r = 0; r < 4; r++) for (int c = 0; c < 4; c++) out.append(r + c > 0 ? "," : "").append(m.get(r, c));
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

    /** Baked quads, posed: world corners, uv rect, colour, normal. */
    static void baked(StringBuilder out, String title, BakedBody b, BakedMesh[] level, float[] w) {
        out.append("{\"title\":\"").append(title).append("\",\"h\":").append(b.height).append(",\"quads\":[");
        boolean first = true;
        for (int p = 0; p < b.parts; p++) {
            BakedMesh m = level[p];
            int o = p * 12;
            for (int q = 0; q < m.quads; q++) {
                if (!first) out.append(',');
                first = false;
                int at = q * BakedMesh.STRIDE;
                out.append("{\"p\":[");
                // -Dbake.liftScale=s: mould and decals brought in as a drawer at that lift scale does (BodyBaker.liftBack).
                float back = BodyBaker.liftBack(m.flags[q], Float.parseFloat(System.getProperty("bake.liftScale", "1")));
                for (int k = 0; k < 4; k++) {
                    int c = at + 3 + k * 5;
                    float x = m.q[c] - m.q[at] * back, y = m.q[c + 1] - m.q[at + 1] * back, z = m.q[c + 2] - m.q[at + 2] * back;
                    for (int r = 0; r < 3; r++) {
                        float v = w[o + r * 4] * x + w[o + r * 4 + 1] * y + w[o + r * 4 + 2] * z + w[o + r * 4 + 3];
                        out.append(k + r > 0 ? "," : "").append(v);
                    }
                }
                float nx = m.q[at], ny = m.q[at + 1], nz = m.q[at + 2];
                out.append("],\"uv\":[").append(m.q[at + 3 + 3]).append(',').append(m.q[at + 3 + 4]).append(',')
                        .append(m.q[at + 13 + 3]).append(',').append(m.q[at + 13 + 4]).append("],\"rgb\":").append(m.rgb(q))
                        .append(",\"n\":[");
                for (int r = 0; r < 3; r++)
                    out.append(r > 0 ? "," : "").append(w[o + r * 4] * nx + w[o + r * 4 + 1] * ny + w[o + r * 4 + 2] * nz);
                out.append("]}");
            }
        }
        out.append("]}");
    }
}
