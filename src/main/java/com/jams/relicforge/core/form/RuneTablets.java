package com.jams.relicforge.core.form;

import java.util.ArrayList;
import java.util.List;

/**
 * The thought form (rf87): no body at all, only what a mind holds up. Stone tablets carved with glowing
 * runes turn in two slow rings at chest and hip height round where the body would be, a crown tablet
 * floats where the face was, and loose pebbles hang in the air under it as it hovers. Tablets swing
 * out on turns and lag behind when it moves; a blow knocks them spinning before they settle back.
 */
public final class RuneTablets extends FormBody {
    private static final double W = 0.22, H = 0.3, T = 0.05;

    private final List<Tablet> tablets = new ArrayList<>();
    private final List<Tablet> pebbles = new ArrayList<>();
    private final int stone, stoneDark, rune;

    RuneTablets(long seed, int primary, int secondary, int highlight) {
        super(seed, primary, secondary, highlight);
        this.stone = mix(0x8C8A86, primary, 0.12);
        this.stoneDark = shade(stone, 0.7);
        this.rune = mix(highlight, 0xFFFFFF, 0.25);
        for (int i = 0; i < 4; i++) tablets.add(new Tablet(1.12, 0.44, i * Math.PI / 2, 0.018));
        for (int i = 0; i < 3; i++) tablets.add(new Tablet(0.58, 0.38, i * Math.PI * 2 / 3 + 0.5, -0.024));
        Tablet crown = new Tablet(BodyFrame.HEAD, 0.0, 0, 0);
        crown.crown = true;
        tablets.add(crown);
        for (Tablet t : tablets) t.carve(random);
        for (int i = 0; i < 6; i++) {
            Tablet p = new Tablet(-0.15 - random.nextDouble() * 0.25, 0.25 + random.nextDouble() * 0.3,
                    random.nextDouble() * Math.PI * 2, 0.01 + random.nextDouble() * 0.02);
            p.size = 0.018 + random.nextDouble() * 0.022;
            pebbles.add(p);
        }
    }

    @Override
    protected void step(BodyFrame b, FormWorld world) {
        for (Tablet t : tablets) t.follow(b, age, world);
        for (Tablet p : pebbles) p.follow(b, age, world);
    }

    @Override
    public void impulse(double[] at, double strength) {
        for (Tablet t : tablets) {
            double[] d = sub(t.pos, at);
            double l = len(d);
            double k = strength * 0.3 * Math.max(0, 1 - l / 1.5);
            if (k <= 0) continue;
            t.vel = add(t.vel, scale(norm(d), k));
            t.spin += k * 2.5 * (random.nextBoolean() ? 1 : -1);
        }
    }

    @Override
    public void draw(MeshSink sink, double partial) {
        if (presence <= 0.02) return;
        for (int i = 0; i < tablets.size(); i++) {
            Tablet t = tablets.get(i);
            // Gathering, tablets arrive one after another; leaving, they drop away in turn.
            double own = Math.max(0, Math.min(1, presence * tablets.size() - (leaving >= 0 ? tablets.size() - 1 - i : i) * 0.6));
            if (own <= 0.02) continue;
            t.draw(sink, partial, own, stone, stoneDark, rune);
        }
        for (Tablet p : pebbles) p.drawPebble(sink, partial, presence, stoneDark);
    }

    private static final class Tablet {
        final double height, radius, start, speed;
        boolean crown;
        double size = 1;
        double[] pos, last, vel = v(0, 0, 0);
        double facing, lastFacing, spin, tilt, lastTilt;
        /** Rune strokes on the face, as pairs of grid points (3 wide, 4 high). */
        final List<int[]> strokes = new ArrayList<>();

        Tablet(double height, double radius, double start, double speed) {
            this.height = height;
            this.radius = radius;
            this.start = start;
            this.speed = speed;
        }

        void carve(java.util.Random r) {
            int n = 3 + r.nextInt(3);
            int x = r.nextInt(3), y = r.nextInt(4);
            for (int i = 0; i < n; i++) {
                int nx = Math.max(0, Math.min(2, x + r.nextInt(3) - 1)), ny = Math.max(0, Math.min(3, y + r.nextInt(3) - 1));
                if (nx == x && ny == y) ny = (ny + 1) % 4;
                strokes.add(new int[]{x, y, nx, ny});
                if (r.nextDouble() < 0.7) {
                    x = nx;
                    y = ny;
                } else {
                    x = r.nextInt(3);
                    y = r.nextInt(4);
                }
            }
        }

