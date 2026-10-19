package com.jams.relicforge.client.vfx;

import com.jams.relicforge.core.transmute.Ground;
import com.jams.relicforge.core.visual.ColorMath;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;

/**
 * A transmutation circle on the client (transmute.TransmuteService). The clap draws it: two rings chalked on the
 * ground in the ground's colour, a six-pointed star between them and a sigil at each point, the lines racing round
 * as they're drawn. When the ground answers the circle flares white, dust and grit of the ground jet up, and the
 * lines burn out.
 */
final class TransmuteFx {
    private TransmuteFx() {}

    static void play(Fx f, Vec3 centre, Vec3 facing, float radius, int code) {
        Ground ground = Ground.values()[Math.max(0, Math.min(Ground.values().length - 1, code & 15))];
        int ink = ColorMath.mix(ground.rgb, f.highlight(), 0.35f);
        Vec3 c = new Vec3(centre.x, f.groundY(centre.x, centre.y + 0.5, centre.z) + 0.03, centre.z);
        double turn = Math.atan2(facing.z, facing.x);
        if ((code & 16) == 0) draw(f, c, radius, turn, ink);
        else answer(f, c, radius, turn, ink, ground);
    }

    private static void draw(Fx f, Vec3 c, float r, double turn, int ink) {
        WorldFx.edge(c, r, ink, 18);
        WorldFx.edge(c, r * 0.62f, ink, 18);
        WorldFx.groundGlow(c, r * 1.05f, ColorMath.mix(ink, 0x000000, 0.4f), 18);
        // The rings drawn round, then the star between them, a point at a time.
        int ring = Math.max(18, Math.round(r * 9));
        for (int i = 0; i < ring; i++) {
            double a = turn + i * Math.PI * 2 / ring;
            mote(f, c.add(Math.cos(a) * r, 0, Math.sin(a) * r), ink, 0.35f, 14 + i * 6 / ring);
        }
        Vec3[] points = new Vec3[6];
        for (int k = 0; k < 6; k++) {
            double a = turn + k * Math.PI / 3;
            points[k] = c.add(Math.cos(a) * r * 0.62, 0, Math.sin(a) * r * 0.62);
        }
        for (int k = 0; k < 6; k++) {
            Vec3 from = points[k], to = points[(k + 2) % 6];
            int steps = Math.max(4, Math.round((float) from.distanceTo(to) * 4));
            for (int s = 0; s <= steps; s++) mote(f, from.lerp(to, s / (double) steps), ink, 0.28f, 12 + k);
            // A sigil at each point: a little flare that hangs a moment.
            f.glow(0.9f, 22).setColorData(Fx.color(0xFFFFFF, ink)).spawn(f.level, points[k].x, points[k].y + 0.05, points[k].z);
        }
        f.sound(() -> SoundEvents.AMETHYST_BLOCK_CHIME, c, 0.9f, 0.6f);
    }

    private static void answer(Fx f, Vec3 c, float r, double turn, int ink, Ground ground) {
        WorldFx.flash(c.add(0, 0.2, 0), r * 0.9f, 0xFFFFFF, 8);
        WorldFx.shockwave(c, r * 1.15f, ink, 10);
        int dust = ColorMath.mix(ground.rgb, 0x6E6252, 0.3f);
        for (int i = 0; i < f.count(10 + r * 3); i++) {
            double a = RANDOM.nextDouble() * Math.PI * 2, d = Math.sqrt(RANDOM.nextDouble()) * r;
            f.smoke(dust, 0.9f, 0.55f, 24 + RANDOM.nextInt(16)).setMotion(jitter(0.05), 0.08 + RANDOM.nextDouble() * 0.12, jitter(0.05))
                    .spawn(f.level, c.x + Math.cos(a) * d, c.y + 0.1, c.z + Math.sin(a) * d);
        }
        // The lines burn out upward, a spark from each.
        int ring = Math.max(12, Math.round(r * 6));
        for (int i = 0; i < ring; i++) {
            double a = turn + i * Math.PI * 2 / ring;
            f.streak(0.6f, 0.4f, 10).setColorData(Fx.color(0xFFFFFF, ink)).setMotion(0, 0.25 + RANDOM.nextDouble() * 0.1, 0)
                    .spawn(f.level, c.x + Math.cos(a) * r, c.y + 0.05, c.z + Math.sin(a) * r);
        }
        f.sound(() -> SoundEvents.GRINDSTONE_USE, c, 1.0f, 0.6f);
    }

    private static void mote(Fx f, Vec3 at, int ink, float scale, int life) {
        f.glow(scale, life).setColorData(Fx.color(ink, ColorMath.mix(ink, 0xFFFFFF, 0.4f))).spawn(f.level, at.x, at.y, at.z);
    }
}
