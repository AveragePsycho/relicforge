package com.jams.relicforge.client.vfx;

import com.jams.relicforge.core.compose.ProcCues;
import com.jams.relicforge.core.visual.ColorMath;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

import java.util.function.Supplier;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;
import static com.jams.relicforge.client.vfx.Fx.randomDir;

/**
 * Themed cues (rf254, core.compose.ProcCues): a modifier's proc, a boon's pulse or a trigger going off, drawn as itself.
 * Each cue has a colour of its own (or the relic's, where it says so), a shape and a pair of sounds, so frost reads as
 * frost on a fire relic and a hymn sounds like one whatever its element. Small and quick: they ride on top of the
 * effect's own visuals, never instead of them.
 */
public final class ProcFx {
    private ProcFx() {}

    /** How a cue is laid out. */
    private enum Shape {
        /** A flash and shards flung out. */ SHARDS,
        /** Motes rising up the body, a faint column. */ RISE,
        /** Motes drifting down from above the head. */ FALL,
        /** A ring kicked across the ground. */ RING,
        /** Short spikes stabbing outward. */ SPIKES,
        /** A tight spiral of smoke and glints. */ SWIRL,
        /** A line drawn from the source to where it lands, then a flash. */ BEAM,
        /** A halo above the head with motes sinking from it. */ CROWN,
        /** A slash across the creature. */ SLASH,
        /** A brief shell around the body. */ SHELL
    }

    /** -1 colour: the relic's own highlight. */
    private record Look(int color, Shape shape, Supplier<SoundEvent> sound, float pitch, Supplier<SoundEvent> layer, float layerPitch) {}

