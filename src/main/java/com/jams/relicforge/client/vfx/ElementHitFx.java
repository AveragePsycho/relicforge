package com.jams.relicforge.client.vfx;

import com.jams.relicforge.core.visual.ColorMath;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;
import static com.jams.relicforge.client.vfx.Fx.randomDir;

/**
 * A data element's hit landing on a creature (rf255, cast.ElementHits): one recipe per cue in ElementBook.HIT_CUES, drawn in
 * the hitting element's own look and colours (the packet carries only that element).
 * <ul>
 *   <li>gust: a whirl of air spirals up round it as it's lifted, with a ring kicked off the ground;</li>
 *   <li>peal: rings of sound roll out from its chest, one after another, and a bell rings;</li>
 *   <li>shrapnel: splinters of metal spray off it flat, sparks and a clank;</li>
 *   <li>flare: a shaft of light falls on it, a flash and a halo over its head;</li>
 *   <li>shroud: dark smoke wraps in round it and sinks.</li>
 * </ul>
 * Anything else (a pack element's hit with no cue) is a burst of the element's own stuff round the creature.
 */
final class ElementHitFx {
    private ElementHitFx() {}

    static void play(Fx f, Vec3 feet, double width, double height, int cue, int entityId) {
        double w = Math.max(0.4, width), h = Math.max(0.5, height);
        switch (cue) {
            case 0 -> gust(f, feet, w, h);
            case 1 -> peal(f, feet, w, h);
            case 2 -> shrapnel(f, feet, w, h);
            case 3 -> flare(f, feet, w, h);
            case 4 -> shroud(f, feet, w, h);
            default -> plain(f, feet, w, h);
        }
    }

    /** Air spiralling up round the creature (two turns, two strands), streaks rising, a ring kicked off the ground. */
    private static void gust(Fx f, Vec3 feet, double w, double h) {
        ElementLook l = f.look();
        int n = f.count(14);
        double r = w * 0.75 + 0.3;
        for (int strand = 0; strand < 2; strand++) {
            for (int i = 0; i < n / 2; i++) {
                double t = i / (double) Math.max(1, n / 2 - 1);
                double a = strand * Math.PI + t * Math.PI * 4;
                double x = Math.cos(a) * r, z = Math.sin(a) * r;
                // Each mote rides the spiral: tangent to the circle and upward.
                Vec3 motion = new Vec3(-Math.sin(a) * 0.12, 0.08 + t * 0.06, Math.cos(a) * 0.12);
                (i % 3 == 0 ? f.debris(l, 0.9f, 18) : f.body(l, 0.8f, 16 + RANDOM.nextInt(6)))
                        .setMotion(motion.x, motion.y, motion.z)
                        .spawn(f.level, feet.x + x, feet.y + t * h * 0.9, feet.z + z);
            }
        }
        for (int i = 0; i < f.count(4); i++) {
            f.streak(0.5f, 0.5f, 8).setMotion(jitter(0.05), 0.35 + RANDOM.nextDouble() * 0.15, jitter(0.05))
                    .spawn(f.level, feet.x + jitter(w * 0.6), feet.y + 0.2, feet.z + jitter(w * 0.6));
        }
        WorldFx.shockwave(f.onGround(feet), (float) (r + 0.8), f.highlight(), 10);
        f.sound(() -> SoundEvents.PHANTOM_FLAP, feet, 0.9f, 1.3f);
        f.sound(l.impactSound(), feet, 0.5f, 1.4f);
    }

    /** Rings of sound rolling out from the chest, a few glints shaken loose, a bell. */
    private static void peal(Fx f, Vec3 feet, double w, double h) {
        Vec3 chest = feet.add(0, h * 0.6, 0);
        float base = (float) (w * 0.6 + 0.4);
        WorldFx.edge(chest, base, f.highlight(), 6);
        WorldFx.shockwave(chest, base + 1.2f, f.highlight(), 8);
        WorldFx.shockwave(chest, base + 2.2f, f.primary(), 12);
        WorldFx.shockwave(chest, base + 3.2f, ColorMath.mix(f.primary(), f.secondary(), 0.5f), 16);
        ElementLook l = f.look();
        for (int i = 0; i < f.count(8); i++) {
            Vec3 d = randomDir().multiply(1, 0.4, 1).normalize();
            f.accent(l).setMotion(d.x * 0.15, d.y * 0.15, d.z * 0.15).spawn(f.level, chest.x, chest.y, chest.z);
        }
        WorldFx.flash(chest, (float) (w * 0.8 + 0.4), f.highlight(), 4);
        f.sound(() -> SoundEvents.BELL_BLOCK, chest, 0.8f, 1.6f);
        f.sound(() -> SoundEvents.NOTE_BLOCK_BELL.value(), chest, 0.6f, 0.7f);
    }

