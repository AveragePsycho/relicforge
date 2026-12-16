package com.jams.relicforge.core.axis;

import com.jams.relicforge.core.cast.DeliverySpec;
import com.jams.relicforge.core.cast.ProjectileSpec.Tweak;
import com.jams.relicforge.core.conjure.FormSpec;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.element.ElementSpec;
import com.jams.relicforge.core.compose.ProfileModifier;
import com.jams.relicforge.core.resource.ResourceSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.role.Boons;
import com.jams.relicforge.core.role.Roles;
import com.jams.relicforge.core.role.TriggerSpec;
import com.jams.relicforge.core.shape.ShapeRoll;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Starter content so the generator has something to roll. These ids are placeholders for the
 * effect primitives that come next; once the datapack loader exists this becomes the fallback.
 *
 * Tag vocabulary used for compatibility:
 *   projectile, channel, area, zone, ground, touch, construct, multi  (delivery shape)
 *   dash, blink, trap, arc, summon   movement and conjuring deliveries (see cast.Movement, cast.Conjuring)
 *   rite_cast  casting performs the relic's signature rite (rf58): fold (a pocket realm), raise_dead (necromancy),
 *              recall (hourglass), waygate (linked gates), call_storm (a tempest) (rf63), domain_expansion (a domain, rf91)
 *   realm      a pocket realm relic (gates the spacious modifier)
 *   rite:<kind>  binds the relic's signature to that rite kind (core.rite.Rites): always rolled when it fits
 *   centered   the effect is anchored on the caster but hits others (auras, orbits)
 *   self_only  the power acts on the caster alone (transformations)
 *   toggle     cast mode: switched on and off, drains its resource continuously
 *   physical   paid with Stamina instead of Mana
 *   missile    fires a real shot (core.cast.ProjectileSpec) that the shot modifiers (piercing, rebounding, splintering)
 *              can change: bolts, the rf201 shot deliveries, and the hurled and lobbed forms and bows
 *   lingers    leaves a zone behind that keeps applying the relic for a while (rain, flask puddles)
 *   conjured   casting hands you an item (see core.conjure.ConjuredSpec); the relic rolls a form:
 *     wielded (weapons), throwable (hurled spears, lobbed flasks), placed (traps), placeable (structures)
 *   form tags: melee, heavy, cleave, flurry, shockwave, reach, ranged, returning, guard, combo,
 *     tether, volatile, pulsing, sigil, pillar (gate the form motifs below)
 * Deliveries tagged "channel" are held down and also drain continuously.
 *   damage, stacks, terrain, control, drain, heal, defense, debuff, support, exotic  (what payloads contribute)
 */
public final class DefaultAxisPool {
    private DefaultAxisPool() {}