    private static Look look(String cue) {
        return switch (cue) {
            case "frost" -> new Look(0xBFE8FF, Shape.SHARDS, () -> SoundEvents.GLASS_BREAK, 1.6f, () -> SoundEvents.POWDER_SNOW_STEP, 0.8f);
            case "blood" -> new Look(0xB0102A, Shape.FALL, () -> SoundEvents.PLAYER_HURT_SWEET_BERRY_BUSH, 0.8f, () -> SoundEvents.SLIME_SQUISH_SMALL, 0.7f);
            case "soul" -> new Look(0x5FE3E8, Shape.RISE, () -> SoundEvents.SOUL_ESCAPE, 1.0f, () -> SoundEvents.SCULK_CLICKING, 1.2f);
            case "howl" -> new Look(-1, Shape.RING, () -> SoundEvents.WOLF_HOWL, 1.0f, () -> SoundEvents.RAVAGER_ROAR, 1.6f);
            case "rattle" -> new Look(0xE8E2D0, Shape.SPIKES, () -> SoundEvents.BONE_BLOCK_BREAK, 1.4f, () -> SoundEvents.SKELETON_HURT, 1.6f);
            case "chain" -> new Look(0x9AA0A8, Shape.BEAM, () -> SoundEvents.CHAIN_PLACE, 1.0f, () -> SoundEvents.CHAIN_BREAK, 1.3f);
            case "holy" -> new Look(0xFFE9A0, Shape.RISE, () -> SoundEvents.BELL_BLOCK, 1.6f, () -> SoundEvents.AMETHYST_BLOCK_RESONATE, 1.2f);
            case "shadow" -> new Look(0x2A1A3A, Shape.SWIRL, () -> SoundEvents.SOUL_ESCAPE, 0.5f, () -> SoundEvents.ENDERMAN_TELEPORT, 0.6f);
            case "gold" -> new Look(0xFFC83A, Shape.SHARDS, () -> SoundEvents.ITEM_PICKUP, 0.7f, () -> SoundEvents.AMETHYST_BLOCK_CHIME, 1.8f);
            case "ember" -> new Look(0xFF6A1F, Shape.RISE, () -> SoundEvents.FIRECHARGE_USE, 1.2f, () -> SoundEvents.FIRE_AMBIENT, 1.0f);
            case "thorn" -> new Look(0x4F7A2A, Shape.SPIKES, () -> SoundEvents.THORNS_HIT, 1.0f, () -> SoundEvents.GRASS_BREAK, 0.8f);
            case "bloom" -> new Look(0xF2A7D8, Shape.RISE, () -> SoundEvents.FLOWERING_AZALEA_PLACE, 1.2f, () -> SoundEvents.AMETHYST_BLOCK_CHIME, 1.4f);
            case "ward" -> new Look(0x8FD3FF, Shape.SHELL, () -> SoundEvents.BEACON_POWER_SELECT, 1.6f, () -> SoundEvents.ARMOR_EQUIP_DIAMOND, 1.0f);
            case "hymn" -> new Look(0xFFF1C8, Shape.CROWN, () -> SoundEvents.NOTE_BLOCK_CHIME.value(), 1.0f, () -> SoundEvents.NOTE_BLOCK_BELL.value(), 1.2f);
            case "hex" -> new Look(0x8A3FD1, Shape.SWIRL, () -> SoundEvents.EVOKER_CAST_SPELL, 1.3f, () -> SoundEvents.WITCH_AMBIENT, 1.4f);
            case "spark" -> new Look(-1, Shape.SPIKES, () -> SoundEvents.AMETHYST_BLOCK_HIT, 1.6f, () -> SoundEvents.FIREWORK_ROCKET_TWINKLE, 1.4f);
            case "surge" -> new Look(0x5FD3FF, Shape.RING, () -> SoundEvents.BEACON_ACTIVATE, 1.6f, () -> SoundEvents.AMETHYST_BLOCK_RESONATE, 1.8f);
            case "tide" -> new Look(0x2F8FD8, Shape.RING, () -> SoundEvents.GENERIC_SPLASH, 1.0f, () -> SoundEvents.TRIDENT_RIPTIDE_1, 1.2f);
            case "inferno" -> new Look(0xFF4A10, Shape.SHARDS, () -> SoundEvents.BLAZE_SHOOT, 0.8f, () -> SoundEvents.FIRECHARGE_USE, 0.7f);
            case "dawn" -> new Look(0xFFD27A, Shape.RISE, () -> SoundEvents.BEACON_ACTIVATE, 1.8f, () -> SoundEvents.AMETHYST_BLOCK_RESONATE, 1.5f);
            case "watch" -> new Look(0x9EE6FF, Shape.BEAM, () -> SoundEvents.SPYGLASS_USE, 1.2f, () -> SoundEvents.AMETHYST_BLOCK_CHIME, 1.9f);
            case "execute" -> new Look(0xD01F1F, Shape.SLASH, () -> SoundEvents.PLAYER_ATTACK_CRIT, 0.8f, () -> SoundEvents.ANVIL_LAND, 1.5f);
            case "duel" -> new Look(-1, Shape.SLASH, () -> SoundEvents.PLAYER_ATTACK_SWEEP, 1.4f, () -> SoundEvents.ANVIL_LAND, 1.9f);
            case "vanish" -> new Look(0xC8C8FF, Shape.SWIRL, () -> SoundEvents.ILLUSIONER_MIRROR_MOVE, 1.0f, () -> SoundEvents.ENDERMAN_TELEPORT, 1.4f);
            case "last_breath" -> new Look(0xF2F2F2, Shape.RISE, () -> SoundEvents.TOTEM_USE, 1.6f, () -> SoundEvents.BEACON_POWER_SELECT, 0.6f);
            case "reap" -> new Look(0x5FE3E8, Shape.SLASH, () -> SoundEvents.SOUL_ESCAPE, 0.8f, () -> SoundEvents.PLAYER_ATTACK_SWEEP, 0.7f);
            case "crater" -> new Look(0x8B6A45, Shape.RING, () -> SoundEvents.GENERIC_EXPLODE, 1.4f, () -> SoundEvents.GRAVEL_BREAK, 0.6f);
            case "night" -> new Look(0x6A7AD8, Shape.FALL, () -> SoundEvents.AMETHYST_BLOCK_CHIME, 0.6f, () -> SoundEvents.PHANTOM_AMBIENT, 1.6f);
            case "giant" -> new Look(0xC07A4A, Shape.RING, () -> SoundEvents.RAVAGER_STEP, 0.7f, () -> SoundEvents.IRON_GOLEM_STEP, 0.6f);
            case "stride" -> new Look(0xCFEFE6, Shape.SPIKES, () -> SoundEvents.PHANTOM_FLAP, 1.6f, () -> SoundEvents.PLAYER_ATTACK_SWEEP, 1.9f);
            default -> new Look(-1, Shape.SHARDS, () -> SoundEvents.AMETHYST_BLOCK_CHIME, 1.3f, () -> SoundEvents.AMETHYST_BLOCK_STEP, 1.0f);
        };
    }

