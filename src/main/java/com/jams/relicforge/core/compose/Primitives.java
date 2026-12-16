package com.jams.relicforge.core.compose;

import java.util.List;
import java.util.Set;

/**
 * The vocabulary datapacks compose payloads and motifs from. Parameter names in brackets.
 *
 * Effects (payloads, and motif actions):
 *   damage        [share, type]                 share of the relic's damage, as part of the hit (rf282: type, one
 *                                               of the mod's damage types, is the hit's own instead of the element's)
 *   mob_effect    [effect, seconds, amplifier, target]   any status effect, vanilla or modded
 *   knockback     [strength]   pull [strength]   launch [strength]
 *   ignite        [seconds]
 *   heal          [share, target]               share of the relic's damage, as health
 *   ward          [share, seconds, target]      absorption worth share of the relic's damage
 *   cleanse       [target]                      removes harmful effects
 *   drain         [resource, share]             takes a player's mana or stamina
 *   restore       [resource, share]             gives the caster mana or stamina
 *   root          [seconds]   fear [seconds]   confuse [seconds]   disarm [seconds]
 *   vulnerable    [seconds, amplifier]          takes 25% more damage per level
 *   mark          [seconds]                     its next hit taken deals 50% more
 *   shred         [seconds, amplifier]          loses 25% of its armour per level
 *   time_slow     [seconds]                     moves and attacks at half speed
 *   puppet        [seconds]                     fights the nearest other monster for you
 *   gravity_well  [radius, seconds, strength, drown]   drags everything nearby to where it landed; with drown (rf282),
 *                                               anything in water is dragged down too and loses that much air a second
 *   swap          []                            caster and target trade places
 *   area          [radius, effects]             applies its effects to everything around the target
 *   later         [seconds, effects]            rf282: its effects land again that long after, on the same target
 *   cloud         [radius, seconds, effects]    rf282: a haze left lying (a step behind you for "self"); twice a
 *                                               second its effects land on what stands in it
 *   self_damage   [share]                       the caster pays share of max health
 *   infest        [seconds, motes]              the Swarm cornerstone: lays a nest in the target that hatches a brood of
 *                                               motes when it dies or the time runs out (never in players or villagers
 *                                               unless the game rule relicforgeSwarmSpreads allows it)
 * Stack actions (payoffs; "stacks" means this relic's affliction stacks on the target):
 *   add_stacks    [amount]                      adds stacks (may set off further rules)
 *   consume_stacks []                           spends them all
 *   cascade       [base, extra_stacks]          while past the threshold, this relic's damage to the
 *                                               target multiplies by base per stack over; it can carry
 *                                               extra_stacks past the threshold (Water Cascade)
 *   freeze        [seconds, thaw]               flash-frozen: rooted, knockback immune, shatter hits
 *                                               double; thaw fire damage breaks it (Cryo-Prison)
 *   burst         [radius, share]               a blast of share of the relic's damage around the target
 *   amplify       [seconds, multiplier]         the target takes multiplier damage from everything (Sunder)
 *   cast_relic    [power]                       the caster's selected relic fires at the target for free
 * Necromancy and space (rf58; numbers come from the relic's necromancy rite, or the defaults in core.summon.ThrallSpec):
 *   raise_thrall  []                            if the target is dead (this hit killed it), it rises as the caster's thrall
 *   grave_mark    [seconds]                     if the target dies within seconds, it rises as the caster's thrall
 *   command_thralls []                          the caster's thralls turn on the target
 *   trial_mark    [seconds]                     rf447: for seconds the target gives in sooner to a covenant's taming trial
 *   banish        [seconds]                     the target is folded out of the world and returns where it was after seconds
 *   string_up     [seconds]                     (puppetry) the target hangs from the caster's fingers: it fights what they
 *                                               fight and their puppets' orders, never them; dying strung it leaves a frame
 * Hemomancy (rf454; runtime in hemo.Hemomancy, numbers in core.hemo.HemoSpec):
 *   exsanguinate  [share]                       the hit draws share of the relic's damage as blood: into the caster's
 *                                               hemomancy reservoir if one has room, else half of it heals them; the
 *                                               wound spills a pool either way
 *   blood_burst   [radius, share]               (a kill) the dead burst, striking what's within radius for share of a
 *                                               hit; pools there are swallowed into it (up to double) and what it
 *                                               strikes bleeds
 * Release (2026-10-19; numbers in core.release.ReleaseRules):
 *   spirit_cut    [seconds]                     cuts the caster's blade spirit into the target: their released blade hits it
 *                                               harder, and gets time back for it
 *   resonate      [share]                       while the caster's blade is released, the hit deals share more, as its spirit
 * Binding (rf97; numbers in core.control.ChainRules):
 *   chain         [count, seconds]              chains burst from the blocks around the target and hold it until it
 *                                               struggles each one loose (at most seconds); more chains at Rare and Mythic
 *   quicksand     [radius, seconds, target]     (target "point") the ground where it lands turns to sinking sand; the Deep
 *                                               motif makes it deeper and entombs creatures still under when it sets
 *   nullify       [radius, seconds, target]     (target "point") a ring of standing stones rises where it lands; inside
 *                                               it no relic works for anyone, the caster included (core.control.NullRules)
 *   duel          [seconds]                     caster and target are taken into an arena of the relic's own (rolled from
 *                                               its seed and element, core.control.DuelRules) to fight to the death;
 *                                               both come back when seconds run out. Player casters only; bosses refuse
 * World (rf204; runtime in effect.Summons, effect.LentBlocks, effect.AttributeBuffs, effect.Anchors):
 *   summon        [entity, count, seconds, target, taunt]   creatures of any type (vanilla or modded) appear where
 *                                               the power landed ("self": around the caster); living ones are
 *                                               the caster's for seconds: they follow, fight what the caster
 *                                               fights, drop nothing and fade when time is up (at most
 *                                               {@link #MAX_SUMMONS} at once). Others (lightning) just arrive;
 *                                               never things that leave items ({@link #LEAVES_ITEMS}).
 *                                               taunt: monsters after the caster turn on them
 *   set_block     [block, shape, radius, width, height, replace, seconds, target]   blocks laid out in a
 *                                               shape (core.compose.BlockShapes) where the power landed: the
 *                                               relic's own conjured masonry ("element", the default), its
 *                                               crystal ("crystal") or any block id; into air (the default)
 *                                               or over "water", "lava", "fluid" or listed block ids/#tags.
 *                                               Everything goes back after seconds; real blocks drop nothing
 *                                               and give back what was there when broken
 *   attribute     [attribute, amount, operation, seconds, target]   any attribute (vanilla or modded) changed
 *                                               for seconds: operation "add" (default), "multiply" (of the
 *                                               base) or "multiply_total"; casting again refreshes it
 *   teleport      [to]                          the caster moves: "point" (where the power landed, the
 *                                               default), "target" (beside the creature hit), "behind" it,
 *                                               or (rf279) "unseen": 6 to 10 blocks away, somewhere the
 *                                               creature can't see (nothing if there's no such spot)
 *   recall        [seconds]                     the first firing leaves an anchor where the caster stands
 *                                               (for seconds); the next one brings the caster back to it
 * Damage rules and links (rf209; maths in core.compose.DamageRules, runtime in effect.DamageLinks):
 *   resist        [damage, share, seconds, target]   the named damage (families like "fire" or "projectile",
 *                                               the mod's damage types, ids or #tags) is cut by share for
 *                                               seconds: 1 is immunity, a negative share a weakness
 *   guard         [share, seconds, target]      the caster takes share of what the guarded allies take
 *                                               (never enough to kill the caster)
 *   link          [mode, share, seconds, target]   "split": share of what the caster takes goes to the
 *                                               linked creature; "echo": what one of the caster's echo-linked
 *                                               creatures takes, share of it lands on the others
 * The sky (rf218; rules in core.compose.SkyRules, runtime in effect.SkyWorks; players only, game rule
 * relicforgeSkyPowers):
 *   weather       [to, seconds]                 the Overworld's weather turns "clear", "rain" or "thunder" for
 *                                               seconds (default 120, at most 600), then what was there comes back
 *   time          [to | hours, seconds]         the sun sweeps to "dawn", "noon", "dusk" or "midnight" (or on by
 *                                               hours); with seconds it holds there (at most 300) and then sweeps
 *                                               back to where the day would have been; without, the day runs on
 *                                               from there. Give both "target": "self" to call them once
 *                                               as the power is cast, hit or miss
 * Items (rf220; rules in core.compose.ItemRules, runtime in effect.ItemWorks; players only):
 *   steal         [mode, chance]                "held": what the creature hit holds; "pickpocket": its loot as
 *                                               if it had died, once per creature. Never bosses
 *   transmute     [into | smelt, radius, hand]  items lying near where it landed (and your offhand with hand)
 *                                               turn: "into" maps ids or #tags to ids, "smelt" as a furnace would
 *   enchant       [enchantment, level, seconds, slot]   your held item ("hand") or armour ("armor") holds the
 *                                               enchantment for seconds; it can't be kept (target self)
 *   repair        [share, slot, target]         share of durability back on held items, armour or "all"
 *                                               (self or allies)
 *   give          [item, count, top_up]         up to 16 of an item in your inventory (target self); tops up to count
 *                                               unless top_up is false, once per 20 s per item (rf259)
 * Mob control and shapes (rf223; rules in core.compose.MobRules, runtime in effect.Allegiance and effect.Guises;
 * never bosses):
 *   taunt         [seconds]                     the creature hit comes for the caster and won't be drawn off
 *   pacify        [seconds]                     the creature hit won't go after the caster or their allies
 *   tame          [chance]                      a tameable creature hit (wolf, cat, parrot, horse) is the caster's
 *   shape         [entity, seconds, ignored_by] the caster (a player) looks like the creature named, and its kind
 *                                               (or the ids and #tags in ignored_by) leave them be until struck
 * Inputs (rf236; rules in core.cast.PressRules, runtime in cast.Presses). Any payload effect may carry "input" (tap,
 * hold, sneak) or "step" (1 to 3) to fire only on that press or step of a kit; and:
 *   aim           [range, window]               the relic aims then confirms: a first press marks a spot, a second
 *                                               brings the power down there
 * Resources written as data (rf238; entries in the resource folder, rules in core.resource.ResourceRules, runtime in
 * cast.Resources; players only):
 *   spend         [resource, amount, all, power_per] the cast costs amount of the resource besides its own cost, and
 *                                               doesn't go off without it; all takes everything (at least amount),
 *                                               each point power_per stronger (a payload's own effect)
 *   gain          [resource, amount]            the caster gains amount (once on self, each creature hit on target)
 * Healing over time and coming back (rf226; rules in core.compose.MendRules, runtime in effect.Mending, effect.Revival):
 *   mend          [share, seconds, interrupt]   share of the relic's damage heals back over seconds (interrupt:
 *                                               being hurt ends it); target, self or allies
 *   undying       [seconds, health]             the next killing blow within seconds leaves health instead, once
 *   revive        [radius, window, health]      a player who fell near where it lands (point) or the caster (self)
 *                                               within window seconds gets up there
 * Senses and illusions (rf225; rules in core.compose.IllusionRules, runtime in effect.Illusions; players only):
 *   reveal        [what, radius, seconds, blocks] the caster sees creatures, monsters, players, ores or the blocks
 *                                               listed through walls (target self)
 *   scry          [seconds]                     the caster sees through the eyes of the creature hit
 *   decoy         [seconds, radius, hits, count] a double of the caster draws the creatures hunting them (self or
 *                                               point); with count, a ring of them, each drawing those nearest it
 *   images        [count, seconds]              mirror images circle the caster; blows may strike one instead
 *   shadow_bind   [seconds]                     the target's shadow is pinned: it can't move, and an Umbral shadow can
 *                                               swallow it whatever its health
 *   nightfall     [radius, seconds]             a patch of night where it lands: dark enough to sink into, and creatures
 *                                               in it lose sight of anything more than a few blocks off
 * The fifth ten cornerstones (relic-powers/cornerstone-rites-ideas-5.md; players only):
 *   take_lock     []                            a lock of the target for the caster's Hexcraft relic (hex.HexService)
 *   fate_knot     [seconds, share]              the target is knotted to the caster's next foe: share of what either
 *                                               takes reaches the other (fate.FateService)
 *   clay_seed     [seconds, share]              a lump of clay on the target bursts after seconds, or when the caster's
 *                                               Clay Art relic sets its clay off (clay.ClayService)
 *   qi_strike     [share]                       a burst of qi on the target, bigger with the caster's realm, gathering
 *                                               qi (cultivate.CultivationService)
 * Arcana (rf456; rules in core.arcana.ArcanaRules, runtime in arcana.ArcanaService):
 *   draw_card     []                            the caster's Arcana deck (a relic they carry with the arcana rite) draws a
 *                                               card into its hand, if it has room (nothing without one)
 * Wounds (the damage payloads, 2026-10-23; numbers in core.compose.WoundRules and DamageScales, runtime in effect.Wounds):
 *   damage        [share, scale_by, per, max, boss_max]   with scale_by, the hit grows with the moment: share + per x the
 *                                               condition, up to max (boss_max against a boss); see DamageScales
 *   rupture       [share, add, seconds, radius] a crystal grows in the target and pops after seconds for share to it and
 *                                               what touches it; struck again first, the fuse starts over, add more
 *   impact        [strength, share, splash]     the target is shoved; slammed into a wall or a creature within a second, it
 *                                               takes share more and what it hit takes splash
 *   barbs         [share, max, seconds]         a shard stays in the target (at most max); the caster's next blow of any kind
 *                                               tears them all out for share each
 *   lacerate      [still, moving, seconds]      a bleed of still (standing) or moving (on the move) shares a second
 *   shrapnel      [share, range, angle, count]  shards burst out of the far side of the target: share to each creature in
 *                                               the cone behind it
 *   spillover     [jumps, keep, range]          (a kill) what the hit had left over leaps to the nearest creature, keep of it
 *                                               each jump
 *   breach        [multiplier, strip]           the hit deals multiplier through absorption, wards, barriers, a raised shield
 *                                               or a boss's plating, and strips that share of the absorption and barrier
 *   grievous      [seconds, player_seconds]     the target can't heal
 *   aftershock    [seconds, radius, share, hobble]   that long after, the ground cracks out from where it was struck:
 *                                               share to everything standing within radius, hobbled a moment
 *   consume_status []                           the target's longest harmful effect (or its burning) is used up
 * Motif actions only:
 *   power         [multiplier]                  this cast hits harder
 *   hit_power     [multiplier]                  this hit deals more (with a "chance": a critical)
 *   crescendo     [per, max, window]            casts in quick succession build power
 *   cost_to_health [share]                      the cast costs share of max health instead
 *   refund        [share]                       share of the cast's cost comes back
 *   cycle_element []                            each cast leads with the next of its elements
 *   afterimage    [delay, power]                an afterimage recasts it from where you stood
 *   rewind        [delay]                       snaps the caster back to where they cast
 *   sacrifice_thrall [power]                    the caster's oldest thrall crumbles and this cast hits power times harder
 *                                               (nothing happens without a thrall)
 *
 * Targets: "target" (what the power hits, the default), "self", "allies" (you and players allied
 * with you within 8 blocks). Durations are in seconds and are shortened for channel and toggle
 * pulses. Unknown types are kept but do nothing, so a pack written for a newer version still loads.
 */