    public static AxisPool create() {
        AxisPool pool = new AxisPool();

        // --- Deliveries -------------------------------------------------------------------
        delivery(pool, "beam", 10, Rarity.COMMON, tags("channel"), "Stream", "Jet", "Lance");
        delivery(pool, "bolt", 12, Rarity.COMMON, tags("projectile"), "Bolt", "Shot", "Orb");
        delivery(pool, "lobbed_flask", 8, Rarity.COMMON, tags("projectile", "area", "lingers", "conjured", "throwable", "lobbed"), "Flask", "Grenade", "Cocktail");
        delivery(pool, "ground_eruption", 8, Rarity.COMMON, tags("ground", "area"), "Spire", "Upheaval", "Fang");
        delivery(pool, "rain_zone", 6, Rarity.UNCOMMON, tags("zone", "area", "lingers"), "Deluge", "Downpour", "Maelstrom");
        delivery(pool, "aura", 7, Rarity.COMMON, tags("zone", "centered", "toggle"), "Aura", "Halo", "Mantle");
        delivery(pool, "touch", 8, Rarity.COMMON, tags("touch", "physical"), "Grasp", "Palm", "Touch");
        delivery(pool, "orbiting_constructs", 5, Rarity.UNCOMMON, tags("centered", "construct", "toggle", "orbiting"), "Cyclone", "Orbit", "Carousel");
        delivery(pool, "thrown_spear", 7, Rarity.COMMON, tags("projectile", "construct", "physical", "conjured", "throwable", "hurled"), "Javelin", "Spear", "Harpoon");
        delivery(pool, "cone", 8, Rarity.COMMON, tags("area"), "Spray", "Gust", "Blast");
        delivery(pool, "chain", 5, Rarity.UNCOMMON, tags("projectile", "multi"), "Arc", "Chain", "Relay");
        delivery(pool, "self_transform", 4, Rarity.RARE, tags("self_only"), "Form", "Shift", "Aspect");
        delivery(pool, "domain", 2, Rarity.MYTHIC, tags("zone", "area", "centered", "toggle"), "Domain", "Sanctum", "Dominion");
        delivery(pool, "dash_strike", 6, Rarity.COMMON, tags("dash", "physical"), "Lunge", "Rush", "Pounce");
        delivery(pool, "blink", 4, Rarity.UNCOMMON, tags("blink", "area", "mobility"), "Blink", "Step", "Flicker");
        delivery(pool, "wall", 5, Rarity.UNCOMMON, tags("ground", "terrain", "construct"), "Wall", "Prism", "Pane");
        delivery(pool, "rampart", 4, Rarity.UNCOMMON, tags("ground", "terrain", "construct"), "Rampart", "Bulwark", "Barricade");
        delivery(pool, "ground_trap", 5, Rarity.COMMON, tags("ground", "area", "construct", "trap"), "Snare", "Mine", "Sigil");
        // A martial art since the martial set (Jams): it swings your weapon and costs Stamina (core.martial.MartialArt).
        delivery(pool, "sweeping_arc", 7, Rarity.COMMON, com.jams.relicforge.core.martial.MartialArt.SWEEPING_ARC.tags(), "Sweep", "Crescent", "Scythe");
        delivery(pool, "sentinel", 3, Rarity.RARE, tags("construct", "summon", "projectile", "turret"), "Sentinel", "Turret", "Totem");
        // Conjuration: the cast hands you the power as an item; its form decides what the item is.
        delivery(pool, "conjured_armament", 8, Rarity.COMMON, tags("conjured", "wielded", "physical"), "Armament", "Arsenal");
        delivery(pool, "conjured_trap", 5, Rarity.COMMON, tags("conjured", "placed", "trap", "ground", "area", "construct"), "Device", "Contraption");
        delivery(pool, "conjured_structure", 4, Rarity.UNCOMMON, tags("conjured", "placeable", "ground", "terrain", "construct"), "Edifice", "Works");
        // Rite deliveries (rf58): the cast performs the signature's rite. Self payloads land as you step in.
        delivery(pool, "fold", 3, Rarity.RARE, tags("rite_cast", "realm", "self_only", "rite:pocket_realm"), "Fort", "Fold", "Hideaway");
        delivery(pool, "raise_dead", 4, Rarity.UNCOMMON, tags("rite_cast", "summon", "ground", "area", "rite:necromancy"),
                "Wake", "Rising", "Exhumation");

        // --- Forms (conjured deliveries only) ---------------------------------------------------
        // Wielded: weapons held for 20 to 30 seconds; every hit delivers the relic.
        form(pool, "blade", 10, tags("wielded"), tags("melee", "flurry"), "Blade", "Saber", "Edge");
        form(pool, "greataxe", 8, tags("wielded"), tags("melee", "heavy", "cleave"), "Greataxe", "Cleaver", "Headsman");
        form(pool, "hammer", 8, tags("wielded"), tags("melee", "heavy", "shockwave", "area"), "Hammer", "Maul", "Warhammer");
        form(pool, "spear", 8, tags("wielded"), tags("melee", "reach"), "Spear", "Glaive", "Pike");
        form(pool, "bow", 8, tags("wielded"), tags("ranged", "projectile"), "Bow", "Longbow", "Recurve");
        form(pool, "chakram", 6, tags("wielded"), tags("returning", "projectile"), "Chakram", "Disc", "Wheel");
        form(pool, "shield", 6, tags("wielded"), tags("melee", "guard", "defense"), "Shield", "Aegis", "Buckler");
        form(pool, "gauntlet", 7, tags("wielded"), tags("melee", "combo"), "Gauntlet", "Fist", "Knuckles");
        // Throwable: a handful hurled or lobbed by hand, hold to throw harder.
        form(pool, "javelin", 10, tags("hurled"), tags("reach"), "Javelin", "Pilum", "Spear");
        form(pool, "harpoon", 7, tags("hurled"), tags("tether", "control"), "Harpoon", "Gaff");
        form(pool, "flask", 10, tags("lobbed"), tags("lingering"), "Flask", "Cocktail", "Vial");
        form(pool, "grenade", 7, tags("lobbed"), tags("volatile"), "Grenade", "Bomb", "Petard");
        // Traps: devices set by hand, each charge one device.
        form(pool, "glyph", 10, tags("placed"), tags("sigil"), "Glyph", "Sigil", "Rune");
        form(pool, "mine", 8, tags("placed"), tags("volatile"), "Mine", "Blastcap");
        form(pool, "totem", 6, tags("placed"), tags("pulsing", "centered"), "Totem", "Idol", "Effigy");
        form(pool, "snare", 8, tags("placed"), tags("tether", "control"), "Snare", "Gin", "Noose");
        // Placeables: structures raised by hand, each charge one structure.
        form(pool, "pillar", 10, tags("placeable"), tags("pillar"), "Pillar", "Obelisk", "Column");
        form(pool, "barricade", 9, tags("placeable"), tags("bulwark"), "Barricade", "Palisade", "Bulwark");
        form(pool, "bridge", 6, tags("placeable"), tags("mobility"), "Bridge", "Causeway", "Span");
        form(pool, "dome", 6, tags("placeable"), tags("bulwark", "centered"), "Dome", "Cupola", "Shelter");

        // --- Payloads ---------------------------------------------------------------------
        payload(pool, "burst_damage", 14, tags("damage"), none(), none());
        payload(pool, "damage_over_time", 12, tags("damage", "lingering"), none(), none());
        payload(pool, "stacking_affliction", 10, tags("stacks", "damage"), none(), none());
        payload(pool, "drain_mana", 5, tags("drain"), none(), tags("self_only"));
        payload(pool, "drain_stamina", 5, tags("drain"), none(), tags("self_only"));
        payload(pool, "freeze", 5, tags("control"), none(), tags("self_only"));
        payload(pool, "knockback", 7, tags("control"), none(), none());
        payload(pool, "pull", 5, tags("control"), none(), none());
        payload(pool, "slow", 7, tags("control"), none(), none());
        payload(pool, "ignite", 6, tags("damage", "lingering"), none(), none());
        payload(pool, "terrain_spikes", 5, tags("terrain", "damage"), tags("ground", "area", "projectile"), none());
        payload(pool, "barrier", 4, tags("defense", "construct"), tags("centered", "self_only", "zone", "ground"), none());
        payload(pool, "heal", 4, tags("heal"), tags("centered", "self_only", "zone", "touch"), none());
        payload(pool, "blind", 4, tags("control"), none(), tags("self_only"));
        payload(pool, "phase", 3, tags("defense", "mobility"), tags("self_only"), none());
        payload(pool, "invisibility", 3, tags("defense"), tags("self_only"), none());
        payload(pool, "haste", 4, tags("mobility"), tags("self_only", "centered"), none());
        // Composed payloads: built from effect primitives, exactly as a datapack would write them.
        // Control.
        composed(pool, "root", 5, tags("control"), none(), tags("self_only"), fx("root", "seconds", 3));
        composed(pool, "fear", 5, tags("control"), none(), tags("self_only"), fx("fear", "seconds", 4));
        composed(pool, "levitate", 4, tags("control"), none(), tags("self_only"),
                fx("mob_effect", "effect", "minecraft:levitation", "seconds", 3, "amplifier", 1));
        composed(pool, "disarm", 4, tags("control", "debuff"), none(), tags("self_only"), fx("disarm", "seconds", 4));
        composed(pool, "confuse", 4, tags("control"), none(), tags("self_only"), fx("confuse", "seconds", 5));
        // Debuffs.
        composed(pool, "vulnerability", 5, tags("debuff"), none(), tags("self_only"), fx("vulnerable", "seconds", 6, "amplifier", 0));
        composed(pool, "weaken", 5, tags("debuff"), none(), tags("self_only"),
                fx("mob_effect", "effect", "minecraft:weakness", "seconds", 6, "amplifier", 1));
        composed(pool, "shred", 5, tags("debuff"), none(), tags("self_only"), fx("shred", "seconds", 8, "amplifier", 1));
        composed(pool, "mark", 5, tags("debuff"), none(), tags("self_only"), fx("mark", "seconds", 8));
        // Support: lands on you and allies within 8 blocks, whatever the power hits.
        composed(pool, "ward", 4, tags("support", "defense"), none(), none(),
                fx("ward", "share", 0.3, "seconds", 10, "target", "allies"));
        composed(pool, "rally", 4, tags("support"), none(), none(),
                fx("mob_effect", "effect", "minecraft:speed", "seconds", 8, "amplifier", 0, "target", "allies"),
                fx("mob_effect", "effect", "minecraft:strength", "seconds", 8, "amplifier", 0, "target", "allies"));
        composed(pool, "cleanse", 4, tags("support", "heal"), none(), none(),
                fx("cleanse", "target", "allies"), fx("heal", "share", 0.1, "target", "allies"));
        // Exotic.
        composed(pool, "puppet", 3, tags("control", "exotic"), none(), tags("self_only"), fx("puppet", "seconds", 6));
        composed(pool, "gravity_well", 3, tags("control", "exotic"), tags("area", "zone", "projectile", "ground"), tags("self_only"),
                fx("gravity_well", "radius", 5, "seconds", 3, "strength", 1, "target", "point"));
        composed(pool, "swap", 3, tags("mobility", "exotic"), tags("projectile", "channel", "touch"),
                tags("area", "zone", "centered", "self_only", "multi"), fx("swap"));
        composed(pool, "time_slow", 4, tags("control", "exotic"), none(), tags("self_only"), fx("time_slow", "seconds", 5));
        // Necromancy and space (rf58).
        composed(pool, "reanimate", 4, tags("summon", "exotic", "rite:necromancy"), none(), tags("self_only"), fx("grave_mark", "seconds", 8));
        composed(pool, "banish", 3, tags("control", "exotic"), none(), tags("self_only", "centered", "zone"), fx("banish", "seconds", 3));

        // --- Motifs -----------------------------------------------------------------------
        motif(pool, "stack_threshold_payoff", 10, tags("stacks"), none(), "of Erosion", "of Accumulation");
        // rf251: the secondary takes sneak-cast, so it never joins a payload with a sneak move of its own (core.cast.PressRules).
        pool.add(new AxisEntry("secondary_activation", AxisType.MOTIF, 7, Rarity.COMMON, none(), tags("zone", "channel", "construct", "terrain"),
                tags(com.jams.relicforge.core.cast.PressRules.SNEAK_MOVE_TAG), List.of("of Two Minds", "of Afterthought")));
        motif(pool, "on_shatter_trigger", 6, none(), tags("construct", "terrain"), "of Shattering", "of Splinters");
        motif(pool, "split_cast", 6, none(), tags("projectile", "channel"), "of Forking", "of Division");
        motif(pool, "damage_to_healing", 5, none(), tags("damage"), "of Balance", "of Tithes");
        motif(pool, "chain_reaction", 5, none(), tags("damage"), "of Cascades", "of Dominoes");
        motif(pool, "delayed_detonation", 6, none(), tags("projectile", "ground", "construct"), "of Patience", "of Fuses");
        motif(pool, "lingering_residue", 6, none(), tags("area", "lingering"), "of Stains", "of Residue");
        motif(pool, "execute_threshold", 4, none(), tags("damage"), "of Mercy", "of Endings");
        motif(pool, "overcharge", 5, none(), tags("projectile", "channel", "area"), "of Overload", "of Excess");
        // Echoes repeat a cast; a conjured cast would only re-conjure the same item, so they never roll there.
        // Nor on a martial art: a second flurry or leap out of nowhere would only throw the body around.
        pool.add(new AxisEntry("echo_recast", AxisType.MOTIF, 4, Rarity.COMMON, none(), none(), tags("conjured", "rite_cast", "martial"), List.of("of Echoes", "of Encores")));
        // Composed motifs: rules built from triggers, conditions and actions, as a datapack would write them.
        // Triggers.
        rule(pool, "reaping", 5, tags("damage"), none(), new String[]{"of Reaping", "of the Harvest"},
                MotifRule.of("kill", Map.of(), fx("area", "radius", 3, "effects", List.of(fx("damage", "share", 0.5)))));
        rule(pool, "last_stand", 5, none(), none(), new String[]{"of Last Stands", "of Defiance"},
                MotifRule.of("cast", Map.of("health_below", 0.35), fx("power", "multiplier", 1.5)));
        rule(pool, "triad", 5, none(), tags("toggle", "channel"), new String[]{"of Threes", "of the Triad"},
                MotifRule.of("cast", Map.of("every", 3), fx("power", "multiplier", 2.0)));
        rule(pool, "precision", 5, tags("damage"), none(), new String[]{"of Precision", "of the Keen Eye"},
                MotifRule.of("hit", Map.of("chance", 0.15), fx("hit_power", "multiplier", 2.0)));
        // Costs and trades.
        rule(pool, "blood_pact", 4, none(), tags("toggle", "channel"), new String[]{"of the Pact", "of Bloodprice"},
                MotifRule.of("cast", Map.of(), fx("cost_to_health", "share", 0.06), fx("power", "multiplier", 1.25)));
        rule(pool, "glass_cannon", 4, tags("damage"), none(), new String[]{"of Glass", "of Brittle Might"},
                MotifRule.of("cast", Map.of(), fx("power", "multiplier", 1.4),
                        fx("mob_effect", "effect", "relicforge:vulnerable", "seconds", 6, "amplifier", 0, "target", "self")));
        rule(pool, "conservation", 5, none(), none(), new String[]{"of Thrift", "of Conservation"},
                MotifRule.of("kill", Map.of(), fx("refund", "share", 0.5)));
        // Rhythm and build-up.
        rule(pool, "crescendo", 5, none(), tags("toggle", "channel"), new String[]{"of Crescendo", "of Rising Tides"},
                MotifRule.of("cast", Map.of(), fx("crescendo", "per", 0.15, "max", 0.6, "window", 80)));
        rule(pool, "attunement", 4, none(), tags("toggle", "channel"), new String[]{"of Attunement", "of the Prism"},
                MotifRule.of("cast", Map.of(), fx("cycle_element")));
        rule(pool, "focus", 5, none(), none(), new String[]{"of Focus", "of Stillness"},
                MotifRule.of("cast", Map.of("still_for", 40), fx("power", "multiplier", 1.4)));
        // Echoes and copies.
        rule(pool, "afterimage", 4, none(), tags("toggle", "channel", "touch", "self_only", "conjured", "dash", "blink", "rite_cast"),
                new String[]{"of Afterimages", "of Shadows"},
                MotifRule.of("cast", Map.of(), fx("afterimage", "delay", 30, "power", 0.6)));
        rule(pool, "mirror", 4, none(), none(), new String[]{"of Mirrors", "of Reflection"},
                MotifRule.of("cast", Map.of(), fx("mob_effect", "effect", "relicforge:mirrored", "seconds", 3, "amplifier", 0, "target", "self")));
        rule(pool, "rewind", 4, none(), tags("toggle", "channel", "realm"), new String[]{"of Rewinding", "of Returns"},
                MotifRule.of("cast", Map.of(), fx("rewind", "delay", 60)));
        // Necromancy and space (rf58).
        ruleProviding(pool, "legion", 4, tags("summon", "rite:necromancy"), tags("damage", "summon"), none(),
                new String[]{"of the Legion", "of the Risen"}, MotifRule.of("hit", Map.of(), fx("command_thralls")));
        rule(pool, "grave_tithe", 4, tags("summon"), none(), new String[]{"of the Tithe", "of Offerings"},
                MotifRule.of("cast", Map.of(), fx("sacrifice_thrall", "power", 1.5)));
        rule(pool, "displacement", 4, tags("projectile", "channel", "touch"), tags("area", "zone", "centered", "multi"),
                new String[]{"of Displacement", "of Folded Steps"}, MotifRule.of("hit", Map.of("chance", 0.2), fx("swap")));

        // Form motifs: only conjured relics of the right form can roll these.
        motif(pool, "momentum", 6, none(), tags("melee"), "of Momentum", "of the Avalanche");
        motif(pool, "riposte", 6, none(), tags("guard"), "of Reprisal", "of Retorts");
        motif(pool, "ricochet", 6, none(), tags("returning", "hurled", "ranged"), "of Ricochets", "of Rebounds");
        motif(pool, "volley", 6, none(), tags("ranged"), "of Volleys", "of the Quiver");
        motif(pool, "aftershock", 6, none(), tags("shockwave", "volatile", "heavy"), "of Aftershocks", "of Tremors");
        motif(pool, "tether", 6, none(), tags("tether"), "of Binding", "of Tethers");
        motif(pool, "resonance", 6, none(), tags("placeable", "pulsing"), "of Resonance", "of the Hum");
        motif(pool, "last_rites", 5, none(), tags("conjured"), "of Last Rites", "of Farewells");
        motif(pool, "tripwire", 6, none(), tags("placed"), "of Tripwires", "of Snares");

        // --- Modifiers --------------------------------------------------------------------
        modifier(pool, "armor_piercing", 8, none(), tags("damage"));
        modifier(pool, "enemies_only", 6, none(), tags("area", "zone", "dash", "terrain"));
        modifier(pool, "permanent_terrain", 4, none(), tags("terrain"));
        modifier(pool, "touch_stat_check", 4, none(), tags("touch"));
        // rf259: a built-in modifier and the data modifier that does the same (overcharged, featherweight, broadened) share a
        // "twin:" tag that each excludes, so a relic never stacks both; the boon_modifier tags let a pure passive roll the
        // ones that change its boon (core.role.Roles). P7a: twin:reach and twin:quick pair these with the floor stock's.
        modifier(pool, "costly_amplify", 6, tags("cost_up", "twin:amplified"), none(), tags("cost_down", "twin:amplified"));
        modifier(pool, "reduced_cost", 7, tags("cost_down", "twin:cheaper", Roles.BOON_MODIFIER), none(), tags("cost_up", "twin:cheaper"));
        modifier(pool, "extended_range", 7, tags("twin:reach", Roles.RADIAL_BOON_MODIFIER),
                tags("projectile", "channel", "area", "dash", "blink", "ground", "summon"), tags("twin:reach"));
        modifier(pool, "extended_duration", 7, tags(Roles.TIMED_BOON_MODIFIER), tags("lingering", "zone", "control", "construct", "touch", "conjured"));
        modifier(pool, "extra_target", 5, none(), tags("projectile", "touch", "channel"));
        // rf259: homing steers real shots only (missiles, a sentinel's bolts, a thrown chakram or a siege engine's), never a
        // hitscan ray or chain.
        modifier(pool, "homing", 5, none(), tags("missile", "turret", "steerable"));
        modifier(pool, "widened", 6, tags("twin:wider", Roles.RADIAL_BOON_MODIFIER), tags("area", "zone", "terrain"), tags("twin:wider"));
        modifier(pool, "quick_cast", 7, tags("twin:quick"), none(), tags("twin:quick"));
        modifier(pool, "lifesteal", 4, none(), tags("damage"));
        modifier(pool, "shared_conjuring", 5, none(), tags("conjured"));
        modifier(pool, "stockpiled", 6, none(), tags("throwable", "placed", "placeable"));
        modifier(pool, "honed", 6, none(), tags("wielded"));
        // Rites (rf58): read when the signature's rite is composed.
        modifier(pool, "spacious", 6, none(), tags("realm"));
        modifier(pool, "mass_grave", 6, none(), tags("summon"));
        // rf243: modifiers written as data carry rules like a motif's (on cast, hit, crit, kill and stacks).
        // rf261: their numbers grow with rarity, and some name the look of their flash ("cue", core.visual.ProcTheme).
        ruleModifier(pool, "smouldering", 4, tags("damage"), MotifRule.of("hit", Map.of("chance", grow("base", 0.25, "per_tier", 0.03)),
                fx("ignite", "seconds", grow("base", 3, "per_tier", 0.5), "cue", "fire")));
        ruleModifier(pool, "thrifty", 4, none(), MotifRule.of("kill", Map.of(), fx("refund", "share", grow("base", 0.3, "per_tier", 0.05))));
        ruleModifier(pool, "staggering", 3, tags("damage"), MotifRule.of("crit", Map.of(),
                fx("stun", "seconds", grow("base", 1, "per_tier", 0.25), "cue", "stagger")));

        // --- Elements ---------------------------------------------------------------------
        element(pool, "water", "Pressurised", "Tidal", "Drenching");
        element(pool, "fire", "Scalding", "Searing", "Blazing");
        element(pool, "ice", "Frostfang", "Glacial", "Rimebound");
        element(pool, "earth", "Faultline", "Quarried", "Bedrock");
        element(pool, "corrosive", "Caustic", "Bleaching", "Dissolving");
        element(pool, "force", "Concussive", "Kinetic", "Shoving");
        element(pool, "psychic", "Neural", "Dreaming", "Whispering");
        element(pool, "lightning", "Crackling", "Galvanic", "Arcing");
        element(pool, "blood", "Sanguine", "Crimson", "Veinbound");
        element(pool, "void", "Hollow", "Vacuum", "Unlit");
        element(pool, "spatial", "Folded", "Tesseract", "Pocketed");
        element(pool, "necrotic", "Gravebound", "Necrotic", "Deathly");

        // --- Roles (core.role.Roles) -------------------------------------------------------------
        // Rolled first: how the relic is used. Most are cast, as ever.
        role(pool, "active", 70);
        role(pool, "reactive", 15);
        role(pool, "passive", 15);

        // --- Boons (passive relics; behaviour in core.role.Boons) ----------------------------------
        // Movement.
        boon(pool, "double_jump", 8, Rarity.COMMON, "movement", true, "Leap", "Bound", "Vault");
        boon(pool, "glide", 8, Rarity.COMMON, "movement", true, "Glide", "Wings", "Drift");
        boon(pool, "wall_cling", 6, Rarity.UNCOMMON, "movement", true, "Climb", "Cling", "Scale");
        boon(pool, "dash", 7, Rarity.COMMON, "movement", true, "Dash", "Flit", "Dart");
        boon(pool, "slow_fall", 7, Rarity.COMMON, "movement", false, "Feather", "Descent", "Drift");
        boon(pool, "stride", 7, Rarity.COMMON, "movement", true, "Stride", "Step", "Gait");
        boon(pool, "swiftness", 8, Rarity.COMMON, "movement", true, "Haste", "Swiftness", "Pace");
        boon(pool, "water_walk", 5, Rarity.UNCOMMON, "movement", false, "Skimming", "Wading", "Surface");
        // Senses and survival.
        boon(pool, "night_sight", 8, Rarity.COMMON, "senses", false, "Sight", "Eyes", "Gaze");
        boon(pool, "gills", 7, Rarity.COMMON, "senses", false, "Gills", "Lungs", "Breath");
        boon(pool, "fireproof", 5, Rarity.UNCOMMON, "senses", false, "Hide", "Skin", "Ward");
        boon(pool, "ore_sense", 5, Rarity.UNCOMMON, "senses", false, "Dowsing", "Divining", "Lode");
        boon(pool, "life_sense", 5, Rarity.UNCOMMON, "senses", false, "Pulse", "Sense", "Heartbeat");
        boon(pool, "lantern", 7, Rarity.COMMON, "senses", false, "Lantern", "Glow", "Wick");
        // Work and gathering.
        boon(pool, "quarry", 7, Rarity.COMMON, "work", true, "Pick", "Delve", "Quarry");
        boon(pool, "magnetism", 7, Rarity.COMMON, "work", false, "Lodestone", "Pull", "Tide");
        boon(pool, "long_reach", 6, Rarity.COMMON, "work", false, "Reach", "Arm", "Grasp");
        boon(pool, "smelting_touch", 4, Rarity.RARE, "work", false, "Crucible", "Forge", "Kiln");
        // Combat stances.
        boon(pool, "thorns", 7, Rarity.COMMON, "stance", false, "Thorns", "Barbs", "Briar");
        boon(pool, "bloodthirst", 6, Rarity.COMMON, "stance", true, "Thirst", "Fang", "Leech");
        boon(pool, "bulwark", 7, Rarity.COMMON, "stance", true, "Bulwark", "Stance", "Anchor");
        boon(pool, "evasion", 5, Rarity.UNCOMMON, "stance", true, "Evasion", "Blur", "Sidestep");

        // --- Triggers (reactive relics; behaviour in core.role.Triggers) -------------------------------
        trigger(pool, "struck", 10, Rarity.COMMON, "Vengeful", "Spiteful", "Retaliating");
        trigger(pool, "low_health", 6, Rarity.UNCOMMON, "Desperate", "Last-Gasp", "Cornered");
        trigger(pool, "kill", 7, Rarity.COMMON, "Reaping", "Gloating", "Victor's");
        trigger(pool, "block", 5, Rarity.COMMON, "Answering", "Parrying", "Riposting");
        trigger(pool, "landing", 5, Rarity.COMMON, "Meteoric", "Falling", "Plummeting");
        trigger(pool, "sprint_start", 5, Rarity.COMMON, "Racing", "Bolting", "Headlong");
        trigger(pool, "element_hit", 4, Rarity.UNCOMMON, "Kindred", "Answering", "Echoing");
        // rf241: triggers written as data (core.role.TriggerSpec): a happening, narrowed by rule conditions.
        dataTrigger(pool, "pulsing", 4, Rarity.UNCOMMON, TriggerSpec.of("interval", "", Map.of(), "every", 8),
                "Pulsing", "Throbbing", "Heartbeat");
        dataTrigger(pool, "opportune", 5, Rarity.COMMON, TriggerSpec.of("hit", "", Map.of("chance", 0.35)),
                "Opportune", "Fencer's", "Striking");
        dataTrigger(pool, "nocturnal", 4, Rarity.COMMON, TriggerSpec.of("struck", "", Map.of("world", "night")),
                "Nocturnal", "Moonlit", "Nightbound");
        dataTrigger(pool, "cratering", 3, Rarity.UNCOMMON, TriggerSpec.of("landing", "", Map.of(), "fall", 10, "cooldown", 2),
                "Cratering", "Avalanche", "Skyfallen");

        // --- Payoffs (what a stacking affliction does at its threshold), written as rules -----------
        // Order and weights match the old built-in roll, so every existing relic keeps its payoff.
        payoff(pool, "cascade", "Cascade", tags("suits:water", "suits:corrosive", "suits:blood"),
                fx("cascade", "base", 3, "extra_stacks", 2));
        payoff(pool, "prison", "Prison", tags("suits:ice", "suits:void"),
                fx("consume_stacks"), fx("freeze", "seconds", 6, "thaw", 50));
        payoff(pool, "rupture", "Rupture", tags("suits:fire", "suits:lightning"),
                fx("consume_stacks"), fx("burst", "radius", 3, "share", 1.5));
        payoff(pool, "sunder", "Sunder", tags("suits:earth", "suits:force", "suits:psychic"),
                fx("consume_stacks"), fx("amplify", "seconds", 8, "multiplier", 1.5));

        // --- rf63 rite entries (last, so every earlier entry keeps its order) ---------------------
        // Deliveries whose cast is the rite: a step back in time, a pair of linked gates, a storm that follows you.
        delivery(pool, "recall", 3, Rarity.RARE, tags("rite_cast", "self_only", "mobility", "rite:hourglass"), "Recall", "Rewind", "Hourglass");
        delivery(pool, "waygate", 3, Rarity.RARE, tags("rite_cast", "self_only", "mobility", "rite:waygate"), "Gate", "Way", "Portal");
        delivery(pool, "call_storm", 3, Rarity.RARE, tags("rite_cast", "zone", "centered", "rite:tempest"), "Storm", "Squall", "Thunderhead");
        // A payload that binds the dominion rite: hits sap the will (weakness), and the rite takes the broken for good.
        composed(pool, "dominate", 3, tags("control", "exotic", "rite:dominion"), none(), tags("self_only"),
                fx("mob_effect", "effect", "minecraft:weakness", "seconds", 4, "amplifier", 0));
        // rf64: the Blanket Fort's own trick, Mythic fold relics only: every fold joins one pocket (core.rite.PocketRealmRite).
        pool.add(new AxisEntry("quilted", AxisType.MOTIF, 12, Rarity.MYTHIC, none(), tags("realm"), none(),
                List.of("of Quilts", "of Patchwork")));

        // --- rf84: the remaining weapon forms (last, so every earlier entry keeps its order) -------
        // One per artifact weapon kind the armament couldn't conjure yet, each with its own trick.
        form(pool, "dagger", 8, tags("wielded"), tags("melee", "finesse"), "Dagger", "Dirk", "Stiletto");
        form(pool, "greatsword", 7, tags("wielded"), tags("melee", "heavy"), "Greatsword", "Claymore", "Zweihander");
        form(pool, "katana", 7, tags("wielded"), tags("melee", "finesse"), "Katana", "Tachi", "Odachi");
        form(pool, "rapier", 7, tags("wielded"), tags("melee", "finesse", "reach"), "Rapier", "Estoc", "Smallsword");
        form(pool, "scythe", 6, tags("wielded"), tags("melee", "heavy", "reap"), "Scythe", "Reaper", "Harvester");
        form(pool, "mace", 7, tags("wielded"), tags("melee", "heavy", "shockwave"), "Mace", "Morningstar", "Flail");
        form(pool, "halberd", 6, tags("wielded"), tags("melee", "heavy", "reach"), "Halberd", "Poleaxe", "Bardiche");
        form(pool, "staff", 6, tags("wielded"), tags("melee", "focus"), "Staff", "Quarterstaff", "Crook");
        form(pool, "claws", 6, tags("wielded"), tags("melee", "combo"), "Claws", "Talons", "Katars");
        // rf242: forms written as data (core.conjure.FormSpec): made like a built-in form, with their own numbers and trick.
        // rf252: each with its own model (client.form.FormModels) and sound; the hatchet tumbles and ricochets, the caltrops hobble.
        dataForm(pool, "nodachi", 4, tags("wielded"), tags("melee", "heavy"), FormSpec.of("katana", "cleave", "damage", 7, "speed", 1.1,
                "reach", 0.75).looking("", "relicforge:form.nodachi", ""), "Nodachi", "Longblade", "Zanbato");
        dataForm(pool, "war_fan", 4, tags("wielded"), tags("melee", "finesse"), FormSpec.of("dagger", "flurry", "damage", 2, "speed", 2.4)
                .looking("", "relicforge:form.war_fan", ""), "Warfan", "Tessen", "Fan");
        dataForm(pool, "hatchet", 4, tags("hurled"), tags("reach", "missile"), FormSpec.of("javelin", "", "charges", grow("base", 4, "per_tier", 1),
                "share", 0.45).looking("", "relicforge:form.hatchet", "tumble"), "Hatchet", "Tomahawk", "Francisca");
        dataForm(pool, "caltrops", 4, tags("placed"), tags("sigil"), FormSpec.of("glyph", "hobble", "charges", 4, "share", 0.5, "lifetime", 60)
                .looking("", "relicforge:form.caltrops", ""), "Caltrops", "Spikes", "Tacks");
        // Support (rf86), added last so every earlier entry keeps its order.
        composed(pool, "bolster", 4, tags("support", "defense"), none(), none(),
                fx("mob_effect", "effect", "minecraft:resistance", "seconds", 8, "amplifier", 0, "target", "allies"),
                fx("ward", "share", 0.15, "seconds", 8, "target", "allies"));
        composed(pool, "invigorate", 4, tags("support", "heal"), none(), none(),
                fx("mob_effect", "effect", "minecraft:regeneration", "seconds", 6, "amplifier", 0, "target", "allies"),
                fx("restore", "resource", "stamina", "share", 0.4, "target", "allies"));
        // rf87: an intangible form (core.form.VeilForm) for a parry's moment; its element picks shade, gas,
        // lightning or thought. Last, so every earlier entry keeps its order.
        delivery(pool, "veil", 3, Rarity.RARE, tags("self_only", "mobility", "veil"), "Shade", "Wraith", "Vapour");
        // rf88: Shrink and Grow (core.form.BodyScale). A toggle that resizes you (grow or shrink by element), a payload
        // that shrinks what it hits, and a support payload that grows you and your allies.
        delivery(pool, "resize", 4, Rarity.UNCOMMON, tags("self_only", "toggle", "mobility", "resize"), "Stature", "Colossus", "Mote");
        composed(pool, "shrink", 4, tags("control", "debuff"), none(), tags("self_only"),
                fx("mob_effect", "effect", "relicforge:shrunk", "seconds", 8, "amplifier", 1));
        composed(pool, "grow", 3, tags("support"), none(), none(),
                fx("mob_effect", "effect", "relicforge:grown", "seconds", 10, "amplifier", 0, "target", "allies"));

        // --- rf89: what an orbit carries (last, so every earlier entry keeps its order) ----------------
        // Orbiting constructs roll one of these (core.conjure.OrbitSpec); a formless orbit is blades.
        form(pool, "blades", 8, tags("orbiting"), tags("orbit:blades"), "Bladering", "Sawring", "Whirlblades");
        form(pool, "spears", 6, tags("orbiting"), tags("orbit:spears"), "Spearwheel", "Lancering", "Pikewheel");
        form(pool, "boulders", 6, tags("orbiting"), tags("orbit:boulders"), "Moons", "Millstones", "Boulders");
        form(pool, "shards", 6, tags("orbiting"), tags("orbit:shards"), "Shardstorm", "Splinterring", "Glasswhirl");

        // Domain establishment (rf91), added last so every earlier entry keeps its order: casting closes a sphere
        // of the relic's material over everyone around you (core.rite.DomainRite). The older "domain" aura stays as it is.
        delivery(pool, "domain_expansion", 2, Rarity.MYTHIC, tags("rite_cast", "zone", "centered", "area", "rite:domain"),
                "Expansion", "Enclosure", "Precinct");

        // --- rf96: the verdant element (last, so every earlier entry keeps its order) ------------------
        element(pool, "verdant", "Verdant", "Thornbound", "Overgrown");

        // --- rf97 binding and control (last, so every earlier entry keeps its order) -----------------
        // Chains burst from the blocks around what it hits and hold it until it struggles free (core.control.ChainRules).
        composed(pool, "chained", 4, tags("control"), none(), tags("self_only"), fx("chain", "count", 2, "seconds", 6));
        // A hook on a chain: reels you to the terrain it bites, or a creature it catches to your feet (cast.Targeting GRAPPLE).
        delivery(pool, "grapple", 5, Rarity.UNCOMMON, tags("grapple", "mobility"), "Grapnel", "Hook", "Tether");
        // The ground where it lands turns to quicksand (block.QuicksandBlock); Deep makes the pit deeper and it entombs.
        composed(pool, "quicksand", 4, tags("control", "quicksand"), tags("area", "ground", "projectile", "zone"), tags("self_only"),
                fx("quicksand", "radius", 3, "seconds", 6, "target", "point"));
        motif(pool, "deep", 6, none(), tags("quicksand"), "of the Deep", "of Sinking");
        // Hold to grip a creature or tear a block loose and carry it; let go to throw it (effect.Telekinesis).
        delivery(pool, "telekinesis", 4, Rarity.UNCOMMON, tags("channel", "telekinesis"), "Grip", "Reach", "Hand");
        // Where it lands, a ring of dead stones rises and no relic works inside it, yours included (effect.NullZones).
        composed(pool, "nullify", 3, tags("control", "nullify"), tags("area", "ground", "projectile", "zone"),
                tags("self_only", "centered", "toggle", "channel"), fx("nullify", "radius", 4, "seconds", 5, "target", "point"));
        // What it hits and you are taken into an arena of the relic's own to fight to the death (effect.DuelService).
        composed(pool, "duel", 2, tags("control", "duel"), tags("projectile", "touch", "dash"),
                tags("self_only", "centered", "toggle", "channel", "multi", "area", "conjured"), fx("duel", "seconds", 60));

        // rf98: True Flight, a passive boon (Jams): wings, hover or soar by element (core.flight.FlightStyle).
        boon(pool, "flight", 3, Rarity.RARE, "movement", true, "Wings", "Flight", "Skyward");

        // --- rf99: element kinesis (last, so every earlier entry keeps its order) ---------------------
        // Hold to pull real material out of the world into a mass you steer; let go to hurl it, sneak to shape it
        // (cast.Kinesis, core.kinesis.KinesisRules). The lead element picks the material.
        delivery(pool, "kinesis", 5, Rarity.UNCOMMON, tags("channel", "kinesis", "construct", "projectile", "area"),
                "Kinesis", "Heave", "Grip");

        // rf100: light and stealth (after kinesis, so every earlier entry keeps its order).
        // A flare that hangs where the power lands and lights the area for real (effect.Flares).
        composed(pool, "flare", 4, tags("utility", "light"), tags("area", "ground", "projectile", "zone"), tags("self_only"),
                fx("flare", "seconds", 20, "target", "point"));
        delivery(pool, "vanish", 3, Rarity.UNCOMMON, tags("self_only", "toggle", "stealth"), "Shroud", "Vanishing", "Unseen");
        boon(pool, "truesight", 4, Rarity.UNCOMMON, "senses", false, "Truesight", "Clarity", "Unveiling");
        // rf101: navigation, a cast relic (Jams): a sand map, a thread to your waymark, dust on what's near (nav.Survey).
        delivery(pool, "survey", 3, Rarity.UNCOMMON, tags("self_only", "utility", "navigation"), "Survey", "Wayfinder", "Compass");
        // rf107: the waymark, split from the survey (Jams): a stake you drive and a thread that leads back to it.
        delivery(pool, "waymark", 3, Rarity.UNCOMMON, tags("self_only", "utility", "navigation", com.jams.relicforge.core.cast.PressRules.SNEAK_BOUND_TAG), "Waymark", "Thread", "Homing");
        // rf112: World Shaper, a very, very rare Mythic survey that terraforms through its model (nav.Shaper).
        delivery(pool, "world_shaper", 1, Rarity.MYTHIC, tags("self_only", "utility", "navigation", com.jams.relicforge.core.cast.PressRules.SNEAK_BOUND_TAG), "Shaper", "Worldwright", "Demiurge");
        // rf109: navigation senses, payloads only a survey or waymark takes (core.nav.Sense; nav.Survey reads them).
        for (com.jams.relicforge.core.nav.Sense s : com.jams.relicforge.core.nav.Sense.values()) {
            composed(pool, s.id, 4, tags("utility", "navigation", "sense"), tags("navigation"), none(), fx("sense", "kind", s.id));
        }
        // rf118: waygate motifs (core.rite.WaygateRite, core.gate.GateSpec), last so every earlier entry keeps its order.
        // Gates throw whoever steps out; gates home and portals cross dimensions; a breather for you and your allies.
        pool.add(new AxisEntry("slingshot", AxisType.MOTIF, 12, Rarity.RARE, none(), tags("rite:waygate"), none(),
                List.of("of Slingshots", "of the Catapult")));
        pool.add(new AxisEntry("far_shore", AxisType.MOTIF, 12, Rarity.FABLED, none(), tags("rite:waygate"), none(),
                List.of("of Far Shores", "of Other Skies")));
        pool.add(new AxisEntry("waystation", AxisType.MOTIF, 10, Rarity.FABLED, none(), tags("rite:waygate"), none(),
                List.of("of Waystations", "of Respite")));
        // rf122 (last, so every earlier entry keeps its order): Metamorph, a rare toggle that grows Facsimile parts on you
        // (core.shape; shape.ShapeService). Its payloads land on what its arms hit (so it takes touch payloads); it runs
        // on Stamina, as the body does the work.
        delivery(pool, ShapeRoll.DELIVERY, 2, Rarity.UNCOMMON, tags("touch", "toggle", "physical", "metamorph"), "Biomass", "Chimera", "Mantle");
        // The martial arts (Jams, 2026-10-07; last, so every earlier entry keeps its order): special attacks that swing
        // what you hold, cost Stamina and still deliver the relic (core.martial.MartialArt, cast.martial.Martial).
        for (com.jams.relicforge.core.martial.MartialArt a : com.jams.relicforge.core.martial.MartialArt.values()) {
            if (a.added()) delivery(pool, a.id, a.weight, a.minRarity, a.tags(), a.nouns.toArray(String[]::new));
        }

        // --- rf124: Fabled-only entries (last, so every earlier entry keeps its order) ----------------
        // Set pieces (core.rite.StasisRite, InversionRite): big, controllable, with a 20 s floor on their cooldown.
        delivery(pool, "stasis_field", 3, Rarity.FABLED, tags("rite_cast", "zone", "area", "set_piece", "rite:stasis"),
                "Stasis", "Stillness", "Standstill");
        delivery(pool, "inversion", 3, Rarity.FABLED, tags("rite_cast", "zone", "area", "set_piece", "rite:inversion"),
                "Inversion", "Overturning", "Upheaval");
        // Conduit: an instant cast also fires the instant relics in the two neighbouring core slots (rank.Conduit).
        pool.add(new AxisEntry("conduit", AxisType.MOTIF, 4, Rarity.FABLED, tags("conduit"), none(),
                tags("channel", "toggle", "rite_cast", "set_piece", "self_only"), List.of("of Conduits", "of the Circuit", "of Relays")));
        // Usurp: a hit borrows the relic its target bears (rank.Usurp).
        pool.add(new AxisEntry("usurp", AxisType.PAYLOAD, 3, Rarity.FABLED, tags("usurp", "control"), none(), tags("self_only"),
                List.of()));
        // --- rf125: more Fabled entries (last, so every earlier entry keeps its order) -----------------
        delivery(pool, "fault_line", 3, Rarity.FABLED, tags("rite_cast", "ground", "area", "set_piece", "rite:fault_line"),
                "Fault", "Rift", "Chasm");
        delivery(pool, "tidal_wall", 3, Rarity.FABLED, tags("rite_cast", "zone", "area", "set_piece", "rite:tidal_wall"),
                "Tide", "Surge", "Breaker");
        boon(pool, "foresight", 3, Rarity.FABLED, "stance", true, "Foresight", "Premonition", "Presage");
        // --- rf126: batch 2 (last, so every earlier entry keeps its order) ----------------------------
        // The Forge Heart: a Mythic relic that eats relics at the altar and keeps an entry of each (core.rank.ForgeHeart).
        pool.add(new AxisEntry("forge_heart", AxisType.MOTIF, 2, Rarity.MYTHIC, tags("forge_heart"), none(), none(),
                List.of("of the Forge Heart", "of the Hungry Anvil", "of Many Relics")));
        delivery(pool, "doppelganger", 3, Rarity.FABLED, tags("rite_cast", "summon", "ground", "area", "set_piece", "rite:doppelganger"),
                "Double", "Twin", "Reflection");
        delivery(pool, "familiar", 3, Rarity.FABLED, tags("rite_cast", "summon", "ground", "area", "set_piece", "rite:familiar"),
                "Familiar", "Whelp", "Companion");
        // --- rf127: batch 3 -------------------------------------------------------------------------
        delivery(pool, "possession", 3, Rarity.FABLED, tags("rite_cast", "control", "ground", "area", "set_piece", "rite:possession"),
                "Possession", "Tenancy", "Haunting");
        delivery(pool, "siege_engine", 3, Rarity.FABLED, tags("rite_cast", "construct", "projectile", "area", "set_piece", "rite:siege_engine"),
                "Siege", "Engine", "Battery");
        delivery(pool, "slip_stream", 3, Rarity.FABLED, tags("rite_cast", "ground", "area", "set_piece", "rite:slip_stream"),
                "Slip", "Noclip", "Passage");

        // --- rf201: shots as data (core.cast.ProjectileSpec) ----------------------------------------
        // The four shots from before rf201 become presets on their deliveries and forms...
        shot(pool, AxisType.DELIVERY, "bolt", Tweak.sets("look", "bolt", "speed", 1.6));
        shot(pool, AxisType.DELIVERY, "lobbed_flask", FLASK);
        shot(pool, AxisType.DELIVERY, "thrown_spear", SPEAR);
        shot(pool, AxisType.FORM, "bow", Tweak.sets("look", "bolt", "speed", 1.6));
        shot(pool, AxisType.FORM, "chakram", Tweak.sets("look", "bolt", "speed", 1.6));
        shot(pool, AxisType.FORM, "javelin", SPEAR);
        shot(pool, AxisType.FORM, "harpoon", SPEAR);
        shot(pool, AxisType.FORM, "flask", FLASK);
        shot(pool, AxisType.FORM, "grenade", Tweak.sets("look", "grenade", "speed", 1.0, "gravity", 0.06,
                "splash", com.jams.relicforge.core.conjure.ConjuredSpec.GRENADE_RADIUS));
        shot(pool, AxisType.MODIFIER, "homing", Tweak.adds("homing", 0.2));
        // ...shots that fly like real missiles are tagged "missile" (the shot modifiers below need one)...
        for (String id : List.of("bolt", "lobbed_flask", "thrown_spear")) tag(pool, AxisType.DELIVERY, id, "missile");
        for (String id : List.of("bow", "javelin", "harpoon", "flask", "grenade")) tag(pool, AxisType.FORM, id, "missile");
        // rf259: real shots that aren't missiles (a turret's bolts, a thrown chakram) take homing too.
        tag(pool, AxisType.DELIVERY, "siege_engine", "steerable");
        tag(pool, AxisType.FORM, "chakram", "steerable");
        // ...and six new deliveries are nothing but a shot.
        missile(pool, "piercing_lance", 6, Rarity.UNCOMMON, tags(), Tweak.sets("look", "lance", "speed", 2.8, "size", 0.05,
                "pierce", 2, "falloff", 0.8).perTierToo("pierce", 1), "Lance", "Needle", "Skewer");
        missile(pool, "rebound_orb", 6, Rarity.COMMON, tags(), Tweak.sets("look", "orb", "speed", 1.1, "gravity", 0.035, "life", 7.0,
                "size", 0.2, "bounces", 3, "bounciness", 0.75).perTierToo("bounces", 1), "Orb", "Globe", "Marble");
        missile(pool, "cluster_shot", 5, Rarity.UNCOMMON, tags("area"), Tweak.sets("look", "grenade", "speed", 1.3, "gravity", 0.03,
                "splash", 1.5, "fragments", 5, "fragment_share", 0.3).perTierToo("fragments", 1), "Cluster", "Shrapnel", "Burst");
        missile(pool, "boomerang", 5, Rarity.UNCOMMON, tags("returns", "pierces_all"), Tweak.sets("look", "disc", "speed", 1.3, "life", 6.0, "size", 0.35,
                "returns", true, "pierce", 16, "falloff", 0.9), "Boomerang", "Glaive", "Crescent");
        missile(pool, "sticky_charge", 5, Rarity.UNCOMMON, tags("area", "clings"), Tweak.sets("look", "charge", "speed", 1.2, "gravity", 0.03,
                "fuse", 1.5, "splash", 3.0).perTierToo("splash", 0.25), "Charge", "Limpet", "Barnacle");
        missile(pool, "scattershot", 6, Rarity.COMMON, tags(), Tweak.sets("look", "pellet", "speed", 1.8, "drag", 0.94, "life", 0.8,
                "size", 0.1, "count", 6, "spread", 5, "scatter", 3, "share", 0.3).perTierToo("count", 1), "Scattershot", "Buckshot", "Hail");
        // Shot modifiers: any missile can roll them.
        // (A boomerang already passes through everything and never bursts; a charge clings to the first thing it hits.)
        shotModifier(pool, "piercing", 5, tags("pierces_all", "clings"), Tweak.adds("pierce", 1));
        shotModifier(pool, "rebounding", 5, tags("clings"), Tweak.adds("bounces", 2));
        shotModifier(pool, "splintering", 4, tags("returns"), Tweak.adds("fragments", 3));

        // --- rf240: deliveries as data (core.cast.DeliverySpec) ------------------------------------------
        // A shape and its numbers in a "settings" block: four that are nothing but settings.
        shaped(pool, "fan", 6, Rarity.COMMON, tags("area"), DeliverySpec.of("cone", "", "angle", 120, "range", 5.5,
                "cooldown", 2.5), "Fan", "Wave", "Breath");
        shaped(pool, "forking_chain", 4, Rarity.RARE, tags("projectile", "multi"), DeliverySpec.of("chain", "", "hop", 10,
                "targets", grow("base", 2, "per_tier", 1), "cost", 1.4), "Cascade", "Fork", "Tempest");
        shaped(pool, "cataclysm", 4, Rarity.RARE, tags("ground", "area"), DeliverySpec.of("area", "cataclysm", "range", 24,
                "radius", grow("base", 4, "per_tier", 0.75), "cooldown", 8, "cost", 1.5), "Cataclysm", "Quake", "Rupture");
        shaped(pool, "cleave", 5, Rarity.UNCOMMON, tags("area"), DeliverySpec.of("arc", "swing", "angle", 220, "radius", 4.5),
                "Cleave", "Reap", "Swath");

        // --- rf203: rules that ask about the target and the world (core.compose.Conditions) ---------
        // Hits that land harder on the right prey...
        // (rf259: undead and unaware prey are most of what you fight, so these two start lower and grow with rarity.)
        rule(pool, "smiting", 3, tags("damage"), none(), new String[]{"of Smiting", "of the Dawn"},
                MotifRule.of("hit", Map.of("target", "undead"), fx("hit_power", "multiplier", grow("base", 1.3, "per_tier", 0.05, "max", 1.5))));
        rule(pool, "ambush", 3, tags("damage"), tags("area", "zone", "centered", "aura"), new String[]{"of Ambush", "of the Quiet Knife"},
                MotifRule.of("hit", Map.of("target", List.of("behind", "unaware")), fx("hit_power", "multiplier",
                        grow("base", 1.35, "per_tier", 0.05, "max", 1.55))));
        rule(pool, "giantsbane", 3, tags("damage"), none(), new String[]{"of Giantsbane", "of the Small Stone"},
                MotifRule.of("hit", Map.of("target", List.of("boss", "large")), fx("hit_power", "multiplier", 1.5)));
        rule(pool, "kindling", 3, tags("damage"), none(), new String[]{"of Kindling", "of Embers"},
                MotifRule.of("hit", Map.of("target", "burning"), fx("hit_power", "multiplier", 1.4)));
        rule(pool, "first_blood", 3, tags("damage"), none(), new String[]{"of First Blood", "of Openings"},
                MotifRule.of("hit", Map.of("target", "full_health"), fx("hit_power", "multiplier", 1.6)));
        rule(pool, "predation", 3, tags("damage"), none(), new String[]{"of the Predator", "of Easy Prey"},
                MotifRule.of("hit", Map.of("target_effect", List.of("minecraft:slowness", "relicforge:rooted", "relicforge:stunned",
                        "relicforge:feared")), fx("hit_power", "multiplier", 1.5)));
        rule(pool, "long_shot", 3, tags("projectile", "missile", "channel"), none(), new String[]{"of the Long Shot", "of Distance"},
                MotifRule.of("hit", Map.of("distance_above", 16), fx("hit_power", "multiplier", 1.5)));
        rule(pool, "point_blank", 3, tags("projectile", "missile"), none(), new String[]{"of Point Blank", "of the Close Call"},
                MotifRule.of("hit", Map.of("distance_below", 3.5), fx("hit_power", "multiplier", 1.5)));
        rule(pool, "skyfall", 3, tags("damage"), none(), new String[]{"of Skyfall", "of the Falling Star"},
                MotifRule.of("hit", Map.of("self", List.of("airborne", "gliding")), fx("hit_power", "multiplier", 1.5)));
        // ...and casts that swell in the right hour, weather or place.
        rule(pool, "nocturne", 3, none(), none(), new String[]{"of Nocturnes", "of the Night"},
                MotifRule.of("cast", Map.of("world", List.of("night", "dusk")), fx("power", "multiplier", 1.35)));
        rule(pool, "high_noon", 3, none(), none(), new String[]{"of High Noon", "of the Sun"},
                MotifRule.of("cast", ordered("world", "day", "light_above", 11), fx("power", "multiplier", 1.3)));
        rule(pool, "squall", 3, none(), none(), new String[]{"of the Squall", "of Storms"},
                MotifRule.of("cast", Map.of("world", List.of("rain", "snow", "thunder")), fx("power", "multiplier", 1.35)));
        rule(pool, "riptide", 3, none(), none(), new String[]{"of Riptides", "of the Shallows"},
                MotifRule.of("cast", Map.of("self", "in_water"), fx("power", "multiplier", 1.3)));
        rule(pool, "gloom", 3, none(), none(), new String[]{"of Gloom", "of the Unlit"},
                MotifRule.of("cast", Map.of("light_below", 6), fx("power", "multiplier", 1.35)));

        // --- rf204: the world primitives (summon, set_block, attribute, teleport, recall) -------------
        Set<String> landing = tags("area", "zone", "projectile", "missile", "ground");
        // Calling things up where it lands...
        composed(pool, "call_the_pack", 3, tags("summon", "exotic"), landing, tags("self_only", "centered", "toggle", "channel"),
                fx("summon", "entity", "minecraft:wolf", "count", 2, "seconds", 20, "target", "point"));
        // A bolt from the sky wherever it lands: Rare, as heaven's mark's aimed one is (rf259), and never from a pulse.
        pool.add(new AxisEntry("thunderhead", AxisType.PAYLOAD, 2, Rarity.RARE, tags("damage", "exotic"), landing,
                tags("self_only", "centered", "toggle", "channel"), List.of(),
                List.of(fx("summon", "entity", "minecraft:lightning_bolt", "count", 1, "target", "point")), List.of(), ""));
        // ...raising and changing the ground...
        composed(pool, "stone_cage", 3, tags("control", "earthwork"), landing, tags("self_only", "centered"),
                fx("set_block", "block", "element", "shape", "ring", "radius", 2, "height", 3, "seconds", 6, "target", "point"));
        composed(pool, "rimewalk", 3, tags("control", "earthwork"), landing, tags("self_only", "centered"),
                fx("set_block", "block", "minecraft:packed_ice", "shape", "floor", "radius", 3, "replace", List.of("water"),
                        "seconds", 15, "target", "point"));
        // ...changing what bodies can do...
        composed(pool, "ironhide", 3, tags("buff"), none(), none(),
                fx("attribute", "attribute", "minecraft:generic.armor", "amount", 6, "seconds", 10, "target", "self"),
                fx("attribute", "attribute", "minecraft:generic.armor_toughness", "amount", 2, "seconds", 10, "target", "self"));
        composed(pool, "enfeeble", 3, tags("control", "debuff"), none(), tags("self_only"),
                fx("attribute", "attribute", "minecraft:generic.attack_damage", "amount", -0.3, "operation", "multiply_total", "seconds", 8));
        composed(pool, "far_grasp", 3, tags("buff"), none(), none(),
                fx("attribute", "attribute", "forge:entity_reach", "amount", 2, "seconds", 15, "target", "self"),
                fx("attribute", "attribute", "forge:block_reach", "amount", 2, "seconds", 15, "target", "self"));
        composed(pool, "lightfoot", 3, tags("buff", "mobility"), none(), none(),
                fx("attribute", "attribute", "forge:entity_gravity", "amount", -0.5, "operation", "multiply_total", "seconds", 8, "target", "self"),
                fx("attribute", "attribute", "minecraft:generic.movement_speed", "amount", 0.2, "operation", "multiply_total", "seconds", 8,
                        "target", "self"));
        // ...and moving the caster.
        composed(pool, "shadow_step", 3, tags("mobility", "exotic"), tags("projectile", "missile", "chain", "touch"),
                tags("area", "zone", "centered", "self_only", "multi", "toggle", "channel"), fx("teleport", "to", "behind"));
        composed(pool, "homeward", 3, tags("mobility"), none(), tags("toggle", "channel", "realm"),
                fx("recall", "seconds", 30, "target", "self"));

        // --- rf206: elements written as data (core.element.ElementBook) ------------------------------
        // A data element moves like its like (its leanings, rites, wings and calamities are its like's) but has its own
        // colour, particles, sounds and marks. A datapack adds an element the same way.
        // rf255: wind for real (Jams turned it off in rf207 while it was force in a new coat), and four more. Each has its
        // own damage type, a hit (what its strikes do besides hurt, then the creature is spared a few seconds) with its own
        // cue, and most a rider (what a passive relic of it keeps up on you). They roll a little rarer than the thirteen.
        // Sound, metal, radiance and shadow are at the end of the pool (rf255).
        dataElement(pool, "wind", 6, new ElementSpec("force", "Wind", 0xCFEFE6, "gale", "minecraft:cloud",
                        ElementSpec.roles("body", "wisp", "debris", "puff", "accent", "twinkle", "decal", "ripple"),
                        "relicforge:element.wind.cast", "relicforge:element.wind.impact", "Gusting", "Windburn", List.of())
                        .with(new ElementSpec.Hit(List.of(fx("launch", "strength", 0.6)), 4, "gust"),
                                List.of(fx("mob_effect", "effect", "minecraft:jump_boost", "amplifier", 0, "target", "self"))),
                "Gusting", "Windswept", "Squalling");

        // --- rf209: damage rules and links (core.compose.DamageRules) ------------------------------
        // Resistances, immunities and weaknesses by kind of damage...
        composed(pool, "emberskin", 3, tags("buff", "defense"), none(), none(),
                fx("resist", "damage", List.of("fire"), "share", 1.0, "seconds", 12, "target", "self"));
        composed(pool, "stormproof", 3, tags("support", "defense"), none(), none(),
                fx("resist", "damage", List.of("lightning", "explosion"), "share", 0.6, "seconds", 10, "target", "allies"));
        composed(pool, "brittle", 3, tags("debuff"), none(), tags("self_only"),
                fx("resist", "damage", List.of("melee", "projectile"), "share", -0.35, "seconds", 8));
        // ...a bodyguard...
        composed(pool, "bodyguard", 3, tags("support", "defense"), none(), none(),
                fx("guard", "share", 0.5, "seconds", 12, "target", "allies"));
        // ...and links: your pain on what you hit, or a chain where one creature's wounds are everyone's.
        composed(pool, "pain_split", 3, tags("debuff", "exotic"), none(), tags("self_only"),
                fx("link", "mode", "split", "share", 0.4, "seconds", 10));
        composed(pool, "soul_chain", 3, tags("debuff", "exotic"), none(), tags("self_only", "centered"),
                fx("area", "radius", 4, "effects", List.of(fx("link", "mode", "echo", "share", 0.5, "seconds", 8))));

        // --- rf213: modifiers and boons written as rules (core.compose.RelicTweaks, core.role.DataBoons) ----
        // A modifier that is nothing but number changes: a datapack adds one the same way, no Java.
        tweaked(pool, "overcharged", 4, tags("twin:amplified"), tags("damage"), tags("twin:amplified"),
                ProfileModifier.multiply("damage", 1.3, null), ProfileModifier.multiply("cooldown", 1.5, null));
        tweaked(pool, "featherweight", 4, tags("cost_down", "twin:cheaper"), none(), tags("cost_up", "twin:cheaper"),
                ProfileModifier.multiply("cost", 0.6, null), ProfileModifier.multiply("damage", 0.8, null));
        tweaked(pool, "broadened", 4, tags("twin:wider"), tags("area", "zone"), tags("twin:wider"),
                ProfileModifier.multiply("radius", 1.4, null), ProfileModifier.multiply("damage", 0.8, null));
        // A boon that keeps effects up on you or your allies, or runs interval rules; "scales" names the numbers
        // that grow with the boon's magnitude (1 at Common to 2 at Mythic unless its block says otherwise).
        dataBoon(pool, "stoneskin", 4, Rarity.UNCOMMON, Boons.Group.STANCE, true, null,
                List.of(fx("attribute", "attribute", "minecraft:generic.armor", "amount", 2, "target", "self", "scales", List.of("amount")),
                        fx("attribute", "attribute", "minecraft:generic.armor_toughness", "amount", 1, "target", "self",
                                "scales", List.of("amount"))),
                List.of(), "Stoneskin", "Hide");
        dataBoon(pool, "sanctuary", 3, Rarity.RARE, Boons.Group.STANCE, false,
                new Boons.Spec("", Boons.Group.STANCE, Boons.Usage.ALWAYS, false, 0.2, 1, 0.25, 2, "magnitude", false),
                List.of(fx("resist", "damage", List.of("any"), "share", 0.1, "target", "allies", "scales", List.of("share"))),
                List.of(), "Sanctuary", "Haven");
        dataBoon(pool, "regrowth", 4, Rarity.COMMON, Boons.Group.STANCE, false, null, List.of(),
                List.of(MotifRule.of("interval", Map.of("seconds", 4),
                        fx("heal", "share", 0.06, "target", "self", "scales", List.of("share")))),
                "Regrowth", "Mending");

        // --- rf218: the sky (core.compose.SkyRules, effect.SkyWorks) -----------------------------------
        // The whole world's weather and time, so never from a pulse (toggle, channel), and all Rare (rf259). On "self":
        // once as it's cast, whether or not it hits anything. Each is a sneak move (sky() adds the gate), so a plain cast
        // never spends the world's sky cooldown.
        sky(pool, "rain_call", 2, Rarity.RARE, fx("weather", "to", "rain", "seconds", 180, "target", "self"));
        sky(pool, "clear_skies", 2, Rarity.RARE, fx("weather", "to", "clear", "seconds", 240, "target", "self"));
        sky(pool, "stormcall", 2, Rarity.RARE, fx("weather", "to", "thunder", "seconds", 120, "target", "self"));
        sky(pool, "eclipse", 2, Rarity.RARE, fx("time", "to", "midnight", "seconds", 30, "target", "self"));
        sky(pool, "dawnbreak", 2, Rarity.RARE, fx("time", "to", "dawn", "target", "self"));

        // --- rf220: items (core.compose.ItemRules, effect.ItemWorks) ------------------------------------
        // Thieves...
        // (They take from what the power hits, so never from one that only touches its caster: rf259.)
        items(pool, "pickpocket", 3, Rarity.UNCOMMON, tags("exotic"), tags("self_only"), fx("steal", "mode", "pickpocket"));
        items(pool, "snatch", 2, Rarity.RARE, tags("control"), tags("self_only"), fx("steal", "mode", "held", "chance", 0.35));
        // ...enchanters and smiths...
        items(pool, "flame_imbue", 3, Rarity.UNCOMMON, tags("buff"),
                fx("enchant", "enchantment", "minecraft:fire_aspect", "level", 2, "seconds", 20, "target", "self"));
        items(pool, "warding_weave", 3, Rarity.UNCOMMON, tags("buff", "defense"),
                fx("enchant", "enchantment", "minecraft:protection", "level", 2, "seconds", 30, "slot", "armor", "target", "self"));
        items(pool, "mending_light", 3, Rarity.UNCOMMON, tags("support"),
                fx("repair", "share", 0.1, "slot", "all", "target", "allies"));
        items(pool, "quiver", 3, Rarity.UNCOMMON, tags("exotic"), fx("give", "item", "minecraft:arrow", "count", 8, "target", "self"));
        // ...and alchemists: what you kill comes out smelted, or turned to gold.
        rule(pool, "crucible", 3, tags("damage"), tags("toggle", "channel"), new String[]{"of the Crucible", "of the Kiln"},
                MotifRule.of("kill", Map.of(), fx("transmute", "smelt", true, "radius", 2)));
        rule(pool, "midas", 2, tags("damage"), tags("toggle", "channel"), new String[]{"of Midas", "of the Gilded Hand"},
                MotifRule.of("kill", Map.of("chance", 0.3), fx("transmute", "radius", 2, "into", ordered(
                        "minecraft:rotten_flesh", "minecraft:gold_nugget", "minecraft:bone", "minecraft:gold_nugget",
                        "minecraft:iron_nugget", "minecraft:gold_nugget", "minecraft:iron_ingot", "minecraft:gold_ingot"))));

        // --- rf223: mob control and shapes (core.compose.MobRules, effect.Allegiance, effect.Guises) -------
        // Drawing a fight onto yourself, one creature or all around it...
        // (Each acts on what the power hits, so never from a power that only touches its caster: rf259.)
        mobs(pool, "challenge", 3, Rarity.COMMON, tags("control"), tags("self_only"), fx("taunt", "seconds", 6));
        mobs(pool, "war_cry", 2, Rarity.UNCOMMON, tags("control"), tags("self_only"),
                fx("area", "radius", 6, "effects", List.of(fx("taunt", "seconds", 5))));
        // ...calming, taming...
        mobs(pool, "lull", 3, Rarity.UNCOMMON, tags("control"), tags("self_only"), fx("pacify", "seconds", 30));
        mobs(pool, "beast_bond", 2, Rarity.RARE, tags("exotic"), tags("self_only"), fx("tame", "chance", 0.5));
        // ...and wearing a creature's shape, with what the shape gives alongside it.
        p(pool, "wolfskin", 2, Rarity.UNCOMMON, tags("buff", "mobility"),
                fx("shape", "entity", "minecraft:wolf", "seconds", 60, "target", "self"),
                fx("attribute", "attribute", "minecraft:generic.movement_speed", "amount", 0.2, "operation", "multiply_total",
                        "seconds", 60, "target", "self"));
        p(pool, "horde_mask", 2, Rarity.RARE, tags("exotic"),
                fx("shape", "entity", "minecraft:zombie", "seconds", 90, "target", "self", "ignored_by",
                        List.of("minecraft:zombie", "minecraft:husk", "minecraft:drowned", "minecraft:zombie_villager")));

        // --- rf225: senses and illusions (core.compose.IllusionRules, effect.Illusions) --------------------
        // Seeing through walls: what hunts you, what's in the stone, what's hoarded...
        p(pool, "hunters_sight", 3, Rarity.UNCOMMON, tags("utility", "sense"),
                fx("reveal", "what", "monsters", "radius", grow("base", 28, "per_tier", 4, "max", 48), "seconds", 15, "target", "self"));
        p(pool, "deep_sight", 3, Rarity.UNCOMMON, tags("utility", "sense"),
                fx("reveal", "what", "ores", "radius", 12, "seconds", 20, "target", "self"));
        p(pool, "hoard_sense", 2, Rarity.RARE, tags("utility", "sense"),
                fx("reveal", "what", "blocks", "radius", 16, "seconds", 20, "target", "self", "blocks",
                        List.of("minecraft:chest", "minecraft:trapped_chest", "minecraft:barrel", "#minecraft:shulker_boxes")));
        // ...seeing through another's eyes...
        p(pool, "clairvoyance", 2, Rarity.RARE, tags("utility", "exotic"), tags("self_only"), fx("scry", "seconds", 8));
        // ...and being where you aren't.
        p(pool, "sleight", 3, Rarity.UNCOMMON, tags("defense"),
                fx("decoy", "seconds", 8, "radius", 10, "target", "self"),
                fx("mob_effect", "effect", "minecraft:invisibility", "seconds", 6, "amplifier", 0, "target", "self"));
        p(pool, "phantom_double", 2, Rarity.RARE, tags("control"), tags("self_only"), fx("decoy", "seconds", 10, "radius", 12, "hits", 2, "target", "point"));
        p(pool, "mirror_image", 2, Rarity.RARE, tags("defense"), fx("images", "count", grow("base", 2, "per_tier", 0.5), "seconds", 20, "target", "self"));

        // rf239: some of these numbers grow (core.compose.Scaling): with rarity ("per_tier", hunters_sight, mirror_image,
        // renewal, deathless, soulfire) or with the caster's level ("per_level", respite, wrathful).
        // --- rf226: healing over time and coming back (core.compose.MendRules, effect.Mending, effect.Revival) ---
        // Healing that takes its time: shared about, or a long rest that a blow breaks...
        // rf260: a toggle renews it every second (rf249), so it rolls on toggles too, a slow steady mend while it's on;
        // a channel's quarter-power pulses would make it a trickle, so not on those.
        pool.add(new AxisEntry("renewal", AxisType.PAYLOAD, 3, Rarity.UNCOMMON, tags("heal"), none(), tags("channel"), List.of(),
                List.of(fx("mend", "share", grow("base", 0.5, "per_tier", 0.1), "seconds", 10, "target", "allies")), List.of(), ""));
        p(pool, "respite", 3, Rarity.UNCOMMON, tags("heal"), fx("mend", "share", grow("base", 1.2, "per_level", 0.01, "max", 1.8), "seconds", 12, "interrupt", true, "target", "self"));
        // ...refusing to fall...
        p(pool, "deathless", 2, Rarity.RARE, tags("defense"), fx("undying", "seconds", grow("base", 6, "per_tier", 2), "health", 0.3, "target", "self"));
        p(pool, "guardian_angel", 1, Rarity.RARE, tags("defense", "heal"), fx("undying", "seconds", 8, "health", 0.25, "target", "allies"));
        // ...and raising the fallen.
        p(pool, "resurrection", 1, Rarity.RARE, tags("heal", "exotic"), fx("revive", "radius", 4, "window", 60, "health", 0.5, "target", "point"));

        // --- rf236: more inputs (core.cast.PressRules: "input" and "step" gates, aim) ------------------------
        // A kit of three moves cast in turn...
        // (Each move lands on what the power hits, so none rolls on a power that only touches its caster: rf259.)
        p(pool, "cadence", 3, Rarity.UNCOMMON, tags("control"), tags("self_only"),
                fx("mob_effect", "effect", "minecraft:slowness", "seconds", 3, "amplifier", 1, "step", 1),
                fx("knockback", "strength", 1.5, "step", 2),
                fx("launch", "strength", 1.2, "step", 3), fx("burst", "radius", 2, "share", 0.8, "step", 3));
        // ...a tap and a heavier hold...
        p(pool, "heavy_hand", 3, Rarity.UNCOMMON, tags("control", "damage"), tags("self_only"),
                fx("mob_effect", "effect", "minecraft:weakness", "seconds", 4, "amplifier", 0, "input", "tap"),
                fx("burst", "radius", 3, "share", 1.0, "input", "hold"), fx("knockback", "strength", 2, "input", "hold"));
        // ...a sneak-cast that does something else...
        p(pool, "feint", 2, Rarity.RARE, tags("mobility", "exotic"), tags("self_only"),
                fx("mob_effect", "effect", "minecraft:blindness", "seconds", 2, "amplifier", 0, "input", "tap"),
                fx("teleport", "to", "behind", "input", "sneak"));
        // ...and aiming first, then bringing it down.
        p(pool, "heavens_mark", 2, Rarity.RARE, tags("exotic"),
                fx("aim", "range", 48, "window", 6),
                fx("summon", "entity", "minecraft:lightning_bolt", "count", 1, "target", "point"));

        // --- rf238: resources beside Mana and Stamina (core.resource: the resource folder, spend and gain) ----------
        // Rage builds as you trade blows and drains away when you stop...
        resource(pool, "rage", new ResourceSpec("Rage", 0xE0362C, 100, 0, -4, 4, Map.of("hit", 4.0, "struck", 6.0), 0, false, false, List.of()));
        // ...heat rises with every cast and bleeds off quickly, but at the top it overheats...
        resource(pool, "heat", new ResourceSpec("Heat", 0xFF8A2B, 100, 0, -12, 1.5, Map.of(), 4, false, false, List.of()));
        // ...souls are reaped one a kill and kept until spent...
        resource(pool, "souls", new ResourceSpec("Souls", 0x5FE3E8, 10, 0, 0, 0, Map.of("kill", 1.0), 0, false, false, List.of()));
        // ...and charges are each relic's own, coming back one at a time.
        resource(pool, "charges", new ResourceSpec("Charges", 0xF2E6B8, 3, 3, 0.2, 0, Map.of(), 0, true, true, List.of()));
        // Payloads that spend them: everything at once for power...
        p(pool, "fury_unleashed", 2, Rarity.RARE, tags("damage"),
                fx("spend", "resource", "rage", "amount", 40, "all", true, "power_per", 0.012),
                fx("burst", "radius", 3, "share", 0.5));
        // ...a few for a big moment...
        p(pool, "soulfire", 2, Rarity.RARE, tags("damage", "area"),
                fx("spend", "resource", "souls", "amount", 3),
                fx("burst", "radius", 4, "share", grow("base", 1.0, "per_tier", 0.1)), fx("area", "radius", 4, "effects", List.of(fx("ignite", "seconds", 4))));
        // ...or one charge a shot, with almost no wait between.
        pool.add(new AxisEntry("quickdraw", AxisType.PAYLOAD, 3, Rarity.UNCOMMON, tags("utility"), none(), tags("toggle", "channel"),
                List.of(), List.of(fx("spend", "resource", "charges", "amount", 1)), List.of(), "")
                .withTweaks(List.of(ProfileModifier.multiply("cooldown", 0.15, null))));
        // One that builds heat instead of waiting: cheap and fast, until it overheats.
        pool.add(new AxisEntry("overdrive", AxisType.PAYLOAD, 3, Rarity.UNCOMMON, tags("utility"), none(), tags("toggle", "channel"),
                List.of(), List.of(fx("gain", "resource", "heat", "amount", 25, "target", "self")), List.of(), "")
                .withTweaks(List.of(ProfileModifier.multiply("cooldown", 0.35, null), ProfileModifier.multiply("cost", 0.25, null))));
        // And a motif that reads one: past half rage, every blow lands harder.
        rule(pool, "wrathful", 3, tags("damage"), none(), new String[]{"of Wrath", "of the Red Mist"},
                MotifRule.of("hit", Map.of("resource_above", Map.of("rage", 50)), fx("hit_power", "multiplier", grow("base", 1.3, "per_level", 0.004, "max", 1.55))));

        // --- rf260: package 9, putting mob control, senses, healing, inputs and resources to use ------------------
        // More shapes to wear: a bat's (light as one, sees in the dark, phantoms let it be), a creeper's (its kind won't
        // stalk you and blasts barely touch you) and an enderman's (endermen don't take your stare as a challenge).
        p(pool, "batform", 2, Rarity.RARE, tags("mobility", "exotic"),
                fx("shape", "entity", "minecraft:bat", "seconds", 30, "target", "self", "ignored_by", List.of("minecraft:phantom")),
                fx("attribute", "attribute", "forge:entity_gravity", "amount", -0.6, "operation", "multiply_total", "seconds", 30, "target", "self"),
                fx("mob_effect", "effect", "minecraft:night_vision", "seconds", 30, "amplifier", 0, "target", "self"));
        p(pool, "creeper_cloak", 2, Rarity.RARE, tags("defense", "exotic"),
                fx("shape", "entity", "minecraft:creeper", "seconds", 60, "target", "self"),
                fx("resist", "damage", List.of("explosion"), "share", 0.75, "seconds", 60, "target", "self"));
        p(pool, "endermask", 2, Rarity.RARE, tags("exotic"),
                fx("shape", "entity", "minecraft:enderman", "seconds", 90, "target", "self",
                        "ignored_by", List.of("minecraft:enderman", "minecraft:endermite")));
        // Calming a whole crowd at once.
        mobs(pool, "peacebringer", 2, Rarity.RARE, tags("control"), tags("self_only"),
                fx("area", "radius", 7, "effects", List.of(fx("pacify", "seconds", 20))));
        // Senses for what the older ones miss: other people, ancient debris, spawners.
        p(pool, "soul_sight", 2, Rarity.UNCOMMON, tags("utility", "sense"),
                fx("reveal", "what", "players", "radius", grow("base", 32, "per_tier", 4, "max", 48), "seconds", 12, "target", "self"));
        p(pool, "debris_sense", 1, Rarity.RARE, tags("utility", "sense"),
                fx("reveal", "what", "blocks", "radius", 16, "seconds", 20, "target", "self", "blocks", List.of("minecraft:ancient_debris")));
        p(pool, "spawner_sense", 2, Rarity.UNCOMMON, tags("utility", "sense"),
                fx("reveal", "what", "blocks", "radius", 16, "seconds", 20, "target", "self", "blocks", List.of("minecraft:spawner")));
        // A ring of doubles where it lands, each drawing off what hunts you.
        p(pool, "hall_of_mirrors", 2, Rarity.RARE, tags("control", "defense"),
                fx("decoy", "count", grow("base", 2.5, "per_tier", 0.25, "max", 4), "seconds", 12, "radius", 12, "hits", 1, "target", "point"));
        // Healing: an aura kept on to mend whoever stands with you...
        pool.add(new AxisEntry("soothing_aura", AxisType.PAYLOAD, 3, Rarity.UNCOMMON, tags("heal", "support"), tags("toggle"), tags("channel"),
                List.of(), List.of(fx("mend", "share", grow("base", 0.6, "per_tier", 0.1), "seconds", 4, "target", "allies")), List.of(), ""));
        // ...a last stand: you won't fall for a few seconds, and you hit back hard meanwhile...
        p(pool, "final_stand", 2, Rarity.RARE, tags("defense", "buff"),
                fx("undying", "seconds", 6, "health", 0.2, "target", "self"),
                fx("attribute", "attribute", "minecraft:generic.attack_damage", "amount", 0.3, "operation", "multiply_total", "seconds", 6,
                        "target", "self"),
                fx("resist", "damage", List.of("any"), "share", 0.25, "seconds", 6, "target", "self"));
        // ...and a bargain: your blood buys your allies a long, sure reprieve.
        p(pool, "grim_bargain", 1, Rarity.RARE, tags("support", "exotic"),
                fx("self_damage", "share", 0.2, "target", "self"),
                fx("undying", "seconds", 15, "health", 0.5, "target", "allies"));
        // Kits and presses: a flurry of three blows...
        p(pool, "blade_flurry", 3, Rarity.UNCOMMON, tags("damage"), tags("self_only"),
                fx("burst", "radius", 1.5, "share", 0.35, "step", 1),
                fx("burst", "radius", 1.5, "share", 0.45, "step", 2),
                fx("burst", "radius", 2, "share", 0.8, "step", 3), fx("knockback", "strength", 1.4, "step", 3));
        // ...a killer's sneak behind, and a held blow from the shadows...
        p(pool, "assassinate", 2, Rarity.RARE, tags("damage", "mobility"),
                fx("teleport", "to", "behind", "input", "sneak"),
                fx("mob_effect", "effect", "minecraft:invisibility", "seconds", 3, "amplifier", 0, "target", "self", "input", "sneak"),
                fx("burst", "radius", 1.2, "share", 1.4, "input", "hold"), fx("shred", "seconds", 6, "amplifier", 1, "input", "hold"));
        // ...a meteor called onto a mark...
        p(pool, "meteor_strike", 2, Rarity.RARE, tags("damage", "area"),
                fx("aim", "range", 40, "window", 6),
                fx("area", "radius", 4, "target", "point", "effects", List.of(fx("damage", "share", 1.1), fx("ignite", "seconds", 4),
                        fx("launch", "strength", 0.6))));
        // ...a sanctum marked out, where creatures calm and you and yours mend...
        p(pool, "sanctum", 2, Rarity.RARE, tags("heal", "support"),
                fx("aim", "range", 32, "window", 8),
                fx("area", "radius", 5, "target", "point", "effects", List.of(fx("pacify", "seconds", 12))),
                fx("mend", "share", 0.8, "seconds", 8, "target", "allies"));
        // ...a healing hand: a tap for you, held for everyone near...
        p(pool, "mending_hand", 3, Rarity.UNCOMMON, tags("heal"),
                fx("heal", "share", 0.5, "target", "self", "input", "tap"),
                fx("mend", "share", 1.0, "seconds", 6, "target", "allies", "input", "hold"));
        // ...and a stomp: a shove, or held, the ground heaves up round where it lands.
        p(pool, "stomp", 3, Rarity.UNCOMMON, tags("control", "earthwork"),
                fx("knockback", "strength", 1.2, "input", "tap"),
                fx("burst", "radius", 3, "share", 0.9, "input", "hold"), fx("launch", "strength", 0.9, "input", "hold"),
                fx("set_block", "block", "element", "shape", "ring", "radius", 3, "height", 1, "seconds", 5, "target", "point", "input", "hold"));
        // Two more resources: combo points built blow by blow, and arcane charge built cast by cast...
        resource(pool, "combo", new ResourceSpec("Combo Points", 0xF5C542, 5, 0, -1, 6, Map.of("hit", 1.0), 0, false, false, List.of()));
        resource(pool, "arcane", new ResourceSpec("Arcane Charge", 0xB06CFF, 4, 0, -1, 8, Map.of("cast", 1.0), 0, false, false, List.of()));
        // ...and what spends them. Most are a tap that hits (building it) and a hold that spends, so a relic alone can fill
        // its own: a finisher on every combo point...
        // 2026-10-23: a hit of its own, so a one-payload relic deals damage (the spend makes it stronger).
        p(pool, "eviscerate", 3, Rarity.UNCOMMON, tags("damage"),
                fx("damage", "share", 0.6),
                fx("spend", "resource", "combo", "amount", 2, "all", true, "power_per", 0.3, "input", "hold"),
                fx("shred", "seconds", 6, "amplifier", 1, "input", "hold"));
        // ...a nova from all the charge built up...
        p(pool, "arcane_nova", 2, Rarity.RARE, tags("damage", "area"),
                fx("spend", "resource", "arcane", "amount", 2, "all", true, "power_per", 0.25, "input", "hold"),
                fx("area", "radius", 5, "target", "self", "input", "hold", "effects", List.of(fx("damage", "share", 0.9), fx("knockback", "strength", 1.2))));
        // ...the rest of rage at once...
        // 2026-10-23: a buff, not a hit, so damage motifs and modifiers don't roll dead on it.
        p(pool, "berserk", 2, Rarity.RARE, tags("buff"),
                fx("spend", "resource", "rage", "amount", 30, "all", true, "power_per", 0.01),
                fx("attribute", "attribute", "minecraft:generic.attack_damage", "amount", 0.35, "operation", "multiply_total", "seconds", 10,
                        "target", "self"),
                fx("attribute", "attribute", "minecraft:generic.movement_speed", "amount", 0.15, "operation", "multiply_total", "seconds", 10,
                        "target", "self"),
                fx("resist", "damage", List.of("any"), "share", -0.2, "seconds", 10, "target", "self"));
        // ...souls burnt to heal...
        p(pool, "reapers_toll", 3, Rarity.UNCOMMON, tags("heal"),
                fx("spend", "resource", "souls", "amount", 2, "all", true, "power_per", 0.15, "input", "hold"),
                fx("heal", "share", 0.8, "target", "self", "input", "hold"));
        // ...heat stoked with a tap and vented with a hold...
        p(pool, "flashpoint", 2, Rarity.RARE, tags("damage", "area"),
                fx("gain", "resource", "heat", "amount", 25, "target", "self", "input", "tap"),
                fx("spend", "resource", "heat", "amount", 40, "all", true, "power_per", 0.008, "input", "hold"),
                fx("burst", "radius", 3, "share", 1.0, "input", "hold"),
                fx("area", "radius", 3, "input", "hold", "effects", List.of(fx("ignite", "seconds", 4))));
        // ...and every charge in one shot.
        p(pool, "unload", 2, Rarity.UNCOMMON, tags("damage"),
                fx("damage", "share", 0.7),
                fx("spend", "resource", "charges", "amount", 1, "all", true, "power_per", 0.35),
                fx("knockback", "strength", 1.0));
        // Motifs that read them: running hot, keeping cool, feeding on souls, and charge and combo pressed home.
        rule(pool, "overclocked", 3, none(), tags("toggle", "channel"), new String[]{"of Overclock", "of the Redline"},
                MotifRule.of("cast", Map.of(), fx("gain", "resource", "heat", "amount", 15, "target", "self")),
                MotifRule.of("cast", Map.of("resource_above", Map.of("heat", 70)), fx("power", "multiplier", 1.4)));
        rule(pool, "patient", 3, none(), none(), new String[]{"of Patience", "of the Still Mind"},
                MotifRule.of("hit", Map.of("resource_below", Map.of("rage", 15)), fx("hit_power", "multiplier", 1.3)));
        rule(pool, "soul_eater", 3, none(), tags("toggle", "channel"), new String[]{"of the Soul Eater", "of Hunger"},
                MotifRule.of("kill", Map.of(), fx("gain", "resource", "souls", "amount", 1, "target", "self"), fx("heal", "share", 0.2, "target", "self")));
        rule(pool, "spellweaving", 3, none(), tags("toggle", "channel"), new String[]{"of Spellweaving", "of the Weave"},
                MotifRule.of("cast", Map.of("resource_above", Map.of("arcane", 2)), fx("power", "multiplier", 1.3)));
        rule(pool, "unrelenting", 3, none(), none(), new String[]{"of the Unrelenting", "of Pressing On"},
                MotifRule.of("hit", Map.of("resource_above", Map.of("combo", 2)), fx("hit_power", "multiplier", 1.25)));
        // Finishers: the last step of a kit, or a held press let go (a cast, not a reaction, so on actives too).
        rule(pool, "finale", 3, tags(com.jams.relicforge.core.cast.PressRules.FINISHER_TAG), none(), new String[]{"of the Finale", "of the Last Word"},
                MotifRule.of("finisher", Map.of(), fx("power", "multiplier", 1.4)));
        rule(pool, "thunderclap", 2, tags(com.jams.relicforge.core.cast.PressRules.FINISHER_TAG), none(), new String[]{"of the Thunderclap", "of Ringing Blows"},
                MotifRule.of("finisher", Map.of(), fx("area", "radius", 3, "target", "self", "effects", List.of(fx("damage", "share", 0.5),
                        fx("knockback", "strength", 1.5)))));
        // --- rf254: more powers from the world, damage, sky and item primitives, and the conditions nothing asked yet ---
        // Calling up help: a swarm round you, or a golem that draws the fight where it lands...
        p(pool, "vex_swarm", 2, Rarity.RARE, tags("summon", "exotic"),
                fx("summon", "entity", "minecraft:vex", "count", grow("base", 2, "per_tier", 0.5, "max", 4), "seconds", 15, "target", "self"));
        landed(pool, "iron_sentinel", 1, Rarity.RARE, tags("summon", "defense"),
                fx("summon", "entity", "minecraft:iron_golem", "count", 1, "seconds", 25, "target", "point", "taunt", true));
        // ...the ground itself: a pillar that throws, a wall across the way, a dome over your head...
        landed(pool, "earthen_pillar", 3, Rarity.UNCOMMON, tags("control", "earthwork"),
                fx("launch", "strength", 1.3),
                fx("set_block", "block", "element", "shape", "pillar", "height", 3, "seconds", 6, "target", "point"));
        landed(pool, "bulwark_wall", 3, Rarity.UNCOMMON, tags("defense", "earthwork"),
                fx("set_block", "block", "element", "shape", "wall", "width", grow("base", 5, "per_tier", 1, "max", 9), "height", 3,
                        "seconds", 8, "target", "point"));
        p(pool, "dome_of_stone", 2, Rarity.RARE, tags("defense", "earthwork"),
                fx("set_block", "block", "element", "shape", "dome", "radius", 3, "seconds", 6, "target", "self"));
        // ...going where the shot went...
        pool.add(new AxisEntry("blink_bolt", AxisType.PAYLOAD, 3, Rarity.UNCOMMON, tags("mobility"), tags("projectile", "missile"),
                tags("area", "zone", "centered", "self_only", "multi", "toggle", "channel", "chain"), List.of(),
                List.of(fx("teleport", "to", "point")), List.of(), ""));
        // ...bodies made stronger, quicker or heavier...
        p(pool, "titans_grip", 3, Rarity.UNCOMMON, tags("buff"),
                fx("attribute", "attribute", "minecraft:generic.attack_damage", "amount", grow("base", 0.2, "per_tier", 0.05), "operation",
                        "multiply_total", "seconds", 12, "target", "self"),
                fx("attribute", "attribute", "minecraft:generic.attack_knockback", "amount", 1, "seconds", 12, "target", "self"));
        p(pool, "swift_hands", 3, Rarity.COMMON, tags("buff"),
                fx("attribute", "attribute", "minecraft:generic.attack_speed", "amount", grow("base", 0.3, "per_tier", 0.05), "operation",
                        "multiply_total", "seconds", 12, "target", "self"));
        p(pool, "leaden", 3, Rarity.COMMON, tags("control", "debuff"), tags("self_only"),
                fx("attribute", "attribute", "minecraft:generic.movement_speed", "amount", -0.35, "operation", "multiply_total", "seconds", 6),
                fx("attribute", "attribute", "forge:entity_gravity", "amount", 1.0, "operation", "multiply_total", "seconds", 6));
        // ...and a stone you can always find your way back to: sneak-cast to set it, sneak-cast again to go home.
        p(pool, "waystone", 3, Rarity.UNCOMMON, tags("mobility", "utility"), none(),
                fx("recall", "seconds", 120, "target", "self", "input", "sneak"));

        // Damage turned aside: falls, lightning drawn to the foe, witchcraft, everything at once...
        p(pool, "featherfall", 3, Rarity.COMMON, tags("buff", "defense", "mobility"),
                fx("resist", "damage", List.of("fall"), "share", 1.0, "seconds", grow("base", 20, "per_tier", 5), "target", "self"));
        p(pool, "lightning_rod", 2, Rarity.RARE, tags("damage", "exotic"), tags("self_only"),
                fx("resist", "damage", List.of("lightning"), "share", 1.0, "seconds", 6, "target", "self"),
                fx("summon", "entity", "minecraft:lightning_bolt", "count", 1));
        p(pool, "witchward", 3, Rarity.UNCOMMON, tags("support", "defense"),
                fx("resist", "damage", List.of("magic", "wither"), "share", grow("base", 0.5, "per_tier", 0.1, "max", 0.8), "seconds", 12,
                        "target", "allies"));
        p(pool, "hex_of_ruin", 2, Rarity.RARE, tags("debuff", "exotic"), tags("self_only"),
                fx("resist", "damage", List.of("any"), "share", grow("base", -0.2, "per_tier", -0.05, "min", -0.4), "seconds", 8));
        // ...and taking it on yourself: a martyr's guard, or a blood oath that sends your wounds on.
        p(pool, "martyr", 2, Rarity.RARE, tags("support", "defense"),
                fx("guard", "share", 0.8, "seconds", 12, "target", "allies"),
                fx("resist", "damage", List.of("any"), "share", 0.25, "seconds", 12, "target", "self"));
        p(pool, "blood_oath", 2, Rarity.RARE, tags("debuff", "exotic"), tags("self_only"),
                fx("self_damage", "share", 0.08, "target", "self"),
                fx("link", "mode", "split", "share", 0.6, "seconds", 12));

        // The sky, as a sneak move or an aimed strike, so every other cast is still a cast: the moon called up...
        skyMove(pool, "moonrise", 2, tags("utility"),
                fx("mob_effect", "effect", "minecraft:night_vision", "seconds", 30, "amplifier", 0, "target", "self", "input", "tap"),
                fx("time", "to", "dusk", "target", "self", "input", "sneak"));
        // ...or a storm brought down on the spot you marked.
        skyMove(pool, "day_of_reckoning", 1, tags("damage"),
                fx("aim", "range", 48, "window", 6),
                fx("weather", "to", "thunder", "seconds", 90, "target", "self"),
                fx("summon", "entity", "minecraft:lightning_bolt", "count", 3, "target", "point"));

        // Items: luck, an edge, frost underfoot, and lead to gold.
        items(pool, "fortunes_favour", 2, Rarity.RARE, tags("buff", "utility"),
                fx("enchant", "enchantment", "minecraft:looting", "level", 2, "seconds", 30, "target", "self"));
        items(pool, "keen_edge", 3, Rarity.UNCOMMON, tags("buff"),
                fx("enchant", "enchantment", "minecraft:sharpness", "level", grow("base", 2, "per_tier", 0.5, "max", 4), "seconds", 20,
                        "target", "self"));
        items(pool, "frost_stride", 3, Rarity.UNCOMMON, tags("buff", "mobility"),
                fx("enchant", "enchantment", "minecraft:frost_walker", "level", 2, "seconds", 30, "slot", "armor", "target", "self"));
        items(pool, "philosophers_stone", 1, Rarity.RARE, tags("exotic", "utility"),
                fx("transmute", "radius", 3, "hand", true, "target", "self", "into", ordered(
                        "minecraft:iron_nugget", "minecraft:gold_nugget", "minecraft:raw_iron", "minecraft:raw_gold",
                        "minecraft:iron_ingot", "minecraft:gold_ingot", "minecraft:cobblestone", "minecraft:stone",
                        "minecraft:rotten_flesh", "minecraft:leather")));

        // Motifs that ask what nothing asked yet: depth, dimension, biome, the moon, stacks, your own state, a bounty, a storm.
        rule(pool, "underdark", 3, none(), none(), new String[]{"of the Underdark", "of the Depths"},
                MotifRule.of("cast", Map.of("y_below", 0), fx("power", "multiplier", 1.35)));
        rule(pool, "inferno", 2, none(), none(), new String[]{"of the Inferno", "of Brimstone"},
                MotifRule.of("cast", Map.of("dimension", "minecraft:the_nether"), fx("power", "multiplier", 1.3)));
        rule(pool, "outer_dark", 2, none(), none(), new String[]{"of the Void", "of the Outer Dark"},
                MotifRule.of("cast", Map.of("dimension", "minecraft:the_end"), fx("power", "multiplier", 1.4)));
        rule(pool, "dunes", 3, none(), none(), new String[]{"of the Dunes", "of the Sands"},
                MotifRule.of("cast", Map.of("biome", List.of("minecraft:desert", "#minecraft:is_badlands")), fx("power", "multiplier", 1.35)));
        rule(pool, "tundra", 3, none(), none(), new String[]{"of the Tundra", "of the Frost"},
                MotifRule.of("cast", Map.of("biome", "#forge:is_snowy"), fx("power", "multiplier", 1.35)));
        rule(pool, "hunters_moon", 3, tags("damage"), none(), new String[]{"of the Hunter's Moon", "of the Harvest Moon"},
                MotifRule.of("hit", ordered("world", "full_moon", "target", "monster"), fx("hit_power", "multiplier", 1.6)));
        rule(pool, "unravelling", 3, tags("stacks"), none(), new String[]{"of Unravelling", "of the Fraying"},
                MotifRule.of("hit", Map.of("target_stacks", 3), fx("hit_power", "multiplier", 1.5)));
        rule(pool, "adrenal", 3, none(), none(), new String[]{"of Adrenaline", "of the Racing Heart"},
                MotifRule.of("cast", Map.of("self_effect", List.of("minecraft:poison", "minecraft:wither", "minecraft:weakness",
                        "minecraft:slowness", "minecraft:hunger")), fx("power", "multiplier", 1.4)));
        rule(pool, "vigour", 3, none(), none(), new String[]{"of Vigour", "of the Hale"},
                MotifRule.of("cast", Map.of("health_above", 0.9), fx("power", "multiplier", 1.25)));
        rule(pool, "bounty", 2, tags("damage"), tags("toggle", "channel"), new String[]{"of Bounties", "of the Reward"},
                MotifRule.of("kill", ordered("target", List.of("monster", "illager"), "chance", 0.15),
                        fx("give", "item", "minecraft:emerald", "count", 1, "target", "self")));
        rule(pool, "tempest", 2, tags("damage"), tags("toggle", "channel", "area", "zone", "aura"), new String[]{"of the Tempest", "of Thunderheads"},
                MotifRule.of("hit", ordered("world", "thunder", "chance", 0.25), fx("summon", "entity", "minecraft:lightning_bolt", "count", 1)));
        // --- rf252: new forms written as data, each with its own model, sound and (some) trick ---------------------
        // The hatchet flies end over end and glances off what it hits to the next one.
        shot(pool, AxisType.FORM, "hatchet", Tweak.sets("look", "spear", "speed", 1.9, "gravity", 0.03, "bounces", 1, "bounciness", 0.6));
        // A splitting maul whose full swing splits the ground ahead.
        dataForm(pool, "earthsplitter", 3, tags("wielded"), tags("melee", "heavy"), FormSpec.of("hammer", "rift", "damage", 8, "speed", 0.8,
                "reach", 0.5).looking("", "relicforge:form.earthsplitter", ""), "Earthsplitter", "Splitting Maul", "Faultbreaker");
        // A sickle on a chain: long reach, and a full swing hooks the creature and hauls it in.
        dataForm(pool, "kusarigama", 3, tags("wielded"), tags("melee", "reach"), FormSpec.of("scythe", "hook", "damage", 4, "speed", 1.4,
                "reach", 1.5).looking("", "relicforge:form.kusarigama", ""), "Kusarigama", "Chain Sickle", "Kama");
        // Twin-tined truncheon: fast, and the third hit on one creature pins it.
        dataForm(pool, "sai", 4, tags("wielded"), tags("melee", "finesse"), FormSpec.of("dagger", "pin", "damage", 3, "speed", 2.0)
                .looking("", "relicforge:form.sai", ""), "Sai", "Jutte", "Tines");
        // Bound fists: quick, and a full-strength punch stuns.
        dataForm(pool, "cestus", 4, tags("wielded"), tags("melee"), FormSpec.of("gauntlet", "crush", "damage", 3, "speed", 2.2)
                .looking("", "relicforge:form.cestus", ""), "Cestus", "Knuckles", "Caestus");
        // Three knives a throw, each a light hit.
        dataForm(pool, "throwing_knives", 4, tags("hurled"), tags("missile"), FormSpec.of("javelin", "", "charges", grow("base", 4, "per_tier", 1),
                "share", 0.3).looking("", "relicforge:form.throwing_knives", "tumble"), "Knives", "Kunai", "Darts");
        shot(pool, AxisType.FORM, "throwing_knives", Tweak.sets("look", "spear", "speed", 2.6, "gravity", 0.015, "count", 3, "spread", 6));
        // A spinning star that bounces from wall to wall and creature to creature.
        dataForm(pool, "shuriken", 3, Rarity.UNCOMMON, tags("hurled"), tags("missile"), FormSpec.of("javelin", "", "charges",
                grow("base", 5, "per_tier", 0.75), "share", 0.35).looking("", "relicforge:form.shuriken", "flat"), "Shuriken", "Star", "Shaken");
        shot(pool, AxisType.FORM, "shuriken", Tweak.sets("look", "disc", "speed", 2.3, "gravity", 0.005, "life", 2.5, "bounces", 2,
                "bounciness", 0.8));
        // Set jaws: the one creature that steps in is held fast and takes a heavy hit.
        dataForm(pool, "bear_trap", 3, tags("placed"), tags("control"), FormSpec.of("snare", "jaws", "charges", 2, "share", 1.2, "lifetime", 90)
                .looking("", "relicforge:form.bear_trap", ""), "Beartrap", "Jaws", "Mantrap");
        // Many small mines, each a lighter blast.
        dataForm(pool, "minefield", 3, Rarity.UNCOMMON, tags("placed"), tags("volatile"), FormSpec.of("mine", "", "charges",
                grow("base", 5, "per_tier", 0.75), "share", 0.5, "lifetime", 60).looking("", "relicforge:form.minefield", ""),
                "Minefield", "Mines", "Charges");

        // --- rf255: four more elements written as data, beside wind (above) ---------------------------
        // Sound: a blast you feel in your teeth. Its hits daze for a moment.
        dataElement(pool, "sound", 5, new ElementSpec("psychic", "Sound", 0xF0DC9A, "sonic", "minecraft:note",
                        ElementSpec.roles("body", "ripple", "debris", "spark", "accent", "twinkle", "decal", "ripple"),
                        "relicforge:element.sound.cast", "relicforge:element.sound.impact", "Resounding", "Ringing", List.of())
                        .with(new ElementSpec.Hit(List.of(fx("stun", "seconds", 0.75)), 6, "peal"),
                                List.of(fx("resist", "damage", List.of("explosion", "sonic"), "share", 0.25, "target", "self"))),
                "Resounding", "Thunderous", "Keening");
        // Metal: shrapnel and edges. Its hits strip armour.
        dataElement(pool, "metal", 5, new ElementSpec("earth", "Metal", 0xA9B3BD, "rending", "minecraft:crit",
                        ElementSpec.roles("body", "shard", "debris", "shard", "accent", "spark", "decal", "crack"),
                        "relicforge:element.metal.cast", "relicforge:element.metal.impact", "Riven", "Shrapnel", List.of())
                        .with(new ElementSpec.Hit(List.of(fx("shred", "seconds", 4, "amplifier", 0)), 5, "shrapnel"),
                                List.of(fx("attribute", "attribute", "minecraft:generic.armor", "amount", 2, "target", "self"))),
                "Ironclad", "Riveted", "Bladed");
        // Radiance: holy light. Its hits leave what they strike shining (seen through walls) and open to the next blow.
        dataElement(pool, "radiance", 5, new ElementSpec("fire", "Radiance", 0xFFF3B0, "radiant", "minecraft:end_rod",
                        ElementSpec.roles("body", "twinkle", "debris", "spark", "accent", "twinkle", "decal", "ripple"),
                        "relicforge:element.radiance.cast", "relicforge:element.radiance.impact", "Dazzling", "Glare", List.of())
                        .with(new ElementSpec.Hit(List.of(fx("mob_effect", "effect", "minecraft:glowing", "seconds", 6),
                                        fx("vulnerable", "seconds", 2, "amplifier", 0)), 6, "flare"),
                                List.of(fx("mob_effect", "effect", "minecraft:night_vision", "amplifier", 0, "target", "self"))),
                "Radiant", "Gilded", "Dawnlit");
        // Shadow: darkness that clings. Its hits sap strength and (on a player) put out the lights. No rider: it rides as void.
        dataElement(pool, "shadow", 5, new ElementSpec("void", "Shadow", 0x4B4266, "umbral", "minecraft:squid_ink",
                        ElementSpec.roles("body", "puff", "debris", "puff", "accent", "rift", "decal", "ripple"),
                        "relicforge:element.shadow.cast", "relicforge:element.shadow.impact", "Umbral", "Gloom", List.of())
                        .with(new ElementSpec.Hit(List.of(fx("mob_effect", "effect", "minecraft:weakness", "seconds", 4),
                                        fx("mob_effect", "effect", "minecraft:darkness", "seconds", 3)), 6, "shroud"), List.of()),
                "Shadowed", "Duskbound", "Lightless");
        shotsAndDeliveries(pool);

        // --- rf261: the player-side pass (relic-powers/player-side-plan.md, package 10) -------------------------
        // Number-change modifiers, some growing with rarity ("per_tier"): more shots for less each...
        tweaked(pool, "barrage", 3, none(), tags("projectile"), none(),
                ProfileModifier.add("targets", 1, null), new ProfileModifier("damage", 0, 0.75, null, 0.025));
        // ...further, a little softer...
        tweaked(pool, "far_reaching", 4, none(), tags("projectile", "channel", "ground"), none(),
                new ProfileModifier("range", 0, 1.6, null, 0.05), ProfileModifier.multiply("damage", 0.85, null));
        // ...afflictions that linger...
        tweaked(pool, "lingering_hex", 4, none(), tags("stacks"), none(),
                new ProfileModifier("stack_duration", 0, 1.75, null, 0.1));
        // ...a reactive relic that answers sooner, at a price...
        tweaked(pool, "hair_trigger", 4, none(), tags("role:reactive"), none(),
                new ProfileModifier("trigger_cooldown", 0, 0.6, null, -0.03), ProfileModifier.multiply("trigger_cost", 1.3, null));
        // ...and a boon that holds back less of your pool, a touch weaker.
        tweaked(pool, "frugal_boon", 4, none(), tags("role:passive"), none(),
                new ProfileModifier("reserve", 0, 0.65, null, -0.03), ProfileModifier.multiply("boon_magnitude", 0.9, null));
        // Rule modifiers (on cast, hit, crit, kill and stacks), some naming the look of their flash: kills that blow up...
        ruleModifier(pool, "chain_reacting", 3, Rarity.UNCOMMON, tags("damage"), none(), MotifRule.of("kill", Map.of(),
                fx("area", "radius", 3, "effects", List.of(fx("damage", "share", grow("base", 0.4, "per_tier", 0.1))), "cue", "storm")));
        // ...blows that slow...
        ruleModifier(pool, "frostbitten", 4, Rarity.COMMON, tags("damage"), none(), MotifRule.of("hit",
                Map.of("chance", grow("base", 0.2, "per_tier", 0.03)), fx("time_slow", "seconds", 2, "cue", "frost")));
        // ...criticals that feed you...
        ruleModifier(pool, "vampiric_echo", 3, Rarity.UNCOMMON, tags("damage"), none(), MotifRule.of("crit", Map.of(),
                fx("heal", "share", grow("base", 0.3, "per_tier", 0.05), "target", "self", "cue", "blood")));
        // ...afflictions that pile on...
        ruleModifier(pool, "stacking_hex", 3, Rarity.COMMON, tags("stacks"), none(), MotifRule.of("hit",
                Map.of("chance", grow("base", 0.3, "per_tier", 0.04)), fx("add_stacks", "amount", 1, "cue", "rune")));
        // ...kills that pour back into your pool...
        ruleModifier(pool, "overflow", 3, Rarity.UNCOMMON, tags("damage"), tags("physical"), MotifRule.of("kill", Map.of(),
                fx("restore", "resource", "mana", "share", grow("base", 0.6, "per_tier", 0.1), "cue", "mana")));
        // ...and reap souls...
        ruleModifier(pool, "soul_harvest", 3, Rarity.UNCOMMON, tags("damage"), none(), MotifRule.of("kill", Map.of(),
                fx("gain", "resource", "souls", "amount", 1, "target", "self", "cue", "void"),
                fx("heal", "share", 0.1, "target", "self")));
        // ...criticals that terrify, blows that open wounds...
        ruleModifier(pool, "rattling", 3, Rarity.COMMON, tags("damage"), none(), MotifRule.of("crit", Map.of(),
                fx("fear", "seconds", grow("base", 2, "per_tier", 0.5), "cue", "stagger")));
        ruleModifier(pool, "bloodletting", 3, Rarity.UNCOMMON, tags("damage"), none(), MotifRule.of("hit",
                Map.of("chance", grow("base", 0.25, "per_tier", 0.03)), fx("vulnerable", "seconds", 4, "cue", "blood")));
        // ...a kill that rallies your side, and one that brings you back from the brink.
        ruleModifier(pool, "rallying_howl", 2, Rarity.UNCOMMON, tags("damage"), none(), MotifRule.of("kill", Map.of(),
                fx("attribute", "attribute", "minecraft:generic.movement_speed", "amount", 0.15, "operation", "multiply_total",
                        "seconds", 6, "target", "allies", "cue", "wilds"),
                fx("attribute", "attribute", "minecraft:generic.attack_damage", "amount", 1, "seconds", 6, "target", "allies")));
        ruleModifier(pool, "second_wind", 3, Rarity.UNCOMMON, tags("damage"), none(), MotifRule.of("kill", Map.of("health_below", 0.4),
                fx("heal", "share", grow("base", 0.35, "per_tier", 0.05), "target", "self", "cue", "life")));

        // Data boons: effects kept up, and interval rules. The blood of giants...
        dataBoon(pool, "giants_blood", 3, Rarity.UNCOMMON, Boons.Group.STANCE, true, null,
                List.of(fx("attribute", "attribute", "minecraft:generic.max_health", "amount", 4, "target", "self", "scales", List.of("amount")),
                        fx("attribute", "attribute", "minecraft:generic.knockback_resistance", "amount", 0.15, "target", "self",
                                "scales", List.of("amount"))),
                List.of(), "Colossus", "Titan");
        // ...a ward against spells...
        dataBoon(pool, "warded", 4, Rarity.COMMON, Boons.Group.STANCE, false, null,
                List.of(fx("resist", "damage", List.of("magic"), "share", 0.15, "target", "self", "scales", List.of("share"))),
                List.of(), "Ward", "Hex-ward");
        // ...a hymn your side fights harder to...
        dataBoon(pool, "battle_hymn", 2, Rarity.RARE, Boons.Group.STANCE, false, null,
                List.of(fx("attribute", "attribute", "minecraft:generic.attack_damage", "amount", 1, "target", "allies", "scales", List.of("amount"))),
                List.of(), "Hymn", "Warsong");
        // ...breath that comes back faster...
        dataBoon(pool, "tireless", 4, Rarity.COMMON, Boons.Group.MOVEMENT, true, null,
                List.of(fx("attribute", "attribute", "relicforge:stamina_regen", "amount", 0.25, "operation", "multiply_total", "target", "self",
                        "scales", List.of("amount"))),
                List.of(), "Wind", "Breath");
        // ...thorns around you while a foe is close...
        dataBoon(pool, "aura_of_thorns", 2, Rarity.RARE, Boons.Group.STANCE, false, null, List.of(),
                List.of(MotifRule.of("interval", ordered("seconds", 2.0, "foes_within", 3.0),
                        fx("area", "radius", 3, "effects", List.of(fx("damage", "share", 0.25)), "cue", "wilds"))),
                "Thorns", "Bramble");
        // ...light feet that step up blocks...
        dataBoon(pool, "fleetfoot", 4, Rarity.COMMON, Boons.Group.MOVEMENT, true, null,
                List.of(fx("attribute", "attribute", "forge:step_height_addition", "amount", 0.6, "target", "self"),
                        fx("attribute", "attribute", "minecraft:generic.movement_speed", "amount", 0.08, "operation", "multiply_total",
                                "target", "self", "scales", List.of("amount"))),
                List.of(), "Fleetfoot", "Stride");
        // ...fire that feeds you...
        dataBoon(pool, "fireborn", 3, Rarity.UNCOMMON, Boons.Group.STANCE, false, null,
                List.of(fx("resist", "damage", List.of("fire"), "share", 0.3, "target", "self", "scales", List.of("share"))),
                List.of(MotifRule.of("interval", ordered("seconds", 3, "self", "burning"),
                        fx("heal", "share", 0.08, "target", "self", "scales", List.of("share"), "cue", "fire"))),
                "Fireborn", "Salamander");
        // ...gear that mends itself...
        dataBoon(pool, "mender", 3, Rarity.UNCOMMON, Boons.Group.WORK, false, null, List.of(),
                List.of(MotifRule.of("interval", Map.of("seconds", 10),
                        fx("repair", "share", 0.02, "slot", "all", "target", "self", "scales", List.of("share"), "cue", "sun"))),
                "Mending", "Tinker");
        // ...a wolf at your side when a fight starts...
        dataBoon(pool, "beastfriend", 2, Rarity.RARE, Boons.Group.STANCE, false, null, List.of(),
                List.of(MotifRule.of("interval", ordered("seconds", 30.0, "foes_within", 12.0),
                        fx("summon", "entity", "minecraft:wolf", "count", 1, "seconds", 30, "target", "self", "cue", "wilds"))),
                "Beastfriend", "Packleader");
        // ...an eye that sees monsters through walls...
        dataBoon(pool, "third_eye", 2, Rarity.RARE, Boons.Group.SENSES, false, null, List.of(),
                List.of(MotifRule.of("interval", Map.of("seconds", 20),
                        fx("reveal", "what", "monsters", "radius", 20, "seconds", 8, "target", "self", "scales", List.of("radius"), "cue", "farsight"))),
                "Eye", "Sight");
        // ...and a bloom that heals everyone near.
        dataBoon(pool, "lifebloom", 2, Rarity.RARE, Boons.Group.STANCE, false, null, List.of(),
                List.of(MotifRule.of("interval", Map.of("seconds", 6),
                        fx("heal", "share", 0.05, "target", "allies", "scales", List.of("share"), "cue", "life"))),
                "Lifebloom", "Verdance");

        // Triggers written as data, some naming the look of their flash: finishing the weak...
        dataTrigger(pool, "executioners", 4, Rarity.UNCOMMON, TriggerSpec.of("hit", "", Map.of("target_health_below", 0.3)).withCue("blood"),
                "Executioner's", "Headsman's", "Merciless");
        // ...answering when badly hurt...
        dataTrigger(pool, "desperate", 4, Rarity.UNCOMMON, TriggerSpec.of("struck", "", Map.of("health_below", 0.35)).withCue("blood"),
                "Frantic", "Embattled", "Wounded");
        // ...a watch that fires at whatever comes close...
        dataTrigger(pool, "overwatch", 2, Rarity.RARE, TriggerSpec.of("interval", "nearest", Map.of("foes_within", 12.0), "every", 3).withCue("farsight"),
                "Watchful", "Sentinel's", "Vigilant");
        // ...in water, in the Nether, at dawn...
        dataTrigger(pool, "tidebound", 3, Rarity.COMMON, TriggerSpec.of("struck", "", Map.of("self", "in_water")).withCue("tide"),
                "Undertow", "Tidebound", "Tidecaller's");
        dataTrigger(pool, "infernal", 3, Rarity.UNCOMMON, TriggerSpec.of("struck", "", Map.of("dimension", "minecraft:the_nether")).withCue("inferno"),
                "Infernal", "Hellborn", "Brimstone");
        dataTrigger(pool, "dawnbound", 3, Rarity.COMMON, TriggerSpec.of("struck", "", Map.of("world", List.of("dawn", "day"))).withCue("sun"),
                "Dawnbound", "Sunlit", "Daybreak");
        // ...close kills and close duels...
        dataTrigger(pool, "reapers", 4, Rarity.COMMON, TriggerSpec.of("kill", "", Map.of("distance_below", 4.0), "cooldown", 1.5).withCue("void"),
                "Reaper's", "Harvesting", "Scything");
        dataTrigger(pool, "duellist", 4, Rarity.COMMON, TriggerSpec.of("hit", "", ordered("distance_below", 3.0, "target_health_above", 0.5)).withCue("point_blank"),
                "Duellist's", "Swordsman's", "Fencing");
        // ...a dodge that leaves something behind...
        dataTrigger(pool, "substitution", 3, Rarity.UNCOMMON, TriggerSpec.of("dodge", "self", Map.of()).withCue("shadow"),
                "Evasive", "Slipping", "Shadowstep");
        // ...and a last breath, once in a long while.
        dataTrigger(pool, "last_breath", 1, Rarity.RARE, TriggerSpec.of("low_health", "self", Map.of(), "health", 0.15, "cooldown", 120).withCue("life"),
                "Undying", "Last-Breath", "Defiant");
        lobby(pool);
        FloorEntries.add(pool);
        poolRooms(pool);
        parkade(pool);
        boilerRooms(pool);
        hotel(pool);   // rf289
        mall(pool);   // rf289
        library(pool);   // rf291
        school(pool);   // rf291
        abyss(pool);   // Abyss step 6
        minimap(pool);   // rf386
        mimicry(pool);   // rf443
        puppetry(pool);   // cornerstone puppetry
        nullspace(pool);   // rf445
        manifest(pool);   // the Manifest cornerstone
        covenant(pool);   // rf447
        PatronEntries.add(pool);   // cornerstone 16: the Patron
        exosuit(pool);   // the Exosuit cornerstone
        grove(pool);   // cornerstone: the Grove
        contagion(pool);   // cornerstone 20
        umbral(pool);   // cornerstone: Umbral
        fortune(pool);   // rf453: cornerstone 18
        hemomancy(pool);   // rf454
        release(pool);   // the Release cornerstone (2026-10-19)
        arcana(pool);   // rf456
        swarm(pool);   // the Swarm cornerstone
        lookingGlass(pool);   // cornerstone: the mirror world
        transmutation(pool);   // the Transmutation cornerstone
        com.jams.relicforge.core.sonance.SonanceEntries.add(pool);   // the Sonance cornerstone
        damagePayloads(pool);   // the damage payloads (2026-10-23)
        com.jams.relicforge.core.phoenix.PhoenixEntries.add(pool);   // cornerstone 36: Phoenix
        com.jams.relicforge.core.barrier.BarrierEntries.add(pool);   // cornerstone 40: Barrier Arts
        com.jams.relicforge.core.mind.MindlinkEntries.add(pool);     // cornerstone 38: Mindlink
        com.jams.relicforge.core.warband.WarbandEntries.add(pool);   // cornerstone 33: Warband
        com.jams.relicforge.core.ravenous.RavenousEntries.add(pool); // cornerstone 34: Ravenous Edge
        com.jams.relicforge.core.ritual.RitualEntries.add(pool);     // cornerstone 32: Ritualist
        com.jams.relicforge.core.star.StarEntries.add(pool);         // cornerstone 37: Starchart
        // rf512: Grove relics hit softer (GroveSpec.DAMAGE_CUT); a slow-growing one binds the rite and hits at full
        // strength, its plants grow far slower and it waits far longer between casts (core.cast.CastProfile). Last,
        // so every earlier entry keeps its order.
        pool.add(new AxisEntry(com.jams.relicforge.core.grove.GroveSpec.SLOW_GROWING, AxisType.MOTIF, 3, Rarity.RARE,
                tags("garden", "rite:grove"), none(), none(), List.of("of Slow Growth", "of the Old Wood")));
        // Cornerstones 24-30 (2026-10-24), after everything so every earlier entry keeps its order.
        com.jams.relicforge.core.atlas.AtlasEntries.add(pool);   // 24: the Atlas
        com.jams.relicforge.core.dream.DreamEntries.add(pool);   // 25: into a creature's dream
        com.jams.relicforge.core.seal.SealEntries.add(pool);   // 26: store anything, let it out later
        com.jams.relicforge.core.magnet.MagnetEntries.add(pool);   // 27: polarity
        com.jams.relicforge.core.prism.PrismEntries.add(pool);   // 28: prism
        com.jams.relicforge.core.flash.FlashEntries.add(pool);   // 30: flash marks
        // Cornerstones 42, 43, 45, 49 (relic-powers/cornerstone-rites-ideas-5.md). Last, so every earlier entry keeps its order.
        com.jams.relicforge.core.hex.HexEntries.add(pool);   // cornerstone 42: Hexcraft
        com.jams.relicforge.core.fate.FateEntries.add(pool);   // cornerstone 43: Fateweaver
        com.jams.relicforge.core.clay.ClayEntries.add(pool);   // cornerstone 45: Clay Art
        com.jams.relicforge.core.cultivate.CultivateEntries.add(pool);   // cornerstone 49: Cultivation
        NetherEndEntries.add(pool);   // Nether/End step 7: the Plenum's and the Interstice's entries
        // Nether/End step 8: the ash an Ashen relic's burnt entry leaves (core.rank.Evolutions): a hit of the relic's own
        // element with a withering edge. Only ever put there by the Wither, never rolled. Last, so every earlier entry
        // keeps its order.
        pool.add(new AxisEntry(com.jams.relicforge.core.rank.Evolutions.ASH_ENTRY, AxisType.PAYLOAD, 3, Rarity.RARE, tags("damage", "lingering"),
                none(), tags("self_only"), List.of("Ashen", "Cindered"),
                List.of(fx("damage", "share", 0.6), fx("mob_effect", "effect", "minecraft:wither", "seconds", 5, "amplifier", 1)),
                List.of(), "").withOrigin(Provenance.ASHEN));
        researchFloor(pool);   // plan 3: the Head of Security's own; last, so every earlier entry keeps its order
        OffPlanEntries.add(pool);   // strange side step 3: the Off-Plan floors' odd entries; after everything else
        com.jams.relicforge.core.withheld.RiggingEntries.add(pool);   // Withheld Index S1 (the Dome Footing); withheld until filed
        com.jams.relicforge.core.withheld.ConfiscationEntries.add(pool);   // S2 (the Renovation)
        com.jams.relicforge.core.withheld.PipeworkEntries.add(pool);   // S3 (the Blind Main)
        com.jams.relicforge.core.withheld.CradleEntries.add(pool);   // S4 (the Unwoven Knot)
        com.jams.relicforge.core.withheld.BallastEntries.add(pool);   // S5 (the Bathysphere)
        com.jams.relicforge.core.withheld.AblativeEntries.add(pool);  // S6 (the Decommissioned Line)
        com.jams.relicforge.core.withheld.RefilingEntries.add(pool);  // S7 (Cell Zero)
        com.jams.relicforge.core.withheld.ExtrudeEntries.add(pool);   // S8 (the Unfiled Drawer)
        BloomEntries.add(pool);   // the Bloom's strain moves as relics (zombie outbreak thread E); last
        return pool;
    }

