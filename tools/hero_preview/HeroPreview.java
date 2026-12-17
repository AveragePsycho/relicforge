import com.jams.relicforge.client.crowd.hero.HeroCarve;
import com.jams.relicforge.core.bake.BakeCache;
import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.BodyBaker;
import com.jams.relicforge.core.bake.ClipSet;
import com.jams.relicforge.core.bake.Pose;
import com.jams.relicforge.core.crowd.BodyEmitter;
import com.jams.relicforge.core.crowd.CrowdBodies;
import com.jams.relicforge.core.crowd.Governor;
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

        @Override
        public double ground(double x, double y, double z, double down) {
            double g = x < stepX ? stepTop : 0;
            return g <= y + 1e-4 && g >= y - down ? g : Double.NaN;
        }

        @Override
        public boolean solid(double x, double y, double z) {
            return y < (x < stepX ? stepTop : 0) || x < wallX && y < wallTop;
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
        if (hero) {
            var r = set.rig(1);
            System.out.printf("%s: arm steps %d/%d head %d drop %.2f px ground %.2f/%.2f%n", title, r.armStep(0), r.armStep(1),
                    r.headStep(), r.drop, r.ground(0), r.ground(1));
        }
        Sink sink = start(out, title, b, Governor.FULL);
        new BodyEmitter().body(sink, b, Governor.FULL, world, 0, 0, 0, (float) (Math.PI / 2), 0xF000F0, 0, 1, lost, false, true);
        if (w.stepTop > 0) sink.box(-1.2f, -1, -0.6f, (float) w.stepX, (float) w.stepTop, 0.25f, 0x8A8A8A);
        sink.box(-1.2f, -1, -0.6f, 1.2f, 0, 0.25f, 0x6A6A6A);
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
