package com.jams.relicforge.entity;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * A Facsimile's voice. No single vanilla sound is ever played on its own: every cue is two or
 * three of them stacked, pitched low, each layer's pitch and volume jittered and some layers
 * landing a tick or few after the others, so nothing reads as a sound you already know. Each body
 * also speaks a little higher or lower than the next (its own voice), and a brood's spawn higher
 * still. Server side: the layers are broadcast to everyone in earshot.
 */
final class FacsimileSounds {

    /** One layer of a cue. Pitch is the base (before the body's voice); vanilla clamps pitch to 0.5..2. */
    private record Layer(SoundEvent sound, float volume, float pitch, int delay) {}

    /** What it can sound like. */
    enum Cue {
        // Being.
        AMBIENT(l(SoundEvents.ZOMBIE_VILLAGER_AMBIENT, 0.55f, 0.5f, 0), l(SoundEvents.WARDEN_AMBIENT, 0.35f, 0.65f, 3),
                l(SoundEvents.SCULK_CLICKING, 0.4f, 0.6f, 9)),
        HURT(l(SoundEvents.PLAYER_HURT, 0.75f, 0.55f, 0), l(SoundEvents.RAVAGER_HURT, 0.45f, 0.75f, 0),
                l(SoundEvents.BONE_BLOCK_BREAK, 0.6f, 0.5f, 1)),
        DEATH(l(SoundEvents.PLAYER_DEATH, 0.8f, 0.5f, 0), l(SoundEvents.WARDEN_DEATH, 0.55f, 0.85f, 2),
                l(SoundEvents.HONEY_BLOCK_BREAK, 0.9f, 0.5f, 8), l(SoundEvents.BONE_BLOCK_BREAK, 0.8f, 0.5f, 14)),
        // Its quirks.
        FREEZE(l(SoundEvents.BONE_BLOCK_HIT, 0.5f, 0.5f, 0), l(SoundEvents.WARDEN_TENDRIL_CLICKS, 0.45f, 0.6f, 1)),
        STARE(l(SoundEvents.ENDERMAN_STARE, 0.3f, 0.5f, 0), l(SoundEvents.WARDEN_LISTENING, 0.7f, 0.7f, 2)),
        LURCH(l(SoundEvents.WARDEN_AGITATED, 0.7f, 0.8f, 0), l(SoundEvents.BONE_BLOCK_BREAK, 0.7f, 0.6f, 0),
                l(SoundEvents.PLAYER_HURT, 0.35f, 0.5f, 2)),
        SCREAM(l(SoundEvents.GHAST_SCREAM, 0.55f, 0.5f, 0), l(SoundEvents.SCULK_SHRIEKER_SHRIEK, 0.7f, 0.6f, 0),
                l(SoundEvents.ZOGLIN_ANGRY, 0.6f, 0.5f, 3)),
        /** Unseen dropping its act: wounded, the statue stops pretending. */
        UNMASK(l(SoundEvents.SCULK_SHRIEKER_SHRIEK, 0.8f, 0.5f, 0), l(SoundEvents.WARDEN_AGITATED, 0.8f, 0.6f, 1),
                l(SoundEvents.PLAYER_HURT, 0.5f, 0.5f, 4)),
        // Its moves: tells first, then the blow.
        BLADE_TELL(l(SoundEvents.BONE_BLOCK_PLACE, 0.8f, 0.5f, 0), l(SoundEvents.WARDEN_AGITATED, 0.3f, 1.2f, 0),
                l(SoundEvents.GRINDSTONE_USE, 0.3f, 0.5f, 4)),
        BLADE_SWING(l(SoundEvents.PLAYER_ATTACK_SWEEP, 0.9f, 0.5f, 0), l(SoundEvents.WARDEN_ATTACK_IMPACT, 0.5f, 0.85f, 0)),
        GRAB_TELL(l(SoundEvents.WARDEN_TENDRIL_CLICKS, 0.7f, 0.5f, 0), l(SoundEvents.HONEY_BLOCK_SLIDE, 0.6f, 0.5f, 0),
                l(SoundEvents.ZOMBIE_VILLAGER_AMBIENT, 0.4f, 0.5f, 5)),
        GRAB_HOLD(l(SoundEvents.WARDEN_ATTACK_IMPACT, 0.6f, 0.6f, 0), l(SoundEvents.HONEY_BLOCK_BREAK, 0.8f, 0.5f, 0),
                l(SoundEvents.BONE_BLOCK_HIT, 0.6f, 0.5f, 2)),
        GRAB_SQUEEZE(l(SoundEvents.BONE_BLOCK_HIT, 0.5f, 0.55f, 0), l(SoundEvents.HONEY_BLOCK_STEP, 0.6f, 0.5f, 1)),
        GRAB_LET_GO(l(SoundEvents.HONEY_BLOCK_BREAK, 0.8f, 0.8f, 0), l(SoundEvents.WARDEN_HURT, 0.4f, 1.0f, 1)),
        LUNGE_TELL(l(SoundEvents.ZOGLIN_ANGRY, 0.6f, 0.5f, 0), l(SoundEvents.WARDEN_SNIFF, 0.7f, 0.6f, 2)),
        LUNGE_STRIKE(l(SoundEvents.EVOKER_FANGS_ATTACK, 0.6f, 0.5f, 0), l(SoundEvents.ZOGLIN_ATTACK, 0.7f, 0.5f, 0)),
        LUNGE_BITE(l(SoundEvents.WARDEN_ATTACK_IMPACT, 0.8f, 0.7f, 0), l(SoundEvents.BONE_BLOCK_BREAK, 0.8f, 0.6f, 0),
                l(SoundEvents.PHANTOM_BITE, 0.6f, 0.5f, 1)),
        SPIT_TELL(l(SoundEvents.PUFFER_FISH_BLOW_UP, 0.8f, 0.5f, 0), l(SoundEvents.DROWNED_AMBIENT_WATER, 0.6f, 0.5f, 3)),
        SPIT(l(SoundEvents.LLAMA_SPIT, 0.9f, 0.5f, 0), l(SoundEvents.HONEY_BLOCK_BREAK, 0.6f, 0.5f, 0),
                l(SoundEvents.SLIME_SQUISH, 0.4f, 0.5f, 1)),
        BROOD_BEAT(l(SoundEvents.WARDEN_HEARTBEAT, 1.0f, 0.75f, 0), l(SoundEvents.SLIME_SQUISH_SMALL, 0.35f, 0.5f, 2)),
        BROOD_BIRTH(l(SoundEvents.SNIFFER_EGG_HATCH, 0.9f, 0.5f, 0), l(SoundEvents.HONEY_BLOCK_BREAK, 0.9f, 0.5f, 0),
                l(SoundEvents.SLIME_SQUISH, 0.8f, 0.5f, 2), l(SoundEvents.ZOMBIE_VILLAGER_AMBIENT, 0.5f, 1.5f, 6)),
        // rf49: wings, fins, a rib maw, a cord, blisters.
        WINGBEAT(l(SoundEvents.ENDER_DRAGON_FLAP, 0.55f, 0.75f, 0), l(SoundEvents.PHANTOM_FLAP, 0.6f, 0.5f, 1),
                l(SoundEvents.HONEY_BLOCK_SLIDE, 0.35f, 0.5f, 2)),
        SWOOP_TELL(l(SoundEvents.PHANTOM_AMBIENT, 0.7f, 0.5f, 0), l(SoundEvents.ENDER_DRAGON_FLAP, 0.7f, 0.6f, 2),
                l(SoundEvents.ZOMBIE_VILLAGER_AMBIENT, 0.4f, 0.5f, 6)),
        SWOOP(l(SoundEvents.PHANTOM_SWOOP, 0.9f, 0.5f, 0), l(SoundEvents.WARDEN_AGITATED, 0.4f, 1.1f, 2)),
        SWOOP_HIT(l(SoundEvents.PHANTOM_BITE, 0.9f, 0.5f, 0), l(SoundEvents.WARDEN_ATTACK_IMPACT, 0.6f, 0.7f, 0),
                l(SoundEvents.BONE_BLOCK_BREAK, 0.6f, 0.6f, 1)),
        DROWN_TELL(l(SoundEvents.DROWNED_AMBIENT_WATER, 0.9f, 0.5f, 0), l(SoundEvents.WARDEN_TENDRIL_CLICKS, 0.6f, 0.5f, 2)),
        DROWN_HOLD(l(SoundEvents.DROWNED_HURT_WATER, 0.8f, 0.5f, 0), l(SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE, 0.8f, 0.6f, 0),
                l(SoundEvents.HONEY_BLOCK_BREAK, 0.6f, 0.5f, 2)),
        DEVOUR_TELL(l(SoundEvents.BONE_BLOCK_BREAK, 0.7f, 0.5f, 0), l(SoundEvents.HONEY_BLOCK_SLIDE, 0.8f, 0.5f, 2),
                l(SoundEvents.WARDEN_HEARTBEAT, 0.7f, 0.9f, 6)),
        DEVOUR_BITE(l(SoundEvents.EVOKER_FANGS_ATTACK, 0.8f, 0.5f, 0), l(SoundEvents.WARDEN_ATTACK_IMPACT, 0.8f, 0.6f, 0),
                l(SoundEvents.HONEY_BLOCK_BREAK, 0.9f, 0.5f, 1), l(SoundEvents.GENERIC_EAT, 0.8f, 0.5f, 5)),
        TETHER_TELL(l(SoundEvents.WARDEN_TENDRIL_CLICKS, 0.7f, 0.6f, 0), l(SoundEvents.SLIME_SQUISH, 0.6f, 0.5f, 3)),
        TETHER_HOOK(l(SoundEvents.FISHING_BOBBER_THROW, 0.9f, 0.5f, 0), l(SoundEvents.HONEY_BLOCK_BREAK, 0.7f, 0.6f, 2),
                l(SoundEvents.BONE_BLOCK_HIT, 0.6f, 0.5f, 3)),
        TETHER_REEL(l(SoundEvents.FISHING_BOBBER_RETRIEVE, 0.8f, 0.5f, 0), l(SoundEvents.HONEY_BLOCK_SLIDE, 0.6f, 0.5f, 0)),
        BLISTER(l(SoundEvents.SLIME_SQUISH, 0.9f, 0.5f, 0), l(SoundEvents.HONEY_BLOCK_BREAK, 0.8f, 0.6f, 0),
                l(SoundEvents.PUFFER_FISH_BLOW_OUT, 0.7f, 0.5f, 1)),
        // rf54: the sea's.
        RAM_TELL(l(SoundEvents.DOLPHIN_ATTACK, 0.7f, 0.5f, 0), l(SoundEvents.WARDEN_SNIFF, 0.6f, 0.5f, 2),
                l(SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, 0.7f, 0.6f, 4)),
        RAM(l(SoundEvents.DOLPHIN_SPLASH, 0.9f, 0.5f, 0), l(SoundEvents.PLAYER_SWIM, 0.8f, 0.6f, 1)),
        RAM_HIT(l(SoundEvents.RAVAGER_ATTACK, 0.9f, 0.6f, 0), l(SoundEvents.WARDEN_ATTACK_IMPACT, 0.7f, 0.6f, 0),
                l(SoundEvents.GENERIC_SPLASH, 0.8f, 0.6f, 1)),
        THRASH_TELL(l(SoundEvents.ZOGLIN_ANGRY, 0.6f, 0.5f, 0), l(SoundEvents.BONE_BLOCK_PLACE, 0.6f, 0.5f, 2)),
        THRASH_BITE(l(SoundEvents.EVOKER_FANGS_ATTACK, 0.9f, 0.5f, 0), l(SoundEvents.WARDEN_ATTACK_IMPACT, 0.7f, 0.6f, 0)),
        THRASH_SHAKE(l(SoundEvents.HONEY_BLOCK_BREAK, 0.7f, 0.5f, 0), l(SoundEvents.PLAYER_HURT, 0.4f, 0.5f, 0),
                l(SoundEvents.GENERIC_SPLASH, 0.5f, 0.7f, 1)),
        FLOP(l(SoundEvents.COD_FLOP, 0.9f, 0.5f, 0), l(SoundEvents.SLIME_SQUISH, 0.5f, 0.5f, 1)),
        // The Mutant Facsimile: heavier, deeper, further-carrying versions, and its own moves.
        MUTANT_AMBIENT(l(SoundEvents.WARDEN_AMBIENT, 0.8f, 0.5f, 0), l(SoundEvents.ZOMBIE_VILLAGER_AMBIENT, 0.6f, 0.5f, 2),
                l(SoundEvents.RAVAGER_AMBIENT, 0.5f, 0.5f, 6)),
        MUTANT_HURT(l(SoundEvents.RAVAGER_HURT, 0.8f, 0.5f, 0), l(SoundEvents.WARDEN_HURT, 0.6f, 0.6f, 0),
                l(SoundEvents.PLAYER_HURT, 0.6f, 0.5f, 1), l(SoundEvents.BONE_BLOCK_BREAK, 0.7f, 0.5f, 2)),
        MUTANT_DEATH(l(SoundEvents.WARDEN_DEATH, 1.0f, 0.55f, 0), l(SoundEvents.RAVAGER_DEATH, 0.9f, 0.5f, 3),
                l(SoundEvents.PLAYER_DEATH, 0.7f, 0.5f, 6), l(SoundEvents.HONEY_BLOCK_BREAK, 1.0f, 0.5f, 12),
                l(SoundEvents.BONE_BLOCK_BREAK, 1.0f, 0.5f, 18), l(SoundEvents.BONE_BLOCK_BREAK, 0.9f, 0.55f, 26)),
        MUTANT_STEP(l(SoundEvents.WARDEN_STEP, 0.9f, 0.5f, 0), l(SoundEvents.BONE_BLOCK_STEP, 0.6f, 0.5f, 0)),
        ROAR_TELL(l(SoundEvents.WARDEN_SNIFF, 0.9f, 0.5f, 0), l(SoundEvents.RAVAGER_STUNNED, 0.6f, 0.5f, 4)),
        ROAR(l(SoundEvents.RAVAGER_ROAR, 1.0f, 0.5f, 0), l(SoundEvents.WARDEN_ROAR, 0.9f, 0.6f, 0),
                l(SoundEvents.SCULK_SHRIEKER_SHRIEK, 0.8f, 0.5f, 2), l(SoundEvents.PLAYER_HURT, 0.6f, 0.5f, 3)),
        SLAM_TELL(l(SoundEvents.WARDEN_AGITATED, 0.8f, 0.5f, 0), l(SoundEvents.BONE_BLOCK_PLACE, 0.8f, 0.5f, 3)),
        SLAM(l(SoundEvents.GENERIC_EXPLODE, 0.6f, 0.5f, 0), l(SoundEvents.WARDEN_ATTACK_IMPACT, 1.0f, 0.5f, 0),
                l(SoundEvents.ANVIL_LAND, 0.4f, 0.5f, 1), l(SoundEvents.BONE_BLOCK_BREAK, 0.8f, 0.5f, 2)),
        LEAP_TELL(l(SoundEvents.ZOGLIN_ANGRY, 0.9f, 0.5f, 0), l(SoundEvents.WARDEN_SNIFF, 0.8f, 0.5f, 5),
                l(SoundEvents.RAVAGER_STUNNED, 0.5f, 0.6f, 10)),
        LEAP(l(SoundEvents.RAVAGER_ROAR, 0.6f, 0.7f, 0), l(SoundEvents.WARDEN_AGITATED, 0.7f, 0.8f, 0)),
        THROW(l(SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.0f, 0.5f, 0), l(SoundEvents.RAVAGER_ATTACK, 0.9f, 0.5f, 0),
                l(SoundEvents.WARDEN_AGITATED, 0.5f, 0.9f, 2)),
        MUTATE(l(SoundEvents.SCULK_CATALYST_BLOOM, 1.0f, 0.5f, 0), l(SoundEvents.WARDEN_HEARTBEAT, 1.0f, 0.6f, 0),
                l(SoundEvents.HONEY_BLOCK_BREAK, 1.0f, 0.5f, 6), l(SoundEvents.BONE_BLOCK_BREAK, 1.0f, 0.5f, 12),
                l(SoundEvents.PLAYER_HURT, 0.7f, 0.5f, 18), l(SoundEvents.BONE_BLOCK_BREAK, 1.0f, 0.55f, 24),
                l(SoundEvents.WARDEN_HEARTBEAT, 1.0f, 0.6f, 30), l(SoundEvents.HONEY_BLOCK_BREAK, 1.0f, 0.5f, 38)),
        EMERGE(l(SoundEvents.WARDEN_EMERGE, 1.0f, 0.6f, 0), l(SoundEvents.WARDEN_HEARTBEAT, 1.0f, 0.5f, 10),
                l(SoundEvents.WARDEN_HEARTBEAT, 1.0f, 0.5f, 30)),
        /** A borrowed head taking a new face: a wet crack, then your own voice, a little wrong. */
        BORROW(l(SoundEvents.HONEY_BLOCK_BREAK, 0.8f, 0.5f, 0), l(SoundEvents.BONE_BLOCK_BREAK, 0.7f, 0.6f, 2),
                l(SoundEvents.PLAYER_HURT, 0.45f, 0.9f, 7)),
        /** Heard from far off when one rises somewhere below. */
        DISTANT(l(SoundEvents.WARDEN_ROAR, 1.0f, 0.5f, 0), l(SoundEvents.RAVAGER_ROAR, 0.8f, 0.5f, 6));