    /** Splinters of metal sprayed off flat and fast, sparks, a grey flash and a clank. */
    private static void shrapnel(Fx f, Vec3 feet, double w, double h) {
        Vec3 mid = feet.add(0, h * 0.5, 0);
        ElementLook l = f.look();
        for (int i = 0; i < f.count(12); i++) {
            Vec3 d = randomDir().multiply(1, 0.25, 1).normalize().scale(0.25 + RANDOM.nextDouble() * 0.2);
            f.debris(l, 0.7f, 14 + RANDOM.nextInt(6)).setMotion(d.x, d.y + 0.05, d.z)
                    .spawn(f.level, mid.x + jitter(w * 0.3), mid.y + jitter(h * 0.3), mid.z + jitter(w * 0.3));
        }
        for (int i = 0; i < f.count(6); i++) {
            Vec3 d = randomDir().scale(0.45);
            f.streak(0.35f, 0.35f, 6).setMotion(d.x, d.y, d.z).spawn(f.level, mid.x, mid.y, mid.z);
        }
        WorldFx.flash(mid, (float) (w * 0.7 + 0.3), ColorMath.mix(f.highlight(), 0xFFFFFF, 0.4f), 4);
        f.sound(() -> SoundEvents.ANVIL_PLACE, mid, 0.35f, 1.7f);
        f.sound(() -> SoundEvents.CHAIN_BREAK, mid, 0.8f, 1.1f);
    }

    /** A shaft of light falls on it: a pillar, a flash, motes drifting down, a halo over its head. */
    private static void flare(Fx f, Vec3 feet, double w, double h) {
        float pw = (float) (w * 0.6 + 0.25);
        WorldFx.pillar(feet, (float) (h + 3.5), pw, f.highlight(), 12);
        Vec3 mid = feet.add(0, h * 0.55, 0);
        WorldFx.flash(mid, (float) (w + h * 0.5), ColorMath.mix(f.highlight(), 0xFFFFFF, 0.6f), 7);
        WorldFx.edge(feet.add(0, h + 0.3, 0), (float) (w * 0.45 + 0.15), f.highlight(), 30);
        WorldFx.groundGlow(f.onGround(feet), (float) (w + 0.8), f.primary(), 20);
        ElementLook l = f.look();
        for (int i = 0; i < f.count(10); i++) {
            f.accent(l).setMotion(jitter(0.02), -0.06 - RANDOM.nextDouble() * 0.05, jitter(0.02))
                    .spawn(f.level, feet.x + jitter(w), feet.y + h + 1 + RANDOM.nextDouble() * 2, feet.z + jitter(w));
        }
        f.sound(() -> SoundEvents.AMETHYST_BLOCK_RESONATE, mid, 0.9f, 1.8f);
        f.sound(() -> SoundEvents.BEACON_POWER_SELECT, mid, 0.4f, 1.9f);
    }

    /** Dark smoke wrapping in round it from all sides, sinking, with a few rifts of the element. */
    private static void shroud(Fx f, Vec3 feet, double w, double h) {
        int dark = ColorMath.mix(f.primary(), 0x000000, 0.55f);
        double r = w * 0.8 + 0.8;
        int n = f.count(14);
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n + jitter(0.3);
            double y = feet.y + RANDOM.nextDouble() * h;
            double x = Math.cos(a) * r, z = Math.sin(a) * r;
            // Drawn in and round, sinking a little: it clings.
            f.smoke(dark, 1.4f, 0.75f, 22 + RANDOM.nextInt(8))
                    .setMotion(-x * 0.06 - z * 0.03, -0.015, -z * 0.06 + x * 0.03)
                    .spawn(f.level, feet.x + x, y, feet.z + z);
        }
        ElementLook l = f.look();
        for (int i = 0; i < f.count(4); i++) {
            f.accent(l).setMotion(0, -0.02, 0).spawn(f.level, feet.x + jitter(w * 0.5), feet.y + RANDOM.nextDouble() * h, feet.z + jitter(w * 0.5));
        }
        WorldFx.groundGlow(f.onGround(feet), (float) (w + 0.6), dark, 24);
        f.sound(() -> SoundEvents.SCULK_CATALYST_BLOOM, feet, 0.8f, 0.8f);
        f.sound(() -> SoundEvents.SOUL_ESCAPE, feet, 0.7f, 0.6f);
    }

    /** No cue of its own: a burst of the element's stuff round the creature and its impact sound. */
    private static void plain(Fx f, Vec3 feet, double w, double h) {
        Vec3 mid = feet.add(0, h * 0.5, 0);
        ElementLook l = f.look();
        for (int i = 0; i < f.count(8); i++) {
            f.body(l, 0.8f, 14).setMotion(randomDir().scale(0.08)).spawn(f.level, mid.x + jitter(w * 0.5), mid.y + jitter(h * 0.4),
                    mid.z + jitter(w * 0.5));
        }
        WorldFx.flash(mid, (float) (w * 0.6 + 0.3), f.highlight(), 4);
        f.sound(l.impactSound(), mid, 0.5f, l.impactPitch());
    }
}
