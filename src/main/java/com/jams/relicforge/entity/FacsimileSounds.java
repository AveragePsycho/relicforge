package com.jams.relicforge.entity;

import com.jams.relicforge.entity.MobVoice.Layer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * A Facsimile's voice. No single vanilla sound is ever played on its own: every cue is two or
 * three of them stacked, pitched low, each layer's pitch and volume jittered and some layers
 * landing a tick or few after the others, so nothing reads as a sound you already know. Each body
 * also speaks a little higher or lower than the next (its own voice), and a brood's spawn higher
 * still. Server side: the layers are broadcast to everyone in earshot. rf312: the layers play through
 * {@link MobVoice}'s subtitle-less wrappers and each cue shows one line of its own ("Facsimile groans").
 */
final class FacsimileSounds {

    /** What it can sound like. */
    enum Cue {
        // Being.
        // (rf557: written at 0.6-0.65, not 0.5, so each body's own voice isn't lost to the engine's 0.5 floor.)
        AMBIENT("facsimile.groan", l(SoundEvents.ZOMBIE_VILLAGER_AMBIENT, 0.55f, 0.6f, 0), l(SoundEvents.WARDEN_AMBIENT, 0.35f, 0.7f, 3),
                l(SoundEvents.SCULK_CLICKING, 0.4f, 0.65f, 9)),
        HURT("facsimile.hurt", l(SoundEvents.PLAYER_HURT, 0.75f, 0.62f, 0), l(SoundEvents.RAVAGER_HURT, 0.45f, 0.75f, 0),
                l(SoundEvents.BONE_BLOCK_BREAK, 0.6f, 0.6f, 1)),
        DEATH("facsimile.death", l(SoundEvents.PLAYER_DEATH, 0.8f, 0.6f, 0), l(SoundEvents.WARDEN_DEATH, 0.55f, 0.85f, 2),
                l(SoundEvents.HONEY_BLOCK_BREAK, 0.9f, 0.6f, 8), l(SoundEvents.BONE_BLOCK_BREAK, 0.8f, 0.6f, 14)),
        // rf557 (audit P11 D): voices by body. Crawlers and centipedes chitter, stacked bodies are heavy, winged ones airy.
        CHITTER_AMBIENT("facsimile.chitter", l(SoundEvents.SILVERFISH_AMBIENT, 0.55f, 0.6f, 0), l(SoundEvents.SPIDER_AMBIENT, 0.4f, 0.65f, 2),
                l(SoundEvents.SCULK_CLICKING, 0.45f, 0.7f, 6)),
        CHITTER_HURT("facsimile.hurt", l(SoundEvents.SPIDER_HURT, 0.6f, 0.65f, 0), l(SoundEvents.SILVERFISH_HURT, 0.55f, 0.6f, 0),
                l(SoundEvents.BONE_BLOCK_BREAK, 0.5f, 0.65f, 1)),
        CHITTER_DEATH("facsimile.death", l(SoundEvents.SPIDER_DEATH, 0.75f, 0.6f, 0), l(SoundEvents.SILVERFISH_DEATH, 0.6f, 0.6f, 2),
                l(SoundEvents.HONEY_BLOCK_BREAK, 0.8f, 0.6f, 6), l(SoundEvents.BONE_BLOCK_BREAK, 0.8f, 0.6f, 11)),
        HEAVY_AMBIENT("facsimile.groan", l(SoundEvents.RAVAGER_AMBIENT, 0.45f, 0.6f, 0), l(SoundEvents.ZOMBIE_VILLAGER_AMBIENT, 0.45f, 0.6f, 2),
                l(SoundEvents.HOGLIN_AMBIENT, 0.3f, 0.65f, 5)),
        HEAVY_HURT("facsimile.hurt", l(SoundEvents.RAVAGER_HURT, 0.6f, 0.7f, 0), l(SoundEvents.IRON_GOLEM_HURT, 0.45f, 0.6f, 0),
                l(SoundEvents.BONE_BLOCK_BREAK, 0.6f, 0.6f, 1)),
        HEAVY_DEATH("facsimile.death", l(SoundEvents.RAVAGER_DEATH, 0.7f, 0.65f, 0), l(SoundEvents.PLAYER_DEATH, 0.6f, 0.6f, 2),
                l(SoundEvents.HONEY_BLOCK_BREAK, 0.9f, 0.6f, 8), l(SoundEvents.BONE_BLOCK_BREAK, 0.9f, 0.6f, 13)),
        AIRY_AMBIENT("facsimile.groan", l(SoundEvents.PHANTOM_AMBIENT, 0.4f, 0.65f, 0), l(SoundEvents.ZOMBIE_VILLAGER_AMBIENT, 0.4f, 0.7f, 2),
                l(SoundEvents.PHANTOM_FLAP, 0.3f, 0.6f, 5)),
        AIRY_HURT("facsimile.hurt", l(SoundEvents.PHANTOM_HURT, 0.6f, 0.65f, 0), l(SoundEvents.PLAYER_HURT, 0.5f, 0.65f, 0),
                l(SoundEvents.BONE_BLOCK_BREAK, 0.45f, 0.65f, 1)),
        AIRY_DEATH("facsimile.death", l(SoundEvents.PHANTOM_DEATH, 0.75f, 0.6f, 0), l(SoundEvents.PLAYER_DEATH, 0.6f, 0.65f, 2),
                l(SoundEvents.HONEY_BLOCK_BREAK, 0.8f, 0.6f, 7), l(SoundEvents.BONE_BLOCK_BREAK, 0.7f, 0.6f, 12)),
        // Steps under the block's own (no subtitle): a chitin tick for a scuttler, a scrape for a dragger, bone under a rush.
        STEP_SCUTTLE(null, l(SoundEvents.SPIDER_STEP, 0.18f, 0.9f, 0)),
        STEP_DRAG(null, l(SoundEvents.HONEY_BLOCK_SLIDE, 0.22f, 0.6f, 0)),
        STEP_RUSH(null, l(SoundEvents.BONE_BLOCK_STEP, 0.45f, 0.6f, 0), l(SoundEvents.WARDEN_STEP, 0.25f, 0.8f, 0)),
        // Its quirks.
        FREEZE("facsimile.freeze", l(SoundEvents.BONE_BLOCK_HIT, 0.5f, 0.5f, 0), l(SoundEvents.WARDEN_TENDRIL_CLICKS, 0.45f, 0.6f, 1)),
        STARE("facsimile.stare", l(SoundEvents.ENDERMAN_STARE, 0.3f, 0.5f, 0), l(SoundEvents.WARDEN_LISTENING, 0.7f, 0.7f, 2)),
        LURCH("facsimile.lurch", l(SoundEvents.WARDEN_AGITATED, 0.7f, 0.8f, 0), l(SoundEvents.BONE_BLOCK_BREAK, 0.7f, 0.6f, 0),
                l(SoundEvents.PLAYER_HURT, 0.35f, 0.5f, 2)),
        SCREAM("facsimile.scream", l(SoundEvents.GHAST_SCREAM, 0.55f, 0.5f, 0), l(SoundEvents.SCULK_SHRIEKER_SHRIEK, 0.7f, 0.6f, 0),
                l(SoundEvents.ZOGLIN_ANGRY, 0.6f, 0.5f, 3)),
        /** rf557: unseen's hold ending, the rush beginning: a wet bone pop and a breath, enough to turn round to. */
        RELEASE("facsimile.release", l(SoundEvents.BONE_BLOCK_BREAK, 0.55f, 0.7f, 0), l(SoundEvents.WARDEN_SNIFF, 0.45f, 0.75f, 1),
                l(SoundEvents.HONEY_BLOCK_STEP, 0.4f, 0.6f, 2)),
        /** rf557: the mimic quirk's own subtitle, under the sounds it copies (which play with none). */
        ECHO("facsimile.echo", l(SoundEvents.SCULK_CLICKING, 0.3f, 1.4f, 0)),
        /** Unseen dropping its act: wounded, the statue stops pretending. */
        UNMASK("facsimile.unmask", l(SoundEvents.SCULK_SHRIEKER_SHRIEK, 0.8f, 0.5f, 0), l(SoundEvents.WARDEN_AGITATED, 0.8f, 0.6f, 1),
                l(SoundEvents.PLAYER_HURT, 0.5f, 0.5f, 4)),
        // 2026-11-03 (threat package): the chase, hearing, ambush and escape, each with a tell.
        /** Breaking into its bounding run: knuckles and claws hitting the ground, a ragged intake. */
        BURST("facsimile.burst", l(SoundEvents.RAVAGER_STEP, 0.6f, 0.75f, 0), l(SoundEvents.WARDEN_SNIFF, 0.6f, 0.6f, 1),
                l(SoundEvents.BONE_BLOCK_STEP, 0.7f, 0.6f, 3)),
        /** Crouched to pounce: a low rattle in the chest. */
        POUNCE_TELL("facsimile.pounce_tell", l(SoundEvents.WARDEN_LISTENING, 0.6f, 0.9f, 0), l(SoundEvents.ZOGLIN_ANGRY, 0.45f, 0.5f, 2)),
        POUNCE("facsimile.pounce", l(SoundEvents.GOAT_LONG_JUMP, 0.8f, 0.6f, 0), l(SoundEvents.WARDEN_AGITATED, 0.5f, 0.9f, 0)),
        POUNCE_HIT("facsimile.bite", l(SoundEvents.WARDEN_ATTACK_IMPACT, 0.8f, 0.7f, 0), l(SoundEvents.BONE_BLOCK_BREAK, 0.7f, 0.6f, 1)),
        /** Spent after a burst: panting, wet. */
        WINDED("facsimile.winded", l(SoundEvents.WOLF_PANT, 0.6f, 0.5f, 0), l(SoundEvents.HONEY_BLOCK_STEP, 0.35f, 0.55f, 4)),
        /** Stopped to listen: a click, a sniff. */
        LISTEN("facsimile.listen", l(SoundEvents.WARDEN_TENDRIL_CLICKS, 0.5f, 0.7f, 0), l(SoundEvents.WARDEN_SNIFF, 0.4f, 0.6f, 6)),
        /** Waiting in its corner: slow breathing. */
        BREATH("facsimile.breath", l(SoundEvents.WARDEN_SNIFF, 0.3f, 0.5f, 0), l(SoundEvents.HONEY_BLOCK_SLIDE, 0.2f, 0.5f, 10)),
        /** Breaking off to run: a hurt shriek going away. */
        FLEE("facsimile.flee", l(SoundEvents.WARDEN_HURT, 0.6f, 1.1f, 0), l(SoundEvents.PLAYER_HURT, 0.4f, 0.5f, 2),
                l(SoundEvents.SILVERFISH_HURT, 0.5f, 0.5f, 3)),
        /** Feeding where it hid. */
        FEED("facsimile.feed", l(SoundEvents.GENERIC_EAT, 0.8f, 0.5f, 0), l(SoundEvents.HONEY_BLOCK_BREAK, 0.6f, 0.5f, 3)),
        // Its moves: tells first, then the blow.
        BLADE_TELL("facsimile.blade_tell", l(SoundEvents.BONE_BLOCK_PLACE, 0.8f, 0.5f, 0), l(SoundEvents.WARDEN_AGITATED, 0.3f, 1.2f, 0),
                l(SoundEvents.GRINDSTONE_USE, 0.3f, 0.5f, 4)),
        BLADE_SWING("facsimile.slash", l(SoundEvents.PLAYER_ATTACK_SWEEP, 0.9f, 0.5f, 0), l(SoundEvents.WARDEN_ATTACK_IMPACT, 0.5f, 0.85f, 0)),
        GRAB_TELL("facsimile.grab_tell", l(SoundEvents.WARDEN_TENDRIL_CLICKS, 0.7f, 0.5f, 0), l(SoundEvents.HONEY_BLOCK_SLIDE, 0.6f, 0.5f, 0),
                l(SoundEvents.ZOMBIE_VILLAGER_AMBIENT, 0.4f, 0.5f, 5)),
        GRAB_HOLD("facsimile.grab", l(SoundEvents.WARDEN_ATTACK_IMPACT, 0.6f, 0.6f, 0), l(SoundEvents.HONEY_BLOCK_BREAK, 0.8f, 0.5f, 0),
                l(SoundEvents.BONE_BLOCK_HIT, 0.6f, 0.5f, 2)),
        GRAB_SQUEEZE("facsimile.squeeze", l(SoundEvents.BONE_BLOCK_HIT, 0.5f, 0.55f, 0), l(SoundEvents.HONEY_BLOCK_STEP, 0.6f, 0.5f, 1)),
        GRAB_LET_GO("facsimile.let_go", l(SoundEvents.HONEY_BLOCK_BREAK, 0.8f, 0.8f, 0), l(SoundEvents.WARDEN_HURT, 0.4f, 1.0f, 1)),
        LUNGE_TELL("facsimile.lunge_tell", l(SoundEvents.ZOGLIN_ANGRY, 0.6f, 0.5f, 0), l(SoundEvents.WARDEN_SNIFF, 0.7f, 0.6f, 2)),
        LUNGE_STRIKE("facsimile.lunge", l(SoundEvents.EVOKER_FANGS_ATTACK, 0.6f, 0.5f, 0), l(SoundEvents.ZOGLIN_ATTACK, 0.7f, 0.5f, 0)),
        LUNGE_BITE("facsimile.bite", l(SoundEvents.WARDEN_ATTACK_IMPACT, 0.8f, 0.7f, 0), l(SoundEvents.BONE_BLOCK_BREAK, 0.8f, 0.6f, 0),
                l(SoundEvents.PHANTOM_BITE, 0.6f, 0.5f, 1)),
        SPIT_TELL("facsimile.spit_tell", l(SoundEvents.PUFFER_FISH_BLOW_UP, 0.8f, 0.5f, 0), l(SoundEvents.DROWNED_AMBIENT_WATER, 0.6f, 0.5f, 3)),
        SPIT("facsimile.spit", l(SoundEvents.LLAMA_SPIT, 0.9f, 0.5f, 0), l(SoundEvents.HONEY_BLOCK_BREAK, 0.6f, 0.5f, 0),
                l(SoundEvents.SLIME_SQUISH, 0.4f, 0.5f, 1)),
        BROOD_BEAT("facsimile.brood", l(SoundEvents.WARDEN_HEARTBEAT, 1.0f, 0.75f, 0), l(SoundEvents.SLIME_SQUISH_SMALL, 0.35f, 0.5f, 2)),
        BROOD_BIRTH("facsimile.brood_birth", l(SoundEvents.SNIFFER_EGG_HATCH, 0.9f, 0.5f, 0), l(SoundEvents.HONEY_BLOCK_BREAK, 0.9f, 0.5f, 0),
                l(SoundEvents.SLIME_SQUISH, 0.8f, 0.5f, 2), l(SoundEvents.ZOMBIE_VILLAGER_AMBIENT, 0.5f, 1.5f, 6)),
        // rf49: wings, fins, a rib maw, a cord, blisters.
        WINGBEAT("facsimile.wings", l(SoundEvents.ENDER_DRAGON_FLAP, 0.55f, 0.75f, 0), l(SoundEvents.PHANTOM_FLAP, 0.6f, 0.5f, 1),
                l(SoundEvents.HONEY_BLOCK_SLIDE, 0.35f, 0.5f, 2)),
        SWOOP_TELL("facsimile.swoop_tell", l(SoundEvents.PHANTOM_AMBIENT, 0.7f, 0.5f, 0), l(SoundEvents.ENDER_DRAGON_FLAP, 0.7f, 0.6f, 2),
                l(SoundEvents.ZOMBIE_VILLAGER_AMBIENT, 0.4f, 0.5f, 6)),
        SWOOP("facsimile.swoop", l(SoundEvents.PHANTOM_SWOOP, 0.9f, 0.5f, 0), l(SoundEvents.WARDEN_AGITATED, 0.4f, 1.1f, 2)),
        SWOOP_HIT("facsimile.bite", l(SoundEvents.PHANTOM_BITE, 0.9f, 0.5f, 0), l(SoundEvents.WARDEN_ATTACK_IMPACT, 0.6f, 0.7f, 0),
                l(SoundEvents.BONE_BLOCK_BREAK, 0.6f, 0.6f, 1)),
        DROWN_TELL("facsimile.drown_tell", l(SoundEvents.DROWNED_AMBIENT_WATER, 0.9f, 0.5f, 0), l(SoundEvents.WARDEN_TENDRIL_CLICKS, 0.6f, 0.5f, 2)),
        DROWN_HOLD("facsimile.drown", l(SoundEvents.DROWNED_HURT_WATER, 0.8f, 0.5f, 0), l(SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE, 0.8f, 0.6f, 0),
                l(SoundEvents.HONEY_BLOCK_BREAK, 0.6f, 0.5f, 2)),
        DEVOUR_TELL("facsimile.devour_tell", l(SoundEvents.BONE_BLOCK_BREAK, 0.7f, 0.5f, 0), l(SoundEvents.HONEY_BLOCK_SLIDE, 0.8f, 0.5f, 2),
                l(SoundEvents.WARDEN_HEARTBEAT, 0.7f, 0.9f, 6)),
        DEVOUR_BITE("facsimile.devour", l(SoundEvents.EVOKER_FANGS_ATTACK, 0.8f, 0.5f, 0), l(SoundEvents.WARDEN_ATTACK_IMPACT, 0.8f, 0.6f, 0),
                l(SoundEvents.HONEY_BLOCK_BREAK, 0.9f, 0.5f, 1), l(SoundEvents.GENERIC_EAT, 0.8f, 0.5f, 5)),
        TETHER_TELL("facsimile.tether_tell", l(SoundEvents.WARDEN_TENDRIL_CLICKS, 0.7f, 0.6f, 0), l(SoundEvents.SLIME_SQUISH, 0.6f, 0.5f, 3)),
        TETHER_HOOK("facsimile.tether", l(SoundEvents.FISHING_BOBBER_THROW, 0.9f, 0.5f, 0), l(SoundEvents.HONEY_BLOCK_BREAK, 0.7f, 0.6f, 2),
                l(SoundEvents.BONE_BLOCK_HIT, 0.6f, 0.5f, 3)),
        TETHER_REEL("facsimile.reel", l(SoundEvents.FISHING_BOBBER_RETRIEVE, 0.8f, 0.5f, 0), l(SoundEvents.HONEY_BLOCK_SLIDE, 0.6f, 0.5f, 0)),
        BLISTER("facsimile.blister", l(SoundEvents.SLIME_SQUISH, 0.9f, 0.5f, 0), l(SoundEvents.HONEY_BLOCK_BREAK, 0.8f, 0.6f, 0),
                l(SoundEvents.PUFFER_FISH_BLOW_OUT, 0.7f, 0.5f, 1)),
        // rf54: the sea's.
        RAM_TELL("facsimile.ram_tell", l(SoundEvents.DOLPHIN_ATTACK, 0.7f, 0.5f, 0), l(SoundEvents.WARDEN_SNIFF, 0.6f, 0.5f, 2),
                l(SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, 0.7f, 0.6f, 4)),
        RAM("facsimile.ram", l(SoundEvents.DOLPHIN_SPLASH, 0.9f, 0.5f, 0), l(SoundEvents.PLAYER_SWIM, 0.8f, 0.6f, 1)),
        RAM_HIT("facsimile.ram_hit", l(SoundEvents.RAVAGER_ATTACK, 0.9f, 0.6f, 0), l(SoundEvents.WARDEN_ATTACK_IMPACT, 0.7f, 0.6f, 0),
                l(SoundEvents.GENERIC_SPLASH, 0.8f, 0.6f, 1)),
        THRASH_TELL("facsimile.thrash_tell", l(SoundEvents.ZOGLIN_ANGRY, 0.6f, 0.5f, 0), l(SoundEvents.BONE_BLOCK_PLACE, 0.6f, 0.5f, 2)),
        THRASH_BITE("facsimile.bite", l(SoundEvents.EVOKER_FANGS_ATTACK, 0.9f, 0.5f, 0), l(SoundEvents.WARDEN_ATTACK_IMPACT, 0.7f, 0.6f, 0)),
        THRASH_SHAKE("facsimile.thrash", l(SoundEvents.HONEY_BLOCK_BREAK, 0.7f, 0.5f, 0), l(SoundEvents.PLAYER_HURT, 0.4f, 0.5f, 0),
                l(SoundEvents.GENERIC_SPLASH, 0.5f, 0.7f, 1)),
        FLOP("facsimile.flop", l(SoundEvents.COD_FLOP, 0.9f, 0.5f, 0), l(SoundEvents.SLIME_SQUISH, 0.5f, 0.5f, 1)),
        // The Mutant Facsimile: heavier, deeper, further-carrying versions, and its own moves.
        MUTANT_AMBIENT("mutant.groan", l(SoundEvents.WARDEN_AMBIENT, 0.8f, 0.5f, 0), l(SoundEvents.ZOMBIE_VILLAGER_AMBIENT, 0.6f, 0.5f, 2),
                l(SoundEvents.RAVAGER_AMBIENT, 0.5f, 0.5f, 6)),
        MUTANT_HURT("mutant.hurt", l(SoundEvents.RAVAGER_HURT, 0.8f, 0.5f, 0), l(SoundEvents.WARDEN_HURT, 0.6f, 0.6f, 0),
                l(SoundEvents.PLAYER_HURT, 0.6f, 0.5f, 1), l(SoundEvents.BONE_BLOCK_BREAK, 0.7f, 0.5f, 2)),
        MUTANT_DEATH("mutant.death", l(SoundEvents.WARDEN_DEATH, 1.0f, 0.55f, 0), l(SoundEvents.RAVAGER_DEATH, 0.9f, 0.5f, 3),
                l(SoundEvents.PLAYER_DEATH, 0.7f, 0.5f, 6), l(SoundEvents.HONEY_BLOCK_BREAK, 1.0f, 0.5f, 12),
                l(SoundEvents.BONE_BLOCK_BREAK, 1.0f, 0.5f, 18), l(SoundEvents.BONE_BLOCK_BREAK, 0.9f, 0.55f, 26)),
        MUTANT_STEP("mutant.step", l(SoundEvents.WARDEN_STEP, 0.9f, 0.5f, 0), l(SoundEvents.BONE_BLOCK_STEP, 0.6f, 0.5f, 0)),
        ROAR_TELL("mutant.roar_tell", l(SoundEvents.WARDEN_SNIFF, 0.9f, 0.5f, 0), l(SoundEvents.RAVAGER_STUNNED, 0.6f, 0.5f, 4)),
        ROAR("mutant.roar", l(SoundEvents.RAVAGER_ROAR, 1.0f, 0.5f, 0), l(SoundEvents.WARDEN_ROAR, 0.9f, 0.6f, 0),
                l(SoundEvents.SCULK_SHRIEKER_SHRIEK, 0.8f, 0.5f, 2), l(SoundEvents.PLAYER_HURT, 0.6f, 0.5f, 3)),
        SLAM_TELL("mutant.slam_tell", l(SoundEvents.WARDEN_AGITATED, 0.8f, 0.5f, 0), l(SoundEvents.BONE_BLOCK_PLACE, 0.8f, 0.5f, 3)),
        SLAM("mutant.slam", l(SoundEvents.GENERIC_EXPLODE, 0.6f, 0.5f, 0), l(SoundEvents.WARDEN_ATTACK_IMPACT, 1.0f, 0.5f, 0),
                l(SoundEvents.ANVIL_LAND, 0.4f, 0.5f, 1), l(SoundEvents.BONE_BLOCK_BREAK, 0.8f, 0.5f, 2)),
        LEAP_TELL("mutant.leap_tell", l(SoundEvents.ZOGLIN_ANGRY, 0.9f, 0.5f, 0), l(SoundEvents.WARDEN_SNIFF, 0.8f, 0.5f, 5),
                l(SoundEvents.RAVAGER_STUNNED, 0.5f, 0.6f, 10)),
        LEAP("mutant.leap", l(SoundEvents.RAVAGER_ROAR, 0.6f, 0.7f, 0), l(SoundEvents.WARDEN_AGITATED, 0.7f, 0.8f, 0)),
        THROW("mutant.throw", l(SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.0f, 0.5f, 0), l(SoundEvents.RAVAGER_ATTACK, 0.9f, 0.5f, 0),
                l(SoundEvents.WARDEN_AGITATED, 0.5f, 0.9f, 2)),
        MUTATE("facsimile.mutate", l(SoundEvents.SCULK_CATALYST_BLOOM, 1.0f, 0.5f, 0), l(SoundEvents.WARDEN_HEARTBEAT, 1.0f, 0.6f, 0),
                l(SoundEvents.HONEY_BLOCK_BREAK, 1.0f, 0.5f, 6), l(SoundEvents.BONE_BLOCK_BREAK, 1.0f, 0.5f, 12),
                l(SoundEvents.PLAYER_HURT, 0.7f, 0.5f, 18), l(SoundEvents.BONE_BLOCK_BREAK, 1.0f, 0.55f, 24),
                l(SoundEvents.WARDEN_HEARTBEAT, 1.0f, 0.6f, 30), l(SoundEvents.HONEY_BLOCK_BREAK, 1.0f, 0.5f, 38)),
        EMERGE("mutant.emerge", l(SoundEvents.WARDEN_EMERGE, 1.0f, 0.6f, 0), l(SoundEvents.WARDEN_HEARTBEAT, 1.0f, 0.5f, 10),
                l(SoundEvents.WARDEN_HEARTBEAT, 1.0f, 0.5f, 30)),
        /** A borrowed head taking a new face: a wet crack, then your own voice, a little wrong. */
        BORROW("facsimile.borrow", l(SoundEvents.HONEY_BLOCK_BREAK, 0.8f, 0.5f, 0), l(SoundEvents.BONE_BLOCK_BREAK, 0.7f, 0.6f, 2),
                l(SoundEvents.PLAYER_HURT, 0.45f, 0.9f, 7)),
        /** Heard from far off when one rises somewhere below. */
        DISTANT("mutant.distant", l(SoundEvents.WARDEN_ROAR, 1.0f, 0.5f, 0), l(SoundEvents.RAVAGER_ROAR, 0.8f, 0.5f, 6));

