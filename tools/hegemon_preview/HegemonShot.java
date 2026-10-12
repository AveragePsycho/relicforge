package com.jams.relicforge.client.blight;

import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.hegemon.HegemonBoxes;
import com.jams.relicforge.core.blight.hegemon.HegemonGen;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome;
import com.jams.relicforge.core.blight.hegemon.HegemonPose;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Offline shot of a Hegemon as the game draws it: runs HegemonRenderer's own chitin and light passes into a vertex
 * catcher (no game, no GL) and rasterises the quads with a depth buffer. Its boxes are the same ones the renderer
 * would hand Minecraft, so a shape wrong here is wrong in game.
 *
 * <p>Args: {@code out.png seed strain class|any time expose [tier]} or {@code sheet out.png class strain count}.
 */
public final class HegemonShot {
    /** A caught quad: 4 corners (x, y, z), its colour, whether it's lit (full bright), its normal. */
    record Quad(float[] p, float r, float g, float b, boolean lit, float nx, float ny, float nz) {}

    static final class Catcher implements VertexConsumer {
        final List<Quad> out;
        final boolean lit;
        final float[] p = new float[12];
        int n;
        float r, g, b, nx, ny, nz;

        Catcher(List<Quad> out, boolean lit) {
            this.out = out;
            this.lit = lit;
        }

        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            p[n * 3] = (float) x;
            p[n * 3 + 1] = (float) y;
            p[n * 3 + 2] = (float) z;
            return this;
        }

        @Override
        public VertexConsumer color(int r, int g, int b, int a) {
            this.r = r / 255f;
            this.g = g / 255f;
            this.b = b / 255f;
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            nx = x;
            ny = y;
            nz = z;
            return this;
        }

        @Override
        public void endVertex() {
            if (++n == 4) {
                out.add(new Quad(p.clone(), r, g, b, lit, nx, ny, nz));
                n = 0;
            }
        }

        @Override
        public void defaultColor(int r, int g, int b, int a) {}

