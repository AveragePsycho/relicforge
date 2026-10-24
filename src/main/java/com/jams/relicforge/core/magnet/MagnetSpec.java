package com.jams.relicforge.core.magnet;

import com.jams.relicforge.core.rite.Rite;

/**
 * A Magnetism rite's numbers, read from its {@link Rite} (core.rite.MagnetismRite composes them).
 *
 * @param chargeSeconds how long a charged creature keeps its pole
 * @param blockSeconds  how long a charged block keeps its pole
 * @param field         how far a pole pulls or pushes (blocks)
 * @param force         how hard (a creature's push a tick at a block's distance, before falloff)
 * @param snapShare     two opposites slamming together take this share of the relic's damage each
 * @param blocks        blocks (and lodestones) can be charged, and lodestones near make fields (Fabled)
 * @param flip          the poles of an area can be flipped at once (Mythic)
 * @param strong        the field_strength modifier: harder, wider, longer
 */
public record MagnetSpec(int chargeSeconds, int blockSeconds, double field, double force, double snapShare, boolean blocks, boolean flip,
                         boolean strong) {
    /** Charging reaches this far. */
    public static final double REACH = 24;
    /** Flipping reaches this far round the bearer, and charges what it finds uncharged like the bearer. */
    public static final double FLIP_RADIUS = 12;
    /** Lodestones this near a bearer are found (every second) and make fields of their own. */
    public static final int LODESTONE_REACH = 8;
    /** Two opposites closer than their widths and this, closing this fast (blocks a tick), slam together. */
    public static final double SNAP_GAP = 0.4, SNAP_SPEED = 0.45;
    /** The most a field changes something's speed in a tick. */
    public static final double MAX_PUSH = 0.35;

    public static MagnetSpec of(Rite rite) {
        return new MagnetSpec(rite.integer("charge_seconds", 10), rite.integer("block_seconds", 30), rite.num("field", 8), rite.num("force", 0.5),
                rite.num("snap_share", 0.6), rite.flag("blocks"), rite.flag("flip"), rite.flag("strong"));
    }
}
