package com.jams.relicforge.client.vfx;

import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.visual.ColorMath;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;

/**
 * The world primitives' own cues on the client (rf254; the WORKS_* codes in cast.Visuals).
 *
 * <ul>
 *   <li>The sky: the relic's light climbs from the caster high into the air and spreads into what it called: a sun's
 *   golden flare, a moon's pale ring, clouds closing in and rain falling round them, or a storm's fork.</li>
 *   <li>An enchantment lent: glyph motes in enchanting violet, tinted by the relic, wheel round the hand (or sweep up the
 *   armour) and draw in with a glint.</li>
 *   <li>A body made stronger or weaker: chevrons of light climb it with a ring rising from its feet, or dark motes sink
 *   off it and settle.</li>
 *   <li>A damage resisted: a faceted shell closes round the body and flashes; a weakness cracks shards off it.</li>
 * </ul>
 */
final class WorksFx {
    private WorksFx() {}

    private static final int ENCHANT_VIOLET = 0xB58CFF, SUN_GOLD = 0xFFD36B, MOON_SILVER = 0xCFD8FF, CLOUD = 0x8E949C,
            STORM = 0x4A4F5A, CURSE = 0x3A1626;

    static void play(Fx f, Vec3 a, Vec3 b, float r, int what) {
        switch (what) {
            case Visuals.WORKS_SKY -> sky(f, a, Math.round(r));
            case Visuals.WORKS_ENCHANT -> enchant(f, a, b, r >= 0.5f);
            case Visuals.WORKS_BODY -> body(f, a, (float) b.x, (float) b.y, r >= 0);
            case Visuals.WORKS_WARD -> ward(f, a, (float) b.x, (float) b.y, r);
            default -> {}
        }
    }

    // --- the sky ---------------------------------------------------------------------------------------

    /** Variants: 0 clear, 1 rain, 2 thunder, 3 sun, 4 moon (SkyWorks.Cue). */
    private static void sky(Fx f, Vec3 feet, int variant) {
        int tint = switch (variant) {
            case 1 -> CLOUD;
            case 2 -> STORM;
            case 3 -> SUN_GOLD;
            case 4 -> MOON_SILVER;
            default -> ColorMath.mix(SUN_GOLD, 0xFFFFFF, 0.5f);
        };
        int light = ColorMath.mix(f.highlight(), tint, 0.45f);
        double top = 26;
        // The climb: a column and a spiral of motes running up it.
        WorldFx.pillar(feet, (float) top, 0.35f, light, 26);
        WorldFx.shockwave(feet.add(0, 0.05, 0), 3.2f, f.primary(), 16);
        WorldFx.groundGlow(feet, 1.6f, light, 30);
        int n = f.count(40);
        for (int i = 0; i < n; i++) {
            double t = i / (double) n, ang = t * Math.PI * 8, rad = 0.9 - t * 0.5;
            f.glow(0.5f, 14 + RANDOM.nextInt(10)).setColorData(Fx.color(light, f.primary())).setMotion(0, 0.35 + t * 0.2, 0)
                    .spawn(f.level, feet.x + Math.cos(ang) * rad, feet.y + t * 4, feet.z + Math.sin(ang) * rad);
        }
        // What it opens into up there.
        Vec3 sky = feet.add(0, top, 0);
        switch (variant) {
            case 1, 2 -> {
                // Clouds roll inward into a whorl, then rain (or the storm's fork) comes down round the caster.
                int clouds = f.count(36);
                for (int i = 0; i < clouds; i++) {
                    double ang = RANDOM.nextDouble() * Math.PI * 2, rad = 6 + RANDOM.nextDouble() * 8;
                    Vec3 p = sky.add(Math.cos(ang) * rad, jitter(1.5), Math.sin(ang) * rad);
                    Vec3 in = sky.subtract(p).normalize().scale(0.12);
                    f.smoke(tint, 3.2f, 0.65f, 50 + RANDOM.nextInt(20)).setMotion(in.x - in.z * 0.6, 0, in.z + in.x * 0.6).spawn(f.level, p.x, p.y, p.z);
                }
                int drops = f.count(variant == 2 ? 30 : 40);
                for (int i = 0; i < drops; i++) {
                    Vec3 p = feet.add(jitter(7), 10 + RANDOM.nextDouble() * 8, jitter(7));
                    f.streak(0.8f, 0.5f, 18).setColorData(Fx.color(ColorMath.mix(0xBFD4FF, light, 0.3f), CLOUD)).setMotion(0, -0.9, 0)
                            .spawn(f.level, p.x, p.y, p.z);
                }
                if (variant == 2) {
                    Vec3 strike = feet.add(jitter(6), 0, jitter(6));
                    WorldFx.beam(sky.add(jitter(3), 0, jitter(3)), f.onGround(strike), 0.25f, 0xFFFFFF, light, 8, true);
                    WorldFx.flash(sky, 6f, ColorMath.mix(light, 0xFFFFFF, 0.6f), 6);
                    f.sound(() -> SoundEvents.LIGHTNING_BOLT_IMPACT, feet, 0.4f, 1.4f);
                }
            }
            case 4 -> {
                // A pale ring opens and a slow fall of silver motes drifts down.
                WorldFx.flash(sky, 5f, MOON_SILVER, 24);
                WorldFx.edge(sky, 5.5f, MOON_SILVER, 40);
                WorldFx.edge(sky, 3.5f, ColorMath.mix(MOON_SILVER, f.highlight(), 0.4f), 34);
                for (int i = 0; i < f.count(26); i++) {
                    Vec3 p = sky.add(jitter(6), jitter(1), jitter(6));
                    f.glow(0.35f, 50 + RANDOM.nextInt(30)).setColorData(Fx.color(MOON_SILVER, f.highlight())).setMotion(0, -0.18, 0)
                            .spawn(f.level, p.x, p.y, p.z);
                }
            }
            default -> {
                // A flare of sun that throws rays out across the sky.
                WorldFx.flash(sky, 7f, tint, 20);
                WorldFx.shockwave(sky, 9f, tint, 22);
                for (int i = 0; i < 12; i++) {
                    double ang = i * Math.PI / 6;
                    Vec3 dir = new Vec3(Math.cos(ang), 0.15, Math.sin(ang));
                    f.streak(3f, 1.2f, 16).setColorData(Fx.color(0xFFFFFF, tint)).setMotion(dir.x * 0.9, dir.y, dir.z * 0.9)
                            .spawn(f.level, sky.x, sky.y, sky.z);
                }
            }
        }
        AirDistortion.wave(feet.add(0, 1, 0), 3f, 0.5f, true);
    }

