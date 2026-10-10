package com.jams.relicforge.core.form;

import com.jams.relicforge.core.element.ElementBook;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The gaseous form (rf87): a low rolling cloud of soft puffs where the body was. The puffs keep loosely
 * to the body's shape, churning, lag behind when it moves and leave a trail that spreads and thins.
 * Heavy gases (corrosive, water mist, earth dust) pool and creep along the floor; smoke and frost rise.
 * A blow (or a gust of force) blows it apart before it gathers again. Fire smoke sheds embers.
 */
public final class GasCloud extends FormBody {
    private static final int PUFFS = 40;
    private static final int MAX_TRAIL = 48;

    private final List<Puff> body = new ArrayList<>();
    private final List<Puff> trail = new ArrayList<>();
    private final List<Puff> embers = new ArrayList<>();
    /** Upward drift of the trail per tick: negative for heavy gases. */
    private final double rise;
    private final boolean smoke;
    private final int light, dark;
    private double[] lastCentre;

    GasCloud(long seed, int primary, int secondary, int highlight, String element) {
        super(seed, primary, secondary, highlight);
        this.rise = switch (ElementBook.base(element)) {
            case "corrosive", "water", "earth" -> -0.004;
            case "fire" -> 0.012;
            default -> 0.004;
        };
        this.smoke = ElementBook.is(element, "fire");
        // Smoke is grey whatever the relic's colour; the rest take theirs, a little washed out.
        this.light = smoke ? 0x8A8580 : mix(primary, 0xFFFFFF, 0.35);
        this.dark = smoke ? 0x2E2B29 : mix(secondary, 0x202020, 0.35);
        for (int i = 0; i < PUFFS; i++) {
            double a = random.nextDouble() * Math.PI * 2, r = Math.sqrt(random.nextDouble());
            double[] home = v(Math.cos(a) * r * 0.42, 0.12 + random.nextDouble() * 0.42, Math.sin(a) * r * 0.42);
            Puff p = new Puff(home, 0.22 + random.nextDouble() * 0.14);
            p.tone = random.nextDouble();
            p.phase = random.nextDouble() * 100;
            body.add(p);
        }
    }

    @Override
    protected void step(BodyFrame b, FormWorld world) {
        double[] centre = v(b.x, b.y, b.z);
        double moved = lastCentre == null ? 0 : Math.sqrt(dist2(centre, lastCentre));
        if (lastCentre == null || moved > 4) {
            for (Puff p : body) p.place(add(centre, p.home));
        }
        lastCentre = centre;
        double t = age * 0.05;
        for (Puff p : body) {
            p.snapshot();
            // Each puff churns round its place in the cloud; the cloud as a whole rolls forward.
            double[] churn = v(Math.sin(t * 1.3 + p.phase) * 0.08, Math.sin(t * 1.7 + p.phase * 0.7) * 0.05,
                    Math.cos(t * 1.1 + p.phase * 1.3) * 0.08);
            double[] target = add(add(centre, scale(p.home, b.scale)), churn);
            for (int k = 0; k < 3; k++) p.vel[k] = (p.vel[k] + (target[k] - p.pos[k]) * 0.09) * 0.82;
            double[] was = p.pos.clone();
            p.pos = add(p.pos, p.vel);
            unstick(world, p.pos, was);
        }
        // Moving sheds puffs that stay behind and spread.
        if (moved > 0.04 && presence > 0.5 && random.nextDouble() < Math.min(1, moved * 4)) shed(body.get(random.nextInt(PUFFS)));
        if (age % 9 == 0 && presence > 0.5) shed(body.get(random.nextInt(PUFFS)));
        for (Iterator<Puff> it = trail.iterator(); it.hasNext(); ) {
            Puff p = it.next();
            p.snapshot();
            p.life++;
            p.vel[1] += rise * 0.25;
            for (int k = 0; k < 3; k++) p.vel[k] *= 0.93;
            double[] was = p.pos.clone();
            p.pos = add(p.pos, p.vel);
            if (world.solid(p.pos[0], p.pos[1] - p.r * 0.5, p.pos[2])) {
                // Heavy gas meeting the floor spreads out along it.
                p.pos[1] = Math.max(p.pos[1], Math.floor(p.pos[1] - p.r * 0.5) + 1 + p.r * 0.5);
                p.vel[1] = 0;
                p.vel[0] *= 1.04;
                p.vel[2] *= 1.04;
            }
            unstick(world, p.pos, was);
            p.r += 0.006;
            if (p.life > p.maxLife) it.remove();
        }
        if (smoke) {
            if (presence > 0.5 && random.nextDouble() < 0.35) {
                Puff e = new Puff(v(0, 0, 0), 0.025);
                Puff from = body.get(random.nextInt(PUFFS));
                e.place(from.pos.clone());
                e.vel = v((random.nextDouble() - 0.5) * 0.04, 0.03 + random.nextDouble() * 0.04, (random.nextDouble() - 0.5) * 0.04);
                e.maxLife = 14 + random.nextInt(14);
                embers.add(e);
            }
            for (Iterator<Puff> it = embers.iterator(); it.hasNext(); ) {
                Puff e = it.next();
                e.snapshot();
                e.life++;
                e.vel[0] += (random.nextDouble() - 0.5) * 0.01;
                e.vel[2] += (random.nextDouble() - 0.5) * 0.01;
                e.pos = add(e.pos, e.vel);
                if (e.life > e.maxLife || world.solid(e.pos[0], e.pos[1], e.pos[2])) it.remove();
            }
        }
    }