public final class Primitives {
    private Primitives() {}

    public static final List<String> EFFECTS = List.of("damage", "mob_effect", "knockback", "pull", "launch", "ignite",
            "heal", "ward", "cleanse", "drain", "restore", "root", "fear", "confuse", "disarm", "vulnerable", "mark", "shred",
            "time_slow", "puppet", "stun", "gravity_well", "swap", "area", "self_damage",
            "add_stacks", "consume_stacks", "cascade", "freeze", "burst", "amplify", "cast_relic",
            "raise_thrall", "grave_mark", "command_thralls", "banish", "chain", "quicksand", "nullify", "duel", "flare", "sense",
            "summon", "set_block", "attribute", "teleport", "recall", "resist", "guard", "link",
            "weather", "time", "steal", "transmute", "enchant", "repair", "give",
            "taunt", "pacify", "tame", "shape", "reveal", "scry", "decoy", "images", "mend", "undying", "revive", "aim",
            "spend", "gain",
            // rf282: the Parkade's
            "later", "cloud", "bloom",
            // P7b: prop [prop] a floor payload's small thing in the world where it lands (core.visual.FloorProps), drawn only
            "prop", "borrow",
            // rf289: the Hotel's (Silenced: no relic casting)
            "silence",
            // cornerstone puppetry: tie what it hits on as a puppet for a while
            "string_up",
            // Manifest: more of the hit on what your spirit struck a moment ago (or you, for its blow)
            "in_sync",
            // rf447: the Covenant's
            "trial_mark",
            // cornerstone 16: the Patron's offering payload and invocation motif
            "offering_mark", "invoke_patron",
            // the Grove: plant_seed [seconds] seeds what it hits (it sprouts where it falls), tend_grove [share, radius]
            // grows the caster's plants near the hit and has their grown spitters fire at it
            "plant_seed", "tend_grove",
            // cornerstone 20: Contagion (core.rite.ContagionRite) infects what it hits with the relic's strain
            "infect",
            // Umbral (core.rite.UmbralRite)
            "shadow_bind", "nightfall",
            // rf453: the Fortune rite's jinx (rite.FortuneService)
            "jinx",
            // rf454: hemomancy's companions
            "exsanguinate", "blood_burst",
            // Release (2026-10-19): the spirit's marks and a released blade's echo
            "spirit_cut", "resonate",
            // rf456: Arcana's companion (a hit draws a card for the deck the caster carries)
            "draw_card",
            // the Swarm cornerstone: a nest that hatches into a brood
            "infest",
            // the Looking-Glass cornerstone: half into the glass
            "reflect",
            // the Transmutation cornerstone: armour broken into what it was made of
            "deconstruct",
            // the damage payloads (2026-10-23): wounds
            "rupture", "impact", "barbs", "lacerate", "shrapnel", "spillover", "breach", "grievous", "aftershock", "consume_status",
            // cornerstone 24, the Atlas: chart [seconds] puts what it hits on the caster's map; chart_echo [power] lands the
            // cast on the Atlas's chosen mark too
            "chart", "chart_echo",
            // cornerstone 25, the Dreamwalker: drowse [seconds] makes what it hits drowsy (asleep if badly hurt); nightmare
            // [power] hurts sleepers near through their dreams
            "drowse", "nightmare",
            // cornerstone 26, Seals: seal_mark [seconds] marks what it hits for the caster's seals; trap_seal [power] lays a
            // talisman that springs on what comes near
            "seal_mark", "trap_seal",
            // cornerstone 27, Magnetism: polarize [seconds] charges what it hits; attraction [seconds] yanks it to the caster
            "polarize", "attraction",
            // cornerstone 28, Prism: glare [seconds] dazzles what it hits; prismatic [power] splits a ray of light off the cast
            "glare", "prismatic",
            // cornerstone 30, Flash Marks: flash_mark [every] flashes the caster behind what it hits; flash_image [power] strikes round where the caster stood a moment later
            "flash_mark", "flash_image",
            // cornerstones 32-40 (ideas file 4): Phoenix's cinder, Barrier's encase, Mindlink's intrude, Warband's rally,
            // the Ravenous Edge's devour, the Ritualist's anoint, Starchart's starmark
            "cinder", "encase", "intrude", "call_to_arms", "devour", "anoint", "starmark",
            // cornerstones 42, 43, 45, 49: a lock of hair for Hexcraft, a knot of fate, a clay seed, a qi strike
            "take_lock", "fate_knot", "clay_seed", "qi_strike",
            // strange side step 3 (the Off-Plan floors' odd payloads): redact [seconds] makes what it hits a black box nothing
            // targets and that targets nothing; fall_up [seconds] has it fall up, then back; wrong_number [share] lands the hit
            // on whatever is fighting a random Crew-mate; head_count [seconds] stands a twin of it among its own side that
            // turns on them; fold_over moves it to the mirror point on the caster's far side
            "redact", "fall_up", "wrong_number", "head_count", "fold_over",
            // Withheld Index S1, Rigging: hoist [height, seconds] hangs it on a line from above; tangle [seconds] slows it and
            // stops its jumps; flown_out [distance] hauls it sideways along an overhead track; dead_weight [seconds] makes it
            // fall fast and hard; counterweight [share] moves the caster the other way
            "hoist", "tangle", "flown_out", "dead_weight", "counterweight",
            // Withheld Index S2, Confiscation: impound [seconds] locks its held item away; dispossess moves its best effect
            // to the caster; out_of_service [seconds] stops its specials; finders_keepers drops what it held (on a kill);
            // unattended takes one thing off what isn't looking at the caster
            "impound", "dispossess", "out_of_service", "finders_keepers", "unattended",
            // Withheld Index S3, Pipework: backflow [seconds] turns its next blow back on it; pressure_drop [radius, share]
            // sucks in all round it, then pops; lockout [seconds] tags it out of using blocks (a creature stands rooted);
            // water_hammer [share] slams a second hit of the same relic just after the first (a stun)
            "backflow", "pressure_drop", "lockout", "water_hammer",
            // Withheld Index S4, Cat's Cradle: thrum [seconds, radius] stuns it and what touches it; tension [radius, share]
            // slams it and the nearest other foe together; unravel [seconds] takes its boons one a second; tied_off
            // [seconds, radius] keeps it near where it was hit; drawn_string [share] more the farther it is;
            // resonant_span [share] echoes the hit on the relic's other recent targets
            "thrum", "tension", "unravel", "tied_off", "drawn_string", "resonant_span",
            // Withheld Index S5, Ballast: heavy [seconds] it drops, can't jump, fliers come down; buoy [height] floats it
            // up and drifts it down; the_bends [seconds, share] hurts it for every block it moves; overburden [share]
            // more for every solid block over it
            "heavy", "buoy", "the_bends", "overburden",
            // Withheld Index S6, Ablative: rivet [seconds] pins it to the block behind it; strip [seconds] two armour
            // off, stacking five; scrap_plate gives an Ablative caster a plate of stock; last_plate [share] lands again
            // while the caster has one plate left
            "rivet", "strip", "scrap_plate", "last_plate",
            // Withheld Index S7, Re-filing: transpose [radius] trades places with the nearest other foe; wrong_room
            // [seconds] its pathing breaks; cross_reference [share] the last target hit within 2s takes a share again;
            // file_away [seconds] gone into a drawer, then back; filed_under [share] more on what stands on your block
            "transpose", "wrong_room", "cross_reference", "file_away", "filed_under",
            // Withheld Index S8, Extrude: wall_flat [seconds] pressed flat against the nearest wall; corner [radius]
            // shoved into the nearest corner; paper_cuts [share] more for the paper round it; close_quarters [share]
            // more for the walls round the caster; unfiled: one power a day from a suite the world has filed
            "wall_flat", "corner", "paper_cuts", "close_quarters", "unfiled");