    // --- an enchantment lent ----------------------------------------------------------------------------

    private static void enchant(Fx f, Vec3 feet, Vec3 look, boolean armour) {
        int glyph = ColorMath.mix(ENCHANT_VIOLET, f.highlight(), 0.35f);
        if (armour) {
            // A ring of glyphs sweeps up the body, head to toe lit as it passes.
            for (int i = 0; i < f.count(36); i++) {
                double t = i / 36.0, ang = i * 0.9;
                f.glow(0.4f, 16 + RANDOM.nextInt(6)).setColorData(Fx.color(glyph, f.primary())).setMotion(-Math.sin(ang) * 0.04, 0.03, Math.cos(ang) * 0.04)
                        .spawn(f.level, feet.x + Math.cos(ang) * 0.7, feet.y + t * 2, feet.z + Math.sin(ang) * 0.7);
            }
            WorldFx.edge(feet.add(0, 0.05, 0), 0.9f, glyph, 20);
            WorldFx.flash(feet.add(0, 1.1, 0), 1.6f, glyph, 6);
        } else {
            // Glyphs wheel round the hand and draw into it with a glint.
            Vec3[] side = Fx.perpendiculars(look);
            Vec3 hand = feet.add(0, 1.2, 0).add(look.scale(0.55)).add(side[0].scale(0.35));
            int n = f.count(24);
            for (int i = 0; i < n; i++) {
                double ang = i * Math.PI * 2 / n;
                Vec3 off = side[0].scale(Math.cos(ang) * 0.9).add(side[1].scale(Math.sin(ang) * 0.9));
                Vec3 in = off.scale(-0.07);
                f.glow(0.35f, 14).setColorData(Fx.color(glyph, f.highlight())).setMotion(in.x, in.y, in.z)
                        .spawn(f.level, hand.x + off.x, hand.y + off.y, hand.z + off.z);
            }
            WorldFx.flash(hand, 0.9f, ColorMath.mix(glyph, 0xFFFFFF, 0.5f), 8);
        }
        f.sound(() -> SoundEvents.AMETHYST_BLOCK_CHIME, feet, 0.8f, 1.4f);
    }

