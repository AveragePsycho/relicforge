package com.jams.relicforge.client.vfx;

import com.jams.relicforge.core.visual.ColorMath;
import com.jams.relicforge.core.visual.StationMove;
import com.jams.relicforge.registry.ModParticles;
import net.minecraft.world.phys.Vec3;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;
import static com.jams.relicforge.client.vfx.Fx.randomDir;

/**
 * Audit 2026-10-25 finding 11: what onlookers see of the forge, the lab and the grand works (the STATION PowerCue),
 * built from the same Lodestone sprites and {@link WorldFx} shapes as every relic visual, in the work's rank colour.
 * The sounds stay with the server, which already plays them for everyone round the station.
 */
final class StationVfx {
    private StationVfx() {}

    private static final int SPARK = 0xFFE2A0, EMBER = 0xFF8A2B, SOOT = 0x2A2522, ASH = 0x8C8680, STEAM = 0xE8ECEF,
            GOLD = 0xFFE7A0, WHITE_GOLD = 0xFFF6DC, BREW = 0x7FE0B0;

    static void play(Fx f, Vec3 a, Vec3 b, float r, StationMove move, int rgb) {
        com.jams.relicforge.client.living.ClientLiving.cue(move, a); // plan 01: the moving parts near it answer the beat
        int rank = rgb == 0 ? GOLD : rgb;
        switch (move) {
            case PUMP -> embers(f, a, 5, 0.04f, rank);
            case STRIKE_PERFECT -> {
                sparks(f, a, 16, 0.32f, rank);
                WorldFx.flash(a, 0.7f, ColorMath.mix(rank, 0xFFFFFF, 0.6f), 3);
            }
            case STRIKE_GOOD -> sparks(f, a, 6, 0.24f, rank);
            case STRIKE_MISS -> smoke(f, a, 3, ASH, 0.35f);
            case RING -> {
                WorldFx.edge(a, 0.8f, rank, 10);
                for (int i = 0; i < f.count(8); i++) {
                    double ang = Math.PI * 2 * i / 8;
                    Vec3 p = a.add(Math.cos(ang) * 0.6, 0, Math.sin(ang) * 0.6);
                    PowerCueVfx.mote(f, 0xFFFFFF, rank, 0.6f, 14).setMotion(0, 0.02, 0).spawn(f.level, p.x, p.y, p.z);
                }
            }
            case RUNE -> glyphs(f, a, 5, rank);
            case OVERHEAT -> {
                smoke(f, a, 5, SOOT, 0.7f);
                embers(f, a, 4, 0.08f, EMBER);
            }
            case FINISH -> finish(f, a, Math.round(r), rank, false);
            case CINDER -> {
                WorldFx.pillar(a.add(0, -0.3, 0), 1.8f, 0.35f, EMBER, 14);
                embers(f, a, 18, 0.07f, EMBER);
                WorldFx.flash(a, 1.0f, GOLD, 5);
            }
            case BOTCH -> smoke(f, a, 8, ASH, 0.6f);
            case SHATTER -> {
                WorldFx.flash(a, 1.6f, ColorMath.mix(rank, 0xFFFFFF, 0.4f), 5);
                WorldFx.shockwave(a.add(0, -0.5, 0), 2.6f, EMBER, 10);
                embers(f, a, 16, 0.14f, EMBER);
                for (int i = 0; i < f.count(10); i++) {
                    Vec3 d = randomDir();
                    Rubble.throwShard(a, new Vec3(d.x * 0.16, 0.12 + RANDOM.nextDouble() * 0.15, d.z * 0.16), 0.05f, rank);
                }
                smoke(f, a, 10, SOOT, 0.9f);
            }
            case BREW -> bubbles(f, a, 4, rank);
            case BREW_FINISH -> {
                bubbles(f, a, 10, rank);
                finish(f, a, Math.round(r), rank, true);
            }
            case SPILL -> {
                for (int i = 0; i < f.count(14); i++) {
                    Vec3 d = randomDir();
                    PowerCueVfx.sprite(ModParticles.DROPLET, BREW, ColorMath.mix(BREW, 0x203020, 0.5f), 0.14f, 18)
                            .setMotion(d.x * 0.12, 0.1 + RANDOM.nextDouble() * 0.1, d.z * 0.12).spawn(f.level, a.x, a.y, a.z);
                }
                smoke(f, a, 6, 0x4A5A3A, 0.6f);
            }
            case RISING -> rising(f, a, b, r, rank);
            case RISEN -> risen(f, a, b, r, rank, false);
            case TRANSCENDED -> risen(f, a, b, r, WHITE_GOLD, true);
        }
    }

    /** Sparks thrown up and out off a struck piece, falling as they cool. */
    private static void sparks(Fx f, Vec3 at, int n, float speed, int rank) {
        for (int i = 0; i < f.count(n); i++) {
            Vec3 d = randomDir();
            Vec3 v = new Vec3(d.x * speed, Math.abs(d.y) * speed * 0.8 + 0.08, d.z * speed);
            f.streak(0.35f, 0.22f, 7 + RANDOM.nextInt(5)).setColorData(Fx.color(SPARK, ColorMath.mix(rank, EMBER, 0.5f)))
                    .setMotion(v).spawn(f.level, at.x, at.y, at.z);
        }
    }

    /** Embers drifting up out of the hearth. */
    private static void embers(Fx f, Vec3 at, int n, float speed, int colour) {
        for (int i = 0; i < f.count(n); i++) {
            Vec3 p = at.add(jitter(0.25), jitter(0.12), jitter(0.25));
            PowerCueVfx.sprite(ModParticles.EMBER, ColorMath.mix(colour, 0xFFFFFF, 0.3f), EMBER, 0.1f + RANDOM.nextFloat() * 0.06f, 18 + RANDOM.nextInt(10))
                    .setMotion(jitter(speed * 0.4), speed + RANDOM.nextDouble() * speed, jitter(speed * 0.4)).spawn(f.level, p.x, p.y, p.z);
        }
    }