        final MobVoice.Cue cue;

        Cue(String say, Layer... layers) {
            this.cue = MobVoice.cue(say, layers);
        }
    }

    /** rf557: a body's voice set (what it groans, hurts and dies with), by its shape. */
    enum Voice {
        GROAN(Cue.AMBIENT, Cue.HURT, Cue.DEATH),
        CHITTER(Cue.CHITTER_AMBIENT, Cue.CHITTER_HURT, Cue.CHITTER_DEATH),
        HEAVY(Cue.HEAVY_AMBIENT, Cue.HEAVY_HURT, Cue.HEAVY_DEATH),
        AIRY(Cue.AIRY_AMBIENT, Cue.AIRY_HURT, Cue.AIRY_DEATH);

        final Cue ambient, hurt, death;

        Voice(Cue ambient, Cue hurt, Cue death) {
            this.ambient = ambient;
            this.hurt = hurt;
            this.death = death;
        }

        static Voice of(Facsimile f) {
            com.jams.relicforge.core.facsimile.BodyAssembly.Assembled body = f.body();
            com.jams.relicforge.core.facsimile.BodyGenome g = f.genome();
            if (body == null || g == null) return GROAN;
            if (f.traits().winged()) return AIRY;
            String family = body.family();
            if (family.equals("crawler") || family.equals("many")) return CHITTER;
            if (g.plan().equals("stacked") || f.getBbWidth() >= 1.6) return HEAVY;
            return GROAN;
        }
    }

    private static Layer l(SoundEvent sound, float volume, float pitch, int delay) {
        return MobVoice.l(sound, volume, pitch, delay);
    }

    private final Facsimile f;
    private final MobVoice voice;

    FacsimileSounds(Facsimile f) {
        this.f = f;
        this.voice = new MobVoice(f, SoundSource.HOSTILE, this::voice);
    }

    /** This body's own voice: a little higher or lower than the next, from its id (a spawn's is higher). */
    private float voice() {
        float v = MobVoice.idVoice(f);
        if (f.isMutant()) return v * 0.85f;
        return f.isMinion() ? v * 1.35f : v;
    }

    void play(Cue cue) {
        play(cue, 1f);
    }

    /** Plays a cue (server side), louder or quieter by {@code loudness}. */
    void play(Cue cue, float loudness) {
        play(cue.cue, loudness);
    }

    /** Plays a cue defined elsewhere (a Department Head's own voice, say) in this body's voice. */
    void play(MobVoice.Cue cue, float loudness) {
        voice.play(cue, loudness * f.loudness());
    }

    /** Once a tick, server side: plays the layers whose moment has come. */
    void tick() {
        voice.tick();
    }
}
