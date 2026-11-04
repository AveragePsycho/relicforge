package com.jams.relicforge.shape;

import com.jams.relicforge.entity.MobVoice;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;

import static com.jams.relicforge.entity.MobVoice.l;

/**
 * Metamorph's voice (rf557, audit P11 E). Its knitting, blows, leaps and slams played single raw vanilla sounds, so the
 * subtitles read "Anvil lands" and "Explosion" while Facsimiles and Department Heads spoke in layered cues; now each is a
 * {@link MobVoice} cue of two or three layers under one {@code relicforge:say.shape.*} subtitle of its own ("Flesh knits").
 */
public final class ShapeCues {
    private ShapeCues() {}

    /** Polish P6: the Metamorph's own lead layers (tools/gen_flesh_sounds.py) where the Warden and the Ravager led. */
    static net.minecraft.sounds.SoundEvent own(String id) {
        return net.minecraft.sounds.SoundEvent.createVariableRangeEvent(com.jams.relicforge.RelicForge.id(id));
    }

    static final MobVoice.Cue KNIT = MobVoice.cue("shape.knit", l(SoundEvents.SLIME_BLOCK_BREAK, 0.6f, 0.9f, 0),
            l(own("shape.knit"), 0.9f, 1f, 0), l(SoundEvents.HONEY_BLOCK_SLIDE, 0.4f, 0.7f, 3));
    static final MobVoice.Cue UNKNIT = MobVoice.cue("shape.unknit", l(SoundEvents.SLIME_SQUISH, 0.7f, 0.7f, 0),
            l(SoundEvents.HONEY_BLOCK_BREAK, 0.4f, 0.6f, 2));
    static final MobVoice.Cue GROW = MobVoice.cue("shape.grow", l(SoundEvents.SLIME_BLOCK_PLACE, 0.7f, 0.7f, 0),
            l(SoundEvents.BONE_BLOCK_PLACE, 0.5f, 0.6f, 1));
    static final MobVoice.Cue SHED = MobVoice.cue("shape.shed", l(SoundEvents.SLIME_SQUISH, 0.7f, 1.1f, 0),
            l(SoundEvents.BONE_BLOCK_BREAK, 0.35f, 0.9f, 1));
    static final MobVoice.Cue APEX = MobVoice.cue("shape.apex", l(own("shape.apex"), 1.0f, 1f, 0), l(SoundEvents.BONE_BLOCK_BREAK, 0.8f, 0.5f, 4));
    static final MobVoice.Cue DEVASTATE = MobVoice.cue("shape.devastate", l(own("shape.devastate"), 1.2f, 1f, 0), l(SoundEvents.DEEPSLATE_BREAK, 1.0f, 0.5f, 2));
    static final MobVoice.Cue SHIELD = MobVoice.cue("shape.shield", l(SoundEvents.SHIELD_BLOCK, 0.8f, 0.7f, 0),
            l(SoundEvents.BONE_BLOCK_HIT, 0.6f, 0.6f, 0));
    static final MobVoice.Cue PARRY = MobVoice.cue("shape.parry", l(SoundEvents.BONE_BLOCK_PLACE, 0.8f, 1.4f, 0),
            l(SoundEvents.SHIELD_BLOCK, 0.6f, 1.2f, 0));
    static final MobVoice.Cue CLAWS = MobVoice.cue("shape.claws", l(SoundEvents.PLAYER_ATTACK_SWEEP, 0.5f, 1.6f, 0),
            l(SoundEvents.BONE_BLOCK_HIT, 0.4f, 1.2f, 0));
    static final MobVoice.Cue BLADE = MobVoice.cue("shape.blade", l(SoundEvents.PLAYER_ATTACK_SWEEP, 0.5f, 1.2f, 0),
            l(SoundEvents.BONE_BLOCK_BREAK, 0.4f, 1.3f, 0));
    static final MobVoice.Cue HAMMER = MobVoice.cue("shape.hammer", l(own("shape.slam"), 0.6f, 1.25f, 0),
            l(SoundEvents.BONE_BLOCK_BREAK, 0.5f, 0.6f, 0));
    static final MobVoice.Cue WHIP = MobVoice.cue("shape.whip", l(SoundEvents.PLAYER_ATTACK_CRIT, 0.6f, 1.4f, 0),
            l(SoundEvents.HONEY_BLOCK_SLIDE, 0.5f, 1.2f, 0));
    static final MobVoice.Cue STRIKE = MobVoice.cue("shape.strike", l(SoundEvents.SLIME_ATTACK, 0.6f, 0.6f, 0),
            l(SoundEvents.HONEY_BLOCK_BREAK, 0.4f, 0.8f, 0));
    static final MobVoice.Cue LEAP = MobVoice.cue("shape.leap", l(SoundEvents.RAVAGER_STEP, 0.6f, 1.1f, 0),
            l(SoundEvents.HONEY_BLOCK_SLIDE, 0.5f, 0.7f, 0));
    static final MobVoice.Cue LAND = MobVoice.cue("shape.land", l(SoundEvents.WARDEN_STEP, 0.6f, 0.7f, 0),
            l(SoundEvents.BONE_BLOCK_STEP, 0.5f, 0.6f, 0));
    static final MobVoice.Cue POUNCE = MobVoice.cue("shape.pounce", l(own("shape.pounce"), 0.7f, 1f, 0),
            l(SoundEvents.ZOGLIN_ANGRY, 0.4f, 1.2f, 1));
    static final MobVoice.Cue WHIRL = MobVoice.cue("shape.whirl", l(SoundEvents.PLAYER_ATTACK_SWEEP, 1.0f, 0.6f, 0),
            l(SoundEvents.TRIDENT_RIPTIDE_2, 0.7f, 1.3f, 0));
    static final MobVoice.Cue SLAM_RISE = MobVoice.cue("shape.slam_rise", l(SoundEvents.PHANTOM_SWOOP, 0.8f, 0.6f, 0),
            l(SoundEvents.WARDEN_AGITATED, 0.4f, 1.1f, 2));
    static final MobVoice.Cue SLAM = MobVoice.cue("shape.slam", l(own("shape.slam"), 1.0f, 1f, 0),
            l(SoundEvents.DEEPSLATE_BREAK, 0.8f, 0.6f, 0), l(SoundEvents.BONE_BLOCK_BREAK, 0.7f, 0.5f, 2));
    static final MobVoice.Cue REEL = MobVoice.cue("shape.reel", l(SoundEvents.FISHING_BOBBER_RETRIEVE, 1.0f, 0.6f, 0),
            l(SoundEvents.HONEY_BLOCK_SLIDE, 0.6f, 0.6f, 0));
    static final MobVoice.Cue LASH_WALL = MobVoice.cue("shape.lash", l(SoundEvents.TRIDENT_HIT_GROUND, 0.8f, 0.7f, 0),
            l(SoundEvents.SLIME_SQUISH, 0.5f, 0.6f, 0));
    static final MobVoice.Cue LASH = MobVoice.cue("shape.lash", l(SoundEvents.FISHING_BOBBER_THROW, 0.8f, 0.5f, 0),
            l(SoundEvents.HONEY_BLOCK_SLIDE, 0.5f, 0.8f, 0));
    static final MobVoice.Cue SEIZE = MobVoice.cue("shape.seize", l(SoundEvents.SLIME_JUMP, 0.6f, 0.6f, 0),
            l(SoundEvents.BONE_BLOCK_HIT, 0.5f, 0.6f, 0));
    static final MobVoice.Cue SQUEEZE = MobVoice.cue("shape.squeeze", l(SoundEvents.SLIME_ATTACK, 1.0f, 0.5f, 0),
            l(SoundEvents.BONE_BLOCK_HIT, 0.6f, 0.5f, 1));
    static final MobVoice.Cue THROW = MobVoice.cue("shape.throw", l(SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.0f, 0.5f, 0),
            l(SoundEvents.RAVAGER_ATTACK, 0.6f, 0.8f, 0));
    static final MobVoice.Cue SWEEP = MobVoice.cue("shape.claws", l(SoundEvents.PLAYER_ATTACK_SWEEP, 0.6f, 1.5f, 0),
            l(SoundEvents.BONE_BLOCK_HIT, 0.3f, 1.2f, 0));
    static final MobVoice.Cue THROWN_LAND = MobVoice.cue("shape.thrown", l(own("shape.slam"), 0.6f, 1.1f, 0),
            l(SoundEvents.BONE_BLOCK_BREAK, 0.5f, 0.6f, 0));
    static final MobVoice.Cue CONSUME = MobVoice.cue("shape.consume", l(SoundEvents.GENERIC_EAT, 1.0f, 0.6f, 0),
            l(SoundEvents.SLIME_SQUISH, 1.0f, 0.5f, 0), l(SoundEvents.HONEY_BLOCK_BREAK, 0.7f, 0.5f, 3));

    /** Plays a cue at an entity (server side), louder or quieter by {@code loudness}. */
    static void play(Entity at, MobVoice.Cue cue, float loudness) {
        if (at.level() instanceof ServerLevel level) MobVoice.playAt(level, at.getX(), at.getY(), at.getZ(), cue, SoundSource.PLAYERS, loudness, 1f);
    }

    static void play(Entity at, MobVoice.Cue cue) {
        play(at, cue, 1f);
    }
}