    private static void smoke(Fx f, Vec3 at, int n, int colour, float alpha) {
        for (int i = 0; i < f.count(n); i++) {
            Vec3 p = at.add(jitter(0.25), jitter(0.1), jitter(0.25));
            f.smoke(colour, 1.2f, alpha, 30 + RANDOM.nextInt(15)).setMotion(jitter(0.01), 0.02 + RANDOM.nextDouble() * 0.02, jitter(0.01))
                    .spawn(f.level, p.x, p.y, p.z);
        }
    }

    /** Rune glyphs lifting off the station and fading as they climb. */
    private static void glyphs(Fx f, Vec3 at, int n, int rank) {
        for (int i = 0; i < f.count(n); i++) {
            Vec3 p = at.add(jitter(0.4), jitter(0.1), jitter(0.4));
            PowerCueVfx.sprite(ModParticles.GLYPH, ColorMath.mix(rank, 0xFFFFFF, 0.5f), rank, 0.16f, 26)
                    .setMotion(0, 0.025 + RANDOM.nextDouble() * 0.02, 0).spawn(f.level, p.x, p.y, p.z);
        }
    }

    private static void bubbles(Fx f, Vec3 at, int n, int rank) {
        for (int i = 0; i < f.count(n); i++) {
            Vec3 p = at.add(jitter(0.2), 0, jitter(0.2));
            PowerCueVfx.sprite(ModParticles.BUBBLE, ColorMath.mix(rank, BREW, 0.5f), rank, 0.1f + RANDOM.nextFloat() * 0.05f, 16)
                    .setMotion(0, 0.03 + RANDOM.nextDouble() * 0.03, 0).spawn(f.level, p.x, p.y, p.z);
        }
    }

    /** A finished piece: a hiss of steam, a ring of light at its rank's colour; Masterwork and up a crown of sparks, Perfect gold. */
    private static void finish(Fx f, Vec3 at, int step, int rank, boolean brew) {
        if (!brew) smoke(f, at, 8, STEAM, 0.45f);
        WorldFx.edge(at, 0.9f + 0.15f * step, rank, 12);
        WorldFx.flash(at, 0.8f + 0.2f * step, ColorMath.mix(rank, 0xFFFFFF, 0.5f), 5);
        if (step >= 3) {
            for (int i = 0; i < f.count(10 + 4 * step); i++) {
                double ang = Math.PI * 2 * i / (10 + 4 * step);
                Vec3 v = new Vec3(Math.cos(ang) * 0.12, 0.22, Math.sin(ang) * 0.12);
                f.streak(0.4f, 0.25f, 12).setColorData(Fx.color(0xFFFFFF, step >= 4 ? GOLD : rank)).setMotion(v).spawn(f.level, at.x, at.y, at.z);
            }
        }
        if (step >= 4) WorldFx.pillar(at.add(0, -0.3, 0), 2.4f, 0.3f, GOLD, 18);
    }

    /** An Apotheosis under way: light climbing the crucible as far as it's done, motes drawn in toward the middle. */
    private static void rising(Fx f, Vec3 floor, Vec3 top, float done, int rank) {
        double h = Math.max(1, (top.y - floor.y) * Math.max(0.05, done));
        WorldFx.pillar(floor, (float) h, 0.5f, ColorMath.mix(rank, 0xFFFFFF, 0.4f), 22);
        for (int i = 0; i < f.count(6); i++) {
            Vec3 d = randomDir();
            Vec3 p = floor.add(d.x * 2, RANDOM.nextDouble() * h, d.z * 2);
            PowerCueVfx.mote(f, 0xFFFFFF, rank, 0.7f, 20).setMotion(-d.x * 0.08, 0.02, -d.z * 0.08).spawn(f.level, p.x, p.y, p.z);
        }
    }

    /** A piece risen: a pillar up the crucible, a ring shocking out over its floor, and a crown of light bursting at the frame. */
    private static void risen(Fx f, Vec3 floor, Vec3 frame, float height, int colour, boolean transcend) {
        float tall = Math.max(4, height);
        WorldFx.pillar(floor, tall, transcend ? 1.4f : 0.9f, colour, transcend ? 60 : 40);
        WorldFx.shockwave(floor.add(0, 0.1, 0), transcend ? 14 : 7, colour, transcend ? 30 : 20);
        WorldFx.flash(frame, transcend ? 4f : 2.5f, 0xFFFFFF, 8);
        WorldFx.dome(frame, transcend ? 2.2f : 1.4f, colour, transcend ? 24 : 16, 0.3f, true);
        int n = transcend ? 48 : 28;
        for (int i = 0; i < f.count(n); i++) {
            double ang = Math.PI * 2 * i / n;
            Vec3 v = new Vec3(Math.cos(ang) * 0.3, 0.15 + RANDOM.nextDouble() * 0.2, Math.sin(ang) * 0.3);
            f.streak(0.6f, 0.35f, 18).setColorData(Fx.color(0xFFFFFF, colour)).setMotion(v).spawn(f.level, frame.x, frame.y, frame.z);
        }
        for (int i = 0; i < f.count(transcend ? 40 : 20); i++) {
            Vec3 p = floor.add(jitter(1.2), RANDOM.nextDouble() * tall, jitter(1.2));
            PowerCueVfx.mote(f, 0xFFFFFF, colour, 0.9f, 40).setMotion(0, 0.04, 0).spawn(f.level, p.x, p.y, p.z);
        }
    }
}
