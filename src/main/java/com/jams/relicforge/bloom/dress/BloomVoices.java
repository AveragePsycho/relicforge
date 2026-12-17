package com.jams.relicforge.bloom.dress;

import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.core.infected.BloomStrain;
import com.jams.relicforge.entity.BloomedFacsimile;
import com.jams.relicforge.horde.HordeService;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/**
 * The Bloomed's voices (outbreak thread G, tools/gen_bloom_sounds.py): by stage, Turned still nearly a person (breath, a
 * sob, a shriek on sight), Rooted with fibre in the throat (wheeze, crackle, a barked rattle), Fruiting barely a voice
 * (its call is the loudest thing in a city). The Blind has no voice: it shakes the dry pods of its tiers. Each body
 * speaks a little higher or lower than the next. A Bloomed that spots someone cries out, and the crowd hears it.
 */
public final class BloomVoices {
    private BloomVoices() {}

    /** Noise radius of a cry on sight, by stage (Fruiting's call carries across a district). */
    static final double[] CRY = {0, 16, 24, 48};   // N4: a cry alerts those near, it doesn't raise the city
    private static final String LAST = "relicforge_bloom_cry";

    static String set(BloomKind k) {
        if (k.strain() == BloomStrain.BLIND) return "blind";
        return switch (k.stage()) {
            case 2 -> "rooted";
            case 3 -> "fruiting";
            default -> "turned";
        };
    }

    /** Plays {@code what} (idle, alert, attack, hurt, death) in this body's voice. */
    public static void say(BloomedFacsimile b, String what) {
        if (!(b.level() instanceof ServerLevel level) || b.isSilent()) return;
        SoundEvent ev = BloomSounds.get("voice." + set(b.kind()) + "." + what);
        if (ev == null) return;
        float pitch = 0.9f + Math.floorMod(b.bodySeed() >>> 24, 21L) / 100f;
        float volume = what.equals("idle") ? 0.8f : what.equals("alert") ? 1.6f : 1.1f;
        level.playSound(null, b.getX(), b.getY(), b.getZ(), ev, SoundSource.HOSTILE, volume, pitch);
    }

    /** As above for a crowd body (horde rework W5: no entity), by where it stands and its body seed. */
    public static void say(ServerLevel level, double x, double y, double z, long seed, String what) {
        SoundEvent ev = BloomSounds.get("voice." + set(BloomKind.of(seed)) + "." + what);
        if (ev == null) return;
        float pitch = 0.9f + Math.floorMod(seed >>> 24, 21L) / 100f;
        float volume = what.equals("idle") ? 0.8f : what.equals("alert") ? 1.6f : 1.1f;
        level.playSound(null, x, y, z, ev, SoundSource.HOSTILE, volume, pitch);
    }

    /** It has seen someone: a cry (not more than one every few seconds), which the crowd hears. */
    public static void spotted(BloomedFacsimile b) {
        if (!(b.level() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        if (now - b.getPersistentData().getLong(LAST) < 100) return;
        b.getPersistentData().putLong(LAST, now);
        say(b, "alert");
        int stage = Math.max(1, Math.min(3, b.kind().stage()));
        HordeService.noise(level, b.getX(), b.getY(), b.getZ(), CRY[stage], stage == 3 ? 0.9f : 0.5f, true);
    }
}
