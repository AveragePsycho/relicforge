import com.jams.relicforge.client.crowd.hero.HeroCarve;
import com.jams.relicforge.core.bake.BakeCache;
import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.BodyBaker;
import com.jams.relicforge.core.bake.ClipSet;
import com.jams.relicforge.core.bake.Pose;
import com.jams.relicforge.core.crowd.BodyEmitter;
import com.jams.relicforge.core.crowd.CrowdBodies;
import com.jams.relicforge.core.crowd.Governor;
import com.jams.relicforge.core.crowd.hero.HeroRig;
import com.jams.relicforge.core.crowd.hero.HeroSet;
import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.horde.AgentEvents;
import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.core.infected.BloomStrain;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Horde rework W6: before/after stills of the hero layer, no game needed. Writes panels for tools/bake_preview/render.py:
 * a body with one foot on a half-block step, a body lunging beside a wall, and carved wounds (blows and a lost arm).
 *   java HeroPreview out.json
 */
public final class HeroPreview {
    static BodyPool pool() throws Exception {
        Path data = Path.of("src/main/resources/data/relicforge/relicforge");
        List<PoolLoader.RawFile> files = new ArrayList<>();
        try (Stream<Path> s = Files.walk(data.resolve("facsimile"))) {
            for (Path p : s.filter(f -> f.toString().endsWith(".json")).sorted().toList())
                files.add(new PoolLoader.RawFile("relicforge", data.relativize(p).toString().replace('\\', '/'), Files.readString(p)));
        }
        return BodyPool.load(files).pool();
    }

    /** World of the stills, in blocks round the body's feet at (0, 0, 0): a step, a wall, a ceiling. */
    static final class World implements HeroSet.Blocks {
        double stepTop = 0, stepX = 0;
        double wallX = -99, wallTop = 0;
        double frontZ = 99, frontTop = 0;   // a block edge in front of the body (world +Z)

        double floor(double x, double z) {
            return z > frontZ ? frontTop : x < stepX ? stepTop : 0;
        }

        @Override
        public double ground(double x, double y, double z, double down) {
            double g = floor(x, z);
            return g <= y + 1e-4 && g >= y - down ? g : Double.NaN;
        }

        @Override
        public boolean solid(double x, double y, double z) {
            return y < floor(x, z) || x < wallX && y < wallTop;
        }

        @Override
        public boolean prey(double x, double y, double z, double r, double[] out3) {
            out3[0] = 0;
            out3[1] = 1.1;
            out3[2] = 1.4;   // a player in front of it
            return true;
        }
    }

    static final class Sink implements BodyEmitter.VertexSink {
        final StringBuilder out;
        int k;
        boolean first = true;
        final float[] p = new float[12];
        float u0, v0, u1, v1, nx, ny, nz;
        int rgb;

        Sink(StringBuilder out) { this.out = out; }

        @Override
        public void vertex(float x, float y, float z, float r, float g, float b, float a, float u, float v, int overlay, int light,
                           float nx, float ny, float nz) {
            p[k * 3] = x * 16; p[k * 3 + 1] = y * 16; p[k * 3 + 2] = z * 16;
            if (k == 0) { u0 = u; v0 = v; this.nx = nx; this.ny = ny; this.nz = nz;
                rgb = Math.round(r * 255) << 16 | Math.round(g * 255) << 8 | Math.round(b * 255); }
            if (k == 2) { u1 = u; v1 = v; }
            if (++k < 4) return;
            k = 0;
            quad(p, u0, v0, u1, v1, rgb, this.nx, this.ny, this.nz);
        }

        void quad(float[] p, float u0, float v0, float u1, float v1, int rgb, float nx, float ny, float nz) {
            out.append(first ? "" : ",").append("{\"p\":[");
            for (int i = 0; i < 12; i++) out.append(i > 0 ? "," : "").append(p[i]);
            out.append("],\"uv\":[").append(u0).append(',').append(v0).append(',').append(u1).append(',').append(v1)
                    .append("],\"rgb\":").append(rgb).append(",\"n\":[").append(nx).append(',').append(ny).append(',').append(nz).append("]}");
            first = false;
        }

