import com.jams.relicforge.client.facsimile.FacsimileModel;
import com.jams.relicforge.core.backrooms.boss.BossBodies;
import com.jams.relicforge.core.backrooms.boss.LeviathanBody;
import com.jams.relicforge.core.bake.BakedMesh;
import com.jams.relicforge.core.bake.BodyBaker;
import com.jams.relicforge.core.bake.BonedBody;
import com.jams.relicforge.core.bake.BonedEmitter;
import com.jams.relicforge.core.bake.ClipLibrary;
import com.jams.relicforge.core.bake.ClipSet;
import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.facsimile.*;
import com.jams.relicforge.core.infected.*;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.nio.file.*;
import java.util.*;
import java.util.stream.*;

/**
 * Horde rework W7 pixel parity: each body's vertex stream the old way (the real FacsimileModel.cube, as draw()'s body
 * pass calls it, dyes set) and the new way (BodyBaker.bakeBones + BonedEmitter with back-face culling, as drawBaked),
 * both in view space from a perspective camera, as JSON for tools/bone_bench/parity.py (z-buffered, textured, diffed).
 *   java BoneParity out.json
 */
public class BoneParity {
    static final BloomKind[] KINDS = BoneBench.KINDS;

    record Case(String name, BodyGenome g, boolean thrall) {}

