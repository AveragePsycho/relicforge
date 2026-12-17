import com.jams.relicforge.client.facsimile.FacsimileModel;
import com.jams.relicforge.core.bake.BakedMesh;
import com.jams.relicforge.core.bake.BodyBaker;
import com.jams.relicforge.core.bake.BonedBody;
import com.jams.relicforge.core.bake.BonedEmitter;
import com.jams.relicforge.core.bake.ClipLibrary;
import com.jams.relicforge.core.bake.ClipSet;
import com.jams.relicforge.core.crowd.BodyEmitter;
import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.facsimile.*;
import com.jams.relicforge.core.infected.*;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.*;
import java.util.*;
import java.util.stream.*;

/**
 * Horde rework W7 micro bench: FacsimileModel's body pass for 24 Bloomed in view, the old per-cube way (the real
 * FacsimileModel.cube / matrix / rotation, in draw()'s loop) against the per-bone bake (BonedEmitter, as drawBaked).
 * Vertices go into a ByteBuffer in BufferBuilder's entity layout (36 bytes) through VertexConsumer's one-call vertex.
 *   java BoneBench [frames]
 */
public class BoneBench {
    static final BloomKind[] KINDS = {
            new BloomKind(BloomStrain.DWELLER, 1, 0), new BloomKind(BloomStrain.DWELLER, 2, 0), new BloomKind(BloomStrain.DWELLER, 3, 0),
            new BloomKind(BloomStrain.WARD, 2, 0), new BloomKind(BloomStrain.STACK, 3, 0), new BloomKind(BloomStrain.BULWARK, 3, 0),
            new BloomKind(BloomStrain.QUILLGUNNER, 2, 0), new BloomKind(BloomStrain.BLIND, 3, 1)};

    /** BufferBuilder's entity-format write: position, colour bytes, uv, overlay, light, normal bytes (36 bytes). */
    static class Buf implements VertexConsumer {
        final ByteBuffer b;

        Buf() {
            this(64 << 20);
        }

        Buf(int bytes) {
            b = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder());
        }

        @Override
        public void vertex(float x, float y, float z, float r, float g, float bl, float a, float u, float v, int overlay, int light,
                           float nx, float ny, float nz) {
            if (b.remaining() < 36) b.clear();
            b.putFloat(x).putFloat(y).putFloat(z);
            b.put((byte) (r * 255)).put((byte) (g * 255)).put((byte) (bl * 255)).put((byte) (a * 255));
            b.putFloat(u).putFloat(v).putInt(overlay).putInt(light);
            b.put((byte) (nx * 127)).put((byte) (ny * 127)).put((byte) (nz * 127)).put((byte) 0);
        }