        @Override
        public void unsetDefaultColor() {}
    }

    static List<Quad> draw(HegemonGenome g, double time, double expose, int tier) {
        return draw(g, HegemonPose.at(g, expose > 0 ? HegemonPose.Act.EXPOSE : HegemonPose.Act.REST, expose, time), time, tier);
    }

    static List<Quad> draw(HegemonGenome g, List<HegemonPose.Posed> posed, double time, int tier) {
        boolean[] alive = HegemonBoxes.alive(g.parts(), null);
        float[] c = {((g.aspect().colour >> 16) & 255) / 255f, ((g.aspect().colour >> 8) & 255) / 255f, (g.aspect().colour & 255) / 255f};
        List<Quad> quads = new ArrayList<>();
        PoseStack pose = new PoseStack();
        HegemonRenderer.Draw chitin = new HegemonRenderer.Draw(pose, new Catcher(quads, false), tier, 0xF000F0, 0, (float) time, c);
        chitin.sym = g.symmetry();
        for (HegemonPose.Posed p : posed) if (alive[p.index()] && !chitin.over(p.part())) HegemonRenderer.chitin(chitin, p);
        HegemonRenderer.Draw lit = new HegemonRenderer.Draw(pose, new Catcher(quads, true), tier, 0xF000F0, 0, (float) time, c);
        lit.boxes = chitin.boxes;
        lit.sym = g.symmetry();
        for (HegemonPose.Posed p : posed) if (alive[p.index()] && !lit.over(p.part())) HegemonRenderer.lit(lit, p);
        System.out.println(g.name() + " " + g.locomotion() + ": " + lit.boxes + " boxes, " + quads.size() + " quads (tier " + tier + ")");
        return quads;
    }

    /** Draws quads into {@code img}'s square at (ox, oy, size), looking from yaw 35, pitch 25, fitted to {@code fit} blocks. */
    static void raster(List<Quad> quads, BufferedImage img, int ox, int oy, int size, double fit) {
        double yaw = Math.toRadians(35), pitch = Math.toRadians(25);
        double cy = Math.cos(yaw), sy = Math.sin(yaw), cp = Math.cos(pitch), sp = Math.sin(pitch);
        double scale = size / fit;
        float[] depth = new float[size * size];
        java.util.Arrays.fill(depth, Float.NEGATIVE_INFINITY);
        double lx = -0.4, ly = 0.8, lz = 0.45, ll = Math.sqrt(lx * lx + ly * ly + lz * lz);
        for (Quad q : quads) {
            double[] sx = new double[4], syy = new double[4], sz = new double[4];
            for (int i = 0; i < 4; i++) {
                double x = q.p()[i * 3], y = q.p()[i * 3 + 1] - fit * 0.42, z = q.p()[i * 3 + 2];
                double rx = x * cy - z * sy, rz = x * sy + z * cy;
                double ry = y * cp - rz * sp, d = y * sp + rz * cp;
                sx[i] = size / 2.0 + rx * scale;
                syy[i] = size / 2.0 - ry * scale;
                sz[i] = (float) -d;
            }
            int rgb;
            if (q.lit()) {
                rgb = new Color(Math.min(1, q.r()), Math.min(1, q.g()), Math.min(1, q.b())).getRGB();
            } else {
                double nl = Math.sqrt(q.nx() * q.nx() + q.ny() * q.ny() + q.nz() * q.nz());
                double lam = nl < 1e-6 ? 0.6 : Math.max(0, (q.nx() * lx + q.ny() * ly + q.nz() * lz) / (nl * ll));
                double s = 0.55 + 0.9 * lam;
                rgb = new Color((float) Math.min(1, q.r() * s + 0.02), (float) Math.min(1, q.g() * s + 0.02), (float) Math.min(1, q.b() * s + 0.03)).getRGB();
            }
            tri(img, depth, ox, oy, size, sx, syy, sz, 0, 1, 2, rgb);
            tri(img, depth, ox, oy, size, sx, syy, sz, 0, 2, 3, rgb);
        }
    }

    private static void tri(BufferedImage img, float[] depth, int ox, int oy, int size, double[] x, double[] y, double[] z, int a, int b, int c, int rgb) {
        int minX = (int) Math.max(0, Math.floor(Math.min(x[a], Math.min(x[b], x[c]))));
        int maxX = (int) Math.min(size - 1, Math.ceil(Math.max(x[a], Math.max(x[b], x[c]))));
        int minY = (int) Math.max(0, Math.floor(Math.min(y[a], Math.min(y[b], y[c]))));
        int maxY = (int) Math.min(size - 1, Math.ceil(Math.max(y[a], Math.max(y[b], y[c]))));
        double area = (x[b] - x[a]) * (y[c] - y[a]) - (x[c] - x[a]) * (y[b] - y[a]);
        if (Math.abs(area) < 1e-9) return;
        for (int py = minY; py <= maxY; py++) {
            for (int px = minX; px <= maxX; px++) {
                double fx = px + 0.5, fy = py + 0.5;
                double w0 = ((x[b] - fx) * (y[c] - fy) - (x[c] - fx) * (y[b] - fy)) / area;
                double w1 = ((x[c] - fx) * (y[a] - fy) - (x[a] - fx) * (y[c] - fy)) / area;
                double w2 = 1 - w0 - w1;
                if (w0 < 0 || w1 < 0 || w2 < 0) continue;
                float d = (float) -(w0 * z[a] + w1 * z[b] + w2 * z[c]);
                int i = py * size + px;
                if (d <= depth[i]) continue;
                depth[i] = d;
                img.setRGB(ox + px, oy + py, rgb);
            }
        }
    }

    static BufferedImage canvas(int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D gr = img.createGraphics();
        gr.setColor(new Color(0x9AA7B8));
        gr.fillRect(0, 0, w, h);
        gr.dispose();
        return img;
    }

    static double fit(HegemonGenome g) {
        double[] b = HegemonGen.bounds(g);
        double m = 0;
        for (double v : b) m = Math.max(m, Math.abs(v));
        return Math.max(12, m * 1.6);
    }

    static void label(BufferedImage img, int x, int y, String s) {
        Graphics2D gr = img.createGraphics();
        gr.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
        gr.setColor(new Color(0x1A1622));
        gr.drawString(s, x + 6, y + 16);
        gr.dispose();
    }

    /** A body with parts cut, coming apart, its blueprint, assembling: the four looks of a fight and its Rewrite. */
    static void rewrite(String out, long seed, int strain, String cls) throws Exception {
        HegemonGenome g = HegemonGen.generate(seed, strain, Aspect.HOLLOW, cls.equals("any") ? null : HegemonGenome.Locomotion.valueOf(cls.toUpperCase()));
        com.jams.relicforge.core.blight.hegemon.HegemonHealth h = new com.jams.relicforge.core.blight.hegemon.HegemonHealth(g, 10000, 10000);
        int cut = 0;
        for (int i = 1; i < g.parts().size() && cut < 2; i++) {
            var p = g.parts().get(i);
            if (p.kind() != com.jams.relicforge.core.blight.hegemon.HegemonPart.Kind.SPAR || p.has(com.jams.relicforge.core.blight.hegemon.HegemonPart.BUDDED) || p.parent() != 0) continue;
            while (h.alive()[i]) h.hit(i, 50, false);
            cut++;
        }
        boolean[] alive = h.alive();
        float[] c = {((g.aspect().colour >> 16) & 255) / 255f, ((g.aspect().colour >> 8) & 255) / 255f, (g.aspect().colour & 255) / 255f};
        var next = HegemonGen.regrow(seed + 1, strain, Aspect.HOLLOW, g.locomotion(), new HegemonGen.Limits((int) Math.ceil(h.standing() * 1.3), h.coresStanding(), 1));
        BufferedImage img = canvas(4 * 500, 500);
        String[] names = {"two limbs cut", "coming apart", "blueprint (" + next.parts().size() + " parts)", "assembling"};
        for (int panel = 0; panel < 4; panel++) {
            HegemonGenome body = panel < 2 ? g : next;
            List<HegemonPose.Posed> posed = HegemonPose.at(body, HegemonPose.Act.REST, 0, 60);
            if (panel == 1) posed = HegemonPose.unspool(posed, 0.6);
            if (panel == 3) posed = HegemonPose.unspool(posed, 0.4);
            boolean[] live = panel < 2 ? alive : HegemonBoxes.alive(body.parts(), null);
            List<Quad> quads = new ArrayList<>();
            PoseStack pose = new PoseStack();
            if (panel == 2) {
                HegemonRenderer.Draw ghost = new HegemonRenderer.Draw(pose, new Catcher(quads, true), 0, 0xF000F0, 0, 60, c);
                for (HegemonPose.Posed p : posed) HegemonRenderer.ghost(ghost, p, 1);
            } else {
                HegemonRenderer.Draw chitin = new HegemonRenderer.Draw(pose, new Catcher(quads, false), 0, 0xF000F0, 0, 60, c);
                for (HegemonPose.Posed p : posed) if (live[p.index()]) HegemonRenderer.chitin(chitin, p);
                HegemonRenderer.Draw lit = new HegemonRenderer.Draw(pose, new Catcher(quads, true), 0, 0xF000F0, 0, 60, c);
                for (HegemonPose.Posed p : posed) if (live[p.index()]) HegemonRenderer.lit(lit, p);
            }
            raster(quads, img, panel * 500, 0, 500, fit(g) * 1.3);
            label(img, panel * 500, 0, g.name() + ": " + names[panel]);
        }
        ImageIO.write(img, "png", new File(out));
    }

    /** A Strider walking: frames {@code every} ticks apart, its feet planted in the world as its body passes over. */
    static void walk(String out, long seed, int strain, boolean cutTwo) throws Exception {
        HegemonGenome g = HegemonGen.generate(seed, strain, Aspect.HOLLOW, HegemonGenome.Locomotion.STRIDER);
        long[] bits = HegemonBoxes.all(g.parts().size());
        if (cutTwo) {
            List<Integer> shins = com.jams.relicforge.core.blight.hegemon.HegemonGait.shins(g, null);
            for (int i = 0; i < Math.min(2, shins.size() - 1); i++) {
                int t = g.parts().get(shins.get(i)).parent();
                bits[t / 64] &= ~(1L << (t % 64));
            }
        }
        boolean[] alive = HegemonBoxes.alive(g.parts(), bits);
        var gait = com.jams.relicforge.core.blight.hegemon.HegemonGait.class;
        com.jams.relicforge.core.blight.hegemon.V3 o = com.jams.relicforge.core.blight.hegemon.V3.ZERO;
        double yaw = -90; // its body's +z (its front) along world +x
        var feet = com.jams.relicforge.core.blight.hegemon.HegemonGait.plant(g, o, yaw, (x, z) -> 0.0);
        double speed = Math.max(0.0, com.jams.relicforge.core.blight.hegemon.HegemonGait.speed(g, alive));
        var v = new com.jams.relicforge.core.blight.hegemon.V3(speed, 0, 0);
        float[] c = {((g.aspect().colour >> 16) & 255) / 255f, ((g.aspect().colour >> 8) & 255) / 255f, (g.aspect().colour & 255) / 255f};
        int frames = 6, every = 12, cell = 420;
        BufferedImage img = canvas(frames * cell, cell);
        long t = 0;
        for (int fr = 0; fr < frames; fr++) {
            for (int k = 0; k < every; k++, t++) {
                o = o.add(v);
                feet = com.jams.relicforge.core.blight.hegemon.HegemonGait.step(g, alive, feet, o, yaw, v, t, (x, z) -> 0.0);
            }
            double[] list = com.jams.relicforge.core.blight.hegemon.HegemonGait.list(g, alive);
            boolean kneel = com.jams.relicforge.core.blight.hegemon.HegemonGait.kneels(g, alive);
            var stance = new HegemonPose.Stance(com.jams.relicforge.core.blight.hegemon.HegemonGait.inBody(feet, o, yaw, t, 1.8),
                    new com.jams.relicforge.core.blight.hegemon.V3(list[0], 0, list[1]), list[2], Double.NaN, 1);
            List<HegemonPose.Posed> posed = HegemonPose.at(g, kneel ? HegemonPose.Act.EXPOSE : HegemonPose.Act.REST, kneel ? 1 : 0, t, stance);
            List<Quad> quads = new ArrayList<>();
            PoseStack pose = new PoseStack();
            HegemonRenderer.Draw chitin = new HegemonRenderer.Draw(pose, new Catcher(quads, false), 0, 0xF000F0, 0, t, c);
            for (HegemonPose.Posed p : posed) if (alive[p.index()]) HegemonRenderer.chitin(chitin, p);
            HegemonRenderer.Draw lit = new HegemonRenderer.Draw(pose, new Catcher(quads, true), 0, 0xF000F0, 0, t, c);
            for (HegemonPose.Posed p : posed) if (alive[p.index()]) HegemonRenderer.lit(lit, p);
            // A ground grid under it, fixed in the world (moving back as it walks forward), so planted feet show.
            for (int gx = -12; gx <= 12; gx += 2) {
                for (int gz = -12; gz <= 12; gz += 2) {
                    var wpt = com.jams.relicforge.core.blight.hegemon.HegemonGait.toBody(new com.jams.relicforge.core.blight.hegemon.V3(Math.round(o.x() / 2) * 2 + gx, 0, gz), o, yaw);
                    float x = (float) wpt.x(), z = (float) wpt.z();
                    quads.add(new Quad(new float[]{x - 0.08f, 0, z - 0.08f, x + 0.08f, 0, z - 0.08f, x + 0.08f, 0, z + 0.08f, x - 0.08f, 0, z + 0.08f}, 0.3f, 0.3f, 0.35f, true, 0, 1, 0));
                }
            }
            raster(quads, img, fr * cell, 0, cell, fit(g) * 1.1);
            label(img, fr * cell, 0, g.name() + " t=" + t + (kneel ? " (kneeling)" : ""));
        }
        ImageIO.write(img, "png", new File(out));
    }

    /**
     * A Coil or Roller in motion, reckoned the way the entity does (rf200): it eases up to speed, slows and stops (a
     * Roller then rocks upright and opens). Two rows of frames {@code every} ticks apart, from a late world clock.
     */
    static void motion(String out, long seed, int strain, String cls) throws Exception {
        HegemonGenome g = HegemonGen.generate(seed, strain, Aspect.HOLLOW, HegemonGenome.Locomotion.valueOf(cls.toUpperCase()));
        boolean roller = g.locomotion() == HegemonGenome.Locomotion.ROLLER;
        double speed = Math.max(1e-3, com.jams.relicforge.core.blight.hegemon.HegemonGait.speed(g, HegemonBoxes.alive(g.parts(), null)));
        int frames = 16, cols = 8, every = 8, cell = 300;
        BufferedImage img = canvas(cols * cell, 2 * cell);
        double vel = 0, pace = 0, wave = 0, roll = 0, open = -1;
        long t0 = 3_000_000, t = t0;
        for (int fr = 0; fr < frames; fr++) {
            for (int k = 0; k < every; k++, t++) {
                long at = t - t0;
                double want = at < 60 ? speed : 0; // it goes, then stops
                vel += Math.max(-speed * 0.05, Math.min(speed * 0.05, want - vel));
                pace += (Math.min(1, vel / speed) - pace) * 0.15;
                wave += 0.06 + 0.12 * pace;
                roll += vel / (com.jams.relicforge.core.blight.hegemon.Hegemon.span(strain) * 0.3 + 1);
                if (roller && open < 0 && at >= 60 && vel < 0.01) open = t;
            }
            double f = open < 0 ? 0 : Math.min(1, (t - open) / 30.0), ex = f * f * (3 - 2 * f);
            var stance = new HegemonPose.Stance(java.util.Map.of(), com.jams.relicforge.core.blight.hegemon.V3.X, 0, roller ? roll : Double.NaN, pace, roller ? Double.NaN : wave);
            var posed = HegemonPose.at(g, ex > 0 ? HegemonPose.Act.EXPOSE : HegemonPose.Act.REST, ex, t, stance);
            raster(draw(g, posed, t, 0), img, (fr % cols) * cell, (fr / cols) * cell, cell, fit(g));
            label(img, (fr % cols) * cell, (fr / cols) * cell, String.format("t+%d pace %.2f%s", t - t0, pace, ex > 0 ? String.format(" open %.2f", ex) : ""));
        }
        ImageIO.write(img, "png", new File(out));
    }

    public static void main(String[] a) throws Exception {
        if (a[0].equals("motion")) {
            motion(a[1], Long.parseLong(a[2]), Integer.parseInt(a[3]), a[4]);
            return;
        }
        if (a[0].equals("walk")) {
            walk(a[1], Long.parseLong(a[2]), Integer.parseInt(a[3]), a.length > 4 && a[4].equals("cut"));
            return;
        }
        if (a[0].equals("rewrite")) {
            rewrite(a[1], Long.parseLong(a[2]), Integer.parseInt(a[3]), a[4]);
            return;
        }
        if (a[0].equals("constructs")) {
            // Annex Constructs (part 5, step 4c) at one strain, all at one scale, a person (1.8 tall) beside each.
            int strain = Integer.parseInt(a[2]), count = Integer.parseInt(a[3]), cols = 4, cell = 360;
            int rows = (count + cols - 1) / cols;
            BufferedImage img = canvas(cols * cell, rows * cell);
            for (int i = 0; i < count; i++) {
                long seed = 4000 + i * 7919L;
                var plan = com.jams.relicforge.core.blight.annex.ConstructPlan.of(seed, strain);
                HegemonGenome g = plan.genome();
                List<Quad> quads = draw(g, 60 + i * 13, 0, 0);
                float x = (float) (plan.span() / 2 + 1);
                quads.add(new Quad(new float[]{x, 0, -0.3f, x, 0, 0.3f, x, 1.8f, 0.3f, x, 1.8f, -0.3f}, 0.85f, 0.6f, 0.3f, true, 1, 0, 0));
                quads.add(new Quad(new float[]{x - 0.3f, 0, 0, x + 0.3f, 0, 0, x + 0.3f, 1.8f, 0, x - 0.3f, 1.8f, 0}, 0.85f, 0.6f, 0.3f, true, 0, 0, 1));
                raster(quads, img, (i % cols) * cell, (i / cols) * cell, cell, 12);
                label(img, (i % cols) * cell, (i / cols) * cell, g.locomotion().name().toLowerCase() + " " + seed + ": "
                        + plan.moves().stream().map(o -> o.move().name().toLowerCase()).toList());
            }
            ImageIO.write(img, "png", new File(a[1]));
            return;
        }
        if (a[0].equals("sheet")) {
            String cls = a[2];
            int strain = Integer.parseInt(a[3]), count = Integer.parseInt(a[4]), cols = 4, cell = 360;
            int rows = (count + cols - 1) / cols;
            BufferedImage img = canvas(cols * cell, rows * cell);
            for (int i = 0; i < count; i++) {
                long seed = 1000 + i * 7919L;
                HegemonGenome g = HegemonGen.generate(seed, strain, Aspect.values()[i % Aspect.values().length],
                        cls.equals("any") ? null : HegemonGenome.Locomotion.valueOf(cls.toUpperCase()));
                raster(draw(g, 60 + i * 13, 0, 0), img, (i % cols) * cell, (i / cols) * cell, cell, fit(g));
                label(img, (i % cols) * cell, (i / cols) * cell, g.name() + " (" + g.locomotion().name().toLowerCase() + ", " + seed + ")");
            }
            ImageIO.write(img, "png", new File(a[1]));
            return;
        }
        long seed = Long.parseLong(a[1]);
        int strain = Integer.parseInt(a[2]);
        HegemonGenome g = HegemonGen.generate(seed, strain, Aspect.HOLLOW, a[3].equals("any") ? null : HegemonGenome.Locomotion.valueOf(a[3].toUpperCase()));
        double time = Double.parseDouble(a[4]), expose = Double.parseDouble(a[5]);
        BufferedImage img = canvas(3 * 600, 600);
        for (int tier = 0; tier < 3; tier++) {
            raster(draw(g, time, expose, tier), img, tier * 600, 0, 600, fit(g));
            label(img, tier * 600, 0, g.name() + (tier == 0 ? " near" : tier == 1 ? " mid" : " far"));
        }
        ImageIO.write(img, "png", new File(a[0]));
    }
}