        private final Layer[] layers;

        Cue(Layer... layers) {
            this.layers = layers;
        }
    }

    private static Layer l(SoundEvent sound, float volume, float pitch, int delay) {
        return new Layer(sound, volume, pitch, delay);
    }

    private final Facsimile f;
    /** Layers still to come: {ticks left, the layer}. */
    private final List<Object[]> pending = new ArrayList<>();

    FacsimileSounds(Facsimile f) {
        this.f = f;
    }

    /** This body's own voice: a little higher or lower than the next, from its id (a spawn's is higher). */
    private float voice() {
        long bits = f.getUUID().getLeastSignificantBits();
        float v = 0.9f + ((bits >>> 7) & 255) / 255f * 0.16f;
        if (f.isMutant()) return v * 0.85f;
        return f.isMinion() ? v * 1.35f : v;
    }

    void play(Cue cue) {
        play(cue, 1f);
    }

    /** Plays a cue (server side), louder or quieter by {@code loudness}. */
    void play(Cue cue, float loudness) {
        if (f.level().isClientSide() || f.isSilent()) return;
        loudness *= f.loudness();
        for (Layer layer : cue.layers) {
            if (layer.delay() <= 0) emit(layer, loudness);
            else pending.add(new Object[]{layer.delay(), layer, loudness});
        }
    }

    /** Once a tick, server side: plays the layers whose moment has come. */
    void tick() {
        if (pending.isEmpty()) return;
        Iterator<Object[]> it = pending.iterator();
        List<Object[]> due = new ArrayList<>();
        while (it.hasNext()) {
            Object[] p = it.next();
            int left = (Integer) p[0] - 1;
            if (left <= 0) {
                due.add(p);
                it.remove();
            } else {
                p[0] = left;
            }
        }
        // A corpse finishes its death; anything else stops making sound when it's gone.
        if (f.isRemoved()) return;
        for (Object[] p : due) emit((Layer) p[1], (Float) p[2]);
    }

    private void emit(Layer layer, float loudness) {
        RandomSource r = f.getRandom();
        float pitch = Mth.clamp(layer.pitch() * voice() * (0.94f + r.nextFloat() * 0.12f), 0.5f, 2f);
        float volume = layer.volume() * loudness * (0.85f + r.nextFloat() * 0.3f);
        f.level().playSound(null, f.getX(), f.getY(), f.getZ(), layer.sound(), SoundSource.HOSTILE, volume, pitch);
    }
}