    /**
     * Plan 3: the Research Floor's five (the Head of Security's own, origin "relicforge:research_floor"), Rare at least.
     * They only roll on a relic the Head gives, or one forged from it.
     */
    private static void researchFloor(AxisPool pool) {
        // Searchlight: a narrow cone of light, long.
        pool.add(new AxisEntry("searchlight", AxisType.DELIVERY, 4, Rarity.RARE, tags("area"), none(), none(),
                List.of("Searchlight", "Floodlit", "Sweep"))
                .withSettings(DeliverySpec.of("cone", "", "angle", 50, "range", 14, "cooldown", 4)).withOrigin(Provenance.RESEARCH_FLOOR));
        // Arc relay: it jumps from one to the next, short hops.
        pool.add(new AxisEntry("arc_relay", AxisType.DELIVERY, 4, Rarity.RARE, tags("projectile", "multi"), none(), none(),
                List.of("Arc Relay", "Jumper", "Relay"))
                .withSettings(DeliverySpec.of("chain", "", "hop", 6, "targets", 4, "cooldown", 4, "cost", 1.3)).withOrigin(Provenance.RESEARCH_FLOOR));
        // Lockdown: held in place inside a pen of iron bars (lent: they go back by themselves).
        pool.add(new AxisEntry("lockdown", AxisType.PAYLOAD, 5, Rarity.RARE, tags("control", "earthwork"), none(),
                tags("self_only", "toggle", "channel"), List.of("Lockdown", "Penned"),
                List.of(fx("root", "seconds", 2.5),
                        fx("set_block", "block", "minecraft:iron_bars", "shape", "ring", "radius", 2, "height", 3, "seconds", 4)), List.of(),
                "What it hits is rooted for 2.5 s inside a pen of iron bars 2 blocks round it, 3 high (into open air only), "
                        + "which go back after 4 s.").withOrigin(Provenance.RESEARCH_FLOOR));
        // Flagged: lit up and marked for everyone, and slowed.
        pool.add(new AxisEntry("flagged", AxisType.PAYLOAD, 5, Rarity.RARE, tags("debuff"), none(),
                tags("self_only", "toggle", "channel"), List.of("Flagged", "Tagged", "Watchlisted"),
                List.of(fx("mob_effect", "effect", "minecraft:glowing", "seconds", 8, "amplifier", 0),
                        fx("mark", "seconds", 6),
                        fx("mob_effect", "effect", "minecraft:slowness", "seconds", 3, "amplifier", 0)), List.of(), "")
                .withOrigin(Provenance.RESEARCH_FLOOR));
        // The Alarm: every fourth cast sets it off. Everything round you is lit up and thrown out of step.
        pool.add(new AxisEntry("the_alarm", AxisType.MOTIF, 4, Rarity.RARE, none(), none(), none(),
                List.of("of the Alarm", "of the Klaxon"), List.of(),
                List.of(MotifRule.of("cast", ordered("every", 4),
                        fx("area", "radius", 10, "target", "self", "effects", List.of(
                                fx("mob_effect", "effect", "minecraft:glowing", "seconds", 6, "amplifier", 0), fx("confuse", "seconds", 1))))),
                "Every 4th cast of this relic sets off the alarm: everything within 10 blocks of you but your allies and pets is lit "
                        + "up for 6 s and confused for 1 s.").withOrigin(Provenance.RESEARCH_FLOOR));
    }