    public static void main(String[] args) throws Exception {
        Path data = Paths.get("src/main/resources/data/relicforge/relicforge");
        List<PoolLoader.RawFile> files = new ArrayList<>();
        try (Stream<Path> s = Files.walk(data.resolve("facsimile"))) {
            for (Path p : s.filter(f -> f.toString().endsWith(".json")).sorted().toList())
                files.add(new PoolLoader.RawFile("relicforge", data.relativize(p).toString().replace('\\', '/'), Files.readString(p)));
        }
        BodyPool pool = BodyPool.load(files).pool();
        List<Case> cases = new ArrayList<>();
        for (BloomKind k : KINDS) cases.add(new Case(k.key(), BloomBodies.genome(k.stamp(7)), false));
        cases.add(new Case("mimic body", BodyGenerator.generate(pool, 11), false));
        cases.add(new Case("thrall", BodyGenerator.generate(pool, 13), true));
        cases.add(new Case("sea", BodyGenerator.sea(pool, 5, 3), false));
        cases.add(new Case("puppet (fixtures)", BossBodies.puppet(pool, 3), false));
        cases.add(new Case("leviathan small", LeviathanBody.small(pool, 2), false));
        BodyGenome many = null;
        int best = 0;
        for (long s = 1; s < 3000; s++) {
            BodyGenome g = BodyGenerator.generate(pool, s);
            int n = 0;
            for (BodyAssembly.Placed p : BodyAssembly.assemble(pool, g).bones())
                if ((p.kind() == BodyAssembly.Kind.LEG || p.kind() == BodyAssembly.Kind.ARM) && p.chain() == 0) n++;
            if (n > best) { best = n; many = g; }
        }
        cases.add(new Case(best + " limbs", many, false));
        cases.add(new Case("lamp face (fixtures)", BodyGenerator.generate(pool, 21).withHead("lamp_face"), false));
        cases.add(new Case("player head, bare", BodyGenerator.generate(pool, 23).withHead("borrowed"), false));
        java.lang.reflect.Field dyesField = FacsimileModel.class.getDeclaredField("DYES");
        dyesField.setAccessible(true);
        StringBuilder out = new StringBuilder("[");
        for (int ci = 0; ci < cases.size(); ci++) {
            Case c = cases.get(ci);
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, c.g);
            String skin = pool.get(BodyPart.Slot.SKIN, c.g.skin()).map(p -> p.skin().material()).orElse("skin_waxy");
            Mat4[] frames = BodyPose.fk(a, BodyAnimator.pose(a, ClipLibrary.input(a, ClipSet.WALK, 0.3f))).world();
            BonedBody bb = BodyBaker.bakeBones(a, c.g, skin);
            double h = a.heightBlocks(), s = a.scale() / 16.0;
            double dist = Math.max(2.2, h * 1.6 + a.widthBlocks());
            double yaw = Math.toRadians(-35), pitch = Math.toRadians(12);
            Vector3f center = new Vector3f(0, (float) (h * 0.5), 0);
            Vector3f eye = new Vector3f((float) (Math.sin(yaw) * Math.cos(pitch) * dist), (float) (h * 0.5 + Math.sin(pitch) * dist),
                    (float) (-Math.cos(yaw) * Math.cos(pitch) * dist));
            Matrix4f view = new Matrix4f().lookAt(eye, center, new Vector3f(0, 1, 0));
            Matrix4f base = new Matrix4f(view).scale((float) s);
            Matrix3f baseN = new Matrix3f(view);
            int tint = c.g.tint();
            float tr = ((tint >> 16) & 255) / 255f, tg = ((tint >> 8) & 255) / 255f, tb = (tint & 255) / 255f;
            if (c.thrall) {
                tr = 0.66f * (0.5f + 0.5f * tr);
                tg = 0.72f * (0.5f + 0.5f * tg);
                tb = 0.80f * (0.5f + 0.5f * tb);
            }
            // Old: draw()'s body pass, no face worn (a borrowed head is skin).
            Rec old = new Rec();
            dyesField.set(null, BloomBodies.bloomed(c.g) ? BloomDress.of(c.g.seed()).dyes() : null);
            List<BodyAssembly.Placed> bones = a.bones();
            for (int i = 0; i < bones.size(); i++) {
                BodyAssembly.Placed p = bones.get(i);
                if (p.cubes().isEmpty()) continue;
                Matrix3f n = new Matrix3f(baseN).mul(FacsimileModel.rotation(frames[i]));
                Matrix4f cm = new Matrix4f(base).mul(FacsimileModel.matrix(frames[i])).scale(1, (float) p.stretch(), 1);
                int ci2 = 0;
                for (BodyPart.Cube cube : p.cubes()) {
                    boolean special = FacsimileAtlas.special(cube.mat());
                    if (!special || cube.mat().equals("player_head")) {
                        int lit = cube.mat().equals("glow") ? 0xF000F0 : 0x700070;
                        FacsimileModel.cube(skin, old, cm, n, cube, p.stretch(), lit, 0, tr, tg, tb, 1, 1, 1, 1, c.g.seed() + i * 977L + ci2 * 131L);
                    }
                    ci2++;
                }
            }
            dyesField.set(null, null);
            // New: drawBaked with culling.
            Rec neu = new Rec();
            float[] bm = new float[16], bn = new float[9];
            base.get(bm);
            baseN.get(bn);
            for (int i = 0; i < bb.bones(); i++) {
                System.arraycopy(bm, 0, BoneBench.BASE_M, 0, 16);
                System.arraycopy(bn, 0, BoneBench.BASE_N, 0, 9);
                BoneBench.boneMatrix(frames[i]);
                BonedEmitter.mesh(neu, bb.mesh[i], BoneBench.BONE_M, BoneBench.BONE_N, 0x700070, 0, 1, 1, 1, 1, tr, tg, tb, true);
                BonedEmitter.mesh(neu, bb.bare[i], BoneBench.BONE_M, BoneBench.BONE_N, 0x700070, 0, 1, 1, 1, 1, tr, tg, tb, true);
            }
            if (ci > 0) out.append(',');
            out.append("{\"name\":\"").append(c.name).append("\",\"old\":");
            old.json(out);
            out.append(",\"new\":");
            neu.json(out);
            out.append('}');
            System.out.printf("%-22s old %6d v  new %6d v (culled for this camera)%n", c.name, old.n, neu.n);
        }
        Files.writeString(Paths.get(args[0]), out.append(']').toString());
    }

    /** Records vertices: x, y, z, r, g, b, u, v, light, nx, ny, nz. */
    static final class Rec extends BoneBench.Buf implements com.jams.relicforge.core.crowd.BodyEmitter.VertexSink {
        float[] v = new float[1 << 16];
        int n;

        Rec() {
            super(64);
        }

        @Override
        public void vertex(float x, float y, float z, float r, float g, float b, float a, float u, float vv, int overlay, int light,
                           float nx, float ny, float nz) {
            if ((n + 1) * 12 > v.length) v = Arrays.copyOf(v, v.length * 2);
            float[] e = {x, y, z, r, g, b, u, vv, light == 0xF000F0 ? 1 : 0, nx, ny, nz};
            System.arraycopy(e, 0, v, n * 12, 12);
            n++;
        }

        void json(StringBuilder out) {
            out.append('[');
            for (int i = 0; i < n * 12; i++) {
                if (i > 0) out.append(',');
                out.append(Math.round(v[i] * 1e5) / 1e5f);
            }
            out.append(']');
        }
    }
}
