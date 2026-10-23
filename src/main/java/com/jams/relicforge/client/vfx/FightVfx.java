package com.jams.relicforge.client.vfx;

import com.jams.relicforge.core.visual.ColorMath;
import com.jams.relicforge.registry.ModParticles;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;
import static com.jams.relicforge.client.vfx.Fx.randomDir;

/**
 * rf489: a boss reading the fight (core.fight.FightRead, the FIGHT_* PowerCues): its plating, its hardening against an
 * element, a burst stopped on a stage line, its answers to fliers, kiters and summons, and a control chain shaken off.
 * Nothing in the fight is said in words (Jams's rule), so each of these has to read on its own: plating is a shell of
 * steel flakes and a faint ward round the body that clanks and sheds chips when struck and bursts into tumbling plates
 * when broken; hardening is a slow ring of the element's glyphs over a glow on the floor, and a ward that flares the
 * element's colour toward whatever struck it; the answers tell on the floor first and land with weight. Lodestone
 * sprites, {@link WorldFx} shapes and {@link Rubble} bodies, as every relic visual is built.
 */
final class FightVfx {
    private FightVfx() {}

    static final int STEEL = 0xB9C2CC, STEEL_DARK = 0x5C6670, ROPE = 0xC9B27A, AIR = 0xDCE6F2;

    // --- plating -------------------------------------------------------------------------------------------------

    /** Once a second while plated: steel flakes clinging over its body, more the deeper it is, inside a faint shell. */
    static void plate(Fx f, Vec3 middle, Vec3 feet, float width, int twentieths, int rgb) {
        int steel = rgb == 0 ? STEEL : rgb;
        float depth = Math.min(1f, twentieths / 4f);
        float height = (float) Math.max(0.8, (middle.y - feet.y) * 2);
        float shell = Math.max(width * 0.62f, height * 0.5f) + 0.2f;
        WorldFx.dome(middle, shell, steel, 24, 0.05f + 0.08f * depth, true);
        for (int i = 0; i < f.count(6 + 14 * depth); i++) {
            Vec3 d = randomDir();
            Vec3 p = middle.add(d.x * width * 0.55, d.y * height * 0.48, d.z * width * 0.55);
            PowerCueVfx.sprite(ModParticles.SHARD, ColorMath.mix(steel, 0xFFFFFF, 0.35f), STEEL_DARK, 0.12f + 0.1f * depth, 22)
                    .setMotion(d.scale(0.004)).spawn(f.level, p.x, p.y, p.z);
        }
        if (RANDOM.nextFloat() < 0.35f) {
            Vec3 p = middle.add(jitter(width * 0.5), jitter(height * 0.4), jitter(width * 0.5));
            f.streak(0.2f, 0.2f, 5).setColorData(Fx.color(0xFFFFFF, steel)).setMotion(0, -0.06, 0).spawn(f.level, p.x, p.y, p.z);
        }
    }

    /** A blow on its plating: a clank, a bright scrape where it landed, chips flicked back toward the striker. */
    static void plateHit(Fx f, Vec3 middle, Vec3 from, float width, int rgb) {
        int steel = rgb == 0 ? STEEL : rgb;
        Vec3 d = toward(middle, from);
        Vec3 face = middle.add(d.scale(width * 0.55 + 0.15));
        WorldFx.flash(face, 0.5f + width * 0.15f, ColorMath.mix(steel, 0xFFFFFF, 0.6f), 4);
        WorldFx.crescent(face, d, 0.5f + width * 0.25f, (float) Math.toRadians(120), 0.12f, steel, 6);
        for (int i = 0; i < f.count(6); i++) {
            Rubble.throwShard(face.add(jitter(0.15), jitter(0.15), jitter(0.15)),
                    d.scale(0.12).add(jitter(0.07), 0.08 + RANDOM.nextDouble() * 0.06, jitter(0.07)), 0.035f, steel);
        }
        for (int i = 0; i < f.count(5); i++) {
            f.streak(0.3f, 0.25f, 5).setColorData(Fx.color(0xFFF4D8, steel)).setMotion(d.scale(0.25).add(randomDir().scale(0.12)))
                    .spawn(f.level, face.x, face.y, face.z);
        }
        f.sound(() -> SoundEvents.ANVIL_LAND, face, 0.3f, 1.7f);
    }