    /**
     * The damage payloads (2026-10-23, relic-powers/damage-payloads/damage-payloads-design.md; Jams answered all A): each
     * changes how the damage lands, not just how much, about burst's worth on average with a lower floor and a higher
     * ceiling. Common workhorses (the hit planted, shoved, barbed, bled, sprayed, whetted or wound up), Uncommon hits that
     * read the moment (core.compose.DamageScales) and Rare showpieces. Runtime in effect.Wounds. Last, so every earlier
     * entry keeps its order.
     */
    private static void damagePayloads(AxisPool pool) {
        // Common.
        hit(pool, "rupture", 7, Rarity.COMMON, tags("damage", "delayed"), tags("self_only"), List.of("Rupturing", "Cracking"),
                fx("damage", "share", 0.35), fx("rupture", "share", 0.9, "add", 0.2, "seconds", 1.5, "radius", 1.5));
        hit(pool, "impact", 7, Rarity.COMMON, tags("damage", "control"), tags("self_only", "centered", "toggle", "channel"),
                List.of("Battering", "Ramming"), fx("damage", "share", 0.6), fx("impact", "strength", 1.2, "share", 0.8, "splash", 0.4));
        hit(pool, "barbs", 6, Rarity.COMMON, tags("damage"), tags("self_only"), List.of("Barbed", "Splintering"),
                fx("damage", "share", 0.6), fx("barbs", "share", 0.25, "max", 3, "seconds", 8));
        hit(pool, "lacerate", 7, Rarity.COMMON, tags("damage", "lingering"), tags("self_only"), List.of("Lacerating", "Gashing"),
                fx("damage", "share", 0.4), fx("lacerate", "still", 0.06, "moving", 0.18, "seconds", 6));
        hit(pool, "shrapnel", 6, Rarity.COMMON, tags("damage"), tags("self_only", "area", "centered", "zone", "toggle", "channel"),
                List.of("Shrapnel", "Shattering"), fx("damage", "share", 0.7), fx("shrapnel", "share", 0.4, "range", 6, "angle", 30, "count", 5));
        hit(pool, "hone", 7, Rarity.COMMON, tags("damage"), tags("self_only"), List.of("Whetted", "Honed"),
                fx("damage", "share", 0.7, "scale_by", "same_target_streak", "per", 0.15, "max", 1.45));
        hit(pool, "haymaker", 6, Rarity.COMMON, tags("damage"), tags("self_only", "toggle", "channel"), List.of("Haymaker", "Wound-Up"),
                fx("damage", "share", 0.5, "scale_by", "since_last_cast", "per", 1.3, "max", 1.8, "full", 8));
        // Uncommon: the moment decides.
        hit(pool, "coup_de_grace", 5, Rarity.UNCOMMON, tags("damage", "finisher"), tags("self_only"), List.of("Merciful", "Finishing"),
                fx("damage", "share", 0.5, "scale_by", "missing_health", "per", 1.2, "max", 1.7, "boss_max", 1.3));
        hit(pool, "ambush", 4, Rarity.UNCOMMON, tags("damage"), tags("self_only"), List.of("Ambushing", "Waylaying"),
                fx("damage", "share", 0.6, "scale_by", "unaware", "per", 1.0, "max", 1.6));
        hit(pool, "giantsbane", 4, Rarity.UNCOMMON, tags("damage"), tags("self_only"), List.of("Giantsbane", "Felling"),
                fx("damage", "share", 0.6, "scale_by", "target_size", "per", 1.0, "max", 1.6, "boss_max", 1.3));
        hit(pool, "isolate", 4, Rarity.UNCOMMON, tags("damage"), tags("self_only"), List.of("Culling", "Straggler's"),
                fx("damage", "share", 0.7, "scale_by", "isolation", "per", 0.7, "max", 1.4, "radius", 5));
        hit(pool, "catalyst", 5, Rarity.UNCOMMON, tags("damage"), tags("self_only"), List.of("Catalysing", "Kindling"),
                fx("damage", "share", 0.6, "scale_by", "statuses", "per", 0.5, "max", 2.1, "cap", 3), fx("consume_status"));
        // Rare showpieces.
        hit(pool, "spillover", 3, Rarity.RARE, tags("damage"), tags("self_only"), List.of("Overflowing", "Spilling"),
                fx("damage", "share", 1.0), fx("spillover", "jumps", 3, "keep", 0.8, "range", 6));
        hit(pool, "breach", 3, Rarity.RARE, tags("damage"), tags("self_only"), List.of("Breaching", "Sundering"),
                fx("damage", "share", 0.8), fx("breach", "multiplier", 2, "strip", 0.5));
        hit(pool, "grievous", 3, Rarity.RARE, tags("damage", "debuff"), tags("self_only"), List.of("Grievous", "Festering"),
                fx("damage", "share", 0.9), fx("grievous", "seconds", 6, "player_seconds", 3));
        hit(pool, "aftershock", 2, Rarity.RARE, tags("damage", "area"), tags("self_only", "toggle", "channel"), List.of("Quaking", "Aftershock"),
                fx("damage", "share", 0.6), fx("aftershock", "seconds", 1, "radius", 3, "share", 0.6, "hobble", 1));
    }

