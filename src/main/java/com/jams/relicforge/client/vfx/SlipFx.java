package com.jams.relicforge.client.vfx;

import com.jams.relicforge.core.visual.ColorMath;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;

/**
 * Slip Stream on the client (rf127, rank.SlipStream). The surface you go into ripples like water: rings of
 * distortion spread across the wall (or floor) from where you sink, and a seam of the relic's light runs round
 * your outline as it passes through. Coming out, the far side bulges and lets you go with a spray of motes. Going
 * down into the Backrooms the floor goes dark and soft under you first; your view dims as you sink.
 */
final class SlipFx {
    private SlipFx() {}

    static void play(Fx f, Vec3 at, Vec3 dir, float height, int s) {
        boolean floor = s >= 2;
        boolean into = s == 0 || s == 2;
        Vec3 normal = floor ? new Vec3(0, 1, 0) : dir.normalize();
        Vec3[] plane = Fx.perpendiculars(normal);
        Vec3 centre = floor ? at.add(0, 0.05, 0) : at.add(0, height * 0.5, 0);
        int seam = ColorMath.mix(f.highlight(), 0xFFFFFF, 0.3f);
        // Ripples across the surface.
        for (int ring = 1; ring <= 3; ring++) {
            float r = 0.5f * ring;
            int n = f.count(10 * ring);
            for (int i = 0; i < n; i++) {
                double a = i * Math.PI * 2 / n;
                Vec3 off = plane[0].scale(Math.cos(a) * r * (floor ? 1 : 0.7)).add(plane[1].scale(Math.sin(a) * r * (floor ? 1 : 1.3)));
                Vec3 p = centre.add(off);
                Vec3 v = off.normalize().scale(0.03);
                f.glow(0.25f, 10 + ring * 4).setMotion(v.x, v.y, v.z).spawn(f.level, p.x, p.y, p.z);
            }
        }
        // The seam round the body.
        for (int i = 0; i < f.count(18); i++) {
            double t = RANDOM.nextDouble();
            Vec3 p = floor ? at.add(jitter(0.35), 0.05, jitter(0.35)) : at.add(plane[0].scale(jitter(0.35))).add(0, t * height, 0);
            f.streak(0.3f, 0.6f, 8).setMotion(0, floor ? (into ? -0.04 : 0.06) : 0.01, 0).spawn(f.level, p.x, p.y, p.z);
        }
        if (floor) {
            int dark = ColorMath.mix(f.secondary(), 0x080808, 0.75f);
            WorldFx.groundGlow(at, 1.3f, dark, into ? 20 : 12);
            for (int i = 0; i < f.count(14); i++) {
                f.smoke(dark, 0.6f, 0.6f, 18).setMotion(jitter(0.02), into ? -0.01 : 0.05, jitter(0.02))
                        .spawn(f.level, at.x + jitter(0.6), at.y + 0.1, at.z + jitter(0.6));
            }
        } else {
            WorldFx.flash(centre, 1.0f, seam, 5);
        }
        AirDistortion.wave(centre, floor ? 2.2f : 1.8f, 0.7f, floor);
        var me = Minecraft.getInstance().player;
        if (me != null && into && me.position().distanceToSqr(at) < 2.5) ScreenFx.flash(0x101018, floor ? 0.6f : 0.35f, floor ? 18 : 8);
        f.sound(() -> into ? SoundEvents.SCULK_BLOCK_SPREAD : SoundEvents.SCULK_BLOCK_BREAK, at, 0.9f, into ? 0.6f : 0.9f);
    }
}