    /** Its plating giving way: the shell bursts, plates tumble off it to the floor, a ring of grit rolls out. */
    static void plateBreak(Fx f, Vec3 middle, Vec3 feet, float width, int rgb) {
        int steel = rgb == 0 ? STEEL : rgb;
        float height = (float) Math.max(0.8, (middle.y - feet.y) * 2);
        WorldFx.flash(middle, 1.2f + width * 0.4f, ColorMath.mix(steel, 0xFFFFFF, 0.5f), 6);
        WorldFx.dome(middle, Math.max(width * 0.7f, height * 0.55f) + 0.3f, 0xFFFFFF, 6, 0.25f, true);
        Vec3 ground = f.onGround(feet).add(0, 0.05, 0);
        WorldFx.shockwave(ground, width + 2.5f, steel, 12);
        BlockPos under = BlockPos.containing(ground.x, ground.y - 0.5, ground.z);
        for (int i = 0; i < f.count(10); i++) {
            Vec3 d = randomDir();
            Vec3 p = middle.add(d.x * width * 0.5, d.y * height * 0.4, d.z * width * 0.5);
            Rubble.throwChunk(f.level, Blocks.IRON_BLOCK.defaultBlockState(), under, p,
                    new Vec3(d.x * 0.18, 0.2 + RANDOM.nextDouble() * 0.2, d.z * 0.18), 0.1f + RANDOM.nextFloat() * 0.08f, 30);
        }
        for (int i = 0; i < f.count(14); i++) {
            Vec3 d = randomDir();
            Rubble.throwShard(middle.add(d.scale(width * 0.4)), d.scale(0.2).add(0, 0.1, 0), 0.05f, steel);
        }
        for (int i = 0; i < f.count(8); i++) {
            double ang = RANDOM.nextDouble() * Math.PI * 2;
            f.smoke(STEEL_DARK, 0.6f, 0.5f, 26).setMotion(Math.cos(ang) * 0.08, 0.01, Math.sin(ang) * 0.08)
                    .spawn(f.level, ground.x, ground.y + 0.2, ground.z);
        }
        f.sound(() -> SoundEvents.ANVIL_DESTROY, middle, 1.1f, 0.8f);
        f.sound(() -> SoundEvents.CHAIN_BREAK, middle, 1.2f, 0.6f);
    }

    // --- hardening -----------------------------------------------------------------------------------------------

    /** Once a second while hardened: the element's glyphs turning round it, a glow under it, its motes rising. */
    static void adapt(Fx f, Vec3 middle, Vec3 feet, float width, int tenths, int rgb) {
        float t = Math.min(1f, tenths / 10f);
        Vec3 ground = f.onGround(feet).add(0, 0.04, 0);
        WorldFx.groundGlow(ground, width * 0.7f + 0.8f + t, rgb, 24);
        WorldFx.edge(ground, width * 0.6f + 0.9f, rgb, 24);
        double r = width * 0.6 + 0.4;
        int glyphs = 3 + Math.round(5 * t);
        double turn = (f.level.getGameTime() % 80) / 80.0 * Math.PI * 2;
        for (int i = 0; i < glyphs; i++) {
            double a = turn + i * Math.PI * 2 / glyphs;
            Vec3 p = middle.add(Math.cos(a) * r, -0.1 + 0.15 * Math.sin(a * 2), Math.sin(a) * r);
            PowerCueVfx.sprite(ModParticles.GLYPH, ColorMath.mix(rgb, 0xFFFFFF, 0.45f), rgb, 0.14f + 0.06f * t, 22)
                    .setMotion(-Math.sin(a) * 0.03, 0.004, Math.cos(a) * 0.03).spawn(f.level, p.x, p.y, p.z);
        }
        for (int i = 0; i < f.count(3 + 5 * t); i++) {
            Vec3 p = ground.add(jitter(width * 0.6), 0.1, jitter(width * 0.6));
            PowerCueVfx.mote(f, ColorMath.mix(rgb, 0xFFFFFF, 0.3f), rgb, 0.3f, 22).setMotion(0, 0.05 + RANDOM.nextDouble() * 0.03, 0)
                    .spawn(f.level, p.x, p.y, p.z);
        }
    }

