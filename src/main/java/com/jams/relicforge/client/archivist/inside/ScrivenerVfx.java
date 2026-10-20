package com.jams.relicforge.client.archivist.inside;

import com.jams.relicforge.archivist.inside.guardian.ScrivenerCues;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.registry.ModParticles;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import team.lodestar.lodestone.systems.easing.Easing;
import team.lodestar.lodestone.systems.particle.data.GenericParticleData;
import team.lodestar.lodestone.systems.particle.render_types.LodestoneWorldParticleRenderType;

import static com.jams.relicforge.client.archivist.inside.InsideVfx.*;

/**
 * The Scrivener's cues drawn with Lodestone (archivist.inside.guardian.ScrivenerCues), using {@link InsideVfx}'s palette and
 * builders. {@code a} is the cue's anchor, {@code b} its first extra point, {@code p} all extra points as offsets.
 * Ink is substance (smoke, droplets, glyphs), the Blight's burn blue embers, the Font white-gold light.
 */
final class ScrivenerVfx {
    private ScrivenerVfx() {}

    static void play(Level level, int cue, Vec3 a, Vec3 b, float[] p, float x, float y, int c) {
        switch (cue) {
            case ScrivenerCues.GUIDE -> guide(level, a, b, x);
            case ScrivenerCues.SPATTER -> spatter(level, a);
            case ScrivenerCues.HIT -> hit(level, a);
            case ScrivenerCues.WALL_RISE -> wall(level, a, b, true);
            case ScrivenerCues.WALL_FALL -> wall(level, a, b, false);
            case ScrivenerCues.BURN -> burn(level, a, b, c == 1);
            case ScrivenerCues.ERASE_TELL -> eraseTell(level, a, p, x);
            case ScrivenerCues.WIPE_DUST -> wipeDust(level, a, x);
            case ScrivenerCues.REWRITE -> rewrite(level, a, p);
            case ScrivenerCues.DIP_SPLASH -> dipSplash(level, a);
            case ScrivenerCues.WELL_OPEN -> wellOpen(level, a);
            case ScrivenerCues.FONT_IN -> fontIn(level, a, x);
            case ScrivenerCues.CHOKE -> choke(level, a);
            case ScrivenerCues.SEAL -> seal(level, a);
            case ScrivenerCues.SPAT -> spat(level, a);
            default -> {}
        }
    }

    /** A point {@code k} of the way along a..b. */
    private static Vec3 along(Vec3 a, Vec3 b, double k) {
        return a.add(b.subtract(a).scale(k));
    }

    /** The guide: faint violet glints dotted along where the nib will run, thickening as it comes. */
    static void guide(Level level, Vec3 a, Vec3 b, float k) {
        double len = a.distanceTo(b);
        int dots = n((int) Math.round(len * (0.8 + 1.4 * k)));
        for (int i = 0; i < dots; i++) {
            Vec3 at = along(a, b, R.nextDouble());
            glint(BLIGHT, BLIGHT_DEEP, 0.16f + 0.12f * k, 10).spawn(level, at.x, at.y + 0.02, at.z);
        }
        if (k > 0.5f && ClientConfig.particles(1, R) > 0) {
            Vec3 at = along(a, b, R.nextDouble());
            mote(BLUE, BLIGHT, 0.2f, 12).spawn(level, at.x, at.y + 0.05, at.z);
        }
    }

    /** Ink flicked off the nib as it writes. */
    static void spatter(Level level, Vec3 at) {
        for (int i = 0; i < n(3); i++) {
            sprite(ModParticles.DROPLET, INK, BLIGHT_DEEP, 0.1f, 16).setRenderType(LodestoneWorldParticleRenderType.TRANSPARENT)
                    .setTransparencyData(GenericParticleData.create(0.95f, 0f).setEasing(Easing.QUAD_IN).build())
                    .setGravityStrength(0.9f).setMotion(upward(0.4).scale(0.14)).spawn(level, at.x + jitter(0.2), at.y + 0.1, at.z + jitter(0.2));
        }
        smoke(INK, 0.4f, 0.7f, 14).setMotion(0, 0.02, 0).spawn(level, at.x, at.y, at.z);
    }

