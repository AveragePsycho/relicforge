package com.jams.relicforge.secret;

import com.jams.relicforge.RelicForge;
import net.minecraft.sounds.SoundEvent;

/**
 * Audit 2026-11-04 finding 7: the building's own sounds ({@code house.<cue>}, tools/gen_house_sounds.py), in place of the
 * vanilla beacons, pistons, bells and doors the secrets layer, the Research Floor, the Off-Plan floors and the Plenum
 * borrowed for the tells players learn the House by. Mains hum, plaster and stone, brass latches and bolts, a bell far
 * off, steam and pipework.
 */
public final class BuildingSounds {
    private BuildingSounds() {}

    /** The hum drops. */
    public static final SoundEvent HUM_DROP = of("hum_drop");
    /** The hum returns. */
    public static final SoundEvent HUM_BACK = of("hum_back");
    /** Walls grind. */
    public static final SoundEvent GRIND = of("grind");
    /** A wall settles. */
    public static final SoundEvent SETTLE = of("settle");
    /** A panel refuses. */
    public static final SoundEvent CREAK = of("creak");
    /** A latch takes. */
    public static final SoundEvent LATCH = of("latch");
    /** A bolt is thrown. */
    public static final SoundEvent BOLT = of("bolt");
    /** The building's bell. */
    public static final SoundEvent TOLL = of("toll");
    /** A service bell. */
    public static final SoundEvent CHIME = of("chime");
    /** A relay clunks. */
    public static final SoundEvent RELAY = of("relay");
    /** The klaxon. */
    public static final SoundEvent KLAXON = of("klaxon");
    /** A light burns out. */
    public static final SoundEvent BURNOUT = of("burnout");
    /** Breathing. */
    public static final SoundEvent BREATH = of("breath");
    /** A clock ticks. */
    public static final SoundEvent TICK = of("tick");
    /** Steam vents. */
    public static final SoundEvent STEAM = of("steam");
    /** Pipes clank. */
    public static final SoundEvent CLANK = of("clank");
    /** A hatch swings to. */
    public static final SoundEvent HATCH = of("hatch");
    /** The building shrieks. */
    public static final SoundEvent SHRIEK = of("shriek");
    /** A structural crack. */
    public static final SoundEvent CRACK = of("crack");
    /** Glass cracks. */
    public static final SoundEvent GLASS = of("glass");

    private static SoundEvent of(String cue) {
        return SoundEvent.createVariableRangeEvent(RelicForge.id("house." + cue));
    }
}
