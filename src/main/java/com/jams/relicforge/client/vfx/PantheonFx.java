package com.jams.relicforge.client.vfx;

import com.jams.relicforge.core.visual.ColorMath;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;

/**
 * Pantheon on the client (rf125, rank.Pantheon). An ally answering the call steps through a column of light:
 * one where it stood and one where it arrives, with a streak of motes running between them, and it lands with
 * a ring of the relic's colours. An enemy swayed where it stands gets a brand: a ring tightening round it and a
 * thread of light to the one it now serves.
 */
final class PantheonFx {
    private PantheonFx() {}

    static void play(Fx f, Vec3 from, Vec3 to, float height, boolean swayed) {
        if (swayed) {
            brand(f, from, to, height);
            return;
        }
        float h = Math.max(1.5f, height + 1);
        int light = ColorMath.mix(f.highlight(), 0xFFFFFF, 0.4f);
        boolean moved = from.distanceToSqr(to) > 1;
        if (moved) {
            WorldFx.pillar(from, h + 2, 0.7f, light, 14);
            WorldFx.flash(from.add(0, h * 0.5, 0), 1.6f, light, 6);
            // Motes running from where it stood to where it lands, arcing over.
            int n = f.count(24);
            for (int i = 0; i < n; i++) {
                double t = i / (double) n;
                Vec3 p = from.lerp(to, t).add(0, h * 0.5 + Math.sin(t * Math.PI) * 3, 0);
                Vec3 v = to.subtract(from).normalize().scale(0.05);
                f.glow(0.5f, 10 + (int) (t * 10)).setMotion(v.x, 0.02, v.z).spawn(f.level, p.x, p.y, p.z);
            }
        }
        WorldFx.pillar(to, h + 3, 0.9f, light, 18);
        WorldFx.shockwave(to.add(0, 0.1, 0), 2.6f, f.primary(), 14);
        WorldFx.groundGlow(to, 1.4f, f.highlight(), 30);
        for (int i = 0; i < f.count(16); i++) {
            Vec3 v = new Vec3(jitter(0.12), 0.05 + RANDOM.nextDouble() * 0.15, jitter(0.12));
            f.accent(f.look()).setMotion(v.x, v.y, v.z).spawn(f.level, to.x + jitter(0.5), to.y + RANDOM.nextDouble() * h, to.z + jitter(0.5));
        }
        f.sound(() -> SoundEvents.ENDERMAN_TELEPORT, to, 0.8f, 1.3f);
        f.sound(() -> SoundEvents.BEACON_POWER_SELECT, to, 0.7f, 1.5f);
    }

    private static void brand(Fx f, Vec3 at, Vec3 master, float height) {
        WorldFx.edge(at.add(0, 0.05, 0), 1.6f, f.primary(), 30);
        WorldFx.shockwave(at.add(0, height * 0.6, 0), 1.2f, f.highlight(), 10);
        WorldFx.flash(at.add(0, height + 0.3, 0), 0.8f, f.highlight(), 12);
        // A thread of light to the one it now serves.
        Vec3 a = at.add(0, height * 0.6, 0), b = master.add(0, 1.2, 0);
        int n = f.count(14);
        for (int i = 0; i < n; i++) {
            Vec3 p = a.lerp(b, i / (double) n);
            f.glow(0.3f, 14).setMotion(0, 0.01, 0).spawn(f.level, p.x, p.y, p.z);
        }
        for (int i = 0; i < f.count(10); i++) {
            double ang = RANDOM.nextDouble() * Math.PI * 2;
            f.smoke(0x281830, 0.35f, 0.5f, 22).setMotion(-Math.cos(ang) * 0.05, 0.02, -Math.sin(ang) * 0.05)
                    .spawn(f.level, at.x + Math.cos(ang) * 1.4, at.y + 0.3, at.z + Math.sin(ang) * 1.4);
        }
        f.sound(() -> SoundEvents.EVOKER_CAST_SPELL, at, 0.8f, 0.8f);
    }
}