        /** A grey block box, blocks. */
        void box(float x0, float y0, float z0, float x1, float y1, float z1, int rgb) {
            float u = BodyBaker.WHITE_U, v = BodyBaker.WHITE_V;
            float[][] faces = {
                    {x0, y1, z0, x0, y0, z0, x0, y0, z1, x0, y1, z1, -1, 0, 0},
                    {x1, y1, z1, x1, y0, z1, x1, y0, z0, x1, y1, z0, 1, 0, 0},
                    {x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, 0, 1, 0},
                    {x1, y1, z0, x1, y0, z0, x0, y0, z0, x0, y1, z0, 0, 0, -1},
                    {x0, y1, z1, x0, y0, z1, x1, y0, z1, x1, y1, z1, 0, 0, 1}};
            for (float[] f : faces) {
                float[] q = new float[12];
                for (int i = 0; i < 12; i++) q[i] = f[i] * 16;
                quad(q, u, v, u, v, rgb, f[12], f[13], f[14]);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        BodyPool pool = pool();
        BakedBody dweller = BakeCache.bake(pool, new BloomKind(BloomStrain.DWELLER, 2, 0).stamp(7), true);
        BakedBody bulwark = BakeCache.bake(pool, new BloomKind(BloomStrain.BULWARK, 3, 0).stamp(7), true);
        StringBuilder out = new StringBuilder("[");
        if (args.length > 1 && args[1].equals("knees")) {
            KNEES = true;
            knees(out, dweller, bulwark);
            out.append("]");
            Files.writeString(Path.of(args[0]), out);
            return;
        }
        World stair = new World();
        stair.stepTop = 0.5;
        // Its right foot (body +X; world -X when it faces +Z) on the step.
        panel(out, "stairs: clip only", dweller, ClipSet.IDLE_STAND, 0, stair, false, 0);
        panel(out, "stairs: hero (foot planted)", dweller, ClipSet.IDLE_STAND, 0, stair, true, 0);
        World dip = new World();
        dip.stepTop = 0.5;
        dip.stepX = 0.02;
        panel(out, "walking up: clip only", dweller, ClipSet.WALK, 0.25f, dip, false, 0);
        panel(out, "walking up: hero", dweller, ClipSet.WALK, 0.25f, dip, true, 0);
        World wall = new World();
        wall.wallX = -0.3;
        wall.wallTop = 3;
        panel(out, "beside a wall: clip only", bulwark, ClipSet.IDLE_SWAY, 0.3f, wall, false, 0);
        panel(out, "beside a wall: hero (arm folds in)", bulwark, ClipSet.IDLE_SWAY, 0.3f, wall, true, 0);
        World open = new World();
        panel(out, "lunge: clip only", dweller, ClipSet.LUNGE, 0.5f, open, false, 0);
        panel(out, "lunge: hero (reaches for the chest)", dweller, ClipSet.LUNGE, 0.5f, open, true, 0);
        // Wounds: three blows (chest, left arm, head) and the right arm lost.
        int[] hits = {AgentEvents.hit(0, 1, 20, 5), AgentEvents.hit(AgentEvents.LOST_ARM_L, 6, 18, 3), AgentEvents.hit(0, 0, 27, 5)};
        BakedBody carved = HeroCarve.carve(dweller, hits, AgentEvents.LOST_ARM_R, 1);
        panelBody(out, "wounds: crowd (stump box, no cuts)", dweller, AgentEvents.LOST_ARM_R);
        panelBody(out, "wounds: hero (carved, carved socket)", carved, AgentEvents.LOST_ARM_R | BodyEmitter.NO_STUMP);
        out.append("]");
        Files.writeString(Path.of(args[0]), out);
    }

    static boolean firstPanel = true;
    static boolean KNEES;

    /** Round 2 (R2): knee stills, the hero layer only, side on. Printed flexion: + = knee bends forward, - = backwards. */
    static void knees(StringBuilder out, BakedBody dweller, BakedBody bulwark) {
        World slab = new World();
        slab.stepTop = 0.5;
        panel(out, "foot on slab", dweller, ClipSet.IDLE_STAND, 0, slab, true, 0);
        World up = new World();
        up.stepTop = 0.5;
        up.stepX = 0.02;
        panel(out, "walk up slab", dweller, ClipSet.WALK, 0.25f, up, true, 0);
        World front = new World();
        front.frontZ = 0.05;
        front.frontTop = 0.25;
        panel(out, "sprint onto step", dweller, ClipSet.SPRINT, 0f, front, true, 0);
        World front2 = new World();
        front2.frontZ = 0.05;
        front2.frontTop = 0.5;
        panel(out, "step onto slab", bulwark, ClipSet.WALK, 0.5f, front2, true, 0);
        World ledge = new World();
        ledge.frontZ = 0.05;
        ledge.frontTop = -0.3;
        panel(out, "walk off ledge", dweller, ClipSet.WALK, 0.5f, ledge, true, 0);
        World limp = new World();
        limp.stepTop = 0.5;
        panel(out, "limp onto slab", bulwark, ClipSet.LIMP, 0.6f, limp, true, 0);
    }

    /** Signed knee flexion of foot f in degrees (sign by the pelvis right axis, as LegIk). */
    static float knee(BakedBody b, HeroRig r, float[] world, int f) {
        int up = r.legUpper(f), lo = r.legLower(f);
        if (up < 0 || lo < 0) return Float.NaN;
        int root = 0;
        for (int p = 0; p < b.parts; p++) if (b.parent[p] < 0) { root = p; break; }
        float fx = world[root * 12], fy = world[root * 12 + 4], fz = world[root * 12 + 8];
        float[] s = new float[3];
        r.sole(f, s);
        float[] w = new float[3];
        com.jams.relicforge.core.crowd.hero.Rigid.point(world, lo, s[0], s[1], s[2], w, 0);
        float hx = world[up * 12 + 3], hy = world[up * 12 + 7], hz = world[up * 12 + 11];
        float kx = world[lo * 12 + 3], ky = world[lo * 12 + 7], kz = world[lo * 12 + 11];
        float ax = kx - hx, ay = ky - hy, az = kz - hz, bx = w[0] - kx, by = w[1] - ky, bz = w[2] - kz;
        double c = (ax * bx + ay * by + az * bz) / Math.max(1e-6, Math.sqrt((ax * ax + ay * ay + az * az) * (bx * bx + by * by + bz * bz)));
        float ang = (float) Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, c))));
        float ux = w[0] - hx, uy = w[1] - hy, uz = w[2] - hz;
        float ul = (float) Math.max(1e-6, Math.sqrt(ux * ux + uy * uy + uz * uz));
        ux /= ul; uy /= ul; uz /= ul;
        float dd = ax * ux + ay * uy + az * uz;
        float px = fy * uz - fz * uy, py = fz * ux - fx * uz, pz = fx * uy - fy * ux;
        return (ax - ux * dd) * px + (ay - uy * dd) * py + (az - uz * dd) * pz >= 0 ? ang : -ang;
    }

    static void panel(StringBuilder out, String title, BakedBody b, int clip, float phase, World w, boolean hero, int lost) {
        float[] world = new float[b.parts * 12];
        CrowdBodies cb = new CrowdBodies();
        int s = cb.add(1, 2);
        cb.px[s] = 0; cb.py[s] = 0; cb.pz[s] = 0;
        cb.pyaw[s] = (float) (Math.PI / 2);
        cb.d2[s] = 4;
        if (clip == ClipSet.LUNGE) { cb.shot[s] = (byte) ClipSet.LUNGE; }
        HeroSet set = new HeroSet();
        for (int i = 0; i <= 30; i++) {
            set.begin(i);
            if (clip == ClipSet.LUNGE) cb.shotT[s] = i - 5;   // 5 ticks into the lunge every frame
            Pose.compute(b, b.clips, clip, phase, world);
            if (hero) set.adjust(cb, s, b, world, clip, i);
            set.tick(w, i);
        }
        if (hero && KNEES) {
            var r = set.rig(1);
            title = String.format("%s  %+.0f/%+.0f", title, knee(b, r, world, 0), knee(b, r, world, 1));
        }
        if (hero) {
            var r = set.rig(1);
            System.out.printf("%s: arm steps %d/%d head %d drop %.2f px ground %.2f/%.2f knees %.1f/%.1f deg%n", title, r.armStep(0),
                    r.armStep(1), r.headStep(), r.drop, r.ground(0), r.ground(1), knee(b, r, world, 0), knee(b, r, world, 1));
        }
        Sink sink = start(out, title, b, Governor.FULL);
        new BodyEmitter().body(sink, b, Governor.FULL, world, 0, 0, 0, (float) (Math.PI / 2), 0xF000F0, 0, 1, lost, false, true);
        if (w.stepTop > 0) sink.box(-1.2f, -1, -0.6f, (float) w.stepX, (float) w.stepTop, 0.25f, 0x8A8A8A);
        if (w.frontZ < 99) {
            float lo = (float) Math.min(0, w.frontTop);
            sink.box(-1.2f, -1, -0.6f, 1.2f, lo, (float) Math.min(0.25, w.frontZ), 0x6A6A6A);
            sink.box(-1.2f, -1, (float) w.frontZ, 1.2f, (float) w.frontTop, 1.0f, 0x8A8A8A);
            if (w.frontTop < 0) sink.box(-1.2f, -1, -0.6f, 1.2f, 0, (float) w.frontZ, 0x6A6A6A);
        } else {
            sink.box(-1.2f, -1, -0.6f, 1.2f, 0, 0.25f, 0x6A6A6A);
        }
        if (w.wallTop > 0) sink.box(-1.2f, 0, -0.6f, (float) w.wallX, 2.2f, 0.6f, 0x9A9AA6);
        out.append("]}");
    }

    static void panelBody(StringBuilder out, String title, BakedBody b, int lost) {
        float[] world = new float[b.parts * 12];
        Pose.compute(b, b.clips, ClipSet.IDLE_STAND, 0, world);
        Sink sink = start(out, title, b, Governor.FULL);
        new BodyEmitter().body(sink, b, Governor.FULL, world, 0, 0, 0, (float) (Math.PI / 2), 0xF000F0, 0, 1, lost, false, true);
        out.append("]}");
    }

    static Sink start(StringBuilder out, String title, BakedBody b, int tier) {
        if (!firstPanel) out.append(',');
        firstPanel = false;
        out.append("{\"title\":\"").append(title).append("\",\"quads\":[");
        return new Sink(out);
    }
}