        void follow(BodyFrame b, int age, FormWorld world) {
            double a = start + age * speed;
            double bob = Math.sin(age * 0.07 + start * 3) * 0.04;
            double[] target;
            double face;
            if (crown) {
                target = add(b.head(), v(0, bob * 0.5, 0));
                face = Math.toRadians(b.headYaw);
            } else {
                double[] c = b.local(0, height, 0);
                target = v(c[0] + Math.cos(a) * radius * b.scale, c[1] + bob, c[2] + Math.sin(a) * radius * b.scale);
                face = Math.atan2(-Math.cos(a), Math.sin(a));   // the face looks out from the middle
            }
            if (pos == null || dist2(pos, target) > 16) {
                pos = target.clone();
                last = target.clone();
                facing = lastFacing = face;
            }
            last = pos.clone();
            lastFacing = facing;
            lastTilt = tilt;
            for (int k = 0; k < 3; k++) vel[k] = (vel[k] + (target[k] - pos[k]) * 0.16) * 0.78;
            double[] was = pos.clone();
            pos = add(pos, vel);
            unstick(world, pos, was);
            double diff = Math.atan2(Math.sin(face - facing), Math.cos(face - facing));
            facing += diff * 0.2 + spin;
            spin *= 0.9;
            // Moving tips the tablets back a little, like cards in a draught.
            tilt = Math.max(-0.5, Math.min(0.5, (vel[1] * 4 + Math.hypot(vel[0], vel[2]) * -3)));
        }

        void draw(MeshSink sink, double partial, double own, int stone, int dark, int rune) {
            double[] c = lerp(last, pos, partial);
            double f = lastFacing + Math.atan2(Math.sin(facing - lastFacing), Math.cos(facing - lastFacing)) * partial;
            double tl = lastTilt + (tilt - lastTilt) * partial;
            double s = Math.min(1, own) * (crown ? 0.85 : 1);
            // The tablet's frame: x across its face, y up it, z out of the face.
            double[] zx = v(Math.sin(f), 0, Math.cos(f));
            double[] xx = v(Math.cos(f), 0, -Math.sin(f));
            double[] yy = v(-zx[0] * Math.sin(tl), Math.cos(tl), -zx[2] * Math.sin(tl));
            zx = norm(cross(xx, yy));
            double hw = W / 2 * s, hh = H / 2 * s, ht = T / 2 * s;
            double[][] p = new double[8][];
            for (int i = 0; i < 8; i++) {
                double sx = (i & 1) == 0 ? -hw : hw, sy = (i & 2) == 0 ? -hh : hh, sz = (i & 4) == 0 ? -ht : ht;
                // The top corners are chipped round: a worn slab, not a box.
                if (sy > 0) sx *= 0.86;
                p[i] = add(c, add(add(scale(xx, sx), scale(yy, sy)), scale(zx, sz)));
            }
            float a = (float) Math.min(1, own * 1.2);
            sink.quad(p[4], p[5], p[7], p[6], stone, a);         // face
            sink.quad(p[0], p[2], p[3], p[1], dark, a);          // back
            sink.quad(p[0], p[1], p[5], p[4], dark, a);          // bottom
            sink.quad(p[2], p[6], p[7], p[3], stone, a);         // top
            sink.quad(p[0], p[4], p[6], p[2], dark, a);          // sides
            sink.quad(p[1], p[3], p[7], p[5], dark, a);
            // Runes: grooves on the face that glow from inside.
            double[] face = add(c, scale(zx, ht + 0.002));
            double stroke = 0.012 * s;
            for (int[] st : strokes) {
                double[] a0 = add(face, add(scale(xx, (st[0] - 1) * hw * 0.55), scale(yy, (st[1] - 1.5) * hh * 0.5)));
                double[] a1 = add(face, add(scale(xx, (st[2] - 1) * hw * 0.55), scale(yy, (st[3] - 1.5) * hh * 0.5)));
                double[] along = norm(sub(a1, a0));
                double[] side = scale(norm(cross(along, zx)), stroke);
                sink.glow(sub(a0, side), add(a0, side), add(a1, side), sub(a1, side), rune, (float) (0.9 * a));
            }
        }

        void drawPebble(MeshSink sink, double partial, double presence, int rgb) {
            if (pos == null) return;
            double[] c = lerp(last, pos, partial);
            double r = size * presence;
            double[][] p = new double[8][];
            double f = facing;
            for (int i = 0; i < 8; i++) {
                double sx = (i & 1) == 0 ? -r : r, sy = ((i & 2) == 0 ? -r : r) * 0.7, sz = (i & 4) == 0 ? -r : r;
                double rx = sx * Math.cos(f) - sz * Math.sin(f), rz = sx * Math.sin(f) + sz * Math.cos(f);
                p[i] = v(c[0] + rx, c[1] + sy, c[2] + rz);
            }
            int[][] faces = {{0, 1, 3, 2}, {4, 6, 7, 5}, {0, 4, 5, 1}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 5, 7, 3}};
            for (int[] q : faces) sink.quad(p[q[0]], p[q[1]], p[q[2]], p[q[3]], rgb, (float) presence);
        }
    }
}
