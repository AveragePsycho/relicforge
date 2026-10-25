package com.jams.relicforge.bearer;

import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.entity.MobVoice;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;

import static com.jams.relicforge.entity.MobVoice.l;

/**
 * A bearer's wind-up and its interruption, voiced (rf557, audit P11 D). Every wind-up used to play the Evoker's
 * ("Evoker prepares attack" whatever the relic); now a low gathering hum under a layer of the relic's element, so a
 * fire relic winding up sounds unlike a frost one, and one subtitle of its own. Stronger relics sound deeper.
 */
public final class BearerCues {
    private BearerCues() {}

    private static final MobVoice.Layer HUM = l(SoundEvents.BEACON_AMBIENT, 0.8f, 1.4f, 0);
    private static final MobVoice.Layer GATHER = l(SoundEvents.ENCHANTMENT_TABLE_USE, 0.6f, 0.7f, 2);

    private static MobVoice.Cue windup(MobVoice.Layer element) {
        return MobVoice.cue("bearer.windup", HUM, GATHER, element);
    }

    static final MobVoice.Cue FIRE = windup(l(SoundEvents.FIRECHARGE_USE, 0.45f, 0.7f, 3));
    static final MobVoice.Cue FROST = windup(l(SoundEvents.AMETHYST_CLUSTER_HIT, 0.7f, 0.6f, 3));
    static final MobVoice.Cue STORM = windup(l(SoundEvents.RESPAWN_ANCHOR_CHARGE, 0.5f, 1.2f, 3));
    static final MobVoice.Cue WATER = windup(l(SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, 0.8f, 0.8f, 3));
    static final MobVoice.Cue STONE = windup(l(SoundEvents.GRINDSTONE_USE, 0.4f, 0.6f, 3));
    static final MobVoice.Cue DARK = windup(l(SoundEvents.SCULK_CATALYST_BLOOM, 0.7f, 0.7f, 3));
    static final MobVoice.Cue LIGHT = windup(l(SoundEvents.BEACON_POWER_SELECT, 0.4f, 1.3f, 3));
    static final MobVoice.Cue AIR = windup(l(SoundEvents.PHANTOM_FLAP, 0.6f, 0.6f, 3));
    static final MobVoice.Cue LIFE = windup(l(SoundEvents.HONEY_BLOCK_SLIDE, 0.6f, 0.6f, 3));
    static final MobVoice.Cue MIND = windup(l(SoundEvents.ILLUSIONER_PREPARE_BLINDNESS, 0.4f, 0.8f, 3));
    static final MobVoice.Cue PLAIN = windup(l(SoundEvents.AMETHYST_BLOCK_RESONATE, 0.6f, 0.7f, 3));
    /** The wind-up broken: the light gutters out. */
    static final MobVoice.Cue BROKEN = MobVoice.cue("bearer.interrupted", l(SoundEvents.FIRE_EXTINGUISH, 0.7f, 1.4f, 0),
            l(SoundEvents.AMETHYST_BLOCK_BREAK, 0.6f, 0.7f, 1));

    /** The wind-up cue for a relic, by its first element. */
    static MobVoice.Cue windupOf(RelicGenome g) {
        String e = g.elements().isEmpty() ? "" : g.elements().get(0);
        int colon = e.indexOf(':');
        if (colon >= 0) e = e.substring(colon + 1);
        return switch (e) {
            case "fire" -> FIRE;
            case "ice" -> FROST;
            case "lightning" -> STORM;
            case "water" -> WATER;
            case "earth", "metal" -> STONE;
            case "shadow", "void", "necrotic", "spatial" -> DARK;
            case "radiance" -> LIGHT;
            case "wind", "sound", "force" -> AIR;
            case "verdant", "blood", "corrosive" -> LIFE;
            case "psychic" -> MIND;
            default -> PLAIN;
        };
    }

    static void windup(Mob mob, RelicGenome g) {
        if (!(mob.level() instanceof ServerLevel level) || mob.isSilent()) return;
        float voice = 1.1f - 0.08f * g.rarity().ordinal(); // a stronger relic gathers deeper
        MobVoice.playAt(level, mob.getX(), mob.getEyeY(), mob.getZ(), windupOf(g), SoundSource.HOSTILE, 0.9f, voice);
    }

    static void broken(Mob mob) {
        if (!(mob.level() instanceof ServerLevel level) || mob.isSilent()) return;
        MobVoice.playAt(level, mob.getX(), mob.getEyeY(), mob.getZ(), BROKEN, SoundSource.HOSTILE, 0.9f, 1f);
    }
}
