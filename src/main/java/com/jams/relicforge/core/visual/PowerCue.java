package com.jams.relicforge.core.visual;

/**
 * Small moments of the newer powers (rf256), each drawn by its own recipe in the colours of the relic it comes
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
    /** Gear mended: a the wearer's middle. */
    REPAIR,
    /** Something taken: a from where, b to whom. */
    STEAL,
    /** Something made in your hands: a the hand. */
    GIVE,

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
    ARC_HOP,

    // --- older powers brought onto cues (polish package 23) --------------------------------------------
    // Those marked "colour" have no relic behind them: like the resource cues, their seed is the colour they're drawn in.
    /** Someone lies waiting to be brought back, once a second (colour): a where they fell. */
    SOUL_WAIT,
    /** A blow that can't hurt this creature at all (colour): a its middle, b where the blow came from, radius its width. */
    SHRUG,
    /** A cast that came to nothing (colour): a the hand. */
    FIZZLE,
    /** A creature breaking a control (colour): a its feet, radius its width, b its head, theme the control (0 root, 1 fear, 2 confusion, 3 stun). */
    BREAK_FREE,
    /** Freshly stunned (colour): a its head, radius its width. */
    STUNNED,
    /** Still reeling, stars round its head every half second (colour): a its head, radius its width. */
    DAZED,
    /** A blow gone astray (colour): a the attacker's head, b who it swung at. */
    FALTER,
    /** A critical blow (colour): a the struck creature's middle, radius its width. */
    CRIT,
    /** A sigil weapon grown (theme 1) or shrunk back (theme 0) (colour): a in front of the hand. */
    SIGIL_GROW,
    /** A grown weapon's sweep round what it hit (colour): a the struck creature's middle, b the attacker's middle, radius the sweep. */
    SIGIL_SWEEP,
    /** A control shrugged off by a stat check: a the creature's head, radius its width. */
    RESIST,
    /** A projectile turned aside by a stilling aura: a where, b the way it now flies. */
    DEFLECT,
    /** A delayed effect landing ("later"): a where. */
    LATER,
    /** A haze's pulse, twice a second ("cloud"): a its centre on the ground, radius its size. */
    CLOUD,
    /** A thrall clawing up out of the ground: a its feet, radius its height. */
    THRALL_RISE,
    /** A creature grave-marked to rise if it dies: a its head, radius its width. */
    GRAVE_MARK,
    /** A thrall falling to dust (theme 1 when sacrificed): a its feet, radius its height. */
    THRALL_CRUMBLE,
    /** Flakes off a Blight-touched relic as it goes: a the hand. */
    GRAFT,
    /** A blade released (theme its stage: 1 Release, 2 Full, 3 Union; 0 a blade spirit stepping out): a the feet, b the hand, radius the height. */
    RELEASE,
    /** A released blade sealed again (theme the stage it held): a the feet, b the hand, radius the height. */
    SEAL,
    /** A Full Release or Union's light, twice a second (theme the stage): a the feet, b the hand, radius the height. */
    RELEASE_AURA,
    /** A blade spirit cut into a creature (colour): a its middle, b the cutter. */
    SPIRIT_CUT,

    // --- rf489: a boss reading the fight (core.fight.FightRead; difficulty/build-aware-difficulty.md) ----------
    /** Its plating, once a second while it holds any (colour: the steel): a its middle, b its feet, radius its width, theme the plating in twentieths of its health. */
    FIGHT_PLATE,
    /** Its plating taking a blow (colour): a its middle, b where the blow came from, radius its width. */
    FIGHT_PLATE_HIT,
    /** Its plating shattering (colour): a its middle, b its feet, radius its width. */
    FIGHT_PLATE_BREAK,
    /** Its hardening against an element, once a second (colour: the element's): a its middle, b its feet, radius its width, theme the hardening in tenths. */
    FIGHT_ADAPT,
    /** A blow of the element it's hardened against cut (colour: the element's): a its middle, b where the blow came from, radius its width. */
    FIGHT_RESIST,
    /** A burst stopped on a stage line (colour): a its middle, b its feet, radius its width. */
    FIGHT_LINE,
    /** Pulling a flier down (colour): a the flier, b the ground under them, theme 0 the tell, 1 the pull. */
    FIGHT_GROUND,
    /** Reeling in whoever keeps out of reach (colour): a the boss's middle, b theirs, theme 0 the tell, 1 the reel. */
    FIGHT_REEL,
    /** Sweeping summons away (colour): a the boss's feet, radius the sweep, theme 0 the tell, 1 the sweep. */
    FIGHT_SWEEP,
    /** Shaking off a control chain (colour): a its middle, b its feet, radius its width. */
    FIGHT_SHRUG,

    // --- Crews (party/party-system-design.md) ---------------------------------------------------------------
    /** Two Crew-mates' elements meeting on one target (colour: the combo's): a its middle, b where the second blow came from, radius the combo's reach, theme the effect (core.party.Combo.EFFECTS order in CrewCombos.EFFECT_ORDER). */
    CREW_COMBO,
    /** A downed Crew-mate picked up (colour: the Crew's): a their feet, b the one who picked them up. */
    CREW_REVIVE,

    // --- wounds: the damage payloads (effect.Wounds, relic-powers/damage-payloads) ---------------------------------
    /** A rupture crystal in a creature (theme 1-3 its growth, every quarter second; 4 it pops): a where it sits, radius its width. */
    WOUND_RUPTURE,
    /** A creature slammed into something: a where it struck, b its middle, radius its width. */
    WOUND_IMPACT,
    /** Barbs in a creature, every half second (theme how many; theme 8 + how many when they're torn out): a its middle, b where the blow came from, radius its width. */
    WOUND_BARBS,
    /** A bleed's drops, every half second (theme 1 on the move, 0 standing): a its middle, radius its width. */
    WOUND_BLEED,
    /** Shrapnel out of the far side of a creature: a where it bursts out, b the way it flies (a point along it), radius its reach. */
    WOUND_SHRAPNEL,
    /** A whetted hit (theme the streak, 1-5): a the struck creature's middle, b the hand, radius its width. */
    WOUND_HONE,
    /** A wound-up relic's charge (theme 1-3): a the hand. */
    WOUND_HAYMAKER,
    /** A hit the moment made heavy (theme 0 a coup de grace, 1 an ambush, 2 a giant felled, 3 a lone prey): a its middle, b where the blow came from, radius its width. */
    WOUND_HEAVY,
    /** A status used up by a catalyst (colour: the status's): a its middle, radius its width. */
    WOUND_CATALYST,
    /** Overkill leaping on: a the one it left, b the one it lands on. */
    WOUND_SPILL,
    /** A guard broken through (a ward, a shield, absorption, plating): a its middle, b where the blow came from, radius its width. */
    WOUND_BREACH,
    /** No healing (theme 0 its cracks, every second; 1 a heal refused): a its middle, radius its width. */
    WOUND_GRIEVOUS,
    /** An aftershock (theme 0 the cracks running out, at the blow; 1 the ground going off): a the centre on the ground, radius its reach. */
    WOUND_AFTERSHOCK,

    // --- rf511: a boss's phase ward at a stage line (core.fight.FightRead.ward; fight.WardKnot) ----------------
    /** Its ward (colour: the knots'): a its middle, b its feet, radius its width, theme 0 once a second while it's up, 1 its raising. */
    FIGHT_WARD,
    /** A blow turned by its ward (colour): a its middle, b where the blow came from, radius its width. */
    FIGHT_WARD_HIT,
    /** Its ward breaking, the last knot gone (colour): a its middle, b its feet, radius its width. */
    FIGHT_WARD_BREAK,
    /** A ward knot (colour): theme 0 its mend, once a second (a the knot, b the boss's middle); 1 its shattering (a the knot). */
    FIGHT_KNOT,

    // --- P7b: the Backrooms floor stock ----------------------------------------------------------------------
    /** A floor payload's prop (core.visual.FloorProps, theme its index): a where it lands, b the caster's hand, radius its width. */
    PROP,

    // --- audit 2026-10-25 finding 11: the forge, the lab and the grand works in the world ------------------------
    /** A station's moment (theme a {@link StationMove}, colour the work's rank): a the station, b see the move, radius see the move. */
    STATION,

    // --- plan 04 (2026-11-15): the world's own moments (bosses, Vaults, Blight, secrets) --------------------------
    /** A world effect (theme a core.visual.SceneTheme: verb, look, strength; colour 0 the look's own): a, b, radius as the verb says. */
    SCENE;

    public static PowerCue of(int ordinal) {
        PowerCue[] all = values();
        return ordinal >= 0 && ordinal < all.length ? all[ordinal] : PROC;
    }
}