    /** A blow of its hardened element cut: the ward flares in that colour toward the striker and the rest sprays off it. */
    static void resist(Fx f, Vec3 middle, Vec3 from, float width, int rgb) {
        Vec3 d = toward(middle, from);
        Vec3 face = middle.add(d.scale(width * 0.55 + 0.2));
        WorldFx.crescent(face, d, 0.7f + width * 0.3f, (float) Math.toRadians(150), 0.22f, rgb, 8);
        WorldFx.crescent(face.add(0, 0.05, 0), d, 0.75f + width * 0.3f, (float) Math.toRadians(110), 0.06f, 0xFFFFFF, 6);
        WorldFx.flash(face, 0.6f + width * 0.2f, ColorMath.mix(rgb, 0xFFFFFF, 0.4f), 5);
        Vec3[] side = Fx.perpendiculars(d);
        for (int i = 0; i < f.count(8); i++) {
            Vec3 m = side[0].scale(jitter(1)).add(side[1].scale(jitter(1))).add(d.scale(0.4)).normalize().scale(0.18);
            PowerCueVfx.mote(f, 0xFFFFFF, rgb, 0.35f, 9).setMotion(m).spawn(f.level, face.x, face.y, face.z);
        }
        f.sound(() -> SoundEvents.SHIELD_BLOCK, face, 0.8f, 0.75f);
    }

    // --- stage lines ---------------------------------------------------------------------------------------------

    /** A burst stopped on a stage line: a hard white ring snaps shut round it, cracks spread on the floor, a low bell. */
    static void line(Fx f, Vec3 middle, Vec3 feet, float width, int rgb) {
        int pale = rgb == 0 ? 0xF2EEE4 : rgb;
        Vec3 ground = f.onGround(feet).add(0, 0.05, 0);
        WorldFx.edge(middle, width * 0.6f + 0.8f, pale, 10);
        WorldFx.edge(middle.add(0, 0.3, 0), width * 0.6f + 0.6f, pale, 8);
        WorldFx.flash(middle, 1.0f + width * 0.3f, 0xFFFFFF, 5);
        WorldFx.shockwave(ground, width + 3f, pale, 14);
        for (int i = 0; i < f.count(6); i++) {
            double a = RANDOM.nextDouble() * Math.PI * 2, rr = width * 0.5 + RANDOM.nextDouble() * 1.5;
            Vec3 p = ground.add(Math.cos(a) * rr, 0, Math.sin(a) * rr);
            f.decal(ElementLook.of("earth"), p, 0.8f + RANDOM.nextFloat() * 0.6f, 50);
        }
        f.sound(() -> SoundEvents.BELL_BLOCK, middle, 1.2f, 0.5f);
    }

    // --- answers -------------------------------------------------------------------------------------------------

    /** Pulling a flier down: first the ground under them glows and the air round them streams down; then they're dragged. */
    static void ground(Fx f, Vec3 flier, Vec3 under, boolean land, int rgb) {
        int c = rgb == 0 ? AIR : rgb;
        Vec3 ground = f.onGround(under).add(0, 0.05, 0);
        if (!land) {
            WorldFx.groundGlow(ground, 1.6f, c, 12);
            WorldFx.edge(ground, 1.3f, c, 12);
            for (int i = 0; i < f.count(6); i++) {
                Vec3 p = flier.add(jitter(1.2), 1 + RANDOM.nextDouble(), jitter(1.2));
                f.streak(0.6f, 0.25f, 8).setColorData(Fx.color(0xFFFFFF, c)).setMotion(0, -0.45, 0).spawn(f.level, p.x, p.y, p.z);
            }
            return;
        }
        WorldFx.beam(flier.add(0, 1, 0), ground, 0.5f, 0xFFFFFF, c, 6, false);
        WorldFx.shockwave(ground, 3.5f, c, 12);
        WorldFx.flash(ground.add(0, 0.3, 0), 1.6f, c, 5);
        for (int i = 0; i < f.count(10); i++) {
            Vec3 p = flier.add(jitter(0.8), RANDOM.nextDouble() * 2, jitter(0.8));
            f.streak(0.9f, 0.3f, 6).setColorData(Fx.color(0xFFFFFF, c)).setMotion(0, -0.9, 0).spawn(f.level, p.x, p.y, p.z);
        }
        f.sound(() -> SoundEvents.WARDEN_SONIC_BOOM, flier, 0.8f, 0.7f);
    }

