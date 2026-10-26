package com.jams.relicforge.core.leaf;

/** New Leaf: the numbers each {@link Echo} plays by (pure). Small and sideways: none adds a combat number for its holder. */
public final class EchoRules {
    private EchoRules() {}

    /** Steady Hand: a played forging stage closes this share of its gap to perfect. */
    public static final double STEADY_LIFT = 0.10;
    /** Alembic Blood: doses' toxicity, multiplied. */
    public static final double ALEMBIC_TOXICITY = 0.8;
    /** Deep Inkwell: the research fund's capacity and refill, multiplied. */
    public static final double INKWELL = 1.3;
    /** Second Sight: a first find's XP and Renown, multiplied. */
    public static final double SECOND_SIGHT = 1.5;
    /** Many Names: the extra title's boon strength. */
    public static final double MANY_NAMES_BOON = 0.5;
    /** Hungry Core: a sacrifice's worth, multiplied. */
    public static final double HUNGRY_SACRIFICE = 1.25;
    /** Light Step: fall damage, and footstep volume, multiplied. */
    public static final double LIGHT_FALL = 0.6, LIGHT_STEP_VOLUME = 0.5;
    /** Wayworn: Backrooms exits' and slipstreams' open time, multiplied. */
    public static final double WAYWORN = 1.5;
    /** Pressure-Born: the Abyss's breath and pressure allowances, multiplied. */
    public static final double PRESSURE = 1.5;
    /** Mentor: allies below the holder's peak within this range earn this much XP. */
    public static final double MENTOR_RANGE = 32, MENTOR_XP = 1.25;
    /** Warden's Oath: allies within this range take this much from creatures scaled above them. */
    public static final double OATH_RANGE = 16, OATH_TAKEN = 0.9;
    /** Hearthkeeper: allies respawning within this range regenerate this long (ticks). */
    public static final double HEARTH_RANGE = 32;
    public static final int HEARTH_TICKS = 400;
}