    /**
     * @param at   the middle of whatever it landed on (or the spot)
     * @param from where it came from (the caster's hand), for the cues that draw a line
     * @param size the creature's height (0 for a spot on the ground)
     * @param cue  the cue's index in {@link ProcCues#CUES}
     */
    public static void play(Fx f, Vec3 at, Vec3 from, float size, int cue) {
        String id = ProcCues.of(cue);
        if (id.isEmpty()) return;
        Look l = look(id);
        int c = l.color() < 0 ? f.highlight() : l.color();
        int deep = ColorMath.mix(c, 0x000000, 0.45f);
        float h = Math.max(0.6f, size);
        Vec3 feet = at.add(0, -h * 0.5, 0);
        switch (l.shape()) {
            case SHARDS -> {
                WorldFx.flash(at, 0.6f + 0.2f * h, c, 5);
                for (int i = 0; i < f.count(8); i++) {
                    f.streak(0.45f, 0.45f, 7).setColorData(Fx.color(c, deep)).setMotion(randomDir().scale(0.22))
                            .spawn(f.level, at.x, at.y, at.z);
                }
            }
            case RISE -> {
                WorldFx.pillar(f.onGround(feet), h + 0.8f, 0.35f, c, 10);
                for (int i = 0; i < f.count(8); i++) {
                    Vec3 p = feet.add(jitter(0.45), RANDOM.nextDouble() * h, jitter(0.45));
                    f.glow(0.55f, 16 + RANDOM.nextInt(8)).setColorData(Fx.color(c, deep)).setMotion(jitter(0.01), 0.05, jitter(0.01))
                            .spawn(f.level, p.x, p.y, p.z);
                }
            }
            case FALL -> {
                Vec3 top = feet.add(0, h + 0.6, 0);
                for (int i = 0; i < f.count(9); i++) {
                    Vec3 p = top.add(jitter(0.5), jitter(0.15), jitter(0.5));
                    f.glow(0.4f, 18 + RANDOM.nextInt(8)).setColorData(Fx.color(c, deep)).setMotion(jitter(0.01), -0.06, jitter(0.01))
                            .spawn(f.level, p.x, p.y, p.z);
                }
                WorldFx.flash(at, 0.5f, c, 4);
            }
            case RING -> {
                Vec3 g = f.onGround(feet);
                WorldFx.shockwave(g.add(0, 0.05, 0), 1.6f + 0.4f * h, c, 10);
                for (int i = 0; i < f.count(8); i++) {
                    double ang = i * Math.PI * 2 / Math.max(1, f.count(8));
                    Vec3 out = new Vec3(Math.cos(ang), 0.1, Math.sin(ang));
                    f.smoke(c, 0.8f, 0.5f, 14).setMotion(out.scale(0.12)).spawn(f.level, g.x, g.y + 0.1, g.z);
                }
            }
            case SPIKES -> {
                for (int i = 0; i < f.count(7); i++) {
                    Vec3 d = randomDir().multiply(1, 0.5, 1).normalize();
                    f.streak(0.8f, 0.55f, 6).setColorData(Fx.color(c, deep)).setMotion(d.scale(0.35)).spawn(f.level, at.x, at.y, at.z);
                }
                WorldFx.flash(at, 0.45f, c, 3);
            }
            case SWIRL -> {
                for (int i = 0; i < f.count(10); i++) {
                    double ang = i * 0.9, y = i * h / 10.0;
                    Vec3 p = feet.add(Math.cos(ang) * 0.6, y, Math.sin(ang) * 0.6);
                    f.smoke(c, 0.7f, 0.55f, 16).setMotion(-Math.sin(ang) * 0.05, 0.02, Math.cos(ang) * 0.05).spawn(f.level, p.x, p.y, p.z);
                }
                WorldFx.flash(at, 0.5f, c, 4);
            }
            case BEAM -> {
                WorldFx.beam(from, at, 0.06f, c, deep, 6, false);
                WorldFx.flash(at, 0.5f, c, 4);
            }
            case CROWN -> {
                Vec3 top = feet.add(0, h + 0.5, 0);
                WorldFx.edge(top, 0.55f, c, 14);
                for (int i = 0; i < f.count(6); i++) {
                    double ang = i * Math.PI * 2 / Math.max(1, f.count(6));
                    Vec3 p = top.add(Math.cos(ang) * 0.55, 0, Math.sin(ang) * 0.55);
                    f.glow(0.4f, 18).setColorData(Fx.color(c, deep)).setMotion(0, -0.03, 0).spawn(f.level, p.x, p.y, p.z);
                }
            }
            case SLASH -> {
                Vec3 dir = at.subtract(from);
                if (dir.lengthSqr() < 1e-6) dir = new Vec3(0, 0, 1);
                WorldFx.crescent(at, dir.normalize(), 0.6f + 0.25f * h, (float) Math.toRadians(150), 0.12f, c, 6);
                for (int i = 0; i < f.count(5); i++) {
                    f.streak(0.5f, 0.4f, 6).setColorData(Fx.color(c, deep)).setMotion(randomDir().scale(0.18)).spawn(f.level, at.x, at.y, at.z);
                }
            }
            case SHELL -> {
                WorldFx.dome(feet, 0.6f + 0.3f * h, c, 10, 0.25f, true);
                WorldFx.flash(at, 0.4f, c, 4);
            }
        }
        f.sound(l.sound(), at, 0.6f, l.pitch() * (0.95f + RANDOM.nextFloat() * 0.1f));
        f.sound(l.layer(), at, 0.35f, l.layerPitch());
    }
}