    // --- a body changed ---------------------------------------------------------------------------------

    private static void body(Fx f, Vec3 feet, float width, float height, boolean up) {
        float rad = Math.max(0.4f, width * 0.8f);
        if (up) {
            int lift = ColorMath.mix(f.highlight(), SUN_GOLD, 0.25f);
            WorldFx.edge(feet.add(0, 0.05, 0), rad + 0.3f, lift, 14);
            for (int row = 0; row < 3; row++) {
                // Chevrons: little up-pointing pairs of streaks round the body, one row after another.
                double y = feet.y + height * (0.2 + row * 0.3);
                for (int i = 0; i < 6; i++) {
                    double ang = i * Math.PI / 3 + row * 0.5;
                    double x = feet.x + Math.cos(ang) * rad, z = feet.z + Math.sin(ang) * rad;
                    f.streak(0.5f, 0.6f, 10 + row * 3).setColorData(Fx.color(0xFFFFFF, lift)).setMotion(0, 0.22, 0).spawn(f.level, x, y, z);
                }
            }
            for (int i = 0; i < f.count(10); i++) {
                f.glow(0.4f, 14).setMotion(0, 0.12, 0).spawn(f.level, feet.x + jitter(rad), feet.y + RANDOM.nextDouble() * height, feet.z + jitter(rad));
            }
            f.sound(() -> SoundEvents.ARMOR_EQUIP_GOLD, feet, 0.6f, 1.3f);
        } else {
            int sink = ColorMath.mix(f.secondary(), CURSE, 0.55f);
            for (int i = 0; i < f.count(18); i++) {
                Vec3 p = feet.add(jitter(rad), height * (0.4 + RANDOM.nextDouble() * 0.7), jitter(rad));
                f.smoke(sink, 0.5f, 0.6f, 18 + RANDOM.nextInt(10)).setMotion(0, -0.08, 0).spawn(f.level, p.x, p.y, p.z);
            }
            WorldFx.groundGlow(feet, rad + 0.4f, sink, 24);
            WorldFx.edge(feet.add(0, 0.05, 0), rad + 0.4f, ColorMath.mix(sink, f.primary(), 0.4f), 18);
            f.sound(() -> SoundEvents.CHAIN_PLACE, feet, 0.6f, 0.7f);
        }
    }

    // --- a ward or a weakness --------------------------------------------------------------------------

    private static void ward(Fx f, Vec3 feet, float width, float height, float share) {
        Vec3 c = feet.add(0, height * 0.5, 0);
        float rad = Math.max(width, height) * 0.65f + 0.2f;
        if (share > 0) {
            int shell = ColorMath.mix(f.highlight(), 0xFFFFFF, 0.3f);
            WorldFx.dome(c, rad, shell, 14, 0.12f + 0.2f * Math.min(1, share), true);
            // Facets glinting on the shell.
            for (int i = 0; i < f.count(16); i++) {
                Vec3 d = Fx.randomDir();
                f.glow(0.45f, 10 + RANDOM.nextInt(6)).setColorData(Fx.color(0xFFFFFF, shell)).setMotion(0, 0, 0)
                        .spawn(f.level, c.x + d.x * rad, c.y + d.y * rad, c.z + d.z * rad);
            }
            f.sound(() -> SoundEvents.AMETHYST_BLOCK_PLACE, feet, 0.7f, share >= 1 ? 1.5f : 1.1f);
        } else {
            int crack = ColorMath.mix(f.primary(), CURSE, 0.5f);
            WorldFx.dome(c, rad, crack, 8, 0.15f, true);
            for (int i = 0; i < 8; i++) {
                Vec3 d = Fx.randomDir();
                Rubble.throwShard(c.add(d.scale(rad)), d.scale(0.12).add(0, 0.08, 0), 0.06f + RANDOM.nextFloat() * 0.05f,
                        i % 2 == 0 ? crack : f.secondary());
            }
            f.sound(() -> SoundEvents.GLASS_BREAK, feet, 0.6f, 0.7f);
        }
    }
}
