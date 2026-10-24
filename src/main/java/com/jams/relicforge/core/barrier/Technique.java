package com.jams.relicforge.core.barrier;

import com.jams.relicforge.core.relic.Rarity;

import java.util.Locale;

/**
 * The shapes Barrier Arts raises (cornerstone 40, core.rite.BarrierRite). Boxes are cubes of force round a creature
 * (or a spot): they hold what they close, the tighter the fit the stronger, and can be crushed. The rest are built of
 * force blocks that stand for a while: a slab to cross on, a pillar, a wall, a stair.
 *
 * <p>A relic knows the box and the slab from the start and learns the rest by practice (casting what it knows; a box
 * that fits closely counts double). Cage and nested boxes are Fabled and up.
 *
 * @param practice practice it takes to learn (0: known from the start)
 * @param min      the lowest rarity that can learn it
 * @param boxed    whether it's a box of force (it counts against the relic's boxes, and can be crushed)
 */
public enum Technique {
    BOX(0, Rarity.RARE, true),
    SLAB(0, Rarity.RARE, false),
    PILLAR(6, Rarity.RARE, false),
    WALL(12, Rarity.RARE, false),
    STAIR(18, Rarity.RARE, false),
    CAGE(24, Rarity.FABLED, true),
    NESTED(32, Rarity.FABLED, true);

    private final int practice;
    private final Rarity min;
    private final boolean boxed;

    Technique(int practice, Rarity min, boolean boxed) {
        this.practice = practice;
        this.min = min;
        this.boxed = boxed;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public int practice() {
        return practice;
    }

    public Rarity min() {
        return min;
    }

    public boolean boxed() {
        return boxed;
    }

    /** Whether a relic of {@code rarity} with {@code practice} knows it. */
    public boolean known(Rarity rarity, int practice) {
        return rarity.ordinal() >= min.ordinal() && practice >= this.practice;
    }

    public static Technique byId(String id) {
        for (Technique t : values()) if (t.id().equals(id)) return t;
        return null;
    }
}