    /** Living summons one caster can have at once (rf204); the oldest fades for a new one. */
    public static final int MAX_SUMMONS = 8;
    /**
     * Where set_block may lay blocks without a list of ids: into air, or over these fluids; or (rf282) "ground", the top
     * of any solid full block with open air over it.
     */
    public static final Set<String> REPLACE_WORDS = Set.of("air", "water", "lava", "fluid", "ground");
    /** Vanilla things a summon can bring that aren't creatures: they arrive, but don't follow or fight (explanations say so). */
    public static final Set<String> NOT_CREATURES = Set.of("minecraft:lightning_bolt", "minecraft:tnt", "minecraft:evoker_fangs",
            "minecraft:falling_block", "minecraft:fireball", "minecraft:small_fireball", "minecraft:wither_skull", "minecraft:arrow",
            "minecraft:snowball", "minecraft:firework_rocket", "minecraft:area_effect_cloud", "minecraft:end_crystal");
    /**
     * Vanilla things a summon never brings, because they'd leave real items (or experience) behind: broken,
     * landed or picked up. The game refuses any entity of these kinds, modded ones too (effect.Summons).
     */
    public static final Set<String> LEAVES_ITEMS = Set.of("minecraft:falling_block", "minecraft:experience_orb", "minecraft:item",
            "minecraft:boat", "minecraft:chest_boat", "minecraft:minecart", "minecraft:chest_minecart", "minecraft:furnace_minecart",
            "minecraft:hopper_minecart", "minecraft:tnt_minecart", "minecraft:spawner_minecart", "minecraft:command_block_minecart",
            "minecraft:armor_stand", "minecraft:item_frame", "minecraft:glow_item_frame", "minecraft:painting", "minecraft:leash_knot");
    public static final Set<String> TELEPORT_TO = Set.of("point", "target", "behind", "unseen", "through");
    public static final Set<String> ATTRIBUTE_OPERATIONS = Set.of("add", "multiply", "multiply_total");