    /** The nib strikes someone: a splash of ink and a streak of the Blight's light. */
    static void hit(Level level, Vec3 at) {
        for (int i = 0; i < n(8); i++) {
            sprite(ModParticles.DROPLET, INK, BLIGHT_DEEP, 0.13f, 20).setRenderType(LodestoneWorldParticleRenderType.TRANSPARENT)
                    .setGravityStrength(0.8f).setMotion(randomDir().scale(0.18)).spawn(level, at.x, at.y, at.z);
        }
        for (int i = 0; i < n(4); i++) spark(BLUE, BLIGHT, 0.6f, 0.08f, 8).setMotion(randomDir().scale(0.3)).spawn(level, at.x, at.y, at.z);
        flare(BLIGHT, BLIGHT_DEEP, 0.7f, 8).spawn(level, at.x, at.y, at.z);
    }

    /** A line stands up into a wall of ink (ink welling up its length, blue sparks at its foot), or dissolves back. */
    static void wall(Level level, Vec3 a, Vec3 b, boolean rise) {
        double len = a.distanceTo(b);
        for (int i = 0; i < n((int) Math.round(len * 3)); i++) {
            Vec3 at = along(a, b, R.nextDouble());
            double h = R.nextDouble() * 2;
            smoke(INK, 0.8f, 0.85f, rise ? 18 : 28).setMotion(jitter(0.01), rise ? 0.08 : 0.03, jitter(0.01)).spawn(level, at.x, at.y + (rise ? 0.1 : h), at.z);
            if (!rise && R.nextInt(2) == 0) glyph(INK, BLIGHT_DEEP, 0.24f, 22).setRenderType(LodestoneWorldParticleRenderType.TRANSPARENT)
                    .setMotion(jitter(0.02), 0.04, jitter(0.02)).spawn(level, at.x, at.y + h, at.z);
        }
        if (rise) {
            for (int i = 0; i < n((int) Math.round(len * 1.5)); i++) {
                Vec3 at = along(a, b, R.nextDouble());
                spark(BLUE, SCULK, 0.5f, 0.08f, 10).setMotion(jitter(0.05), 0.25, jitter(0.05)).spawn(level, at.x, at.y + 0.1, at.z);
            }
        }
    }

    /** A written line smoulders: blue embers rising off it (off a wall's foot, both sides). */
    static void burn(Level level, Vec3 a, Vec3 b, boolean wall) {
        double len = a.distanceTo(b);
        Vec3 d = b.subtract(a);
        double side = wall ? 0.55 : 0;
        double nx = len < 1e-6 ? 0 : -d.z / len, nz = len < 1e-6 ? 0 : d.x / len;
        for (int i = 0; i < n((int) Math.round(len * 0.6)); i++) {
            Vec3 at = along(a, b, R.nextDouble());
            double s = side * (R.nextBoolean() ? 1 : -1);
            mote(BLUE, BLIGHT, 0.16f, 16).setMotion(jitter(0.005), 0.03 + R.nextDouble() * 0.02, jitter(0.005))
                    .spawn(level, at.x + nx * s + jitter(0.15), at.y + 0.08, at.z + nz * s + jitter(0.15));
        }
        if (ClientConfig.particles(1, R) > 0) {
            Vec3 at = along(a, b, R.nextDouble());
            smoke(BLIGHT_DEEP, 0.5f, 0.45f, 20).setMotion(0, 0.03, 0).spawn(level, at.x, at.y + 0.1, at.z);
        }
    }

    /** A point somewhere in the quad of four corners (a and three offsets in p). */
    private static Vec3 inQuad(Vec3 a, float[] p) {
        if (p.length < 9) return a;
        double u = R.nextDouble(), v = R.nextDouble();
        Vec3 c1 = a.add(p[0], p[1], p[2]), c2 = a.add(p[3], p[4], p[5]), c3 = a.add(p[6], p[7], p[8]);
        Vec3 lo = along(a, c1, u), hi = along(c3, c2, u);
        return along(lo, hi, v);
    }

