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
        SoundGate.Verdict v = GATE.admit(key, level.getGameTime(), minGap);
        if (!v.play()) return;
        level.playLocalSound(x, y, z, sound, source, (float) (volume * v.volume()), (float) (pitch * v.pitch()), false);
    }
}