    /** A damage payload (2026-10-23): its own hit and how it lands. */
    private static void hit(AxisPool p, String id, int w, Rarity min, Set<String> provides, Set<String> excludes, List<String> words,
                            EffectSpec... effects) {
        p.add(new AxisEntry(id, AxisType.PAYLOAD, w, min, provides, none(), excludes, words, List.of(effects), List.of(), ""));
    }

    /**
     * rf443: Mimicry, a cornerstone rite (core.rite.MimicryRite): the mimic delivery fires the moves its library copied,
     * and three entries that only matter beside it. The read payload and the counterfeit motif bind a relic to the rite
     * (a read relic's hits answer with its copies); perfect_copy rolls only on a relic that already mimics. Last, so
     * every earlier entry keeps its order.
     */
    private static void mimicry(AxisPool pool) {
        delivery(pool, "mimic", 4, Rarity.RARE, tags("rite_cast", "area", "mimicry", "rite:mimicry"), "Mimic", "Copycat", "Understudy");
        // read: a hit marks the creature; sightings of it count three times for a while (rite.MimicryService.read).
        pool.add(new AxisEntry("read", AxisType.PAYLOAD, 3, Rarity.RARE, tags("read", "mimicry", "rite:mimicry"), none(), tags("self_only"),
                List.of()));
        // counterfeit: copies are cast with the relic's own lead element too, a little harder (core.mimicry.MimicryRules).
        pool.add(new AxisEntry("counterfeit", AxisType.MOTIF, 3, Rarity.RARE, tags("counterfeit", "mimicry", "rite:mimicry"), none(), none(),
                List.of("of Counterfeits", "of the Forger", "of Borrowed Arts")));
        // perfect_copy: copies fire at full mastery and take one fewer sighting to learn.
        pool.add(new AxisEntry("perfect_copy", AxisType.MODIFIER, 4, Rarity.RARE, none(), tags("mimicry"), none(), List.of()));
    }