    /** The patch about to go: page dust and letters lifting off it, faster as the palm comes ({@code k}). */
    static void eraseTell(Level level, Vec3 a, float[] p, float k) {
        for (int i = 0; i < n(Math.round(6 + 10 * k)); i++) {
            Vec3 at = inQuad(a, p);
            mote(PAGE, ASH, 0.14f, 22).setGravityStrength(-0.02f).setMotion(jitter(0.01), 0.02 + 0.04 * k, jitter(0.01)).spawn(level, at.x, at.y + 0.05, at.z);
        }
        for (int i = 0; i < n(Math.round(2 + 4 * k)); i++) {
            Vec3 at = inQuad(a, p);
            glyph(INK, BLIGHT_DEEP, 0.22f, 20).setRenderType(LodestoneWorldParticleRenderType.TRANSPARENT).setMotion(0, 0.05, 0).spawn(level, at.x, at.y + 0.05, at.z);
        }
        if (p.length >= 9 && ClientConfig.particles(1, R) > 0) {
            // its edge traced in the Blight's light
            int e = R.nextInt(4);
            Vec3[] c = {a, a.add(p[0], p[1], p[2]), a.add(p[3], p[4], p[5]), a.add(p[6], p[7], p[8])};
            Vec3 at = along(c[e], c[(e + 1) % 4], R.nextDouble());
            glint(BLIGHT, BLUE, 0.2f, 10).spawn(level, at.x, at.y + 0.05, at.z);
        }
    }

    /** The palm's wipe: a gust of page dust and loose letters thrown off before it. */
    static void wipeDust(Level level, Vec3 at, float yaw) {
        // the palm runs down its frame's -x; its width lies along its frame's z
        double rad = Math.toRadians(yaw), mx = -Math.cos(rad), mz = -Math.sin(rad), wx = -Math.sin(rad), wz = Math.cos(rad);
        for (int i = 0; i < n(10); i++) {
            double s = jitter(2.2);
            double px = at.x + wx * s, pz = at.z + wz * s;
            mote(PAGE, ASH, 0.22f, 20).setMotion(mx * 0.12 + jitter(0.03), 0.06 + R.nextDouble() * 0.05, mz * 0.12 + jitter(0.03)).spawn(level, px, at.y, pz);
        }
        for (int i = 0; i < n(4); i++) {
            glyph(INK, PAGE, 0.26f, 22).setRenderType(LodestoneWorldParticleRenderType.TRANSPARENT)
                    .setMotion(mx * 0.1 + jitter(0.03), 0.08, mz * 0.1 + jitter(0.03)).spawn(level, at.x + jitter(1.5), at.y, at.z + jitter(1.5));
        }
    }

    /** The page written back: letters settling down onto each column. */
    static void rewrite(Level level, Vec3 a, float[] p) {
        int cols = p.length / 3;
        for (int i = 0; i < cols; i++) {
            if (ClientConfig.particles(1, R) == 0) continue;
            double x = a.x + p[i * 3], y = a.y + p[i * 3 + 1], z = a.z + p[i * 3 + 2];
            glyph(INK, PAGE, 0.24f, 18).setRenderType(LodestoneWorldParticleRenderType.TRANSPARENT).setMotion(0, -0.05, 0).spawn(level, x + jitter(0.3), y + 0.9, z + jitter(0.3));
            if (R.nextInt(3) == 0) smoke(INK, 0.35f, 0.5f, 14).spawn(level, x, y + 0.05, z);
        }
    }

    /** The nib goes into the well: ink slops over the rim. */
    static void dipSplash(Level level, Vec3 at) {
        for (int i = 0; i < n(10); i++) {
            sprite(ModParticles.DROPLET, INK, BLIGHT_DEEP, 0.12f, 20).setRenderType(LodestoneWorldParticleRenderType.TRANSPARENT)
                    .setGravityStrength(0.9f).setMotion(upward(0.6).scale(0.16)).spawn(level, at.x + jitter(0.3), at.y, at.z + jitter(0.3));
        }
        ring(BLIGHT_DEEP, 1.6f, 16).setTransparencyData(fade(0.5f)).spawn(level, at.x, at.y + 0.02, at.z);
    }

    /** The well open to the Font: a gold ring round its mouth and motes spiralling down into it. */
    static void wellOpen(Level level, Vec3 at) {
        ring(FONT_GOLD, 2.4f, 20).setTransparencyData(fade(0.7f)).spawn(level, at.x, at.y + 0.05, at.z);
        for (int i = 0; i < n(12); i++) {
            double ang = R.nextDouble() * Math.PI * 2, r = 1.2 + R.nextDouble() * 0.6;
            Vec3 o = new Vec3(Math.cos(ang) * r, 0.6 + R.nextDouble(), Math.sin(ang) * r);
            mote(FONT, FONT_GOLD, 0.2f, 16).setMotion(o.scale(-1 / 16.0)).spawn(level, at.x + o.x, at.y + o.y, at.z + o.z);
        }
    }