    /** Reeling in whoever keeps away: a taut line to them, then it snaps tight and drags them in a rush of streaks. */
    static void reel(Fx f, Vec3 boss, Vec3 them, boolean land, int rgb) {
        int c = rgb == 0 ? ROPE : rgb;
        if (!land) {
            WorldFx.beam(boss, them, 0.07f, ColorMath.mix(c, 0xFFFFFF, 0.4f), c, 24, false);
            WorldFx.edge(f.onGround(them).add(0, 0.05, 0), 0.9f, c, 24);
            f.sound(() -> SoundEvents.FISHING_BOBBER_THROW, boss, 1.0f, 0.5f);
            return;
        }
        WorldFx.beam(boss, them, 0.18f, 0xFFFFFF, c, 6, false);
        Vec3 d = boss.subtract(them);
        double len = Math.max(0.1, d.length());
        Vec3 dir = d.scale(1 / len);
        for (int i = 0; i < f.count(12); i++) {
            Vec3 p = them.add(dir.scale(RANDOM.nextDouble() * len)).add(jitter(0.3), jitter(0.3), jitter(0.3));
            f.streak(0.7f, 0.25f, 6).setColorData(Fx.color(0xFFFFFF, c)).setMotion(dir.scale(0.6)).spawn(f.level, p.x, p.y, p.z);
        }
        f.sound(() -> SoundEvents.FISHING_BOBBER_RETRIEVE, them, 1.2f, 0.5f);
    }

    /** Sweeping summons away: a ring of floor lights round it, then a full turn of pale crescents and a rolling wave. */
    static void sweep(Fx f, Vec3 feet, float radius, boolean land, int rgb) {
        int c = rgb == 0 ? 0xE6DECB : rgb;
        Vec3 ground = f.onGround(feet).add(0, 0.05, 0);
        if (!land) {
            WorldFx.edge(ground, radius, c, 24);
            WorldFx.groundGlow(ground, radius, ColorMath.mix(c, 0x000000, 0.3f), 24);
            f.sound(() -> SoundEvents.PLAYER_ATTACK_SWEEP, feet, 1.2f, 0.5f);
            return;
        }
        Vec3 mid = ground.add(0, 1, 0);
        for (int i = 0; i < 4; i++) {
            double a = i * Math.PI / 2;
            WorldFx.crescent(mid.add(0, 0.1 * i, 0), new Vec3(Math.cos(a), 0, Math.sin(a)), radius * (0.6f + 0.1f * i),
                    (float) Math.toRadians(120), 0.5f, c, 8 + i);
        }
        WorldFx.shockwave(ground, radius + 1, c, 14);
        for (int i = 0; i < f.count(16); i++) {
            double a = RANDOM.nextDouble() * Math.PI * 2;
            f.streak(0.5f, 0.3f, 7).setColorData(Fx.color(0xFFFFFF, c)).setMotion(Math.cos(a) * 0.5, 0.02, Math.sin(a) * 0.5)
                    .spawn(f.level, mid.x, mid.y, mid.z);
        }
        f.sound(() -> SoundEvents.PLAYER_ATTACK_SWEEP, feet, 1.8f, 0.6f);
        f.sound(() -> SoundEvents.GENERIC_EXPLODE, feet, 0.5f, 1.4f);
    }

    // --- control -------------------------------------------------------------------------------------------------