    /**
     * Cornerstone puppetry (core.rite.PuppetryRite): the delivery that works the strings, the payload that ties a
     * creature on as a puppet for a while, and two entries that only mean anything on a puppeteer's relic (they
     * need the {@code puppetry} tag the other two provide).
     */
    private static void puppetry(AxisPool pool) {
        delivery(pool, "pull_strings", 3, Rarity.RARE, tags("rite_cast", "puppetry", "rite:puppetry"), "Strings", "Marionettes", "Troupe");
        composed(pool, "string", 3, tags("control", "exotic", "puppetry", "rite:puppetry"), none(), tags("self_only"),
                fx("string_up", "seconds", 8));
        pool.add(new AxisEntry("hidden_blade", AxisType.MOTIF, 4, Rarity.RARE, none(), tags("puppetry"), none(),
                List.of("of Hidden Blades", "of the Sleeve-Knife")));
        modifier(pool, "nimble_fingers", 5, none(), tags("puppetry"));
    }

    /**
     * rf445: Nullspace, a cornerstone rite (core.rite.NullspaceRite), last so every earlier entry keeps its order. The
     * field's toggle; a payload whose hits open points (and so carry the rite on any relic); a motif that bends your own
     * shots round your points; a modifier that widens the field.
     */
    private static void nullspace(AxisPool pool) {
        delivery(pool, "null_field", 3, Rarity.RARE, tags("rite_cast", "self_only", "toggle", "nullspace", "rite:nullspace"),
                "Hush", "Margin", "Null");
        composed(pool, "gravity_point", 3, tags("control", "exotic", "nullspace", "rite:nullspace"), none(), tags("self_only"),
                fx("gravity_well", "radius", 3, "seconds", 1.5, "strength", 0.6, "target", "point"));
        pool.add(new AxisEntry("refraction", AxisType.MOTIF, 10, Rarity.RARE, none(), tags("rite:nullspace"), none(),
                List.of("of Refraction", "of Bent Paths")));
        modifier(pool, "vast", 6, none(), tags("nullspace"));
    }

    /**
     * rf447: the Covenant, a cornerstone rite (core.rite.CovenantRite): the delivery that performs it, and the entries
     * that only matter beside it. Kindred and inheritance only roll on a covenant relic; a trial mark rolls on any relic
     * and makes creatures easier to win for whoever also carries a covenant. Last, so every earlier entry keeps its order.
     */
    private static void covenant(AxisPool pool) {
        delivery(pool, "covenant", 3, Rarity.RARE, tags("rite_cast", "summon", "self_only", "covenant", "rite:covenant"),
                "Covenant", "Accord", "Kinship");
        // One more spirit out at once.
        pool.add(new AxisEntry("kindred", AxisType.MODIFIER, 5, Rarity.RARE, none(), tags("covenant"), none(), List.of()));
        // A fallen spirit's whole bond passes on, and the strongest left takes one of its traits.
        pool.add(new AxisEntry("inheritance", AxisType.MOTIF, 6, Rarity.FABLED, none(), tags("covenant"), none(),
                List.of("of Inheritance", "of the Ancestors", "of Heirlooms")));
        // What it hits gives in sooner to a taming trial (core.covenant.Trials).
        pool.add(new AxisEntry("trial_mark", AxisType.PAYLOAD, 3, Rarity.RARE, tags("control"), none(), tags("self_only", "covenant"),
                List.of("Trial-Mark", "Challenge"), List.of(fx("trial_mark", "seconds", 15)), List.of(), ""));
    }

    /**
     * The Exosuit, a cornerstone rite (core.exo, core.rite.ExosuitRite): its delivery, the light frame that only means
     * something on a suit, and two motifs any relic can carry that only wake while you wear one (the "suited" state).
     * Last, so every earlier entry keeps its order.
     */
    private static void exosuit(AxisPool pool) {
        delivery(pool, "exosuit", 3, Rarity.RARE, tags("rite_cast", "construct", "projectile", "set_piece", "rite:exosuit"),
                "Exosuit", "Frame", "Rig");
        modifier(pool, com.jams.relicforge.core.rite.ExosuitRite.LIGHT_FRAME, 6, none(), tags("rite:exosuit"));
        // Afterburner: while suited, this relic's casts hit harder and warm the suit.
        rule(pool, "afterburner", 2, none(), tags("toggle", "channel"), new String[]{"of the Afterburner", "of Overdrive"},
                MotifRule.of("cast", Map.of("self", "suited"), fx("power", "multiplier", 1.3),
                        fx("gain", "resource", com.jams.relicforge.core.exo.ExoRules.HEAT, "amount", 12, "target", "self")));
        // Salvage: while suited, what this relic kills patches the suit (and you) up.
        rule(pool, "salvage", 2, none(), none(), new String[]{"of Salvage", "of the Scrapyard"},
                MotifRule.of("kill", Map.of("self", "suited"), fx("heal", "share", 0.15, "target", "self")));
    }

    /**
     * Contagion, cornerstone idea 20 (core.rite.ContagionRite): a plague of the relic's own that spreads between creatures
     * and evolves. The delivery sows it where you aim; patient zero infects what the relic hits (both bind the rite); the
     * outbreak motif bursts dying hosts over everything near; the dormant modifier lets a new infection sleep, then bite.
     */
    private static void contagion(AxisPool pool) {
        delivery(pool, com.jams.relicforge.core.rite.ContagionRite.DELIVERY, 3, Rarity.RARE,
                tags("rite_cast", "plague", "rite:" + com.jams.relicforge.core.rite.ContagionRite.ID), "Plague", "Contagion", "Pestilence");
        pool.add(new AxisEntry("patient_zero", AxisType.PAYLOAD, 3, Rarity.RARE, tags("exotic", "plague", "rite:contagion"), none(),
                tags("self_only", "toggle", "channel"), List.of(), List.of(fx("infect")), List.of(), ""));
        pool.add(new AxisEntry("outbreak", AxisType.MOTIF, 8, Rarity.RARE, none(), tags("rite:contagion"), none(),
                List.of("of Outbreaks", "of the Spreading")));
        pool.add(new AxisEntry("dormant", AxisType.MODIFIER, 6, Rarity.RARE, none(), tags("rite:contagion"), none(), List.of()));
    }

    /**
     * Umbral, a cornerstone rite (core.rite.UmbralRite): the delivery that casts it, and the entries around it. Each
     * provides "shadow" so the deep_shadow modifier finds the relics that care about the dark.
     */
    private static void umbral(AxisPool pool) {
        delivery(pool, "umbral", 3, Rarity.RARE, tags("rite_cast", "mobility", "shadow", "set_piece", "rite:umbral"),
                "Shade", "Umbra", "Gloaming");
        // A creature's shadow is pinned under it: it can't move, and an Umbral shadow can swallow it whatever its health.
        composed(pool, "shadow_bind", 3, tags("control", "exotic", "shadow"), none(), tags("self_only"), fx("shadow_bind", "seconds", 3));
        // Your hits darken where they land: a patch of night that counts as dark for sinking, and blinds creatures in it.
        ruleProviding(pool, "nightfall", 4, tags("shadow"), tags("damage", "area", "projectile", "ground"), none(),
                new String[]{"of Nightfall", "of the Gloaming"}, MotifRule.of("hit", Map.of(), fx("nightfall", "radius", 2.5, "seconds", 6)));
        // Needs less dark: an Umbral relic sinks into light four levels brighter.
        modifier(pool, "deep_shadow", 5, none(), tags("shadow", "element:shadow"));
    }

    /**
     * The Fortune rite's entries (rf453, core.rite.FortuneRite): a delivery whose cast is a Lucky Streak, a payload
     * that turns a creature's luck bad, a coin-toss motif, and loaded dice for anything lucky.
     */
    private static void fortune(AxisPool pool) {
        delivery(pool, "roll_the_bones", 3, Rarity.RARE, tags("rite_cast", "self_only", "luck", "rite:fortune"), "Bones", "Dice", "Lots");
        composed(pool, "jinx", 4, tags("debuff", "luck", "rite:fortune"), none(), tags("self_only"),
                fx("jinx", "seconds", 8, "strength", 0.25));
        motif(pool, "double_or_nothing", 4, tags("luck", "rite:fortune"), tags("damage"), "of Double or Nothing", "of the Coin Toss");
        modifier(pool, "loaded_dice", 5, none(), tags("luck"));
    }

    /**
     * rf454: hemomancy, a cornerstone (core.rite.HemomancyRite). The bloodshaping delivery casts it; exsanguinate and
     * crimson_tide work on any relic but feed a hemomancer's reservoir and pools; clotting (bloodshaping only) heals
     * back a share of the health its casts take.
     */
    private static void hemomancy(AxisPool pool) {
        delivery(pool, "bloodshaping", 3, Rarity.RARE, tags("rite_cast", "blood_rite", "rite:hemomancy"), "Vein", "Bloodshaper", "Haemorrhage");
        composed(pool, "exsanguinate", 4, tags("exotic", "blood"), none(), tags("self_only"), fx("exsanguinate", "share", 0.25));
        ruleProviding(pool, "crimson_tide", 4, tags("blood"), tags("damage", "blood_rite"), none(),
                new String[]{"of the Crimson Tide", "of Red Tides"}, MotifRule.of("kill", Map.of(), fx("blood_burst", "radius", 3, "share", 0.5)));
        modifier(pool, "clotting", 6, none(), tags("blood_rite"));
    }

    /**
     * rf456, Arcana (core.rite.ArcanaRite): the deal delivery is the deck itself; the rest are companions that only
     * matter beside one. draw (on shots: a hit draws a card for the deck you carry), stacked_deck (on the deck: the next card
     * shows, and an empty hand's sneak-cast cuts it) and wild_card (each relic carrying it deals a joker into the deck).
     */
    private static void arcana(AxisPool pool) {
        delivery(pool, "deal", 3, Rarity.RARE, tags("rite_cast", "deck", "rite:arcana"), "Deck", "Hand", "Arcana");
        composed(pool, "draw", 2, none(), tags("projectile", "missile"), tags("self_only"), fx("draw_card"));
        motif(pool, "stacked_deck", 4, none(), tags("deck"), "of the Stacked Deck", "of Marked Cards");
        modifier(pool, "wild_card", 2, none(), none());
    }

    /**
     * rf459: Transmutation (2026-10-19, a cornerstone rite: core.rite.TransmutationRite): the delivery that claps a circle
     * into the ground, and its supporting entries. Exchange and circleless only roll on a relic that transmutes (they
     * change how its circles work); deconstruct stands on its own (it breaks armour off what it hits) and teaches a
     * transmuting relic's book. Last, so every earlier entry keeps its order.
     */
    private static void transmutation(AxisPool pool) {
        delivery(pool, com.jams.relicforge.core.rite.TransmutationRite.DELIVERY, 3, Rarity.RARE,
                tags("rite_cast", "ground", "area", "terrain", "rite:transmutation"), "Circle", "Array", "Exchange");
        pool.add(new AxisEntry(com.jams.relicforge.core.rite.TransmutationRite.EXCHANGE, AxisType.MOTIF, 10, Rarity.FABLED, none(),
                tags("rite:transmutation"), none(), List.of("of Exchange", "of the Red Stone")));
        pool.add(new AxisEntry(com.jams.relicforge.core.rite.TransmutationRite.CIRCLELESS, AxisType.MODIFIER, 8, Rarity.RARE, none(),
                tags("rite:transmutation"), none(), List.of()));
        pool.add(new AxisEntry(com.jams.relicforge.core.rite.TransmutationRite.DECONSTRUCT, AxisType.PAYLOAD, 3, Rarity.RARE,
                tags("debuff", "exotic"), none(), tags("self_only"), List.of("Deconstruction", "Unmaking"),
                List.of(fx("deconstruct", "share", 0.1)), List.of(), ""));
    }

    /**
     * rf386 (Jams, 2026-10-15): the minimap, a passive navigation relic, and its map motifs (core.nav.MapMotif), which only a
     * relic with the minimap boon rolls. Last, so every earlier entry keeps its order.
     */
    /**
     * The Grove (cornerstone, Jams 2026-10-19): sow plants the picked seed where you aim, a seedling hit plants one in
     * what it hits, overgrowth makes every hit tend the groves near it, fast bloom halves the time they take to grow.
     * The "garden" tag is what the motif and the modifier need.
     */
    private static void grove(AxisPool pool) {
        delivery(pool, "sow", 3, Rarity.RARE, tags("rite_cast", "ground", "area", "garden", "rite:grove"), "Grove", "Garden", "Thicket");
        composed(pool, "seedling", 3, tags("garden", "exotic", "rite:grove"), none(), tags("self_only"), fx("plant_seed", "seconds", 8));
        rule(pool, "overgrowth", 4, tags("garden"), none(), new String[]{"of Overgrowth", "of the Thicket"},
                MotifRule.of("hit", Map.of(), fx("tend_grove", "share", 0.04, "radius", 16)));
        modifier(pool, "fast_bloom", 5, none(), tags("garden"));
    }

    /**
     * The Swarm cornerstone (core.rite.SwarmRite): a delivery that sends the relic's living cloud, a payload whose hits
     * leave nests that hatch more of it, a motif that makes every sting count as the relic's hit, and a modifier for a
     * bigger, faster-breeding colony. Last, so every earlier entry keeps its order.
     */
    private static void swarm(AxisPool pool) {
        delivery(pool, "swarm", 3, Rarity.RARE, tags("rite_cast", "summon", "area", "swarm", "rite:swarm"), "Swarm", "Hive", "Brood");
        composed(pool, "infest", 3, tags("summon", "exotic", "swarm", "rite:swarm"), none(), tags("self_only"),
                fx("infest", "seconds", 6, "motes", 4));
        pool.add(new AxisEntry("hive_mind", AxisType.MOTIF, 10, Rarity.RARE, none(), tags("rite:swarm"), none(),
                List.of("of the Hive Mind", "of One Mind")));
        modifier(pool, "brood", 6, none(), tags("rite:swarm"));
    }

    private static void minimap(AxisPool pool) {
        pool.add(new AxisEntry("minimap", AxisType.BOON, 6, Rarity.COMMON,
                tags("boon", "boon:senses", com.jams.relicforge.core.nav.MapMotif.TAG), none(), none(),
                List.of("Chart", "Atlas", "Map", "Mappa")));
        for (com.jams.relicforge.core.nav.MapMotif m : com.jams.relicforge.core.nav.MapMotif.values()) {
            pool.add(new AxisEntry(m.id, AxisType.MOTIF, m.weight, m.minRarity, tags(Roles.BOON_MOTIF),
                    tags(com.jams.relicforge.core.nav.MapMotif.TAG), none(), m.phrases));
        }
    }

    /**
     * rf279: the Lobby's five (Backrooms Level 0, the Custodian's own; core.axis.Provenance). They carry the origin
     * "relicforge:lobby", so they never roll on an ordinary relic: only on one the Custodian gives, or forged from one.
     * Last, so every earlier entry keeps its order.
     */
    private static void lobby(AxisPool pool) {
        // A blink that steps straight through a wall to the far side; the payload goes off where you come out.
        pool.add(new AxisEntry("noclip", AxisType.DELIVERY, 4, Rarity.UNCOMMON, tags("blink", "area", "mobility"), none(), none(),
                List.of("Noclip", "Wallwalk", "Seam"))
                .withSettings(DeliverySpec.of("blink", "seam", "range", 16, "through", 4, "cooldown", 6)).withOrigin(Provenance.LOBBY));
        // The lights go out: a few seconds of dark, a moment blind, and open to harm meanwhile.
        pool.add(new AxisEntry("lights_out", AxisType.PAYLOAD, 5, Rarity.UNCOMMON, tags("control", "debuff"), none(),
                tags("self_only", "toggle", "channel"), List.of("Lights-Out", "Blackout"),
                List.of(fx("mob_effect", "effect", "minecraft:darkness", "seconds", 4, "amplifier", 0),
                        fx("mob_effect", "effect", "minecraft:blindness", "seconds", 1, "amplifier", 0),
                        fx("vulnerable", "seconds", 4, "amplifier", 0)), List.of(), "").withOrigin(Provenance.LOBBY));
        // A floor of soaked carpet under what it hits (soaked carpet drags at walkers, backrooms.BackroomsCarpetBlock).
        pool.add(new AxisEntry("damp", AxisType.PAYLOAD, 5, Rarity.UNCOMMON, tags("control", "earthwork"), none(),
                tags("self_only", "toggle", "channel"), List.of("Damp", "Sodden"),
                List.of(fx("set_block", "block", "relicforge:backrooms_carpet", "state", Map.of("damp", 2), "shape", "floor", "radius", 2,
                                "replace", List.of("#minecraft:dirt", "#minecraft:sand", "#minecraft:base_stone_overworld", "minecraft:gravel",
                                        "#minecraft:planks", "#minecraft:wool", "relicforge:backrooms_carpet"),
                                "seconds", 8),
                        fx("mob_effect", "effect", "minecraft:slowness", "seconds", 4, "amplifier", 1)), List.of(),
                "The ground under what it hits turns to soaked carpet for 8 s (2 blocks round), which drags at anything walking on it, "
                        + "and it's slowed for 4 s.").withOrigin(Provenance.LOBBY));
        // Tidying up after: a kill gives back half the cast's cost and mends some of the hit.
        pool.add(new AxisEntry("housekeeping", AxisType.MOTIF, 5, Rarity.UNCOMMON, none(), tags("damage"), none(),
                List.of("of Housekeeping", "of the Night Shift"), List.of(),
                List.of(MotifRule.of("kill", Map.of(), fx("refund", "share", 0.5),
                        fx("mend", "share", 0.3, "seconds", 3, "target", "self"))), "").withOrigin(Provenance.LOBBY));
        // The halls rearrange themselves around you: struck, you may find yourself somewhere your attacker can't see.
        pool.add(new AxisEntry("rearranged", AxisType.MOTIF, 4, Rarity.UNCOMMON, none(), none(), none(),
                List.of("of Rearrangement", "of the Shifting Halls"), List.of(),
                List.of(MotifRule.of("struck", ordered("chance", 0.25, "cooldown", 20), fx("teleport", "to", "unseen"))),
                "When you're struck, a quarter of the time (at most once every 20 s), you're moved 6 to 10 blocks away, "
                        + "to a spot your attacker can't see.").withOrigin(Provenance.LOBBY));
    }

    /**
     * rf282: the Pool Rooms' five (the Lifeguard's own; core.axis.Provenance). They carry the origin "relicforge:pool_rooms",
     * so they only roll on a relic the Lifeguard gives, or one forged from such. After the Lobby's, so every earlier entry
     * keeps its order.
     */
    private static void poolRooms(AxisPool pool) {
        // A chain strung on a lane rope: it hauls what it strikes in together (one creature alone, toward you).
        pool.add(new AxisEntry("lane_rope", AxisType.DELIVERY, 4, Rarity.RARE, tags("projectile", "multi", "jumps"), none(), none(),
                List.of("Lane Rope", "Lifeline", "Float Line"))
                .withSettings(DeliverySpec.of("chain", "rope", "hop", 8, "targets", grow("base", 2, "per_tier", 1), "cooldown", 3))
                .withOrigin(Provenance.POOL_ROOMS));
        // The drain opens: a well that drags everything in, slowed; in water they're dragged under and their breath goes.
        pool.add(new AxisEntry("undertow", AxisType.PAYLOAD, 5, Rarity.RARE, tags("control", "exotic"), none(),
                tags("self_only", "toggle", "channel"), List.of("Undertow", "Riptide"),
                List.of(fx("gravity_well", "radius", 4, "seconds", 3, "strength", 1, "drown", 40, "target", "point"),
                        fx("mob_effect", "effect", "minecraft:slowness", "seconds", 3, "amplifier", 1)), List.of(), "")
                .withOrigin(Provenance.POOL_ROOMS));
        // A sting of pool water in the eyes: a moment blind and weak a while, and it washes you clean.
        pool.add(new AxisEntry("chlorine", AxisType.PAYLOAD, 5, Rarity.RARE, tags("debuff", "cleanse"), none(),
                tags("self_only", "toggle", "channel"), List.of("Chlorine", "Chlorinated"),
                List.of(fx("mob_effect", "effect", "minecraft:blindness", "seconds", 1, "amplifier", 0),
                        fx("mob_effect", "effect", "minecraft:weakness", "seconds", 5, "amplifier", 0),
                        fx("cleanse", "target", "self")), List.of(), "").withOrigin(Provenance.POOL_ROOMS));
        // Caution, wet floor: each hit leaves a slick of wet tile underfoot (backrooms.WetTileBlock), and foes on it skid.
        pool.add(new AxisEntry("wet_floor", AxisType.MOTIF, 5, Rarity.RARE, none(), tags("damage"), none(),
                List.of("of the Wet Floor", "of Caution"), List.of(),
                List.of(MotifRule.of("hit", Map.of(), fx("set_block", "block", "relicforge:wet_tile", "shape", "floor", "radius", 1,
                        "replace", List.of("#minecraft:dirt", "#minecraft:sand", "#minecraft:base_stone_overworld", "minecraft:gravel",
                                "#minecraft:planks", "#minecraft:wool", "#minecraft:terracotta", "relicforge:pool_tile", "relicforge:mall_tile",
                                "relicforge:backrooms_carpet", "relicforge:backrooms_concrete"),
                        "seconds", 6))),
                "Each hit turns the floor under what it hits to slick wet tile for 6 s (a block round): anything on it skids "
                        + "and slides as if on ice.").withOrigin(Provenance.POOL_ROOMS));
        // The deep end: harder on anything in the water, and under water your casts cost nothing.
        pool.add(new AxisEntry("deep_end", AxisType.MOTIF, 5, Rarity.RARE, none(), tags("damage"), none(),
                List.of("of the Deep End", "of Still Water"), List.of(),
                List.of(MotifRule.of("hit", Map.of("target", "in_water"), fx("hit_power", "multiplier", 1.35)),
                        MotifRule.of("cast", Map.of("self", "underwater"), fx("refund", "share", 1.0))), "")
                .withOrigin(Provenance.POOL_ROOMS));
    }

