package com.jams.relicforge.core.flash;

import com.jams.relicforge.core.rite.Rite;

/**
 * A Flash Marks rite's numbers, read from its {@link Rite} (core.rite.FlashMarksRite composes them).
 *
 * @param marks   thrown marks that can stand at once (the oldest goes)
 * @param seconds how long a thrown mark lasts
 * @param inks    weapons that can carry your ink at once
 * @param reach   how far away a mark can be flashed to (blocks)
 * @param carry   allies touching you flash with you (Fabled)
 * @param worlds  marks in other worlds can be flashed to (Mythic)
 * @param many    the many_marks modifier: more marks and inks, marks last twice as long
 */
public record FlashSpec(int marks, int seconds, int inks, int reach, boolean carry, boolean worlds, boolean many) {
    /** A thrown blade flies this fast (blocks a tick), drops this much a tick, and falls after this many ticks. */
    public static final double SPEED = 2.2, DROP = 0.03;
    public static final int FLIGHT = 30;
    /** A blade's share of the relic's damage to what it strikes; a flash onto a foe's mark strikes for this share. */
    public static final double BLADE_SHARE = 0.5, STRIKE_SHARE = 0.9;
    /** A flash picks the mark nearest your look within this many degrees. */
    public static final double CONE = 25;
    /** Allies this near you flash with you. */
    public static final double TOUCH = 2.0;
    /** The flash_mark payload's blink: at most this often per caster (seconds). */
    public static final int BLINK_EVERY = 3;
    /** The afterimage strikes this far round where it was left, this long after. */
    public static final double AFTERIMAGE_RADIUS = 2.5;
    public static final int AFTERIMAGE_DELAY = 10;

    public static FlashSpec of(Rite rite) {
        return new FlashSpec(rite.integer("marks", 3), rite.integer("seconds", 60), rite.integer("inks", 1), rite.integer("reach", 48),
                rite.flag("carry"), rite.flag("worlds"), rite.flag("many"));
    }
}
