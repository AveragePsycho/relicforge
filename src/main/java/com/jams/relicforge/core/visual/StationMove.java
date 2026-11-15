package com.jams.relicforge.core.visual;

/**
 * What a forge, a lab or a grand work is doing at the moment it shows the room (audit 2026-10-25 finding 11): the theme
 * of a {@link PowerCue#STATION} cue, drawn in the work's rank colour by client.vfx.StationVfx instead of vanilla
 * particles, so onlookers see the same craft the minigame screens show.
 */
public enum StationMove {
    /** The bellows: an ember puff out of the hearth. */
    PUMP,
    /** Anvil strikes: a perfect one throws a bright spark shower, a good one a few sparks, a miss only a dull scuff of dust. */
    STRIKE_PERFECT, STRIKE_GOOD, STRIKE_MISS,
    /** The altar's rings: a chiming ring of light. */
    RING,
    /** A rune seated: glyphs rising off the station. */
    RUNE,
    /** Too hot: a gout of dark smoke and spat embers. */
    OVERHEAT,
    /** A piece done (radius: the quality's step, 0-4): steam, a ring of sparks; Perfect adds a gold crown. */
    FINISH,
    /** A Phoenix Cinder burnt: a rising flame column that folds back into the station. */
    CINDER,
    /** A stage left with no cinder: a dull grey sigh of smoke. */
    BOTCH,
    /** A work shattering: a blast of embers and broken shards. */
    SHATTER,
    /** A brew bubbling or finished in the lab (radius as for FINISH). */
    BREW, BREW_FINISH,
    /** A spill: splash and sour smoke. */
    SPILL,
    /** An Apotheosis rising (a its crucible floor, b the top it climbs to, radius how far done, 0-1). */
    RISING,
    /** A piece risen in the Engine (a the crucible floor, b the frame, radius the crucible height). */
    RISEN,
    /** A Transcendence (a the crucible floor, b the frame, radius the ladder's height): the white-gold crown. */
    TRANSCENDED,
    /**
     * Plan 01 (living blocks), appended only (the ordinal travels as a cue theme): a smith grinding at the mill, sent every
     * 10 ticks while the wheel turns; it keeps the mill's wheel running (core.living) and throws nothing of its own.
     */
    GRIND,
    /** Plan 01 phase B, appended in this order: a lathe turning (every 10 ticks while the work spins). */
    TURN,
    /** A treadle worked by foot (every 10 ticks while the smith pumps it). */
    TREAD,
    /** The work held under in the quench (every 10 ticks while it is dipped). */
    DIP,
    /** A stitch driven or pulled home at the frame. */
    STITCH,
    /** Wire drawn at the ratchet (every 10 ticks while the crank goes round). */
    DRAW,
    /** A facet held to the lap (every 10 ticks while it grinds). */
    FACET,
    /** The mortar's pestle going round (every 10 ticks while it grinds). */
    LAB_GRIND,
    /** A drop falling in the alembic's receiver. */
    LAB_DRIP,
    /** A file stroke at the balance beam (appended after the plan's list: the beam had no beat of its own). */
    FILE;

    public static StationMove of(int i) {
        StationMove[] all = values();
        return i >= 0 && i < all.length ? all[i] : PUMP;
    }
}