    /** Actions about this relic's stacks on the target: they need a target that carries them. */
    public static final Set<String> STACK_ACTIONS = Set.of("add_stacks", "consume_stacks", "cascade", "freeze", "burst", "amplify");

    public static final List<String> MOTIF_ACTIONS = List.of("power", "hit_power", "crescendo", "cost_to_health", "refund",
            "cycle_element", "afterimage", "rewind", "sacrifice_thrall",
            // rf291: the Library's Quiet Study (a silent cast)
            "quiet",
            // strange side step 3: wraparound (a shot out of range comes back in from the caster's far side), misfile (the cast
            // borrows another carried relic's element), house_rule [max, seconds, lockout] (a rule kept for power) and
            // unread [casts] (the relic's numbers fill in as it is cast)
            "wraparound", "misfile", "house_rule", "unread");

    /**
     * Every trigger a rule can name. Relic motifs run on cast, hit, crit, kill, stacks_applied,
     * stacks_reached and finisher (a kit's last step or a hold let go, core.cast.PressRules); the rest
     * (the same triggers reactive relics use) run for rules from outside a
     * relic (artifacts, sets) as those systems arrive.
     */
    public static final Set<String> WHEN = Set.of("cast", "hit", "crit", "kill", "stacks_applied", "stacks_reached",
            "struck", "block", "dodge", "low_health", "landing", "sprint_start", "interval", "boon_used", "finisher",
            // rf270: a sigil stone's rule, fired by the Invoke Sigil key
            "invoke");