    private void shed(Puff from) {
        if (trail.size() >= MAX_TRAIL) trail.remove(0);
        Puff p = new Puff(v(0, 0, 0), from.r * (0.8 + random.nextDouble() * 0.3));
        p.place(from.pos.clone());
        p.vel = v((random.nextDouble() - 0.5) * 0.02, rise, (random.nextDouble() - 0.5) * 0.02);
        p.tone = from.tone;
        p.maxLife = 30 + random.nextInt(30);
        trail.add(p);
    }

    /** The trail thins out after the form is gone. */
    @Override
    public boolean gone() {
        return super.gone() && trail.isEmpty() && embers.isEmpty();
    }

    @Override
    public void impulse(double[] at, double strength) {
        for (Puff p : body) {
            double[] d = sub(p.pos, at);
            double l = len(d);
            double k = strength * 0.5 * Math.max(0, 1 - l / 1.6);
            if (k > 0) p.vel = add(p.vel, scale(norm(d), k));
        }
        for (int i = 0; i < 5; i++) {
            Puff from = body.get(random.nextInt(PUFFS));
            shed(from);
            Puff p = trail.get(trail.size() - 1);
            p.vel = add(p.vel, scale(norm(sub(from.pos, at)), 0.12 * strength));
        }
    }

    @Override
    public void draw(MeshSink sink, double partial) {
        for (Puff p : trail) {
            double fade = 1 - p.life / (double) p.maxLife;
            float a = (float) (0.6 * fade * Math.min(1, p.life / 4.0));
            if (a > 0.02) sink.puff(lerp(p.last, p.pos, partial), p.r, mix(dark, light, p.tone), a);
        }
        // Gathering, puffs swell in; leaving, they thin out and spread.
        double grow = leaving >= 0 ? 1 + (1 - presence) * 0.8 : presence;
        float a = (float) (0.92 * presence);
        if (a > 0.02) {
            for (Puff p : body) sink.puff(lerp(p.last, p.pos, partial), p.r * grow, mix(dark, light, p.tone), a);
        }
        for (Puff e : embers) {
            double[] c = lerp(e.last, e.pos, partial);
            double s = 0.03 * (1 - e.life / (double) e.maxLife);
            sink.glow(add(c, v(-s, -s, 0)), add(c, v(s, -s, 0)), add(c, v(s, s, 0)), add(c, v(-s, s, 0)), 0xFF8A2A, 1f);
            sink.glow(add(c, v(0, -s, -s)), add(c, v(0, -s, s)), add(c, v(0, s, s)), add(c, v(0, s, -s)), 0xFF8A2A, 1f);
        }
    }

    private static final class Puff {
        final double[] home;
        double r;
        double[] pos = v(0, 0, 0), last = v(0, 0, 0), vel = v(0, 0, 0);
        double tone, phase;
        int life, maxLife = 40;

        Puff(double[] home, double r) {
            this.home = home;
            this.r = r;
        }

        void place(double[] at) {
            pos = at;
            last = at.clone();
            vel = v(0, 0, 0);
        }

        void snapshot() {
            last = pos.clone();
        }
    }
}
