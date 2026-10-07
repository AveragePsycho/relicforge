package com.jams.relicforge.effect;

import com.jams.relicforge.core.sound.SoundGate;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.Map;

/**
 * Server-side relic, affliction and boon sounds, played through a {@link SoundGate} per dimension
 * so repeated effects (zones, prisons, channels, pulses) don't loop at full volume (rf80).
 * Use this instead of {@code level.playSound(null, ...)} for any effect sound that can repeat.
 */
public final class RelicSounds {
    private RelicSounds() {}

    private static final Map<ResourceKey<Level>, SoundGate> GATES = new HashMap<>();

    /** Same arguments as {@code level.playSound(null, x, y, z, sound, source, volume, pitch)}. */
    public static void play(Level level, double x, double y, double z, SoundEvent sound, SoundSource source, float volume, float pitch) {
        play(level, x, y, z, sound, source, volume, pitch, SoundGate.Rules.DEFAULT.minGap());
    }

    /** With its own gap between repeats, for long samples (rain, wind) that would otherwise pile up. */
    public static void play(Level level, double x, double y, double z, SoundEvent sound, SoundSource source, float volume, float pitch,
                            int minGap) {
        if (level.isClientSide()) return; // a null-player sound plays nothing on the client anyway
        SoundGate gate = GATES.computeIfAbsent(level.dimension(), k -> new SoundGate());
        SoundGate.Verdict v = gate.admit(SoundGate.key(sound.getLocation().toString(), x, y, z), level.getGameTime(), minGap);
        if (!v.play()) return;
        level.playSound(null, x, y, z, sound, source, (float) (volume * v.volume()), (float) (pitch * v.pitch()));
    }

    /** A sound at an entity's feet. */
    public static void at(Entity e, SoundEvent sound, SoundSource source, float volume, float pitch) {
        play(e.level(), e.getX(), e.getY(), e.getZ(), sound, source, volume, pitch);
    }

    /** Forgets every gate (server stopping). */
    public static void clear() {
        GATES.clear();
    }
}