    /**
     * Triggers the relic runtime fires today. (rf279: a motif's "struck" rules fire too, for every relic in the core, aimed
     * at the attacker, on their "chance" and "cooldown" like a gear rule: role.ReactiveService.)
     */
    public static final Set<String> LIVE_WHEN = Set.of("cast", "hit", "crit", "kill", "stacks_applied", "stacks_reached", "finisher");

    /** Radius for "allies". */
    public static final double ALLY_RADIUS = 8;

    /** Durations on channel and toggle pulses are this share of an instant cast's (at least a second). */
    public static final double SUSTAINED_DURATION = 0.4;

    public static boolean known(String type) {
        return EFFECTS.contains(type) || MOTIF_ACTIONS.contains(type);
    }

    /** Seconds for an effect, shortened on sustained pulses. */
    public static double seconds(EffectSpec e, double fallback, boolean sustained) {
        double s = e.num("seconds", fallback);
        return sustained ? Math.max(1, s * SUSTAINED_DURATION) : s;
    }

    /** The hit share a list of effects adds (top-level "damage" only; area damage is separate). */
    public static double hitShare(List<EffectSpec> effects) {
        double share = 0;
        for (EffectSpec e : effects) if (e.type().equals("damage") && e.target().equals("target")) share += e.num("share", 0);
        return share;
    }

    /**
     * rf282: the damage a list of effects says its hit deals, the first "damage" with a {@code "type"} (one of
     * core.element.ElementBook.DAMAGE_TYPES, e.g. the Boiler Rooms' "steam"); "" for the element's own.
     */
    public static String hitType(List<EffectSpec> effects) {
        for (EffectSpec e : effects) if (e.type().equals("damage") && !e.str("type", "").isEmpty()) return e.str("type", "");
        return "";
    }
}
