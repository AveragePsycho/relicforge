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
            // strain:stage:biome[:seed[:age[:gait[:face]]]] (face 0-5, Carve numbering, 4 front: a Broken blow cut into every piece, client.gore.FacsCarve; then a WoundStyle name) (gait sprint: legs swinging at a run; gore_crawl: down on its front)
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
            java.util.Map<Integer, com.jams.relicforge.client.gore.FacsCarve.Carved> carved = spec.length > 6
                    ? carve(body, g, Integer.parseInt(spec[6]), spec.length > 7 ? spec[7] : "FAMILY", kind.biomeId(), skin) : java.util.Map.of();
            if (k > 1) out.append(',');
            out.append("{\"title\":\"").append(kind.key()).append(" (").append(g.head()).append(", x")
                    .append(String.format("%.1f", g.scale())).append(")\",\"skin\":\"").append(skin).append("\",\"tint\":").append(g.tint())
                    .append(",\"scale\":").append(g.scale())
                    .append(",\"seed\":").append(g.seed()).append(",\"strain\":\"").append(kind.strain().name().toLowerCase())
                    .append("\",\"stage\":").append(kind.stage()).append(",\"biome\":\"").append(kind.biomeId()).append('"')
                    .append(",\"boxes\":").append(body.bones().stream().mapToInt(bb -> bb.cubes().size()).sum())
                    .append(",\"vfull\":").append(com.jams.relicforge.core.bake.BodyBaker.bake(body, g, skin, true).vertsFull)
                    .append(",\"vmid\":").append(com.jams.relicforge.core.bake.BodyBaker.bake(body, g, skin, true).vertsMid)
                    .append(",\"vfar\":").append(com.jams.relicforge.core.bake.BodyBaker.bake(body, g, skin, true).vertsFar)
                    .append(",\"dyes\":").append(Arrays.toString(com.jams.relicforge.core.infected.BloomDress.of(g.seed()).dyes()))
                    .append(",\"bones\":[");
            for (int i = 0; i < body.bones().size(); i++) {
                BodyAssembly.Placed p = body.bones().get(i);
                Mat4 m = fr.world()[i];
                if (i > 0) out.append(',');
                out.append("{\"m\":[");
                for (int rr = 0; rr < 4; rr++) for (int c = 0; c < 4; c++) out.append(rr + c > 0 ? "," : "").append(m.get(rr, c));
                out.append("],\"kind\":\"").append(p.kind()).append("\",\"role\":\"").append(p.role()).append('"')
                        .append(",\"stretch\":").append(p.stretch()).append(",\"cubes\":[");
                com.jams.relicforge.client.gore.FacsCarve.Carved cv = carved.get(i);
                java.util.List<BodyPart.Cube> cl = p.cubes();
                boolean first = true;
                for (int c = 0; c < cl.size(); c++) {
                    BodyPart.Cube cu = cl.get(c);
                    if (cv != null && cv.replaced()[c]) continue;
                    if (!first) out.append(',');
                    first = false;
                    out.append("{\"from\":").append(Arrays.toString(cu.from())).append(",\"to\":").append(Arrays.toString(cu.to()))
                            .append(",\"mat\":\"").append(cu.mat()).append("\",\"faces\":{");
                    int f = 0;
                    for (Map.Entry<String, String> e : cu.faces().entrySet())
                        out.append(f++ > 0 ? "," : "").append('"').append(e.getKey()).append("\":\"").append(e.getValue()).append('"');
                    out.append("}}");
                }
                out.append("],\"quads\":[");
                if (cv != null) for (int q = 0; q < cv.quads().size(); q++) {
                    var cq = cv.quads().get(q);
                    if (q > 0) out.append(',');
                    out.append("{\"pos\":").append(Arrays.toString(cq.pos())).append(",\"uv\":").append(Arrays.toString(cq.uv()))
                            .append(",\"mat\":\"").append(cq.mat()).append("\",\"shade\":").append(cq.shade()).append(",\"face\":").append(cq.face()).append("}");
                }
                out.append("]}");
            }
            out.append("]}");
        }
        Files.writeString(Paths.get(a[0]), out.append("]").toString());
    }

    /**
     * A Broken blow on the given body face (Carve numbering: 4 front) of every piece, cut as the game cuts it
     * (client.gore.FacsCarve), the style by name (e.g. CLEAVE, STAB, CRATER; FAMILY = the family's own wound).
     */
    static java.util.Map<Integer, com.jams.relicforge.client.gore.FacsCarve.Carved> carve(BodyAssembly.Assembled body, BodyGenome g, int face, String style, String biome, String skin) {
        int[] slots = com.jams.relicforge.core.facsimile.HitParts.boneSlots(body);
        Mat4[] rest = BodyPose.fk(body, null).world();
        com.jams.relicforge.core.gore.BodyPlan plan = com.jams.relicforge.core.gore.BodyPlan.fromHitParts("facsimile",
                com.jams.relicforge.core.facsimile.HitParts.of(body), true);
        @SuppressWarnings("unchecked")
        java.util.List<com.jams.relicforge.client.gore.FacsCarve.Blow>[] blows = new java.util.List[plan.size()];
        com.jams.relicforge.core.gore.WoundStyle ws = com.jams.relicforge.core.gore.WoundStyle.valueOf(style);
        com.jams.relicforge.core.gore.WoundFamily fam = switch (ws) {
            case STAB, PUNCTURE, ARROW, BOLT, SPIKE -> com.jams.relicforge.core.gore.WoundFamily.PIERCE;
            case CRATER, BRUISE, DENTS -> com.jams.relicforge.core.gore.WoundFamily.CRUSH;
            default -> com.jams.relicforge.core.gore.WoundFamily.CUT;
        };
        for (int i = 0; i < plan.size(); i++) {
            float[] f = {0.5f, 0.6f, 0.5f};
            f[face / 2] = (face & 1) == 1 ? 1 : 0;
            blows[i] = java.util.List.of(new com.jams.relicforge.client.gore.FacsCarve.Blow(face, f[0], f[1], f[2], 0.45, ws, fam, null,
                    true, 40, false, 99L + i));
        }
        return com.jams.relicforge.client.gore.FacsCarve.carve(body.bones(), rest, slots, plan, blows, 0, com.jams.relicforge.core.gore.GoreFluid.SPORE,
                biome, skin, g.seed());
    }
}