        public VertexConsumer vertex(double x, double y, double z) { return this; }
        public VertexConsumer color(int r, int g, int b, int a) { return this; }
        public VertexConsumer uv(float u, float v) { return this; }
        public VertexConsumer overlayCoords(int u, int v) { return this; }
        public VertexConsumer uv2(int u, int v) { return this; }
        public VertexConsumer normal(float x, float y, float z) { return this; }
        public void endVertex() { }
        public void defaultColor(int r, int g, int b, int a) { }
        public void unsetDefaultColor() { }
    }

    record Body(BodyAssembly.Assembled a, BodyGenome g, String skin, Mat4[] frames, BonedBody baked) {}

    public static void main(String[] args) throws Exception {
        int frames = args.length > 0 ? Integer.parseInt(args[0]) : 2000;
        Path data = Paths.get("src/main/resources/data/relicforge/relicforge");
        List<PoolLoader.RawFile> files = new ArrayList<>();
        try (Stream<Path> s = Files.walk(data.resolve("facsimile"))) {
            for (Path p : s.filter(f -> f.toString().endsWith(".json")).sorted().toList())
                files.add(new PoolLoader.RawFile("relicforge", data.relativize(p).toString().replace('\\', '/'), Files.readString(p)));
        }
        BodyPool pool = BodyPool.load(files).pool();
        List<Body> bodies = new ArrayList<>();
        for (int r = 0; r < 3; r++) {
            for (BloomKind k : KINDS) {
                BodyGenome g = BloomBodies.genome(k.stamp(7 + r));
                BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
                String skin = pool.get(BodyPart.Slot.SKIN, g.skin()).map(p -> p.skin().material()).orElse("skin_waxy");
                Mat4[] f = BodyPose.fk(a, BodyAnimator.pose(a, ClipLibrary.input(a, ClipSet.WALK, 0.3f))).world();
                bodies.add(new Body(a, g, skin, f, BodyBaker.bakeBones(a, g, skin)));
            }
        }
        long cubeVerts = 0, bakedVerts = 0;
        for (Body b : bodies) {
            for (BodyAssembly.Placed p : b.a.bones()) cubeVerts += p.cubes().size() * 24L;
            bakedVerts += b.baked.vertices;
        }
        Buf buf = new Buf();
        Matrix4f base = new Matrix4f().translate(1, -2, -6).rotateY(0.7f).scale(1 / 16f, 1 / 16f, 1 / 16f);
        Matrix3f baseN = new Matrix3f().rotateY(0.7f);
        com.sun.management.ThreadMXBean t = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        System.out.printf("24 Bloomed (8 kinds x 3): per-cube %d vertices a frame, baked %d (%.0f%%)%n", cubeVerts, bakedVerts,
                100.0 * bakedVerts / cubeVerts);
        for (int round = 0; round < 4; round++) {
            CULL = round != 3;   // the last round: the baked pass with no culling (a faint body, the shadow pass)
            long[] old = run(frames, () -> { for (Body b : bodies) oldPass(b, buf, base, baseN); }, t);
            long[] neu = run(frames, () -> { for (Body b : bodies) newPass(b, buf, base, baseN); }, t);
            System.out.printf("%s: per-cube %7.1f us/frame (%5.1f us/body, %6d B/frame) | baked %7.1f us/frame (%5.1f us/body, %4d B/frame) | %.0f%%%n",
                    CULL ? "round " + round : "no cull", old[0] / 1e3, old[0] / 1e3 / 24, old[1], neu[0] / 1e3, neu[0] / 1e3 / 24, neu[1], 100.0 * neu[0] / old[0]);
        }
    }

    static long[] run(int frames, Runnable r, com.sun.management.ThreadMXBean t) {
        for (int i = 0; i < frames / 2; i++) r.run();
        long a0 = t.getCurrentThreadAllocatedBytes();
        long[] ns = new long[frames];
        for (int i = 0; i < frames; i++) {
            long s = System.nanoTime();
            r.run();
            ns[i] = System.nanoTime() - s;
        }
        long alloc = (t.getCurrentThreadAllocatedBytes() - a0) / frames;
        Arrays.sort(ns);
        return new long[]{ns[frames / 2], alloc};
    }

    /** FacsimileModel.draw's body pass (no camo, not borrowed, no wounds, no Blight), with the real static helpers. */
    static void oldPass(Body b, VertexConsumer vc, Matrix4f base, Matrix3f baseNormal) {
        List<BodyAssembly.Placed> bones = b.a.bones();
        int tint = b.g.tint();
        float tr = ((tint >> 16) & 255) / 255f, tg = ((tint >> 8) & 255) / 255f, tb = (tint & 255) / 255f;
        long seed = b.g.seed();
        // (DYES is private: the dyed materials draw undyed here, the same work either way.)
        for (int i = 0; i < bones.size(); i++) {
            BodyAssembly.Placed p = bones.get(i);
            if (p.cubes().isEmpty()) continue;
            Mat4 f = b.frames[i];
            Matrix3f n = new Matrix3f(baseNormal).mul(FacsimileModel.rotation(f));
            Matrix4f cm = new Matrix4f(base).mul(FacsimileModel.matrix(f)).scale(1, (float) p.stretch(), 1);
            int c = 0;
            for (BodyPart.Cube cube : p.cubes()) {
                boolean special = FacsimileAtlas.special(cube.mat());
                if (!special) {
                    int lit = cube.mat().equals("glow") ? 0xF000F0 : 0x00F000F0;
                    FacsimileModel.cube(b.skin, vc, cm, n, cube, p.stretch(), lit, 0, tr, tg, tb, 1, 1, 1, 1, seed + i * 977L + c * 131L);
                }
                c++;
            }
        }
    }

    /** Back-face culling in the baked pass, as in game (opaque bodies, perspective, not the shadow pass). */
    static boolean CULL = true;
    static final float[] BASE_M = new float[16], BASE_N = new float[9], BONE_M = new float[12], BONE_N = new float[9];

    static final class Sink implements BodyEmitter.VertexSink {
        VertexConsumer vc;

        public void vertex(float x, float y, float z, float r, float g, float b, float a, float u, float v, int overlay, int light,
                           float nx, float ny, float nz) {
            vc.vertex(x, y, z, r, g, b, a, u, v, overlay, light, nx, ny, nz);
        }
    }

    static final Sink SINK = new Sink();

    /** FacsimileModel.drawBaked's loop. */
    static void newPass(Body b, VertexConsumer vc, Matrix4f base, Matrix3f baseNormal) {
        base.get(BASE_M);
        baseNormal.get(BASE_N);
        BonedBody bb = b.baked;
        int tint = bb.tint;
        float sr = ((tint >> 16) & 255) / 255f, sg = ((tint >> 8) & 255) / 255f, sb = (tint & 255) / 255f;
        SINK.vc = vc;
        for (int i = 0; i < bb.bones(); i++) {
            BakedMesh m = bb.mesh[i];
            if (m.quads == 0) continue;
            boneMatrix(b.frames[i]);
            BonedEmitter.mesh(SINK, m, BONE_M, BONE_N, 0x00F000F0, 0, 1, 1, 1, 1, sr, sg, sb, CULL);
        }
    }

    /** Copy of FacsimileModel.boneMatrix (private there). */
    static void boneMatrix(Mat4 f) {
        float[] bm = BASE_M, bn = BASE_N, m = BONE_M, nn = BONE_N;
        for (int c = 0; c < 4; c++) {
            float f0 = (float) f.get(0, c), f1 = (float) f.get(1, c), f2 = (float) f.get(2, c);
            for (int r = 0; r < 3; r++) {
                float v = bm[r] * f0 + bm[4 + r] * f1 + bm[8 + r] * f2;
                if (c == 3) v += bm[12 + r];
                m[r * 4 + c] = v;
            }
            if (c == 3) break;
            float l = (float) Math.sqrt(f0 * f0 + f1 * f1 + f2 * f2);
            if (l < 1e-9f) l = 1;
            f0 /= l;
            f1 /= l;
            f2 /= l;
            for (int r = 0; r < 3; r++) nn[r * 3 + c] = bn[r] * f0 + bn[3 + r] * f1 + bn[6 + r] * f2;
        }
    }
}
