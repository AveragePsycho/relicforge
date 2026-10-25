package com.jams.relicforge.core.axis;

import com.jams.relicforge.core.cast.DeliverySpec;
import com.jams.relicforge.core.cast.ProjectileSpec.Tweak;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.compose.ProfileModifier;
import com.jams.relicforge.core.conjure.FormSpec;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.role.Boons;
import com.jams.relicforge.core.role.TriggerSpec;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * rf281: the Backrooms floor stock (backrooms/floor-relics/floor-relics-design.md; Jams's answers 89C to 95A). Each of the
 * eight levels owns fourteen entries with the origin "relicforge:floor/&lt;level&gt;" (core.axis.Provenance#floorOf): twelve its
 * ordinary Facsimiles carry and cast (two conjured forms, a delivery, three payloads, three motifs, a boon, a trigger and a
 * modifier), and two player-only "finds" that only Lost Property holds (core.backrooms.FloorStock lists them). None rolls
 * anywhere else; a floor's Department Head may roll them around its own entries (94A).
 */
final class FloorEntries {
    private FloorEntries() {}

    /** Payloads that land where the power did, as DefaultAxisPool#landed. */
    private static final Set<String> LANDING = Set.of("area", "zone", "projectile", "missile", "ground");
    private static final Set<String> NOT_LANDING = Set.of("self_only", "centered", "toggle", "channel");
    /** Payloads on what the power hits. */
    private static final Set<String> ON_TARGET = Set.of("self_only", "toggle", "channel");
    /** Payloads on the caster. */
    private static final Set<String> NO_PULSE = Set.of("toggle", "channel");
    /** P7b: the floors a lent slick may lie on (the Backrooms' and the overworld's), as the Pool Rooms Head's Wet Floor's. */
    private static final List<String> FLOORS = List.of("#minecraft:dirt", "#minecraft:sand", "#minecraft:base_stone_overworld", "minecraft:gravel",
            "#minecraft:planks", "#minecraft:wool", "#minecraft:terracotta", "relicforge:parkade_floor", "relicforge:pool_tile", "relicforge:mall_tile",
            "relicforge:backrooms_carpet", "relicforge:backrooms_concrete");

    static void add(AxisPool pool) {
        lobby(pool, Provenance.floorOf("relicforge:lobby"));
        parkade(pool, Provenance.floorOf("relicforge:parkade"));
        boilerRooms(pool, Provenance.floorOf("relicforge:boiler_rooms"));
        poolRooms(pool, Provenance.floorOf("relicforge:pool_rooms"));
        mall(pool, Provenance.floorOf("relicforge:mall"));
        hotel(pool, Provenance.floorOf("relicforge:hotel"));
        school(pool, Provenance.floorOf("relicforge:school"));
        library(pool, Provenance.floorOf("relicforge:library"));
    }

    // --- Level 0, the Lobby: the hum, the yellow, the damp, the halls that go on --------------------------------

    private static void lobby(AxisPool p, String o) {
        // A fluorescent tube thrown end over end: it bursts in a pop of glass.
        form(p, o, "light_tube", 4, Set.of("hurled"), Set.of("missile", "reach"), FormSpec.of("javelin", "", "share", 0.6, "charges", grow("base", 3, "per_tier", 0.25))
                .looking("", "relicforge:form.light_tube", "tumble"), "Light Tube", "Fluorescent", "Tube");
        shot(p, AxisType.FORM, "light_tube", Tweak.sets("look", "spear", "speed", 2.0, "gravity", 0.025));
        // A sodden mop swung wide.
        form(p, o, "wet_mop", 4, Set.of("wielded"), Set.of("melee", "focus"), FormSpec.of("staff", "cleave", "damage", 4, "speed", 1.35)
                .looking("", "relicforge:form.wet_mop", ""), "Wet Mop", "Mop", "Swab");
        // One long straight shot down the corridor: a line of humming tube-light that hits harder the further it reaches
        // (P7b, the "hall" look; DeliveryRules.hallScale).
        p.add(new AxisEntry("endless_hall", AxisType.DELIVERY, 4, Rarity.COMMON, Set.of("projectile"), Set.of(), Set.of(),
                List.of("Endless Hall", "Corridor", "Long Hall")).withSettings(DeliverySpec.of("ray", "hall", "range", 40, "cooldown", 3, "targets", 1))
                .withOrigin(o));
        payload(p, o, "live_outlet", 4, Set.of("control", "damage"), Set.of(), ON_TARGET,
                fx("stun", "seconds", 0.75), fx("damage", "share", 0.3), fx("prop", "prop", "outlet_spark"));
        // P7b: a tile drops out of the ceiling onto it, landing 0.4 s on.
        payload(p, o, "falling_tile", 4, Set.of("control", "debuff"), Set.of(), ON_TARGET, fx("prop", "prop", "ceiling_tile"),
                fx("later", "seconds", 0.4, "effects", List.of(fx("damage", "share", 0.25),
                        fx("mob_effect", "effect", "minecraft:slowness", "seconds", 3, "amplifier", 0), fx("confuse", "seconds", 1))));
        payload(p, o, "almond_water", 3, Set.of("support"), Set.of(), NO_PULSE,
                fx("heal", "share", 0.2, "target", "self"), fx("cleanse", "target", "self"),
                fx("mob_effect", "effect", "minecraft:saturation", "seconds", 0.05, "amplifier", 0, "target", "self"), fx("prop", "prop", "almond_water", "target", "self"));
        motif(p, o, "fluorescent", 4, Set.of(), Set.of(), new String[]{"of the Fluorescents", "of the Hum"},
                MotifRule.of("cast", ordered("light_above", 11, "world", "!open_sky"), fx("power", "multiplier", 1.25), fx("refund", "share", 0.15)));
        motif(p, o, "out_of_order", 3, Set.of(), NO_PULSE, new String[]{"Out of Order", "of the Broken Machine"},
                MotifRule.of("cast", Map.of("chance", 0.15), fx("power", "multiplier", 0.7), fx("refund", "share", 1)));
        motif(p, o, "buzzing", 3, Set.of(), NO_PULSE, new String[]{"of Buzzing", "of the Ballast"},
                MotifRule.of("cast", Map.of("every", 3), fx("area", "radius", 4, "effects", List.of(fx("confuse", "seconds", 1.5)))));
        boon(p, o, "acclimatised", 4, Boons.Group.STANCE, List.of(),
                List.of(MotifRule.of("interval", Map.of("seconds", 10), fx("cleanse", "target", "self"))), "Acclimatised", "Used to It");
        trigger(p, o, "flicker", 3, TriggerSpec.of("interval", "", Map.of("light_below", 5), "every", 6).withCue("void"),
                "Flickering", "Buzzing", "Failing");
        tweaked(p, o, "long_hallway", 4, Set.of("twin:reach"), Set.of("angled", "area"), Set.of("twin:reach"),
                ProfileModifier.multiply("range", 1.5, null), ProfileModifier.multiply("radius", 0.7, null), ProfileModifier.multiply("angle", 0.7, null));
        // Finds (Lost Property only).
        boon(p, o, "exit_sign", 3, Rarity.UNCOMMON, Boons.Group.SENSES, List.of(),
                List.of(MotifRule.of("interval", Map.of("seconds", 20), fx("reveal", "what", "blocks", "radius", 16, "seconds", 4,
                        "blocks", List.of("#minecraft:doors", "relicforge:office_door", "relicforge:hotel_room_door"), "target", "self"))),
                "Exit Sign", "Way Out");
        find(p, o, "lookalikes", Set.of("defense", "exotic"), fx("images", "count", 3, "seconds", 10, "target", "self"));
    }

    // --- The Parkade: sodium light, concrete, bays, a ticket for everything --------------------------------------

    private static void parkade(AxisPool p, String o) {
        form(p, o, "wheel_clamp", 4, Set.of("placed"), Set.of("control"), FormSpec.of("snare", "jaws", "charges", grow("base", 2, "per_tier", 0.25), "share", 1.0, "lifetime", 90)
                .looking("", "relicforge:form.wheel_clamp", ""), "Wheel Clamp", "Boot", "Clamp");
        form(p, o, "tyre_iron", 4, Set.of("wielded"), Set.of("melee", "heavy"), FormSpec.of("mace", "crush", "damage", 6.5, "speed", 1.15)
                .looking("", "relicforge:form.tyre_iron", ""), "Tyre Iron", "Wheel Brace", "Lug Wrench");
        p.add(new AxisEntry("sodium_lamp", AxisType.DELIVERY, 4, Rarity.COMMON, Set.of("channel"), Set.of(), Set.of(),
                List.of("Sodium Lamp", "Streetlight", "Glare")).withSettings(DeliverySpec.of("beam", "sodium", "range", 16)).withOrigin(o));
        payload(p, o, "sodium_light", 4, Set.of("debuff"), Set.of(), ON_TARGET,
                fx("mob_effect", "effect", "minecraft:glowing", "seconds", 8, "amplifier", 0), fx("vulnerable", "seconds", 4, "amplifier", 0),
                fx("prop", "prop", "sodium_halo"));
        payload(p, o, "fender_bender", 4, Set.of("control"), Set.of(), ON_TARGET,
                fx("knockback", "strength", 1.4), fx("shred", "seconds", 3, "amplifier", 0),
                fx("mob_effect", "effect", "minecraft:slowness", "seconds", 2, "amplifier", 0), fx("prop", "prop", "fender_bender"));
        // P7b: it leaves a real slick (lent oil underfoot that skids, effect.LentBlocks), and what's in it burns.
        payload(p, o, "oil_slick", 3, Set.of("control", "zone"), LANDING, NOT_LANDING,
                fx("area", "radius", 3, "effects", List.of(fx("mob_effect", "effect", "minecraft:slowness", "seconds", 3, "amplifier", 1),
                        fx("ignite", "seconds", 3))),
                fx("set_block", "block", "relicforge:oil_slick", "shape", "floor", "radius", 2, "replace", FLOORS, "seconds", 4),
                fx("prop", "prop", "oil_splash"));
        motif(p, o, "double_parked", 4, Set.of(), NO_PULSE, new String[]{"Double-Parked", "of the Second Bay"},
                MotifRule.of("cast", Map.of("every", 2), fx("power", "multiplier", 1.3)));
        motif(p, o, "hit_and_run", 4, Set.of("damage"), Set.of(), new String[]{"of Hit and Run", "of the Getaway"},
                MotifRule.of("hit", Map.of("self", "sprinting"), fx("hit_power", "multiplier", 1.2)),
                MotifRule.of("kill", Map.of("self", "sprinting"), fx("mob_effect", "effect", "minecraft:speed", "seconds", 3, "amplifier", 1,
                        "target", "self")));
        motif(p, o, "ticketed", 3, Set.of("damage"), Set.of(), new String[]{"of the Ticket", "of the Fine"},
                MotifRule.of("hit", Map.of("target_effect", "relicforge:marked"), fx("hit_power", "multiplier", 1.3)));
        boon(p, o, "spare_tyre", 4, Boons.Group.STANCE, List.of(),
                List.of(MotifRule.of("interval", ordered("seconds", 30, "health_below", 0.5),
                        fx("mob_effect", "effect", "minecraft:absorption", "seconds", 10, "amplifier", 1, "target", "self"))),
                "Spare Tyre", "Spare");
        trigger(p, o, "proximity_sensor", 3, TriggerSpec.of("struck", "", Map.of("distance_below", 2.0)).withCue("storm"),
                "Alarmed", "Sensing", "Beeping");
        tweaked(p, o, "compact", 4, Set.of("cost_down", "twin:cheaper"), Set.of("area", "zone", "centered"),
                Set.of("cost_up", "twin:cheaper"),
                ProfileModifier.multiply("radius", 0.75, null), ProfileModifier.multiply("cost", 0.8, null), ProfileModifier.multiply("cooldown", 0.85, null));
        find(p, o, "cctv", Set.of("exotic"), fx("scry", "seconds", 8));
        find(p, o, "car_keys", Set.of("exotic"), fx("borrow", "seconds", 60));
    }

    // --- The Boiler Rooms: the processing plant, its hooks, belts, steam and the quota ---------------------------

    private static void boilerRooms(AxisPool p, String o) {
        form(p, o, "meat_hook", 4, Set.of("wielded"), Set.of("melee", "reach"), FormSpec.of("scythe", "hook", "damage", 6.5, "speed", 1.05,
                "reach", 1.0).looking("", "relicforge:form.meat_hook", ""), "Meat Hook", "Hook", "Gambrel");
        form(p, o, "saw_blade", 3, Set.of("wielded"), Set.of("projectile", "returning"), FormSpec.of("chakram", "")
                .looking("", "relicforge:form.saw_blade", ""), "Saw Blade", "Band Saw", "Disc");
        p.add(new AxisEntry("steam_line", AxisType.DELIVERY, 4, Rarity.COMMON, Set.of("area", "angled"), Set.of(), Set.of(),
                List.of("Steam Line", "Burst Pipe", "Vent")).withSettings(DeliverySpec.of("cone", "steam", "range", 7, "angle", 60))
                .withOrigin(o));
        payload(p, o, "tenderised", 4, Set.of("debuff"), Set.of(), ON_TARGET,
                fx("vulnerable", "seconds", 4, "amplifier", 1), fx("shred", "seconds", 4, "amplifier", 0), fx("prop", "prop", "tenderiser"));
        payload(p, o, "shrink_wrapped", 4, Set.of("control"), Set.of(), ON_TARGET,
                fx("root", "seconds", 2), fx("mob_effect", "effect", "minecraft:weakness", "seconds", 4, "amplifier", 0),
                fx("mob_effect", "effect", "minecraft:slowness", "seconds", 4, "amplifier", 0), fx("prop", "prop", "shrink_wrap"));
        payload(p, o, "on_the_hook", 3, Set.of("control"), Set.of(), ON_TARGET,
                fx("pull", "strength", 1.0), fx("shred", "seconds", 3, "amplifier", 0),
                fx("mob_effect", "effect", "minecraft:slowness", "seconds", 2, "amplifier", 0), fx("prop", "prop", "meat_hook"));
        motif(p, o, "piecework", 4, Set.of("damage"), Set.of(), new String[]{"of Piecework", "of the Line"},
                MotifRule.of("kill", Map.of(), fx("crescendo", "per", 0.06, "max", 0.3, "window", 600)));
        motif(p, o, "hazard_pay", 3, Set.of(), NO_PULSE, new String[]{"of Hazard Pay", "of the Danger Money"},
                MotifRule.of("cast", Map.of("health_below", 0.5), fx("refund", "share", 0.3)));
        motif(p, o, "firebox", 3, Set.of(), Set.of(), new String[]{"of the Firebox", "of the Furnace Mouth"},
                MotifRule.of("cast", Map.of("self", "burning"), fx("power", "multiplier", 1.3)));
        boon(p, o, "steel_toes", 4, Boons.Group.STANCE,
                List.of(fx("attribute", "attribute", "minecraft:generic.knockback_resistance", "amount", 0.3, "target", "self", "scales", List.of("amount")),
                        fx("resist", "damage", List.of("fall"), "share", 0.25, "target", "self", "scales", List.of("share"))),
                List.of(), "Steel Toes", "Toecaps");
        trigger(p, o, "pressure_gauge", 3, TriggerSpec.of("struck", "", Map.of("chance", 0.25), "cooldown", 2).withCue("inferno"),
                "Pressurised", "Overpressured", "Venting");
        tweaked(p, o, "assembly_line", 4, Set.of("twin:quick"), Set.of("damage"), Set.of("twin:quick"),
                ProfileModifier.multiply("cooldown", 0.75, null), ProfileModifier.multiply("damage", 0.85, null), ProfileModifier.multiply("cost", 1.1, null));
        find(p, o, "hi_vis", Set.of("buff", "defense"),
                fx("enchant", "enchantment", "minecraft:blast_protection", "level", 2, "seconds", 60, "slot", "armor", "target", "self"));
        find(p, o, "maintenance", Set.of("support"), fx("repair", "share", 0.03, "slot", "armor", "target", "self"));
    }

    // --- The Pool Rooms: white tile, chlorine, the echo, the deep end ---------------------------------------------

    private static void poolRooms(AxisPool p, String o) {
        form(p, o, "pool_skimmer", 4, Set.of("wielded"), Set.of("melee", "reach"), FormSpec.of("halberd", "reap", "damage", 7, "speed", 0.95)
                .looking("", "relicforge:form.pool_skimmer", ""), "Pool Skimmer", "Skimmer", "Net Pole");
        form(p, o, "life_ring", 3, Set.of("wielded"), Set.of("projectile", "returning"), FormSpec.of("chakram", "")
                .looking("", "relicforge:form.life_ring", ""), "Life Ring", "Lifebuoy", "Float");
        p.add(new AxisEntry("wave_machine", AxisType.DELIVERY, 4, Rarity.COMMON, Set.of("area", "centered"), Set.of(), Set.of(),
                List.of("Wave Machine", "Wave Pool", "Swell")).withSettings(DeliverySpec.of("around", "wave", "radius", 4, "cooldown", 4)).withOrigin(o));
        payload(p, o, "cannonball", 4, Set.of("control", "zone"), LANDING, NOT_LANDING,
                fx("area", "radius", 3, "effects", List.of(fx("knockback", "strength", 0.9),
                        fx("mob_effect", "effect", "minecraft:slowness", "seconds", 2, "amplifier", 0))), fx("prop", "prop", "cannonball"));
        payload(p, o, "aquamarine", 3, Set.of("debuff", "buff"), Set.of(), ON_TARGET,
                fx("mob_effect", "effect", "minecraft:glowing", "seconds", 6, "amplifier", 0),
                fx("mob_effect", "effect", "minecraft:water_breathing", "seconds", 10, "amplifier", 0, "target", "self"),
                fx("mob_effect", "effect", "minecraft:dolphins_grace", "seconds", 10, "amplifier", 0, "target", "self"), fx("prop", "prop", "aquamarine"));
        payload(p, o, "cold_plunge", 4, Set.of("control"), Set.of(), ON_TARGET,
                fx("mob_effect", "effect", "minecraft:slowness", "seconds", 2, "amplifier", 2),
                fx("mob_effect", "effect", "minecraft:mining_fatigue", "seconds", 4, "amplifier", 0), fx("prop", "prop", "cold_plunge"));
        motif(p, o, "slippery_when_wet", 4, Set.of("damage"), Set.of(), new String[]{"Slippery When Wet", "of the Wet Tile"},
                MotifRule.of("hit", Map.of("target", List.of("wet", "in_water")), fx("hit_power", "multiplier", 1.25),
                        fx("mob_effect", "effect", "minecraft:slowness", "seconds", 2, "amplifier", 0)));
        motif(p, o, "lap_count", 3, Set.of(), NO_PULSE, new String[]{"of the Lap Count", "of Lengths"},
                MotifRule.of("cast", Map.of("every", 4), fx("refund", "share", 1)));
        motif(p, o, "splash_zone", 3, Set.of("damage"), Set.of(), new String[]{"of the Splash Zone", "of the Wave"},
                MotifRule.of("hit", Map.of(), fx("area", "radius", 2, "effects", List.of(fx("knockback", "strength", 0.3),
                        fx("mob_effect", "effect", "minecraft:slowness", "seconds", 1, "amplifier", 0)))));
        boon(p, o, "lido", 4, Boons.Group.STANCE, List.of(),
                List.of(MotifRule.of("interval", ordered("seconds", 4, "self", "in_water"),
                        fx("mob_effect", "effect", "minecraft:regeneration", "seconds", 5, "amplifier", 0, "target", "self"),
                        fx("mob_effect", "effect", "minecraft:dolphins_grace", "seconds", 5, "amplifier", 0, "target", "self"))),
                "Lido", "Swimmer");
        trigger(p, o, "echo_chamber", 3, TriggerSpec.of("struck", "source", Map.of("distance_above", 6.0)).withCue("tide"),
                "Echoing", "Resounding", "Answering");
        tweaked(p, o, "olympic_size", 4, Set.of("twin:reach"), Set.of(), Set.of("twin:reach"),
                ProfileModifier.multiply("range", 1.25, null), ProfileModifier.multiply("cooldown", 0.9, null), ProfileModifier.multiply("cost", 1.15, null));
        boon(p, o, "goggles", 3, Rarity.UNCOMMON, Boons.Group.SENSES, List.of(),
                List.of(MotifRule.of("interval", ordered("seconds", 4, "self", "underwater"),
                        fx("reveal", "what", "creatures", "radius", 24, "seconds", 5, "target", "self"),
                        fx("mob_effect", "effect", "minecraft:night_vision", "seconds", 15, "amplifier", 0, "target", "self"))),
                "Goggles", "Swim Goggles");
        find(p, o, "dolphin_kick", Set.of("exotic"),
                fx("shape", "entity", "minecraft:dolphin", "seconds", 20, "ignored_by", List.of("minecraft:guardian", "minecraft:drowned"),
                        "target", "self"));
    }

    // --- The Mall: shops, the food court, muzak and the mannequins ------------------------------------------------

    private static void mall(AxisPool p, String o) {
        form(p, o, "mannequin_arm", 4, Set.of("wielded"), Set.of("melee", "heavy"), FormSpec.of("hammer", "shockwave", "damage", 7.5, "speed", 0.95)
                .looking("", "relicforge:form.mannequin_arm", ""), "Mannequin Arm", "Display Arm", "Limb");
        // P7b: it comes down as real shop shutters (the Mall Head's Closing Time's), not the element's stone.
        form(p, o, "roller_shutter", 3, Set.of("placeable"), Set.of("bulwark"), FormSpec.of("barricade", "")
                .looking("", "relicforge:form.roller_shutter", "").raising("relicforge:shop_shutter"), "Roller Shutter", "Shutter", "Grille");
        p.add(new AxisEntry("pa_system", AxisType.DELIVERY, 4, Rarity.COMMON, Set.of("area", "centered"), Set.of(), Set.of(),
                List.of("PA System", "Tannoy", "Announcement")).withSettings(DeliverySpec.of("around", "tannoy", "radius", 5.5, "cooldown", 4.5)).withOrigin(o));
        payload(p, o, "muzak", 3, Set.of("control", "zone"), LANDING, NOT_LANDING,
                fx("area", "radius", 4, "effects", List.of(fx("time_slow", "seconds", 2))), fx("prop", "prop", "muzak"));
        // P7b: a bite to keep you going (mended over a while) rather than Almond Water's sip twice over.
        payload(p, o, "free_sample", 4, Set.of("support"), Set.of(), NO_PULSE,
                fx("mend", "share", 0.25, "seconds", 6, "target", "self"),
                fx("mob_effect", "effect", "minecraft:saturation", "seconds", 0.05, "amplifier", 0, "target", "self"), fx("prop", "prop", "free_sample", "target", "self"));
        payload(p, o, "posed", 4, Set.of("control"), Set.of(), ON_TARGET, fx("stun", "seconds", 1.2), fx("prop", "prop", "posed"));
        motif(p, o, "buy_one_get_one", 3, Set.of(), Set.of("blink", "channel", "conjured", "dash", "rite_cast", "self_only", "toggle", "touch"),
                new String[]{"Buy One Get One", "of the Offer"},
                MotifRule.of("cast", Map.of("chance", 0.2), fx("afterimage", "delay", 6, "power", 1.0)));
        motif(p, o, "loyalty_card", 4, Set.of(), NO_PULSE, new String[]{"of the Loyalty Card", "of the Stamp Card"},
                MotifRule.of("cast", Map.of("every", 10), fx("power", "multiplier", 1.5), fx("refund", "share", 1)));
        motif(p, o, "second_helping", 4, Set.of("damage"), Set.of(), new String[]{"of Second Helpings", "of the Food Court"},
                MotifRule.of("kill", Map.of(), fx("mend", "share", 0.15, "seconds", 4, "target", "self")));
        boon(p, o, "food_court", 4, Boons.Group.STANCE, List.of(),
                List.of(MotifRule.of("interval", Map.of("seconds", 45),
                        fx("mob_effect", "effect", "minecraft:saturation", "seconds", 0.2, "amplifier", 0, "target", "self"))),
                "Food Court", "Snack");
        trigger(p, o, "price_check", 3, TriggerSpec.of("hit", "", Map.of("target", "full_health")).withCue("sun"),
                "Price-Checked", "Tagged", "Scanned");
        tweaked(p, o, "markdown", 4, Set.of("cost_down", "twin:cheaper"),
                Set.of("projectile", "channel", "area", "ground", "blink", "dash"), Set.of("cost_up", "twin:cheaper"), ProfileModifier.multiply("cost", 0.75, null), ProfileModifier.multiply("range", 0.75, null));
        boon(p, o, "window_shopping", 3, Rarity.UNCOMMON, Boons.Group.SENSES, List.of(),
                List.of(MotifRule.of("interval", Map.of("seconds", 15), fx("reveal", "what", "blocks", "radius", 16, "seconds", 4,
                        "blocks", List.of("minecraft:chest", "minecraft:trapped_chest", "minecraft:barrel", "#minecraft:shulker_boxes"),
                        "target", "self"))),
                "Window Shopping", "Browsing");
        find(p, o, "gift_wrap", Set.of("buff"),
                fx("enchant", "enchantment", "minecraft:looting", "level", 2, "seconds", 60, "target", "self"));
    }

    // --- The Hotel: numbered doors, the minibar, the night desk -----------------------------------------------------

    private static void hotel(AxisPool p, String o) {
        form(p, o, "room_key", 4, Set.of("hurled"), Set.of("missile"), FormSpec.of("javelin", "", "charges", grow("base", 3, "per_tier", 0.25),
                "share", 0.3).looking("", "relicforge:form.room_key", "flat"), "Room Key", "Key Fob", "Keys");
        shot(p, AxisType.FORM, "room_key", Tweak.sets("look", "spear", "speed", 2.4, "gravity", 0.02, "count", 2, "spread", 5));
        form(p, o, "service_bell", 3, Set.of("placed"), Set.of("centered", "pulsing"), FormSpec.of("totem", "")
                .looking("", "relicforge:form.service_bell", ""), "Service Bell", "Desk Bell", "Bell");
        p.add(new AxisEntry("peephole", AxisType.DELIVERY, 4, Rarity.COMMON, Set.of("channel"), Set.of(), Set.of(),
                List.of("Peephole", "Spyhole", "Door Viewer")).withSettings(DeliverySpec.of("beam", "peephole", "range", 24)).withOrigin(o));
        payload(p, o, "room_217", 3, Set.of("control", "debuff"), Set.of(), ON_TARGET,
                fx("fear", "seconds", 3), fx("mob_effect", "effect", "minecraft:darkness", "seconds", 3, "amplifier", 0), fx("prop", "prop", "room_217"));
        payload(p, o, "minibar", 3, Set.of("buff"), Set.of(), NO_PULSE,
                fx("mob_effect", "effect", "minecraft:regeneration", "seconds", 4, "amplifier", 0, "target", "self"),
                fx("mob_effect", "effect", "minecraft:strength", "seconds", 4, "amplifier", 0, "target", "self"),
                fx("self_damage", "share", 0.1, "target", "self"), fx("prop", "prop", "minibar", "target", "self"));
        payload(p, o, "sleepwalker", 4, Set.of("control"), Set.of(), ON_TARGET,
                fx("confuse", "seconds", 3), fx("mob_effect", "effect", "minecraft:slowness", "seconds", 3, "amplifier", 0), fx("prop", "prop", "sleepwalker"));
        motif(p, o, "complimentary", 4, Set.of(), NO_PULSE, new String[]{"Complimentary", "of the House"},
                MotifRule.of("cast", Map.of("still_for", 60), fx("refund", "share", 1)));
        motif(p, o, "night_audit", 3, Set.of(), NO_PULSE, new String[]{"of the Night Audit", "of the Night Desk"},
                MotifRule.of("cast", ordered("world", "night", "every", 4), fx("power", "multiplier", 2)));
        motif(p, o, "bed_and_breakfast", 3, Set.of(), Set.of(), new String[]{"of Bed and Breakfast", "of the Early Tray"},
                MotifRule.of("cast", Map.of("world", "dawn"), fx("power", "multiplier", 1.4), fx("refund", "share", 0.2)));
        boon(p, o, "nights_stay", 4, Boons.Group.STANCE, List.of(),
                List.of(MotifRule.of("interval", ordered("seconds", 4, "world", "night"),
                        fx("mob_effect", "effect", "minecraft:regeneration", "seconds", 5, "amplifier", 0, "target", "self"))),
                "Night's Stay", "Guest");
        trigger(p, o, "something_in_the_room", 3, TriggerSpec.of("interval", "nearest", ordered("foes_within", 6.0, "light_below", 7), "every", 15)
                .withCue("void"), "Uneasy", "Watched", "Unsleeping");
        tweaked(p, o, "suite", 4, Set.of("twin:wider"), Set.of("area", "zone"), Set.of("twin:wider"),
                ProfileModifier.multiply("radius", 1.4, null), ProfileModifier.multiply("cost", 1.25, null));
        find(p, o, "wake_up_call", Set.of("support", "exotic"), fx("revive", "radius", 6, "window", 60, "health", 0.3, "target", "self"));
        find(p, o, "guest_book", Set.of("exotic"), fx("reveal", "what", "players", "radius", 48, "seconds", 10, "target", "self"));
    }

    // --- The School: lockers, chalk, the bell, gym class --------------------------------------------------------------

    private static void school(AxisPool p, String o) {
        form(p, o, "geometry_compass", 4, Set.of("wielded"), Set.of("melee", "finesse"), FormSpec.of("dagger", "pin", "damage", 3, "speed", 2.0)
                .looking("", "relicforge:form.geometry_compass", ""), "Geometry Compass", "Compasses", "Divider");
        form(p, o, "metre_stick", 4, Set.of("wielded"), Set.of("melee", "finesse", "reach"), FormSpec.of("rapier", "thrust", "damage", 3.75, "speed", 1.85)
                .looking("", "relicforge:form.metre_stick", ""), "Metre Stick", "Ruler", "Rule");
        // P7b: three folded planes (one, and the "multi" tag's two more) glide out in a fan, sinking slowly and turning
        // gently after what they seek: dodgeable, unlike a ray.
        p.add(new AxisEntry("paper_planes", AxisType.DELIVERY, 4, Rarity.COMMON, Set.of("projectile", "missile", "multi"), Set.of(), Set.of(),
                List.of("Paper Planes", "Darts", "Folded Notes"))
                .withProjectile(Tweak.sets("look", "plane", "speed", 0.9, "gravity", 0.006, "drag", 0.985, "size", 0.15, "life", 2.5,
                        "count", 1, "spread", 12, "homing", 0.12, "share", 0.33))
                .withOrigin(o));
        payload(p, o, "chalk_outline", 4, Set.of("debuff"), Set.of(), ON_TARGET,
                fx("mark", "seconds", 6), fx("mob_effect", "effect", "minecraft:glowing", "seconds", 6, "amplifier", 0),
                fx("vulnerable", "seconds", 3, "amplifier", 0), fx("prop", "prop", "chalk_outline"));
        payload(p, o, "fire_drill", 3, Set.of("control", "zone"), LANDING, NOT_LANDING,
                fx("area", "radius", 5, "effects", List.of(fx("fear", "seconds", 2))),
                fx("mob_effect", "effect", "minecraft:speed", "seconds", 3, "amplifier", 0, "target", "self"), fx("prop", "prop", "fire_drill"));
        payload(p, o, "spitball", 4, Set.of("debuff"), Set.of(), ON_TARGET,
                fx("mob_effect", "effect", "minecraft:blindness", "seconds", 1, "amplifier", 0),
                fx("mob_effect", "effect", "minecraft:slowness", "seconds", 2, "amplifier", 0), fx("prop", "prop", "spitball"));
        motif(p, o, "gold_star", 4, Set.of("damage"), Set.of(), new String[]{"of the Gold Star", "of Top Marks"},
                MotifRule.of("crit", Map.of(), fx("hit_power", "multiplier", 1.25), fx("refund", "share", 0.25)));
        motif(p, o, "crowded_hallway", 3, Set.of(), Set.of(), new String[]{"of the Crowded Hallway", "of Changeover"},
                MotifRule.of("cast", Map.of("foes_within", 4.0), fx("power", "multiplier", 1.3)));
        motif(p, o, "report_card", 3, Set.of("stacks"), Set.of(), new String[]{"of the Report Card", "of Full Marks"},
                MotifRule.of("stacks_reached", Map.of(), fx("refund", "share", 1)));
        boon(p, o, "gym_kit", 4, Boons.Group.MOVEMENT,
                List.of(fx("mob_effect", "effect", "minecraft:jump_boost", "amplifier", 0, "target", "self"),
                        fx("attribute", "attribute", "minecraft:generic.movement_speed", "amount", 0.05, "operation", "multiply_total",
                                "target", "self", "scales", List.of("amount"))),
                List.of(), "Gym Kit", "PE Kit");
        trigger(p, o, "class_dismissed", 3, TriggerSpec.of("kill", "nearest", Map.of("foes_within", 8.0)).withCue("storm"),
                "Dismissed", "Bell-Rung", "Let Out");
        tweaked(p, o, "double_period", 3, Set.of(), Set.of("damage"), Set.of(), ProfileModifier.multiply("cooldown", 1.4, null),
                ProfileModifier.multiply("damage", 1.35, null), ProfileModifier.multiply("stack_duration", 1.5, null));
        find(p, o, "substitute", Set.of("defense", "exotic"), fx("decoy", "seconds", 12, "radius", 10, "hits", 3, "target", "self"));
        find(p, o, "lunch_money", Set.of("control"), fx("steal", "mode", "held", "chance", 0.6));
    }

    // --- The Library: dust, paper, the dome, the silence -----------------------------------------------------------------

    private static void library(AxisPool p, String o) {
        form(p, o, "hardback", 4, Set.of("wielded"), Set.of("defense", "guard", "melee"), FormSpec.of("shield", "")
                .looking("", "relicforge:form.hardback", ""), "Hardback", "Tome", "Folio");
        form(p, o, "bookend", 4, Set.of("wielded"), Set.of("melee", "heavy"), FormSpec.of("hammer", "crush", "damage", 7.5, "speed", 0.9)
                .looking("", "relicforge:form.bookend", ""), "Bookend", "Marble Bookend", "Paperweight");
        p.add(new AxisEntry("torn_pages", AxisType.DELIVERY, 4, Rarity.COMMON, Set.of("ground", "area"), Set.of(), Set.of(),
                List.of("Torn Pages", "Page Storm", "Leaves")).withSettings(DeliverySpec.of("area", "pages", "range", 18, "radius", 3))
                .withOrigin(o));
        payload(p, o, "paper_cut", 4, Set.of("debuff"), Set.of(), ON_TARGET,
                fx("shred", "seconds", 4, "amplifier", 0), fx("mob_effect", "effect", "minecraft:slowness", "seconds", 2, "amplifier", 0),
                fx("mob_effect", "effect", "minecraft:wither", "seconds", 3, "amplifier", 0), fx("prop", "prop", "paper_cut"));
        payload(p, o, "fine_print", 4, Set.of("debuff"), Set.of(), ON_TARGET,
                fx("mob_effect", "effect", "minecraft:weakness", "seconds", 6, "amplifier", 0), fx("mark", "seconds", 6), fx("prop", "prop", "fine_print"));
        payload(p, o, "bookmark", 3, Set.of("mobility"), Set.of(), NO_PULSE, fx("recall", "seconds", 6, "target", "self"), fx("prop", "prop", "bookmark", "target", "self"));
        motif(p, o, "restricted_section", 3, Set.of("damage"), Set.of(), new String[]{"of the Restricted Section", "of the Locked Stacks"},
                MotifRule.of("hit", Map.of("target", List.of("undead", "illager")), fx("hit_power", "multiplier", 1.3)),
                MotifRule.of("kill", Map.of("target", List.of("undead", "illager")), fx("refund", "share", 0.3)));
        motif(p, o, "shelved", 4, Set.of("damage"), Set.of(), new String[]{"of the Shelf", "of Reshelving"},
                MotifRule.of("kill", Map.of(), fx("mob_effect", "effect", "minecraft:resistance", "seconds", 6, "amplifier", 0, "target", "self")));
        motif(p, o, "paper_trail", 4, Set.of("damage"), Set.of(), new String[]{"of the Paper Trail", "of Records"},
                MotifRule.of("hit", Map.of("chance", 0.3), fx("mark", "seconds", 4)));
        boon(p, o, "reading_glasses", 4, Boons.Group.SENSES, List.of(),
                List.of(MotifRule.of("interval", ordered("seconds", 4, "self", "sneaking"),
                        fx("mob_effect", "effect", "minecraft:night_vision", "seconds", 15, "amplifier", 0, "target", "self"))),
                "Reading Glasses", "Spectacles");
        trigger(p, o, "dust_settles", 3, TriggerSpec.of("interval", "nearest", Map.of("light_below", 9), "every", 8).withCue("void"),
                "Settled", "Dusty", "Still");
        tweaked(p, o, "large_print", 4, Set.of("twin:wider"), Set.of(), Set.of("twin:wider"), ProfileModifier.multiply("radius", 1.25, null),
                ProfileModifier.multiply("range", 1.25, null), ProfileModifier.multiply("cooldown", 1.25, null));
        find(p, o, "index_card", Set.of("exotic"), fx("reveal", "what", "ores", "radius", 16, "seconds", 12, "target", "self"));
        find(p, o, "on_loan", Set.of("buff"),
                fx("enchant", "enchantment", "minecraft:efficiency", "level", 3, "seconds", 120, "target", "self"));
    }

    // --- builders ------------------------------------------------------------------------------------------------------

    private static void form(AxisPool p, String o, String id, int w, Set<String> requiresAny, Set<String> provides, FormSpec settings,
                             String... nouns) {
        p.add(new AxisEntry(id, AxisType.FORM, w, Rarity.COMMON, provides, requiresAny, Set.of(), List.of(nouns)).withConjure(settings)
                .withOrigin(o));
    }

    private static void shot(AxisPool p, AxisType axis, String id, Tweak t) {
        p.replace(p.require(axis, id).withProjectile(t));
    }

    private static void payload(AxisPool p, String o, String id, int w, Set<String> provides, Set<String> requiresAny, Set<String> excludes,
                                EffectSpec... effects) {
        p.add(new AxisEntry(id, AxisType.PAYLOAD, w, Rarity.COMMON, provides, requiresAny, excludes, List.of(), List.of(effects),
                List.of(), "").withOrigin(o));
    }

    /** A find: a player-only payload, Uncommon, on what the power hits or on its caster as its effect says. */
    private static void find(AxisPool p, String o, String id, Set<String> provides, EffectSpec effect) {
        // One that works only on what the power hits never rolls on a power that hits nothing else.
        Set<String> excludes = effect.target().equals("target") ? ON_TARGET : NO_PULSE;
        p.add(new AxisEntry(id, AxisType.PAYLOAD, 3, Rarity.UNCOMMON, provides, Set.of(), excludes, List.of(), List.of(effect),
                List.of(), "").withOrigin(o));
    }

    private static void motif(AxisPool p, String o, String id, int w, Set<String> requiresAny, Set<String> excludes, String[] phrases,
                              MotifRule... rules) {
        p.add(new AxisEntry(id, AxisType.MOTIF, w, Rarity.COMMON, Set.of(), requiresAny, excludes, List.of(phrases), List.of(),
                List.of(rules), "").withOrigin(o));
    }

    private static void boon(AxisPool p, String o, String id, int w, Boons.Group group, List<EffectSpec> held, List<MotifRule> rules,
                             String... nouns) {
        boon(p, o, id, w, Rarity.COMMON, group, held, rules, nouns);
    }

    /** A boon at {@code rarity}: the finds that are boons are Uncommon, like every other find. */
    private static void boon(AxisPool p, String o, String id, int w, Rarity rarity, Boons.Group group, List<EffectSpec> held,
                             List<MotifRule> rules, String... nouns) {
        String g = group.name().toLowerCase(java.util.Locale.ROOT);
        p.add(new AxisEntry(id, AxisType.BOON, w, rarity, Set.of("boon", "boon:" + g), Set.of(), Set.of(), List.of(nouns), held,
                rules, "").withOrigin(o));
    }

    private static void trigger(AxisPool p, String o, String id, int w, TriggerSpec settings, String... adjectives) {
        p.add(new AxisEntry(id, AxisType.TRIGGER, w, Rarity.COMMON, Set.of("trigger:" + id), Set.of(), Set.of(), List.of(adjectives))
                .withTrigger(settings).withOrigin(o));
    }

    /**
     * A modifier of number changes. P7a: each needs the stat it cuts (so its price is never free) and carries the "twin:" tag
     * of the built-in that does the same, so a relic never stacks both (DefaultAxisPool, rf259).
     */
    private static void tweaked(AxisPool p, String o, String id, int w, Set<String> provides, Set<String> requiresAny,
                                Set<String> excludes, ProfileModifier... tweaks) {
        p.add(new AxisEntry(id, AxisType.MODIFIER, w, Rarity.COMMON, provides, requiresAny, excludes, List.of())
                .withTweaks(List.of(tweaks)).withOrigin(o));
    }

    private static EffectSpec fx(String type, Object... params) {
        return EffectSpec.of(type, params);
    }

    private static Map<String, Object> ordered(Object... kv) {
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) out.put((String) kv[i], kv[i + 1]);
        return out;
    }

    private static Map<String, Object> grow(Object... kv) {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put((String) kv[i], ((Number) kv[i + 1]).doubleValue());
        return m;
    }
}
