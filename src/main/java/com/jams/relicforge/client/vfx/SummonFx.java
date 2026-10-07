package com.jams.relicforge.client.vfx;

import com.jams.relicforge.core.visual.ColorMath;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;

/**
 * The rf126 summons on the client. A doppelganger stands up out of its owner's shadow: a dark pool spreads from
 * their feet to where it stands, ink-dark smoke climbs its height and a mirror-bright seam runs up it; when it
 * comes apart it sheds into the same smoke and a few glassy shards. A familiar hatches: an egg-shell of the
 * element cracks open into shards, motes spiral up; sent back, it dissolves into a ribbon of motes that flows
 * into its owner.
 */
final class SummonFx {
    private SummonFx() {}

    static void doppelganger(Fx f, Vec3 at, Vec3 owner, float height, boolean stands) {
        int ink = ColorMath.mix(f.secondary(), 0x0A0810, 0.7f);
        if (stands) {
            int n = f.count(16);
            for (int i = 0; i < n; i++) {
                Vec3 p = owner.lerp(at, i / (double) n);
                f.smoke(ink, 0.6f, 0.55f, 18 + RANDOM.nextInt(8)).setMotion(0, 0.01, 0).spawn(f.level, p.x + jitter(0.2), p.y + 0.05, p.z + jitter(0.2));
            }
            WorldFx.groundGlow(at, 0.9f, f.primary(), 20);
            WorldFx.pillar(at, height + 0.4f, 0.4f, ColorMath.mix(f.highlight(), 0xFFFFFF, 0.5f), 10);
            AirDistortion.wave(at.add(0, height * 0.5, 0), 1.6f, 0.4f, false);
        }
        for (int i = 0; i < f.count(22); i++) {
            Vec3 p = at.add(jitter(0.35), RANDOM.nextDouble() * height, jitter(0.35));
            f.smoke(ink, 0.5f, 0.6f, 20 + RANDOM.nextInt(12)).setMotion(jitter(0.02), stands ? 0.05 : 0.02, jitter(0.02)).spawn(f.level, p.x, p.y, p.z);
        }
        if (!stands) {
            for (int i = 0; i < 8; i++) {
                Rubble.throwShard(at.add(jitter(0.3), RANDOM.nextDouble() * height, jitter(0.3)),
                        new Vec3(jitter(0.15), 0.1 + RANDOM.nextDouble() * 0.15, jitter(0.15)), 0.08f + RANDOM.nextFloat() * 0.06f, 0xD8E0F0);
            }
            WorldFx.flash(at.add(0, height * 0.5, 0), 1.0f, f.highlight(), 5);
        }
        f.sound(() -> stands ? SoundEvents.ILLUSIONER_PREPARE_MIRROR : SoundEvents.GLASS_BREAK, at, 0.8f, stands ? 0.9f : 1.3f);
    }

    static void familiar(Fx f, Vec3 at, Vec3 owner, float height, boolean hatches) {
        if (hatches) {
            for (int i = 0; i < 12; i++) {
                Vec3 v = new Vec3(jitter(0.2), 0.15 + RANDOM.nextDouble() * 0.2, jitter(0.2));
                Rubble.throwShard(at.add(jitter(0.2), 0.3, jitter(0.2)), v, 0.07f + RANDOM.nextFloat() * 0.06f, i % 2 == 0 ? f.primary() : f.highlight());
            }
            for (int i = 0; i < f.count(18); i++) {
                double a = i * 0.7, r = 0.3 + i * 0.03;
                f.glow(0.4f, 16).setMotion(-Math.sin(a) * 0.05, 0.08, Math.cos(a) * 0.05)
                        .spawn(f.level, at.x + Math.cos(a) * r, at.y + 0.1, at.z + Math.sin(a) * r);
            }
            WorldFx.flash(at.add(0, height * 0.5, 0), 1.2f, f.highlight(), 6);
            WorldFx.shockwave(at.add(0, 0.05, 0), 1.6f, f.primary(), 10);
            return;
        }
        int n = f.count(20);
        for (int i = 0; i < n; i++) {
            double t = i / (double) n;
            Vec3 p = at.add(0, height * 0.5, 0).lerp(owner, t).add(0, Math.sin(t * Math.PI) * 0.8, 0);
            f.glow(0.35f, 8 + (int) (t * 10)).spawn(f.level, p.x, p.y, p.z);
        }
        WorldFx.flash(owner, 0.8f, f.highlight(), 6);
    }
}