    /**
     * rf282: the Parkade's five (the Attendant's own, origin "relicforge:parkade"), Rare at least. Last, after the Lobby's,
     * so every earlier entry keeps its order.
     */
    private static void parkade(AxisPool pool) {
        // A dash inside a ghost car's shell: what it hits is thrown aside, and you skid on past (the "ram" look).
        pool.add(new AxisEntry("ram_raid", AxisType.DELIVERY, 4, Rarity.RARE, tags("dash", "physical", "mobility"), none(), none(),
                List.of("Ram-Raid", "Joyride", "Rampage"))
                .withSettings(DeliverySpec.of("dash", "ram", "range", 10, "cooldown", 5)).withOrigin(Provenance.PARKADE));
        // Full beam in the face: a moment blind, and picked out for the next hit.
        pool.add(new AxisEntry("high_beams", AxisType.PAYLOAD, 5, Rarity.RARE, tags("control", "debuff"), none(),
                tags("self_only", "toggle", "channel"), List.of("High-Beam", "Dazzling"),
                List.of(fx("mob_effect", "effect", "minecraft:blindness", "seconds", 2, "amplifier", 0),
                        fx("mark", "seconds", 4)), List.of(), "").withOrigin(Provenance.PARKADE));
        // A ticket: Marked now, and the fine lands five seconds on (half the hit again).
        pool.add(new AxisEntry("pay_and_display", AxisType.PAYLOAD, 5, Rarity.RARE, tags("debuff", "damage"), none(),
                tags("self_only", "toggle", "channel"), List.of("Ticketed", "Fined"),
                List.of(fx("mark", "seconds", 5),
                        fx("later", "seconds", 5, "effects", List.of(fx("damage", "share", 0.5)))), List.of(), "").withOrigin(Provenance.PARKADE));
        // Touch the car and it goes off: everything near you reels, and you're away.
        pool.add(new AxisEntry("car_alarm", AxisType.MOTIF, 4, Rarity.RARE, none(), none(), none(),
                List.of("of the Car Alarm", "of the Night Lot"), List.of(),
                List.of(MotifRule.of("struck", ordered("cooldown", 15),
                        fx("area", "radius", 8, "target", "self", "effects", List.of(fx("confuse", "seconds", 2))),
                        fx("mob_effect", "effect", "minecraft:speed", "seconds", 4, "amplifier", 1, "target", "self"))),
                "When you're struck (at most once every 15 s), everything within 8 blocks of you but your allies and pets is confused for 2 s, "
                        + "and you get Speed II for 4 s.").withOrigin(Provenance.PARKADE));
        // Cast on the run and you leave a choking haze behind you.
        pool.add(new AxisEntry("exhaust", AxisType.MOTIF, 4, Rarity.RARE, none(), none(), none(),
                List.of("of Exhaust", "of the Fumes"), List.of(),
                List.of(MotifRule.of("cast", ordered("self", "sprinting"),
                        fx("cloud", "radius", 2.5, "seconds", 3, "target", "self", "effects",
                                List.of(fx("mob_effect", "effect", "minecraft:blindness", "seconds", 1, "amplifier", 0))))),
                "").withOrigin(Provenance.PARKADE));
    }

    /**
     * rf282: the Boiler Rooms' five (Backrooms Level 2, the Foreman's own; core.axis.Provenance), Rare and up. They carry
     * the origin "relicforge:boiler_rooms", so they only roll on a relic the Foreman gives, or one forged from it. After
     * the Lobby's, so every earlier entry keeps its order.
     */
    private static void boilerRooms(AxisPool pool) {
        // A belt laid into the ground from your feet towards your aim, running flat out for 6 s and carrying whatever
        // stands on it to the far end, where the payload stamps down as it stops (core.cast.DeliverySpec "belt").
        pool.add(new AxisEntry("conveyor", AxisType.DELIVERY, 4, Rarity.RARE, tags("area", "ground"), none(), none(),
                List.of("Conveyor", "Beltline", "Line-Feed"))
                .withSettings(DeliverySpec.of("area", "", "range", 12, "radius", 2, "belt", 6, "cooldown", 8)).withOrigin(Provenance.BOILER_ROOMS));
        // The press comes down: a heavy blow, pinned in place a moment and its armour opened.
        pool.add(new AxisEntry("stamped", AxisType.PAYLOAD, 5, Rarity.RARE, tags("damage", "control", "debuff"), none(),
                tags("self_only", "toggle", "channel"), List.of("Stamping", "Pressed"),
                List.of(fx("damage", "share", 0.9),
                        fx("root", "seconds", 1),
                        fx("shred", "seconds", 4, "amplifier", 1)), List.of(), "").withOrigin(Provenance.BOILER_ROOMS));
        // A gout of steam: it scalds through fire resistance (the steam damage type), throws back, slows and saps.
        pool.add(new AxisEntry("scald", AxisType.PAYLOAD, 5, Rarity.RARE, tags("damage", "control", "debuff"), none(),
                tags("self_only", "toggle", "channel"), List.of("Scalding", "Steam-Cut"),
                List.of(fx("damage", "share", 0.7, "type", "steam"),
                        fx("knockback", "strength", 1.0),
                        fx("mob_effect", "effect", "minecraft:slowness", "seconds", 3, "amplifier", 0),
                        fx("mob_effect", "effect", "minecraft:weakness", "seconds", 3, "amplifier", 0)), List.of(), "")
                .withOrigin(Provenance.BOILER_ROOMS));
        // The gauge climbs with every cast; past the red line the next one goes off hard and vents the lot.
        pool.add(new AxisEntry("overpressure", AxisType.MOTIF, 4, Rarity.RARE, none(), none(), tags("toggle", "channel"),
                List.of("of Overpressure", "of the Red Line"), List.of(),
                List.of(MotifRule.of("cast", Map.of(), fx("gain", "resource", "heat", "amount", 20, "target", "self")),
                        MotifRule.of("cast", Map.of("resource_above", Map.of("heat", 80)), fx("power", "multiplier", 1.8),
                                fx("area", "radius", 3.5, "target", "self", "effects",
                                        List.of(fx("damage", "share", 0.4, "type", "steam"), fx("knockback", "strength", 1.2))))),
                "Each cast builds 20 Heat (it cools 12 a second after 1.5 s). A cast made with more than 80 goes off 1.8 times as hard "
                        + "and vents in a blast of steam 3.5 blocks round you; then the gauge tips over, and your Heat relics lock "
                        + "for 4 s while it vents to nothing.").withOrigin(Provenance.BOILER_ROOMS));
        // Piecework: a kill now and then comes back wrapped, and fights for you a while.
        pool.add(new AxisEntry("quota", AxisType.MOTIF, 4, Rarity.RARE, none(), tags("damage"), none(),
                List.of("of the Quota", "of Piecework"), List.of(),
                List.of(MotifRule.of("kill", Map.of("chance", 0.25),
                        fx("summon", "entity", "relicforge:facsimile", "count", 1, "seconds", 20, "target", "point"))),
                "A quarter of your kills come back as a wrapped form off the line: a small Facsimile that fights for you for 20 s.")
                .withOrigin(Provenance.BOILER_ROOMS));
    }

    /**
     * rf289: the Hotel's five (the Night Manager's own; core.axis.Provenance), Rare and up. They carry the origin
     * "relicforge:hotel", so they only roll on a relic the Night Manager gives, or one forged from it. After the Boiler
     * Rooms', so every earlier entry keeps its order.
     */
    private static void hotel(AxisPool pool) {
        // Room Service: out by a door of light and in by another where you aim, through a wall between if need be; the
        // payload goes off where you come in.
        pool.add(new AxisEntry("room_service", AxisType.DELIVERY, 4, Rarity.RARE, tags("blink", "area", "mobility"), none(), none(),
                List.of("Room Service", "Bellhop", "Door-to-Door"))
                .withSettings(DeliverySpec.of("blink", "door", "range", 20, "through", 2, "cooldown", 6)).withOrigin(Provenance.HOTEL));
        // Do Not Disturb: the card goes on the handle. Silenced (no relics answer) and its hands idle a moment.
        pool.add(new AxisEntry("do_not_disturb", AxisType.PAYLOAD, 5, Rarity.RARE, tags("control", "debuff"), none(),
                tags("self_only", "toggle", "channel"), List.of("Do-Not-Disturb", "Hushed"),
                List.of(fx("silence", "seconds", 3),
                        fx("disarm", "seconds", 2)), List.of(), "").withOrigin(Provenance.HOTEL));
        // Check-out: a blow, and it's shown out of the world for a few seconds (it comes back where it was).
        pool.add(new AxisEntry("check_out", AxisType.PAYLOAD, 5, Rarity.RARE, tags("damage", "control", "exotic"), none(),
                tags("self_only", "toggle", "channel"), List.of("Checked-Out", "Shown-Out"),
                List.of(fx("damage", "share", 0.5),
                        fx("banish", "seconds", 4)), List.of(), "").withOrigin(Provenance.HOTEL));
        // Late check-out: struck when low, you don't leave yet; once in a long while.
        pool.add(new AxisEntry("late_check_out", AxisType.MOTIF, 4, Rarity.RARE, none(), none(), none(),
                List.of("of Late Check-out", "of the Extended Stay"), List.of(),
                List.of(MotifRule.of("struck", ordered("health_below", 0.35, "cooldown", 90),
                        fx("undying", "seconds", 6, "health", 0.2, "target", "self"))),
                "When you're struck below 35% health (at most once every 90 s), you're given a late check-out: for 6 s the next blow "
                        + "that would kill you leaves you on 20% of your health instead.").withOrigin(Provenance.HOTEL));
        // Turndown: a kill made while you're hurt turns the bed down: the harm washed off and a long mend.
        pool.add(new AxisEntry("turndown", AxisType.MOTIF, 4, Rarity.RARE, none(), tags("damage"), none(),
                List.of("of the Turndown", "of the Night Porter"), List.of(),
                List.of(MotifRule.of("kill", ordered("health_below", 0.5), fx("cleanse", "target", "self"),
                        fx("mend", "share", 0.5, "seconds", 6, "target", "self"))),
                "A kill made while you're below half health turns the bed down: your harmful effects are washed off and you mend "
                        + "half the cast's damage over 6 s.").withOrigin(Provenance.HOTEL));
    }

    /**
     * rf289: the Mall's five (the Floorwalker's own, origin "relicforge:mall"), Rare at least. They only roll on a relic
     * the Floorwalker gives, or one forged from it. Last, so every earlier entry keeps its order.
     */
    private static void mall(AxisPool pool) {
        // A shop mannequin stands where you aim (a real one, lent: it goes back by itself), turns to face what it fires at.
        pool.add(new AxisEntry("window_display", AxisType.DELIVERY, 3, Rarity.RARE, tags("construct", "summon", "projectile", "turret"),
                none(), none(), List.of("Window Display", "Shopfront", "Dummy"))
                .withSettings(DeliverySpec.of("sentinel", "mannequin", "cooldown", 10)).withOrigin(Provenance.MALL));
        // Shoplifting: its loot lifted as if it had died, the next hit on it marked, and you're off quick.
        pool.add(new AxisEntry("five_finger_discount", AxisType.PAYLOAD, 5, Rarity.RARE, tags("exotic", "debuff"), none(),
                tags("self_only", "toggle", "channel"), List.of("Five-Finger", "Shoplifted"),
                List.of(fx("steal", "mode", "pickpocket"),
                        fx("mark", "seconds", 4),
                        fx("mob_effect", "effect", "minecraft:speed", "seconds", 3, "amplifier", 1, "target", "self")), List.of(), "")
                .withOrigin(Provenance.MALL));
        // The shutters come down round what it hits, and the lights go off.
        pool.add(new AxisEntry("closing_time", AxisType.PAYLOAD, 5, Rarity.RARE, tags("control", "earthwork"), none(),
                tags("self_only", "toggle", "channel"), List.of("Closing-Time", "Shuttered"),
                List.of(fx("set_block", "block", "relicforge:shop_shutter", "shape", "ring", "radius", 2, "height", 3, "seconds", 4),
                        fx("mob_effect", "effect", "minecraft:darkness", "seconds", 3, "amplifier", 0)), List.of(),
                "Shop shutters come down in a ring 2 blocks round what it hits, 3 high, for 4 s (into open air only), "
                        + "and the lights go off on it for 3 s.").withOrigin(Provenance.MALL));
        // Everything must go: harder on what's already half gone, and a kill gives back some of the cast.
        pool.add(new AxisEntry("clearance", AxisType.MOTIF, 5, Rarity.RARE, none(), tags("damage"), none(),
                List.of("of Clearance", "of the Closing-Down Sale"), List.of(),
                List.of(MotifRule.of("hit", Map.of("target_health_below", 0.5), fx("hit_power", "multiplier", 1.3)),
                        MotifRule.of("kill", Map.of(), fx("refund", "share", 0.25))), "").withOrigin(Provenance.MALL));
        // Everybody freeze: cast crouched and everything round you holds still, as you do, and blows hardly touch you.
        pool.add(new AxisEntry("mannequin_challenge", AxisType.MOTIF, 4, Rarity.RARE, none(), none(), none(),
                List.of("of the Mannequin Challenge", "of Holding Still"), List.of(),
                List.of(MotifRule.of("cast", ordered("self", "sneaking", "cooldown", 12),
                        fx("area", "radius", 6, "target", "self", "effects", List.of(fx("root", "seconds", 2), fx("disarm", "seconds", 2))),
                        fx("resist", "damage", List.of("melee", "projectile"), "share", 0.8, "seconds", 2, "target", "self"))),
                "When you cast while sneaking (at most once every 12 s), everything within 6 blocks of you freezes for 2 s: it "
                        + "can't move or strike. Meanwhile melee and projectile hits on you do a fifth of their damage.")
                .withOrigin(Provenance.MALL));
    }

    /**
     * rf291: the Library's five (the Archivist's own; core.axis.Provenance), Rare and up. They carry the origin
     * "relicforge:library", so they only roll on a relic the Archivist gives, or one forged from it. After the Mall's, so
     * every earlier entry keeps its order. (No clash with the Library's floor stock: torn pages, paper cut, fine print...)
     */
    private static void library(AxisPool pool) {
        // Card Fan: seven index cards flicked out in a fan, fast and thin, each passing through one creature.
        pool.add(new AxisEntry("card_fan", AxisType.DELIVERY, 4, Rarity.RARE, tags("projectile", "missile", "multi"), none(), none(),
                List.of("Card Fan", "Index", "Catalogue"))
                .withProjectile(Tweak.sets("look", "card", "speed", 2.4, "gravity", 0, "size", 0.05, "life", 1.2, "count", 7,
                        "spread", 8, "pierce", 1, "falloff", 0.85, "share", 0.3))
                .withOrigin(Provenance.LIBRARY));
        // Shush: a finger to the lips. Silenced (no relics answer) and slowed a moment.
        pool.add(new AxisEntry("shush", AxisType.PAYLOAD, 5, Rarity.RARE, tags("control", "debuff"), none(),
                tags("self_only", "toggle", "channel"), List.of("Shushed", "Quietened"),
                List.of(fx("silence", "seconds", 2),
                        fx("mob_effect", "effect", "minecraft:slowness", "seconds", 2, "amplifier", 0)), List.of(), "")
                .withOrigin(Provenance.LIBRARY));
        // Overdue: stamped late. Vulnerable II for 6 s, and marked.
        pool.add(new AxisEntry("overdue", AxisType.PAYLOAD, 5, Rarity.RARE, tags("debuff"), none(),
                tags("self_only", "toggle", "channel"), List.of("Overdue", "Late-Stamped"),
                List.of(fx("vulnerable", "seconds", 6, "amplifier", 1),
                        fx("mark", "seconds", 6)), List.of(), "").withOrigin(Provenance.LIBRARY));
        // Marginalia: every third cast, a note in the margin: its echo goes off again a moment later at half strength.
        pool.add(new AxisEntry("marginalia", AxisType.MOTIF, 4, Rarity.RARE, none(), none(),
                tags("toggle", "channel", "touch", "self_only", "conjured", "dash", "blink", "rite_cast"),
                List.of("of Marginalia", "of the Margins"), List.of(),
                List.of(MotifRule.of("cast", Map.of("every", 3), fx("afterimage", "delay", 20, "power", 0.5))), "")
                .withOrigin(Provenance.LIBRARY));
        // Quiet Study: cast crouched and it's silent, unnoticed, and harder.
        pool.add(new AxisEntry("quiet_study", AxisType.MOTIF, 4, Rarity.RARE, none(), none(), none(),
                List.of("of Quiet Study", "of the Reading Room"), List.of(),
                List.of(MotifRule.of("cast", ordered("self", "sneaking"), fx("power", "multiplier", 1.25), fx("quiet", "ticks", 40))),
                "When you cast while sneaking the cast is silent and hits 25% harder: nothing that hunts by sound hears it (the "
                        + "Under-Archivist among them), and for 2 s creatures that hadn't noticed you don't turn on you when it hits them.")
                .withOrigin(Provenance.LIBRARY));
    }

    /**
     * rf291: the School's five (the Principal's own, origin "relicforge:school"), Rare at least. They only roll on a relic
     * the Principal gives, or one forged from it. Last, so every earlier entry keeps its order.
     */
    private static void school(AxisPool pool) {
        // A big red rubber ball: it bounces off walls up to five times and caroms off what it hits to the next creature,
        // harder each glance (the "ball" look).
        pool.add(new AxisEntry("dodgeball", AxisType.DELIVERY, 4, Rarity.RARE, tags("projectile", "missile", "multi"), none(), none(),
                List.of("Dodgeball", "Rebound", "Bank Shot"))
                .withProjectile(Tweak.sets("look", "ball", "speed", 1.3, "gravity", 0.03, "size", 0.35, "bounces", 5, "bounciness", 0.9,
                        "carom", 0.25, "life", 6.0))
                .withOrigin(Provenance.SCHOOL));
        // Detention: held in place for 3 s inside a ring of lockers (lent: they go back by themselves).
        pool.add(new AxisEntry("detention", AxisType.PAYLOAD, 5, Rarity.RARE, tags("control", "earthwork"), none(),
                tags("self_only", "toggle", "channel"), List.of("Detention", "Kept-Back"),
                List.of(fx("root", "seconds", 3),
                        fx("set_block", "block", "relicforge:locker", "shape", "ring", "radius", 2, "height", 2, "seconds", 3)), List.of(),
                "What it hits is rooted for 3 s inside a ring of school lockers 2 blocks round it, 2 high (into open air only), "
                        + "which go back after 3 s.").withOrigin(Provenance.SCHOOL));
        // Hall Pass: it lets you by. It won't come after you or yours for a while (until it's struck), and you're off quick.
        pool.add(new AxisEntry("hall_pass", AxisType.PAYLOAD, 5, Rarity.RARE, tags("control"), none(),
                tags("self_only", "toggle", "channel"), List.of("Hall-Pass", "Excused"),
                List.of(fx("pacify", "seconds", 8),
                        fx("mob_effect", "effect", "minecraft:speed", "seconds", 3, "amplifier", 0, "target", "self")), List.of(), "")
                .withOrigin(Provenance.SCHOOL));
        // The Bell: every fifth cast rings it. Everything hunting you nearby is thrown out of step, and you're away.
        pool.add(new AxisEntry("the_bell", AxisType.MOTIF, 4, Rarity.RARE, none(), none(), none(),
                List.of("of the Bell", "of the Changeover"), List.of(),
                List.of(MotifRule.of("cast", ordered("every", 5),
                        fx("area", "radius", 12, "target", "self", "effects", List.of(fx("confuse", "seconds", 2))),
                        fx("mob_effect", "effect", "minecraft:speed", "seconds", 4, "amplifier", 1, "target", "self"))),
                "Every 5th cast of this relic rings the bell: everything within 12 blocks of you but your allies and pets is confused for 2 s, and you get "
                        + "Speed II for 4 s.").withOrigin(Provenance.SCHOOL));
        // Pop Quiz: a hit on something that isn't watching you lands twice as hard.
        pool.add(new AxisEntry("pop_quiz", AxisType.MOTIF, 4, Rarity.RARE, none(), tags("damage"), none(),
                List.of("of the Pop Quiz", "of the Surprise Test"), List.of(),
                List.of(MotifRule.of("hit", Map.of("target", "unaware"), fx("hit_power", "multiplier", 2.0))), "")
                .withOrigin(Provenance.SCHOOL));
    }

    /**
     * Abyss step 6: the Leviathan's seven (origin "relicforge:abyss"), Rare at least, only on a relic it gives or one forged
     * from it. Last, so every earlier entry keeps its order.
     */
    private static void abyss(AxisPool pool) {
        // Swallow: a lunge through the water with a ghost of its jaws round you; what it catches is carried along to where
        // you stop (the "maw" look).
        pool.add(new AxisEntry("swallow", AxisType.DELIVERY, 4, Rarity.RARE, tags("dash", "physical", "mobility"), none(), none(),
                List.of("Swallow", "Gulp", "Intake"))
                .withSettings(DeliverySpec.of("dash", "maw", "range", 9, "cooldown", 5)).withOrigin(Provenance.ABYSS));
        // The lure: an EXIT sign's light. What sees it comes to you, and stays lit up and picked out.
        pool.add(new AxisEntry("the_lure", AxisType.PAYLOAD, 5, Rarity.RARE, tags("control", "debuff"), none(),
                tags("self_only", "toggle", "channel"), List.of("Lure", "Exit-Lit", "Beckoning"),
                List.of(fx("pull", "strength", 1.2),
                        fx("mob_effect", "effect", "minecraft:glowing", "seconds", 6, "amplifier", 0),
                        fx("mark", "seconds", 4)), List.of(), "").withOrigin(Provenance.ABYSS));
        // The coil: chains of it close round what it hits, and the hold squeezes (it takes more while bound).
        pool.add(new AxisEntry("the_coil", AxisType.PAYLOAD, 5, Rarity.RARE, tags("control"), none(),
                tags("self_only", "toggle", "channel"), List.of("Coil", "Constricting"),
                List.of(fx("chain", "count", 3, "seconds", 4),
                        fx("vulnerable", "seconds", 4, "amplifier", 0)), List.of(), "").withOrigin(Provenance.ABYSS));
        // Crushing depth: the whole weight of the water on it. Its armour gives, and it moves as if deep down.
        pool.add(new AxisEntry("crushing_depth", AxisType.PAYLOAD, 5, Rarity.RARE, tags("debuff"), none(),
                tags("self_only", "toggle", "channel"), List.of("Crushing", "Fathom-Deep", "Pressurised"),
                List.of(fx("shred", "seconds", 6, "amplifier", 1),
                        fx("mob_effect", "effect", "minecraft:slowness", "seconds", 4, "amplifier", 1),
                        fx("mob_effect", "effect", "minecraft:mining_fatigue", "seconds", 6, "amplifier", 1)), List.of(), "")
                .withOrigin(Provenance.ABYSS));
        // Sounding: dragged down, hard, and its breath torn out of it in the water.
        pool.add(new AxisEntry("sounding", AxisType.PAYLOAD, 5, Rarity.RARE, tags("control", "exotic"), none(),
                tags("self_only", "toggle", "channel"), List.of("Sounding", "Drowning"),
                List.of(fx("gravity_well", "radius", 2.5, "seconds", 2, "strength", 1.4, "drown", 80, "target", "point"),
                        fx("mob_effect", "effect", "minecraft:slowness", "seconds", 2, "amplifier", 2)), List.of(), "")
                .withOrigin(Provenance.ABYSS));
        // Recirculated: every hit carries what it strikes off on a current, and the current carries you.
        pool.add(new AxisEntry("recirculated", AxisType.MOTIF, 4, Rarity.RARE, none(), tags("damage"), none(),
                List.of("of the Current", "Recirculated"), List.of(),
                List.of(MotifRule.of("hit", Map.of(), fx("knockback", "strength", 0.9),
                        fx("mob_effect", "effect", "minecraft:dolphins_grace", "seconds", 4, "amplifier", 0, "target", "self"))),
                "Each hit carries what it strikes off on a current (knocked back), and you swim with Dolphin's Grace for 4 s.")
                .withOrigin(Provenance.ABYSS));
        // The Leviathan's boon: you breathe, see and swim like it in the deep each time you go under (rf561: a senses boon,
        // and Dolphin's Grace is its own, so it isn't Gills plus Goggles). On a relic whose calamity is a sea Behemoth, what
        // rises is a small Leviathan, and it coils (rank.Behemoth).
        pool.add(new AxisEntry("leviathan", AxisType.BOON, 3, Rarity.COMMON, Set.of("boon", "boon:senses"), Set.of(), Set.of(),
                List.of("Leviathan", "Deep-Born"), List.of(),
                List.of(MotifRule.of("interval", ordered("seconds", 4, "self", "underwater"),
                        fx("mob_effect", "effect", "minecraft:water_breathing", "seconds", 6, "amplifier", 0, "target", "self"),
                        fx("mob_effect", "effect", "minecraft:night_vision", "seconds", 15, "amplifier", 0, "target", "self"),
                        fx("mob_effect", "effect", "minecraft:dolphins_grace", "seconds", 6, "amplifier", 0, "target", "self"))),
                "").withOrigin(Provenance.ABYSS));
    }

