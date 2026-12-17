package com.jams.relicforge.bloom;

import com.jams.relicforge.entity.BloomedFacsimile;
import com.jams.relicforge.entity.Facsimile;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

/**
 * Who belongs to the Bloom: the Bloomed, risen copies and creatures that turned. They bite, they leave each other
 * alone, and they leave Facsimiles alone too (core rules: Facsimiles are immune and the infected ignore them).
 */
public final class BloomKin {
    private BloomKin() {}

    /** The stage a bite from {@code e} carries (1-3 for the Bloomed, 2 for a risen copy, 0 for a turned creature), or -1. */
    public static int biteStage(Entity e) {
        if (RisenCopies.ownerOf(e).isPresent()) return 2;
        if (e instanceof com.jams.relicforge.entity.BloomedLike b) return b.kind().stage();
        if (e instanceof Mob m && BloomTurning.turned(m)) return 0;
        return -1;
    }

    public static boolean kin(Entity e) {
        return biteStage(e) >= 0;
    }

    /** Whether one of the Bloom's own must leave {@code target} alone. */
    public static boolean spares(Entity target) {
        return target instanceof Facsimile || kin(target) || target instanceof Mob m && BloomTurning.turning(m);
    }
}