    /** Font in the well, {@code share} of what chokes it: its surface glowing, bubbling more as it fills. */
    static void fontIn(Level level, Vec3 at, float share) {
        for (int i = 0; i < n(Math.round(2 + 8 * share)); i++) {
            mote(FONT, FONT_GOLD, 0.18f + 0.15f * share, 18).setMotion(jitter(0.02), 0.04 + 0.08 * share, jitter(0.02))
                    .spawn(level, at.x + jitter(0.6), at.y, at.z + jitter(0.6));
        }
        if (share >= 0.99f) {
            for (int i = 0; i < n(3); i++) {
                Vec3 o = randomDir();
                sprite(ModParticles.DROPLET, FONT, FONT_GOLD, 0.12f, 18).setGravityStrength(0.8f)
                        .setMotion(o.x * 0.08, 0.1, o.z * 0.08).spawn(level, at.x + o.x * 0.7, at.y + 0.1, at.z + o.z * 0.7);
            }
            if (ClientConfig.particles(1, R) > 0) flare(FONT, FONT_GOLD, 0.8f, 10).spawn(level, at.x, at.y + 0.3, at.z);
        }
    }

    /** It chokes: the well boils over with Font in a white-gold burst, ink thrown off the nib. */
    static void choke(Level level, Vec3 at) {
        flare(FONT, FONT_DEEP, 2.4f, 18).spawn(level, at.x, at.y + 0.4, at.z);
        for (int i = 0; i < n(30); i++) {
            Vec3 v = upward(0.5).scale(0.2 + R.nextDouble() * 0.3);
            mote(FONT, FONT_GOLD, 0.35f, 28).setMotion(v).spawn(level, at.x + jitter(0.5), at.y + 0.2, at.z + jitter(0.5));
        }
        for (int i = 0; i < n(10); i++) {
            smoke(INK, 0.9f, 0.8f, 24).setMotion(randomDir().scale(0.1)).spawn(level, at.x + jitter(0.5), at.y + 0.6 + jitter(0.5), at.z + jitter(0.5));
        }
        ring(FONT_GOLD, 6f, 22).setTransparencyData(fade(0.8f)).spawn(level, at.x, at.y - 2.3, at.z);
        ring(FONT, 3f, 16).setTransparencyData(fade(0.9f)).spawn(level, at.x, at.y - 2.25, at.z);
    }

    /** The open seal on its palm blazing: hit it. */
    static void seal(Level level, Vec3 at) {
        flare(FONT, WAX, 1.0f + R.nextFloat() * 0.4f, 10).spawn(level, at.x, at.y, at.z);
        for (int i = 0; i < n(5); i++) {
            glint(FONT, FONT_GOLD, 0.25f, 12).spawn(level, at.x + jitter(0.6), at.y + R.nextDouble() * 0.8, at.z + jitter(0.6));
        }
        if (ClientConfig.particles(1, R) > 0) mote(WAX, FONT_GOLD, 0.4f, 16).setMotion(0, 0.05, 0).spawn(level, at.x, at.y + 0.2, at.z);
    }

    /** Someone spat back up out of an erased page: a gout of ink where they land. */
    static void spat(Level level, Vec3 at) {
        for (int i = 0; i < n(12); i++) {
            Vec3 v = upward(0.8).scale(0.15 + R.nextDouble() * 0.15);
            sprite(ModParticles.DROPLET, INK, BLIGHT_DEEP, 0.14f, 22).setRenderType(LodestoneWorldParticleRenderType.TRANSPARENT)
                    .setGravityStrength(0.8f).setMotion(v).spawn(level, at.x + jitter(0.3), at.y + 0.1, at.z + jitter(0.3));
        }
        for (int i = 0; i < n(5); i++) smoke(INK, 0.8f, 0.8f, 22).setMotion(0, 0.06, 0).spawn(level, at.x + jitter(0.4), at.y + 0.3, at.z + jitter(0.4));
        ring(BLIGHT_DEEP, 2.0f, 16).setTransparencyData(fade(0.5f)).spawn(level, at.x, at.y + 0.03, at.z);
    }
}
