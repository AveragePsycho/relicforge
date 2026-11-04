package com.jams.relicforge.rite;

import com.jams.relicforge.RelicForge;
import net.minecraft.sounds.SoundEvent;

/**
 * Polish P6 (audit 09 #5): a sound signature for the cornerstones that all spoke in amethyst chimes and beacon hums.
 * Each has three sounds of its own ({@code cornerstone.<name>.<moment>}, tools/gen_cornerstone_sounds.py): the cast
 * (the power taking hold), the pulse (it working) and the end (it letting go).
 */
public final class CornerstoneSounds {
    private CornerstoneSounds() {}

    public record Signature(SoundEvent cast, SoundEvent pulse, SoundEvent end) {}

    public static final Signature PRISM = of("prism");
    public static final Signature MINDLINK = of("mindlink");
    public static final Signature GLASS = of("glass");
    public static final Signature DREAM = of("dream");
    public static final Signature BARRIER = of("barrier");
    public static final Signature NULLSPACE = of("nullspace");
    public static final Signature COVENANT = of("covenant");

    private static Signature of(String name) {
        return new Signature(event(name, "cast"), event(name, "pulse"), event(name, "end"));
    }

    private static SoundEvent event(String name, String moment) {
        return SoundEvent.createVariableRangeEvent(RelicForge.id("cornerstone." + name + "." + moment));
    }
}
