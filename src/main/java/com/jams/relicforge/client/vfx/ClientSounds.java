package com.jams.relicforge.client.vfx;

import com.jams.relicforge.core.sound.SoundGate;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/**
 * Client-side relic, affliction and boon sounds (the VFX recipes, crystals, liquids, the fear
 * heartbeat), played through one {@link SoundGate} so effects the server keeps repeating fade into
 * the background instead of looping at full volume (rf80).
 */
public final class ClientSounds {
    private ClientSounds() {}

    private static final SoundGate GATE = new SoundGate();
    /**
     * rf442: casts at the listener's own hand fade less as they repeat, so firing
     * again and again still sounds like firing, rather than dying away to a whisper.
     */
    private static final SoundGate OWN = new SoundGate(new SoundGate.Rules(4, 40, 0.9, 0.7, 8));
    private static final double OWN_RANGE = 3;

    public static void play(ClientLevel level, double x, double y, double z, SoundEvent sound, SoundSource source,
                            float volume, float pitch) {
        play(level, x, y, z, sound, source, volume, pitch, SoundGate.key(sound.getLocation().toString(), x, y, z),
                SoundGate.Rules.DEFAULT.minGap());
    }

    /**
     * A sound that follows something moving (a glide, a cling, a fear on the player): keyed by
     * {@code owner} instead of by place, so moving across cells doesn't restart it, with its own gap.
     */
    public static void follow(ClientLevel level, double x, double y, double z, SoundEvent sound, SoundSource source,
                              float volume, float pitch, int owner, int minGap) {
        play(level, x, y, z, sound, source, volume, pitch, SoundGate.key(sound.getLocation() + "#" + owner, 0, 0, 0), minGap);
    }

    private static void play(ClientLevel level, double x, double y, double z, SoundEvent sound, SoundSource source,
                             float volume, float pitch, long key, int minGap) {
        play(GATE, level, x, y, z, sound, source, volume, pitch, key, minGap);
    }

    /** rf442: a cast leaving a hand; at the listener's own hand it goes through {@link #OWN}. */
    public static void cast(ClientLevel level, double x, double y, double z, SoundEvent sound, SoundSource source,
                            float volume, float pitch) {
        var listener = net.minecraft.client.Minecraft.getInstance().player;
        boolean own = listener != null && listener.getEyePosition().distanceToSqr(x, y, z) < OWN_RANGE * OWN_RANGE;
        play(own ? OWN : GATE, level, x, y, z, sound, source, volume, pitch, SoundGate.key(sound.getLocation().toString(), x, y, z),
                SoundGate.Rules.DEFAULT.minGap());
    }

    private static void play(SoundGate gate, ClientLevel level, double x, double y, double z, SoundEvent sound, SoundSource source,
                             float volume, float pitch, long key, int minGap) {
        SoundGate.Verdict v = gate.admit(key, level.getGameTime(), minGap);
        if (!v.play()) return;
        level.playLocalSound(x, y, z, sound, source, (float) (volume * v.volume()), (float) (pitch * v.pitch()), false);
    }
}