    /**
     * rf257 (player-side package 7): the shot and delivery primitives of rf201 and rf240 put to use. Each new entry has
     * a look of its own (core.cast.ProjectileSpec.Look, DeliverySpec.LOOKS), a demo relic, an explanation and a name.
     */
    private static void shotsAndDeliveries(AxisPool pool) {
        // Shots: darts that seek, arrows that fall from the sky, a slow orb that passes through everything, a mine.
        missile(pool, "magic_missile", 6, Rarity.COMMON, tags(), Tweak.sets("look", "dart", "speed", 1.1, "life", 3.0, "size", 0.1,
                "count", 3, "spread", 14, "share", 0.4, "homing", 0.35).perTierToo("count", 1), "Missile", "Dart", "Seeker");
        missile(pool, "arrow_storm", 5, Rarity.UNCOMMON, tags("area"), Tweak.sets("look", "arrow", "speed", 1.4, "gravity", 0.04,
                "life", 3.0, "size", 0.15, "count", 8, "scatter", 3, "share", 0.22, "drop", 14).perTierToo("count", 2),
                "Storm", "Volley", "Deluge");
        missile(pool, "death_orb", 3, Rarity.RARE, tags("area", "pierces_all"), Tweak.sets("look", "globe", "speed", 0.35, "drag", 1.0,
                "life", 4.5, "size", 1.0, "pierce", 16, "falloff", 0.95, "share", 0.8, "splash", 2.5), "Orb", "Doom", "Eclipse");
        missile(pool, "limpet_mine", 4, Rarity.UNCOMMON, tags("area", "clings"), Tweak.sets("look", "mine", "speed", 0.9, "gravity", 0.05,
                "fuse", 12, "trip", 2.5, "splash", 3.0, "share", 1.3).perTierToo("splash", 0.25), "Mine", "Limpet", "Snare");
        // A slow orb and a mine are big moments, not a stream: they wait and cost more.
        withSettings(pool, "death_orb", DeliverySpec.of("", "", "cooldown", 7, "cost", 1.6));
        withSettings(pool, "arrow_storm", DeliverySpec.of("", "", "cooldown", 3, "cost", 1.2));
        withSettings(pool, "limpet_mine", DeliverySpec.of("", "", "cooldown", 2.5));

        // Shapes with looks of their own: a gout of breath, a nova, a rail, a searing lance, a long blink, a thrust, a ring
        // of thorns and (rare, slow to come back) a meteor.
        shaped(pool, "dragons_breath", 5, Rarity.UNCOMMON, tags("area", "angled"), DeliverySpec.of("cone", "breath", "angle", 45,
                "range", grow("base", 10, "per_tier", 1), "cooldown", 3), "Breath", "Gout", "Roar");
        shaped(pool, "nova", 5, Rarity.UNCOMMON, tags("area", "centered"), DeliverySpec.of("around", "nova",
                "radius", grow("base", 5.5, "per_tier", 0.5), "cooldown", 5, "cost", 1.3), "Nova", "Flare", "Starburst");
        shaped(pool, "railshot", 5, Rarity.UNCOMMON, tags("projectile"), DeliverySpec.of("ray", "rail", "range", 48,
                "targets", grow("base", 2, "per_tier", 1), "cooldown", 4, "cost", 1.3), "Rail", "Slug", "Spindle");
        shaped(pool, "searing_lance", 4, Rarity.RARE, tags("channel"), DeliverySpec.of("beam", "searing", "range", 20, "cost", 1.3),
                "Lance", "Brand", "Sear");
        shaped(pool, "long_blink", 4, Rarity.UNCOMMON, tags("blink", "area", "mobility"), DeliverySpec.of("blink", "rift", "range", 32,
                "cooldown", 8), "Rift", "Leap", "Stride");
        shaped(pool, "tight_arc", 5, Rarity.COMMON, tags("area", "angled"), DeliverySpec.of("arc", "", "angle", 70, "radius", 6),
                "Thrust", "Lunge", "Spearhead");
        shaped(pool, "thornring", 5, Rarity.UNCOMMON, tags("area", "centered"), DeliverySpec.of("around", "thorns",
                "radius", grow("base", 3.5, "per_tier", 0.25), "cooldown", 4), "Thorns", "Briar", "Bramble");
        shaped(pool, "meteor", 3, Rarity.RARE, tags("area", "ground"), DeliverySpec.of("area", "meteor", "range", 32,
                "radius", grow("base", 3.5, "per_tier", 0.5), "cooldown", 20, "cost", 1.5), "Meteor", "Falling Star", "Skyfall");

        // Motifs that change how a relic's shots fly.
        shotMotif(pool, "velocity", 4, tags("missile"), none(), new String[]{"of Velocity", "of the Swift Wind"},
                new Tweak(Map.of(), Map.of(), Tweak.doubles("speed", 1.5, "gravity", 0.5), Map.of()));
        shotMotif(pool, "hail", 4, tags("missile"), tags("returns", "clings"), new String[]{"of the Hail", "of Many Stones"},
                new Tweak(Map.of(), Tweak.doubles("count", 2.0, "scatter", 3.0), Map.of("share", 0.8), Map.of()));
        shotMotif(pool, "carom", 4, tags("missile"), tags("clings"), new String[]{"of Carom", "of the Bank Shot"},
                Tweak.adds("bounces", 1, "carom", 0.3));

        // Modifiers that change a delivery's settings: how wide a cone or arc sweeps, how far a chain jumps.
        for (String id : List.of("cone", "fan", "cleave")) tag(pool, AxisType.DELIVERY, id, "angled");
        for (String id : List.of("chain", "forking_chain")) tag(pool, AxisType.DELIVERY, id, "jumps");
        tweaked(pool, "narrowed", 4, tags("narrowed"), tags("angled"), tags("flared"),
                ProfileModifier.multiply("angle", 0.6, null), ProfileModifier.multiply("range", 1.4, null),
                ProfileModifier.multiply("radius", 1.25, null));
        tweaked(pool, "flared", 4, tags("flared"), tags("angled"), tags("narrowed"),
                ProfileModifier.multiply("angle", 1.5, null), ProfileModifier.multiply("range", 0.8, null),
                ProfileModifier.multiply("radius", 0.85, null));
        tweaked(pool, "leaping", 4, none(), tags("jumps"), none(), ProfileModifier.add("hop", 4, null));
    }

    /** Gives a delivery already in the pool a settings block (rf257: a shot's cooldown and cost). */
    private static void withSettings(AxisPool p, String id, DeliverySpec settings) {
        p.replace(p.require(AxisType.DELIVERY, id).withSettings(settings));
    }

    /** A motif that only changes how the relic's shots fly (rf257). */
    private static void shotMotif(AxisPool p, String id, int w, Set<String> requiresAny, Set<String> excludes, String[] phrases, Tweak t) {
        p.add(new AxisEntry(id, AxisType.MOTIF, w, Rarity.COMMON, none(), requiresAny, excludes, List.of(phrases)).withProjectile(t));


    }

    /** rf261: a rule modifier that can be gated by rarity and excludes. */
    private static void ruleModifier(AxisPool p, String id, int w, Rarity min, Set<String> requiresAny, Set<String> excludes, MotifRule... rules) {
        p.add(new AxisEntry(id, AxisType.MODIFIER, w, min, none(), requiresAny, excludes, List.of(), List.of(), List.of(rules), ""));
    }

    /** A resource beside Mana and Stamina (rf238): not rolled, used by the relics that spend or gain it. */
    private static void resource(AxisPool p, String id, ResourceSpec spec) {
        p.add(new AxisEntry(id, AxisType.RESOURCE, 1, Rarity.COMMON, none(), none(), none(), List.of()).withResource(spec));
    }

    /** A payload that works on creatures (rf223): never from a pulse (toggle, channel). */
    private static void mobs(AxisPool p, String id, int w, Rarity min, Set<String> provides, Set<String> moreExcludes, EffectSpec effect) {
        p(p, id, w, min, provides, moreExcludes, effect);
    }

    private static void p(AxisPool p, String id, int w, Rarity min, Set<String> provides, EffectSpec... effects) {
        p(p, id, w, min, provides, none(), effects);
    }

    private static void p(AxisPool p, String id, int w, Rarity min, Set<String> provides, Set<String> moreExcludes, EffectSpec... effects) {
        Set<String> excludes = new java.util.HashSet<>(moreExcludes);
        excludes.add("toggle");
        excludes.add("channel");
        p.add(new AxisEntry(id, AxisType.PAYLOAD, w, min, provides, none(), excludes, List.of(), List.of(effects), List.of(), ""));
    }

    /** A payload that works items (rf220): never from a pulse (toggle, channel). */
    private static void items(AxisPool p, String id, int w, Rarity min, Set<String> provides, EffectSpec effect) {
        items(p, id, w, min, provides, none(), effect);
    }

    private static void items(AxisPool p, String id, int w, Rarity min, Set<String> provides, Set<String> moreExcludes, EffectSpec effect) {
        Set<String> excludes = new java.util.HashSet<>(moreExcludes);
        excludes.add("toggle");
        excludes.add("channel");
        p.add(new AxisEntry(id, AxisType.PAYLOAD, w, min, provides, none(), excludes, List.of(), List.of(effect), List.of(), ""));
    }

    /**
     * A payload that lands where the power did (rf254): only from deliveries that land somewhere, never from the
     * caster outward, a pulse or a toggle.
     */
    private static void landed(AxisPool p, String id, int w, Rarity min, Set<String> provides, EffectSpec... effects) {
        p.add(new AxisEntry(id, AxisType.PAYLOAD, w, min, provides, tags("area", "zone", "projectile", "missile", "ground"),
                tags("self_only", "centered", "toggle", "channel"), List.of(), List.of(effects), List.of(), ""));
    }

    /** A sky payload whose sky only comes on a sneak move or an aimed press (rf254): Rare, never from a pulse. */
    private static void skyMove(AxisPool p, String id, int w, Set<String> more, EffectSpec... effects) {
        Set<String> provides = new java.util.HashSet<>(more);
        provides.add("sky");
        provides.add("exotic");
        p.add(new AxisEntry(id, AxisType.PAYLOAD, w, Rarity.RARE, provides, none(), tags("toggle", "channel"), List.of(),
                List.of(effects), List.of(), ""));
    }

    /**
     * A payload that changes the sky (rf218), cast as a sneak move (rf259, core.cast.PressRules): the world's sky is
     * on a shared cooldown, so it answers a sneak-cast and every other press is the rest of the relic.
     */
    private static void sky(AxisPool p, String id, int w, Rarity min, EffectSpec effect) {
        Map<String, Object> params = new java.util.LinkedHashMap<>(effect.params());
        params.put("input", com.jams.relicforge.core.cast.PressRules.SNEAK);
        p.add(new AxisEntry(id, AxisType.PAYLOAD, w, min, tags("sky", "exotic"), none(), tags("toggle", "channel"), List.of(),
                List.of(new EffectSpec(effect.type(), params)), List.of(), ""));
    }

    /** A modifier made only of number changes (rf213). */
    private static void tweaked(AxisPool p, String id, int w, Set<String> provides, Set<String> requiresAny, Set<String> excludes,
                                ProfileModifier... tweaks) {
        p.add(new AxisEntry(id, AxisType.MODIFIER, w, Rarity.COMMON, provides, requiresAny, excludes, List.of())
                .withTweaks(List.of(tweaks)));
    }

    /** A boon written as rules (rf213): held effects and interval rules; {@code spec} null for the data defaults. */
    private static void dataBoon(AxisPool p, String id, int w, Rarity min, Boons.Group group, boolean physical, Boons.Spec spec,
                                 List<EffectSpec> held, List<MotifRule> rules, String... nouns) {
        String g = group.name().toLowerCase(java.util.Locale.ROOT);
        Set<String> provides = physical ? tags("boon", "boon:" + g, "physical_boon") : tags("boon", "boon:" + g);
        AxisEntry e = new AxisEntry(id, AxisType.BOON, w, min, provides, none(), none(), List.of(nouns), held, rules, "");
        p.add(spec != null ? e.withBoon(spec) : e);
    }

    private static final Tweak FLASK = Tweak.sets("look", "flask", "speed", 1.1, "gravity", 0.05, "splash", 3.0);
    private static final Tweak SPEAR = Tweak.sets("look", "spear", "speed", 2.2, "gravity", 0.02);

    /** Gives an entry already in the pool a shot tweak. */
    private static void shot(AxisPool p, AxisType axis, String id, Tweak t) {
        p.replace(p.require(axis, id).withProjectile(t));
    }

    /** Adds a tag an entry already in the pool provides. */
    private static void tag(AxisPool p, AxisType axis, String id, String tag) {
        AxisEntry e = p.require(axis, id);
        Set<String> provides = new java.util.HashSet<>(e.provides());
        provides.add(tag);
        p.replace(new AxisEntry(e.id(), e.axis(), e.weight(), e.minRarity(), provides, e.requiresAny(), e.excludes(), e.words(),
                e.effects(), e.rules(), e.description(), e.projectile(), e.element(), e.tweaks(), e.boon(), e.resource(), e.settings(),
                e.trigger(), e.conjure()));
    }

    /** A delivery that is nothing but a shot: fired from the hand like a bolt, flying as its tweak says. */
    private static void missile(AxisPool p, String id, int w, Rarity min, Set<String> more, Tweak t, String... nouns) {
        Set<String> provides = new java.util.HashSet<>(more);
        provides.add("projectile");
        provides.add("missile");
        p.add(new AxisEntry(id, AxisType.DELIVERY, w, min, provides, none(), none(), List.of(nouns)).withProjectile(t));
    }

    /** A modifier that only changes how the relic's shots fly. */
    private static void shotModifier(AxisPool p, String id, int w, Set<String> excludes, Tweak t) {
        p.add(new AxisEntry(id, AxisType.MODIFIER, w, Rarity.COMMON, none(), tags("missile"), excludes, List.of()).withProjectile(t));
    }

    /** Pairwise element relationships used by the forge: positive is synergy, negative is conflict. */
    public static SynergyTable synergies() {
        return new SynergyTable()
                .set("water", "ice", 2)
                .set("water", "fire", 1)        // Hydro Fracking Blast says this works
                .set("water", "lightning", 2)
                .set("fire", "corrosive", 2)    // Bleach Blaze
                .set("fire", "void", 2)         // zero-oxygen backdraft
                .set("fire", "ice", -3)
                .set("earth", "ice", 1)         // Frostfang Spire
                .set("earth", "force", 2)
                .set("corrosive", "void", 1)
                .set("blood", "water", 2)
                .set("blood", "psychic", 1)
                .set("psychic", "force", 1)
                .set("psychic", "earth", -2)
                .set("lightning", "earth", -2)
                .set("void", "earth", -1)
                .set("spatial", "void", 2)        // the hollow between folds
                .set("spatial", "force", 1)
                .set("spatial", "psychic", 1)
                .set("spatial", "earth", -1)
                .set("necrotic", "blood", 2)
                .set("necrotic", "void", 1)
                .set("necrotic", "corrosive", 1)
                .set("necrotic", "fire", -2)
                .set("verdant", "water", 2)       // rf96: roots drink
                .set("verdant", "earth", 2)
                .set("verdant", "blood", 1)
                .set("verdant", "fire", -3)
                .set("verdant", "necrotic", -2)
                .set("verdant", "corrosive", -2)
                .set("verdant", "ice", -1)
                // rf255: the data elements
                .set("wind", "lightning", 2)      // a storm
                .set("wind", "force", 1)
                .set("wind", "fire", 1)           // fanned flames
                .set("wind", "ice", 1)            // a blizzard
                .set("wind", "water", 1)
                .set("wind", "earth", -2)
                .set("wind", "void", -2)          // nothing to blow
                .set("sound", "force", 2)
                .set("sound", "lightning", 1)     // thunder
                .set("sound", "psychic", 1)
                .set("sound", "void", -3)         // no sound in a vacuum
                .set("sound", "earth", -1)
                .set("metal", "earth", 2)
                .set("metal", "lightning", 2)     // it conducts
                .set("metal", "fire", 1)          // the forge
                .set("metal", "corrosive", -3)    // rust
                .set("metal", "water", -1)
                .set("radiance", "fire", 2)
                .set("radiance", "lightning", 1)
                .set("radiance", "psychic", 1)
                .set("radiance", "void", -3)
                .set("radiance", "necrotic", -3)
                .set("radiance", "shadow", -3)
                .set("shadow", "void", 2)
                .set("shadow", "psychic", 1)
                .set("shadow", "necrotic", 1)
                .set("shadow", "blood", 1)
                .set("shadow", "fire", -1)
                .set("shadow", "lightning", -1);
    }

    // --- helpers ----------------------------------------------------------------------------

    /**
     * A number that grows (rf239, core.compose.Scaling): {@code grow("base", 2, "per_tier", 0.5)}. Written as data in the
     * order given, so the shipped JSON reads the same way.
     */
    private static Map<String, Object> grow(Object... kv) {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put((String) kv[i], ((Number) kv[i + 1]).doubleValue());
        return m;
    }

    private static Set<String> tags(String... t) {
        return Set.of(t);
    }

    private static Set<String> none() {
        return Set.of();
    }

    /**
     * Release (Jams 2026-10-19, core.rite.ReleaseRite): the sealed blade's delivery, and the entries that only matter
     * beside one. The delivery isn't self_only, so the blade rolls payloads it delivers with every blow.
     */
    private static void release(AxisPool pool) {
        delivery(pool, com.jams.relicforge.core.rite.ReleaseRite.DELIVERY, 3, Rarity.RARE,
                tags("rite_cast", "release", "physical", "melee", "rite:release"), "Blade", "Seal", "Sheath");
        // On the blade itself: it releases straight from the sheath and rests less; or its stages last longer.
        modifier(pool, "quick_release", 6, none(), tags("release"));
        modifier(pool, "sustained_release", 6, none(), tags("release"));
        // On the rest of the kit: a released blade's spirit rides this relic's hits...
        rule(pool, "kindred_edge", 3, tags("damage"), tags("release", "self_only"), new String[]{"of the Kindred Edge", "of the Second Blade"},
                MotifRule.of("hit", Map.of(), fx("resonate", "share", com.jams.relicforge.core.release.ReleaseRules.KINDRED_SHARE)));
        // ...and this one cuts the spirit into what it hits, for the blade to find.
        composed(pool, "spirit_cut", 3, tags("exotic"), none(), tags("self_only", "release"),
                fx("spirit_cut", "seconds", com.jams.relicforge.core.release.ReleaseRules.CUT_TICKS / 20.0));
    }

    private static void delivery(AxisPool p, String id, int w, Rarity min, Set<String> provides, String... nouns) {
        p.add(new AxisEntry(id, AxisType.DELIVERY, w, min, provides, none(), none(), List.of(nouns)));
    }

    /** A form written as data (rf242): made like a built-in form, with its own numbers and trick. */
    private static void dataForm(AxisPool p, String id, int w, Set<String> requiresAny, Set<String> provides, FormSpec settings, String... nouns) {
        dataForm(p, id, w, Rarity.COMMON, requiresAny, provides, settings, nouns);
    }

    private static void dataForm(AxisPool p, String id, int w, Rarity min, Set<String> requiresAny, Set<String> provides, FormSpec settings,
                                 String... nouns) {
        p.add(new AxisEntry(id, AxisType.FORM, w, min, provides, requiresAny, none(), List.of(nouns)).withConjure(settings));
    }

    /** A trigger written as data (rf241): what sets it off is its settings, not its id. */
    private static void dataTrigger(AxisPool p, String id, int w, Rarity min, TriggerSpec settings, String... adjectives) {
        p.add(new AxisEntry(id, AxisType.TRIGGER, w, min, tags("trigger:" + id), none(), none(), List.of(adjectives)).withTrigger(settings));
    }

    /** A delivery that is nothing but its settings (rf240): the shape and numbers it reaches the world with. */
    private static void shaped(AxisPool p, String id, int w, Rarity min, Set<String> provides, DeliverySpec settings, String... nouns) {
        p.add(new AxisEntry(id, AxisType.DELIVERY, w, min, provides, none(), none(), List.of(nouns)).withSettings(settings));
    }

    private static void payload(AxisPool p, String id, int w, Set<String> provides, Set<String> requiresAny, Set<String> excludes) {
        p.add(new AxisEntry(id, AxisType.PAYLOAD, w, Rarity.COMMON, provides, requiresAny, excludes, List.of()));
    }

    private static void motif(AxisPool p, String id, int w, Set<String> provides, Set<String> requiresAny, String... phrases) {
        p.add(new AxisEntry(id, AxisType.MOTIF, w, Rarity.COMMON, provides, requiresAny, none(), List.of(phrases)));
    }

    private static void modifier(AxisPool p, String id, int w, Set<String> provides, Set<String> requiresAny) {
        modifier(p, id, w, provides, requiresAny, none());
    }

    private static void modifier(AxisPool p, String id, int w, Set<String> provides, Set<String> requiresAny, Set<String> excludes) {
        p.add(new AxisEntry(id, AxisType.MODIFIER, w, Rarity.COMMON, provides, requiresAny, excludes, List.of()));
    }

    /** A modifier written as data (rf243): what it adds is its rules. */
    private static void ruleModifier(AxisPool p, String id, int w, Set<String> requiresAny, MotifRule... rules) {
        p.add(new AxisEntry(id, AxisType.MODIFIER, w, Rarity.COMMON, none(), requiresAny, none(), List.of(), List.of(), List.of(rules), ""));
    }

    /** A payload built from effect primitives (see core.compose.Primitives). */
    private static void composed(AxisPool p, String id, int w, Set<String> provides, Set<String> requiresAny, Set<String> excludes,
                                 EffectSpec... effects) {
        p.add(new AxisEntry(id, AxisType.PAYLOAD, w, Rarity.COMMON, provides, requiresAny, excludes, List.of(),
                List.of(effects), List.of(), ""));
    }

    /** Conditions in the order given (Map.of has none), so explanations and exported JSON read the same every time. */
    private static Map<String, Object> ordered(Object... kv) {
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) out.put((String) kv[i], kv[i + 1]);
        return out;
    }

    /** A motif built from rules (see core.compose.MotifRule). */
    private static void rule(AxisPool p, String id, int w, Set<String> requiresAny, Set<String> excludes, String[] phrases,
                             MotifRule... rules) {
        p.add(new AxisEntry(id, AxisType.MOTIF, w, Rarity.COMMON, none(), requiresAny, excludes, List.of(phrases),
                List.of(), List.of(rules), ""));
    }

    /** A motif built from rules that also provides tags (a rite binding, a family). */
    private static void ruleProviding(AxisPool p, String id, int w, Set<String> provides, Set<String> requiresAny, Set<String> excludes,
                                      String[] phrases, MotifRule... rules) {
        p.add(new AxisEntry(id, AxisType.MOTIF, w, Rarity.COMMON, provides, requiresAny, excludes, List.of(phrases),
                List.of(), List.of(rules), ""));
    }

    /** A payoff: one rule, fired when the stacks reach the threshold (5). Its word is its display name. */
    private static void payoff(AxisPool p, String id, String name, Set<String> suits, EffectSpec... actions) {
        p.add(new AxisEntry(id, AxisType.PAYOFF, 1, Rarity.COMMON, suits, none(), none(), List.of(name), List.of(),
                List.of(MotifRule.of("stacks_reached", Map.of("stacks", 5), actions)), ""));
    }

    private static EffectSpec fx(String type, Object... params) {
        return EffectSpec.of(type, params);
    }

    /** Forms require the delivery's kind tag (wielded, hurled, lobbed, placed, placeable). */
    private static void form(AxisPool p, String id, int w, Set<String> requiresAny, Set<String> provides, String... nouns) {
        p.add(new AxisEntry(id, AxisType.FORM, w, Rarity.COMMON, provides, requiresAny, none(), List.of(nouns))
                .withConjure(FormSpec.of("", "").looking("", "relicforge:form." + id, ""))); // P6: its own sound
    }

    /** Roles carry their tag ("role:active"...) and nothing else; they're rolled first. */
    private static void role(AxisPool p, String id, int w) {
        p.add(new AxisEntry(id, AxisType.ROLE, w, Rarity.COMMON, tags("role:" + id), none(), none(), List.of()));
    }

    /** A boon: tagged boon, its group, and physical when it's paid with Stamina. */
    private static void boon(AxisPool p, String id, int w, Rarity min, String group, boolean physical, String... nouns) {
        Set<String> provides = physical ? tags("boon", "boon:" + group, "physical_boon") : tags("boon", "boon:" + group);
        p.add(new AxisEntry(id, AxisType.BOON, w, min, provides, none(), none(), List.of(nouns)));
    }

    /** A trigger: tagged with its id; its words are the adjective a reactive relic is named with. */
    private static void trigger(AxisPool p, String id, int w, Rarity min, String... adjectives) {
        p.add(new AxisEntry(id, AxisType.TRIGGER, w, min, tags("trigger:" + id), none(), none(), List.of(adjectives)));
    }

    private static void element(AxisPool p, String id, String... adjectives) {
        p.add(new AxisEntry(id, AxisType.ELEMENT, 10, Rarity.COMMON, tags("element:" + id), none(), none(), List.of(adjectives)));
    }

    /** An element written as data (rf206, rf255), at its own weight. */
    private static void dataElement(AxisPool p, String id, int weight, ElementSpec spec, String... adjectives) {
        p.add(new AxisEntry(id, AxisType.ELEMENT, weight, Rarity.COMMON, tags("element:" + id), none(), none(), List.of(adjectives))
                .withElement(spec));
    }

    /**
     * The Manifest cornerstone (core.rite.ManifestRite): its delivery, and the entries that only matter beside a spirit:
     * the in_sync payload (more of a hit on what your spirit just struck, or you, for its blow), the remote motif
     * (with the spirit away from your side, powers leave from where it stands) and the automatic modifier (the spirit
     * fights alone and farther out, but can't be steered; it only rolls on a Manifest relic).
     */
    private static void manifest(AxisPool pool) {
        delivery(pool, com.jams.relicforge.core.rite.ManifestRite.DELIVERY, 3, Rarity.RARE,
                tags("rite_cast", "manifest", "rite:" + com.jams.relicforge.core.rite.ManifestRite.ID), "Stand", "Spirit", "Manifest");
        composed(pool, "in_sync", 3, tags("damage"), tags("projectile", "touch", "channel", "manifest", "melee", "missile"), tags("self_only"),
                fx("in_sync", "share", 0.6));
        pool.add(new AxisEntry("remote", AxisType.MOTIF, 3, Rarity.COMMON, none(), tags("projectile", "channel", "ground", "area", "missile"),
                tags("self_only", "centered", "conjured", "rite_cast", "toggle", "touch", "dash", "blink"), List.of("of Proxies", "of the Far Hand")));
        modifier(pool, "automatic", 5, none(), tags("manifest"));
    }

    /**
     * Looking-Glass (cornerstone, 2026-10-19; core.rite.LookingGlassRite): a delivery whose cast steps you into the
     * mirror world, and its supporting entries. Last, so every earlier entry keeps its order.
     */
    private static void lookingGlass(AxisPool pool) {
        delivery(pool, com.jams.relicforge.core.rite.LookingGlassRite.DELIVERY, 3, Rarity.RARE,
                tags("rite_cast", "mirror", "self_only", "mobility", "rite:looking_glass"), "Glass", "Mirror", "Reflection");
        // Anyone's payload: what it hits is pushed halfway into the glass (slowed, its blows weaker; a Looking-Glass relic pulls it from farther).
        pool.add(new AxisEntry("reflect", AxisType.PAYLOAD, 3, Rarity.RARE, tags("control", "exotic"), none(), tags("self_only"), List.of(),
                List.of(fx("reflect", "seconds", 4)), List.of(), ""));
        // Your casts reach out of the glass; you stay half again as long.
        pool.add(new AxisEntry(com.jams.relicforge.core.rite.LookingGlassRite.THROUGH, AxisType.MOTIF, 10, Rarity.FABLED, none(),
                tags("mirror"), none(), List.of("of the Other Side", "of Reflections")));
        modifier(pool, com.jams.relicforge.core.rite.LookingGlassRite.SILVERED, 8, none(), tags("mirror"));
    }
}