    /** A control chain shaken off: links of light snap and fly, the hold's haze blows out of it in a ring. */
    static void shrug(Fx f, Vec3 middle, Vec3 feet, float width, int rgb) {
        int c = rgb == 0 ? 0xD8D2F0 : rgb;
        WorldFx.flash(middle, 0.9f + width * 0.3f, ColorMath.mix(c, 0xFFFFFF, 0.5f), 5);
        WorldFx.shockwave(f.onGround(feet).add(0, 0.05, 0), width + 2f, c, 10);
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            Vec3 p = middle.add(Math.cos(a) * width * 0.5, jitter(0.4), Math.sin(a) * width * 0.5);
            Rubble.throwShard(p, new Vec3(Math.cos(a) * 0.14, 0.1, Math.sin(a) * 0.14), 0.045f, c);
        }
        for (int i = 0; i < f.count(10); i++) {
            Vec3 d = randomDir();
            f.smoke(ColorMath.mix(c, 0x707080, 0.5f), 0.5f, 0.45f, 18).setMotion(d.x * 0.08, 0.02, d.z * 0.08)
                    .spawn(f.level, middle.x, middle.y, middle.z);
        }
        f.sound(() -> SoundEvents.CHAIN_BREAK, middle, 1.2f, 0.7f);
    }

    // --- phase wards (rf511) -------------------------------------------------------------------------------------------

    /**
     * Its ward: a sphere of light round it, banded by two slow rings of glyphs, over a lit circle on the floor. Raised,
     * the sphere snaps out of the floor with a flash, a wave and a deep chime; up, it holds faint and hums.
     */
    static void ward(Fx f, Vec3 middle, Vec3 feet, float width, boolean raise, int rgb) {
        int c = rgb == 0 ? 0x9FD8FF : rgb, pale = ColorMath.mix(c, 0xFFFFFF, 0.55f);
        float height = (float) Math.max(0.8, (middle.y - feet.y) * 2);
        float shell = Math.max(width * 0.75f, height * 0.6f) + 0.6f;
        Vec3 ground = f.onGround(feet).add(0, 0.05, 0);
        WorldFx.dome(middle, shell, c, 24, raise ? 0.22f : 0.1f, true);
        WorldFx.edge(ground, shell, c, 24);
        WorldFx.groundGlow(ground, shell, ColorMath.mix(c, 0x000000, 0.35f), 24);
        double turn = (f.level.getGameTime() % 120) / 120.0 * Math.PI * 2;
        for (int band = 0; band < 2; band++) {
            double y = (band == 0 ? 0.3 : -0.3) * height * 0.5, rr = Math.sqrt(Math.max(0.1, shell * shell - y * y));
            for (int i = 0; i < 8; i++) {
                double a = (band == 0 ? turn : -turn) + i * Math.PI / 4;
                Vec3 p = middle.add(Math.cos(a) * rr, y, Math.sin(a) * rr);
                PowerCueVfx.sprite(ModParticles.GLYPH, pale, c, 0.16f, 22).setMotion(-Math.sin(a) * 0.02, 0, Math.cos(a) * 0.02)
                        .spawn(f.level, p.x, p.y, p.z);
            }
        }
        if (!raise) {
            f.sound(() -> SoundEvents.BEACON_AMBIENT, middle, 0.5f, 0.6f);
            return;
        }
        WorldFx.flash(middle, 1.4f + width * 0.4f, pale, 6);
        WorldFx.shockwave(ground, shell + 3f, c, 16);
        for (int i = 0; i < f.count(18); i++) {
            Vec3 p = ground.add(jitter(shell), 0.1, jitter(shell));
            f.streak(0.8f, 0.3f, 10).setColorData(Fx.color(0xFFFFFF, c)).setMotion(0, 0.35 + RANDOM.nextDouble() * 0.2, 0)
                    .spawn(f.level, p.x, p.y, p.z);
        }
        f.sound(() -> SoundEvents.BEACON_ACTIVATE, middle, 1.5f, 0.6f);
        f.sound(() -> SoundEvents.AMETHYST_BLOCK_RESONATE, middle, 1.2f, 0.5f);
    }

    /** A blow turned by its ward: a hex-bright patch lights where it landed and the blow's sparks skate off the sphere. */
    static void wardHit(Fx f, Vec3 middle, Vec3 from, float width, int rgb) {
        int c = rgb == 0 ? 0x9FD8FF : rgb;
        Vec3 d = toward(middle, from);
        float shell = width * 0.75f + 0.6f;
        Vec3 face = middle.add(d.scale(shell));
        WorldFx.crescent(face, d, 0.9f + width * 0.2f, (float) Math.toRadians(140), 0.2f, c, 6);
        WorldFx.flash(face, 0.6f, ColorMath.mix(c, 0xFFFFFF, 0.6f), 4);
        Vec3[] side = Fx.perpendiculars(d);
        for (int i = 0; i < f.count(6); i++) {
            Vec3 m = side[0].scale(jitter(1)).add(side[1].scale(jitter(1))).normalize().scale(0.2);
            f.streak(0.3f, 0.2f, 5).setColorData(Fx.color(0xFFFFFF, c)).setMotion(m).spawn(f.level, face.x, face.y, face.z);
        }
        f.sound(() -> SoundEvents.AMETHYST_BLOCK_HIT, face, 1.0f, 0.6f);
    }

    /** Its ward giving way: the sphere bursts into falling panes of light, a ring rolls out, a glassy crash. */
    static void wardBreak(Fx f, Vec3 middle, Vec3 feet, float width, int rgb) {
        int c = rgb == 0 ? 0x9FD8FF : rgb;
        float height = (float) Math.max(0.8, (middle.y - feet.y) * 2);
        float shell = Math.max(width * 0.75f, height * 0.6f) + 0.6f;
        Vec3 ground = f.onGround(feet).add(0, 0.05, 0);
        WorldFx.flash(middle, 2f + width * 0.5f, 0xFFFFFF, 6);
        WorldFx.dome(middle, shell + 0.4f, 0xFFFFFF, 6, 0.3f, true);
        WorldFx.shockwave(ground, shell + 4f, c, 14);
        for (int i = 0; i < f.count(24); i++) {
            Vec3 d = randomDir();
            Rubble.throwShard(middle.add(d.scale(shell)), d.scale(0.16).add(0, 0.12, 0), 0.06f, ColorMath.mix(c, 0xFFFFFF, 0.3f));
        }
        f.sound(() -> SoundEvents.GLASS_BREAK, middle, 1.5f, 0.5f);
        f.sound(() -> SoundEvents.BEACON_DEACTIVATE, middle, 1.4f, 0.7f);
    }

    /** A ward knot: once a second a thread of light runs from it into the boss (its mend); killed, it bursts in shards. */
    static void knot(Fx f, Vec3 knot, Vec3 boss, boolean shatter, int rgb) {
        int c = rgb == 0 ? 0x9FD8FF : rgb;
        if (!shatter) {
            WorldFx.beam(knot, boss, 0.08f, ColorMath.mix(c, 0xFFFFFF, 0.5f), c, 20, false);
            Vec3 d = boss.subtract(knot);
            for (int i = 0; i < f.count(4); i++) {
                Vec3 p = knot.add(d.scale(RANDOM.nextDouble()));
                PowerCueVfx.mote(f, 0xFFFFFF, c, 0.25f, 14).setMotion(d.normalize().scale(0.12)).spawn(f.level, p.x, p.y, p.z);
            }
            PowerCueVfx.sprite(ModParticles.GLYPH, ColorMath.mix(c, 0xFFFFFF, 0.5f), c, 0.2f, 18).spawn(f.level, knot.x, knot.y + 0.7, knot.z);
            return;
        }
        WorldFx.flash(knot, 1.2f, ColorMath.mix(c, 0xFFFFFF, 0.5f), 5);
        WorldFx.dome(knot, 1.2f, c, 8, 0.2f, true);
        for (int i = 0; i < f.count(12); i++) {
            Vec3 d = randomDir();
            Rubble.throwShard(knot, d.scale(0.18).add(0, 0.08, 0), 0.05f, c);
        }
        f.sound(() -> SoundEvents.AMETHYST_CLUSTER_BREAK, knot, 1.3f, 0.6f);
    }

    private static Vec3 toward(Vec3 middle, Vec3 from) {
        Vec3 d = from.subtract(middle);
        return d.lengthSqr() < 1e-4 ? randomDir() : d.normalize();
    }
}
