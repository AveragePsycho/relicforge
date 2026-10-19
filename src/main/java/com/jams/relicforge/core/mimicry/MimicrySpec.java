package com.jams.relicforge.core.mimicry;

import com.jams.relicforge.core.rite.Rite;

/**
 * A Mimicry rite's numbers (rf443), read from its parameters ({@link com.jams.relicforge.core.rite.MimicryRite}).
 *
 * @param library   copies it keeps (boss trophies aside: {@link MimicryRules#TROPHIES} more)
 * @param readied   copies ready to cast at a time (3; 5 at Mythic)
 * @param sightings times it must see a move used to copy it
 * @param range     how far off a move can be seen, blocks
 * @param power     a copy's strength at full mastery, as a share of the mimic relic's own
 * @param bosses    whether it copies bosses and players too (Fabled up)
 * @param fuse      whether two copies can be fused into a new move (Mythic)
 */
public record MimicrySpec(int library, int readied, int sightings, double range, double power, boolean bosses, boolean fuse) {

    public static MimicrySpec of(Rite rite) {
        return new MimicrySpec(Math.max(1, rite.integer("library", 6)), Math.max(1, rite.integer("readied", 3)),
                Math.max(1, rite.integer("sightings", 3)), rite.num("range", 24), rite.num("power", 0.9), rite.flag("bosses"),
                rite.flag("fuse"));
    }
}
