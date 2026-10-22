package com.jams.relicforge.client.vfx;

import com.jams.relicforge.core.visual.ColorMath;
import com.jams.relicforge.registry.ModParticles;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;
import static com.jams.relicforge.client.vfx.Fx.randomDir;

/**
 * Crews: two Crew-mates' elements meeting on one creature (a cross-casting combo, G12A), and a downed Crew-mate picked
 * up. Nothing about a combo is said in words: a hard white flash and its own sound tell you something happened, and
 * each effect has its own shape so players learn the pairs by seeing them. Lodestone sprites and {@link WorldFx}
 * shapes, as every relic visual is built.
 */
final class CrewVfx {
    private CrewVfx() {}

    /** The effects in core.party.Combo order (party.CrewCombos.EFFECT_ORDER), by the cue's theme. */
    private static final String[] EFFECTS = {"shatter", "chain", "blaze", "burst", "wither", "stagger", "implode", "rend"};

    static void combo(Fx f, Vec3 middle, Vec3 from, float radius, int effect, int rgb) {
        int hot = ColorMath.mix(rgb, 0xFFFFFF, 0.55f);
        // Every combo: a hard flash where the two met, and a thin ring so it reads at a distance.
        WorldFx.flash(middle, 1.4f + radius * 0.3f, hot, 6);
        WorldFx.edge(middle, 0.8f + radius * 0.4f, rgb, 10);
        String kind = effect >= 0 && effect < EFFECTS.length ? EFFECTS[effect] : "burst";
        switch (kind) {
            case "shatter" -> {
                for (int i = 0; i < f.count(18); i++) {
                    Vec3 d = randomDir();
                    Rubble.throwShard(middle.add(d.scale(0.3)), d.scale(0.22).add(0, 0.08, 0), 0.05f, ColorMath.mix(rgb, 0xFFFFFF, 0.3f));
                }
                f.sound(() -> SoundEvents.GLASS_BREAK, middle, 1.0f, 0.7f);
            }
            case "chain" -> {
                for (int i = 0; i < 4; i++) {
                    Vec3 to = middle.add(jitter(radius * 2), jitter(1.0), jitter(radius * 2));
                    WorldFx.beam(middle, to, 0.08f, 0xFFFFFF, rgb, 6, true);
                }
                f.sound(() -> SoundEvents.LIGHTNING_BOLT_IMPACT, middle, 0.5f, 1.6f);
            }
            case "blaze" -> {
                Vec3 ground = f.onGround(middle);
                WorldFx.shockwave(ground.add(0, 0.05, 0), radius + 1, rgb, 14);
                WorldFx.groundGlow(ground.add(0, 0.04, 0), radius + 0.5f, rgb, 30);
                for (int i = 0; i < f.count(20); i++) {
                    double a = RANDOM.nextDouble() * Math.PI * 2, r = RANDOM.nextDouble() * (radius + 0.5);
                    Vec3 p = ground.add(Math.cos(a) * r, 0.1, Math.sin(a) * r);
                    PowerCueVfx.sprite(ModParticles.FLAME, hot, rgb, 0.3f, 20).setMotion(0, 0.06 + RANDOM.nextDouble() * 0.05, 0)
                            .spawn(f.level, p.x, p.y, p.z);
                }
                f.sound(() -> SoundEvents.FIRECHARGE_USE, middle, 1.0f, 0.7f);
            }
            case "burst" -> {
                WorldFx.dome(middle, radius + 0.5f, rgb, 8, 0.2f, true);
                WorldFx.shockwave(f.onGround(middle).add(0, 0.05, 0), radius + 1.5f, rgb, 12);
                AirDistortion.wave(middle, radius + 1, 0.5f, false);
                f.sound(() -> SoundEvents.GENERIC_EXPLODE, middle, 0.6f, 1.3f);
            }
            case "wither" -> {
                for (int i = 0; i < f.count(14); i++) {
                    f.smoke(ColorMath.mix(rgb, 0x101010, 0.6f), 0.8f, 0.6f, 40).setMotion(randomDir().scale(0.04).add(0, 0.02, 0))
                            .spawn(f.level, middle.x + jitter(0.5), middle.y + jitter(0.5), middle.z + jitter(0.5));
                }
                f.sound(() -> SoundEvents.WITHER_SHOOT, middle, 0.4f, 1.4f);
            }
            case "stagger" -> {
                for (int i = 0; i < 3; i++) WorldFx.edge(middle.add(0, 0.6 + i * 0.25, 0), 0.5f + i * 0.2f, rgb, 14 + i * 4);
                f.sound(() -> SoundEvents.BELL_BLOCK, middle, 0.8f, 1.5f);
            }
            case "implode" -> {
                WorldFx.dome(middle, radius + 1, rgb, 10, 0.25f, true);
                for (int i = 0; i < f.count(20); i++) {
                    Vec3 d = randomDir();
                    Vec3 p = middle.add(d.scale(radius + 1));
                    PowerCueVfx.mote(f, hot, rgb, 0.35f, 12).setMotion(d.scale(-0.15)).spawn(f.level, p.x, p.y, p.z);
                }
                f.sound(() -> SoundEvents.ENDERMAN_TELEPORT, middle, 0.7f, 0.5f);
            }
            default -> { // rend
                Vec3 d = middle.subtract(from);
                d = d.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : d.normalize();
                WorldFx.crescent(middle, d, 0.9f, (float) Math.toRadians(140), 0.12f, rgb, 8);
                WorldFx.crescent(middle.add(0, 0.3, 0), d.scale(-1), 0.8f, (float) Math.toRadians(140), 0.1f, hot, 8);
                f.sound(() -> SoundEvents.PLAYER_ATTACK_SWEEP, middle, 1.0f, 0.6f);
            }
        }
    }

    /** A downed Crew-mate on their feet again: a column of the Crew's colour and a ring rolling out from them. */
    static void revive(Fx f, Vec3 feet, Vec3 by, int rgb) {
        Vec3 ground = f.onGround(feet);
        WorldFx.pillar(ground, 3f, 0.6f, rgb, 14);
        WorldFx.shockwave(ground.add(0, 0.05, 0), 2f, rgb, 12);
        for (int i = 0; i < f.count(12); i++) {
            Vec3 p = ground.add(jitter(0.6), 0.2, jitter(0.6));
            PowerCueVfx.mote(f, ColorMath.mix(rgb, 0xFFFFFF, 0.5f), rgb, 0.3f, 20).setMotion(0, 0.06, 0).spawn(f.level, p.x, p.y, p.z);
        }
    }
}
