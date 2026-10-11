package com.jams.relicforge.core.visual;

/**
 * Small moments of the newer powers (rf252), each drawn by its own recipe in the colours of the relic it comes
 * from (client.vfx.PowerCueVfx), sent through cast.Visuals#cue as one VfxPacket of kind CUE whose strength is the
 * cue. What a and b, radius and the theme mean depends on the cue; each says below. Content that adds a power
 * adds its moment here rather than raw vanilla particles.
 *
 * <p>The resource cues have no relic: their packet's seed is the resource's colour (rgb) and the client draws them
 * in that.
 */
public enum PowerCue {
    // --- mob control (effect.Allegiance) -----------------------------------------------------------
    /** A creature taunted onto you: a its head, b who it now faces, radius its width. */
    TAUNT,
    /** A creature calmed: a its head, radius its width. */
    PACIFY,
    /** A calmed creature struck out of its peace: a its head, radius its width. */
    PACIFY_BREAK,
    /** A creature tamed by a power: a its middle, radius its width. */
    TAME,

    // --- senses and shapes (effect.Illusions, effect.Guises) ----------------------------------------
    /** Senses opening: a the caster's eyes, radius how far they reach. */
    REVEAL,
    /** Seeing through another's eyes: a the caster's eyes, b the creature's eyes. */
    SCRY,
    /** Mirror images spun out round the caster: a their feet, radius how many. */
    IMAGES,
    /** A shape taken (theme 1) or shed (theme 0): a the middle of the body, radius its height. */
    SHAPE,

    // --- mend, undying and revive (effect.Mending, effect.Revival) -----------------------------------
    /** A mend broken by a blow: a the creature's middle, radius its width. */
    MEND_BREAK,
    /** Undying taking hold: a the creature's feet, radius its height. */
    UNDYING_ARM,
    /** Undying spent, the blow refused: a the creature's feet, radius its height. */
    UNDYING_SAVE,
    /** Someone brought back: a where they stand. */
    REVIVE,

    // --- summons (effect.Summons) ---------------------------------------------------------------
    /** A summon's binding, every half second: a its feet, b its owner's middle, radius its height, theme ticks left (capped at 100). */
    SUMMON_BOUND,
    /** A summon going back where it came from: a its feet, radius its height. */
    SUMMON_FADE,

    // --- items (effect.ItemWorks) ------------------------------------------------------------------
    /** Things turned to other things: a where, radius how far it reached. */
    TRANSMUTE,
    /** An enchantment lent to what you carry: a the caster's middle. */
    ENCHANT,
    /** Gear mended: a the wearer's middle. */
    REPAIR,
    /** Something taken: a from where, b to whom. */
    STEAL,
    /** Something made in your hands: a the hand. */
    GIVE,

    // --- the sky (effect.SkyWorks) -----------------------------------------------------------------
    /** Weather or the hour called: a the caster's feet, theme 0 clear, 1 rain, 2 thunder, 3 the sun moved. */
    SKY,

    // --- resources (cast.Resources; the seed is the resource's colour) -----------------------------------
    /** Some gained: a the chest. */
    RESOURCE_GAIN,
    /** Some spent: a the chest, radius 1 when it was all of it. */
    RESOURCE_SPEND,
    /** Filled to the top: a the chest. */
    RESOURCE_FULL,
    /** Overheated, locked out: a the chest. */
    OVERHEAT,
    /** Still venting while locked (every quarter second): a the chest. */
    VENTING,

    // --- presses (cast.Presses, cast.CastingService) ----------------------------------------------------
    /** A hold has gathered and will go off as a hold: a the hand. */
    HOLD_READY,
    /** A kit stepped on: a the hand, radius the step, theme how many steps it has. */
    KIT_STEP,
    /** A kit's last step: a the hand, radius how many steps it had. */
    KIT_FINISH,
    /** An aim mark set: a the spot, radius its size. */
    AIM_MARK,
    /** An aim mark still waiting, twice a second: a the spot, radius its size, theme ticks left (capped at 100). */
    AIM_HELD,

    // --- rules and modifiers (cast.MotifRuntime, role) ---------------------------------------------------
    /** A rule going off on a hit or a kill: a the creature's middle, b where the blow came from, theme a ProcTheme. */
    PROC,
    /** A cast swelled by a rule of the hour, weather or place: a the caster's feet, theme a ProcTheme. */
    EMPOWER,
    /** Mana or stamina given back: a the caster's middle, radius 1 for stamina. */
    REFUND,
    /** A data boon working on someone (once every few seconds): a their feet, radius their height. */
    BOON,

    // --- deliveries (cast.Targeting) ----------------------------------------------------------------
    /** A heavy weapon swing (the "swing" look): a the shoulder, b the way it faces, radius its reach, theme its angle. */
    SWING,
    /** The ground breaking open far and wide (the "cataclysm" look): a the centre, radius its size. */
    CATACLYSM,
    /** One jump of a chain, always jagged: a from, b to. */
    ARC_HOP;

    public static PowerCue of(int ordinal) {
        PowerCue[] all = values();
        return ordinal >= 0 && ordinal < all.length ? all[ordinal] : PROC;
    }
}
