package com.jams.relicforge.core.axis;

import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.conjure.FormSpec;
import com.jams.relicforge.core.relic.Rarity;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Nether/End expansion step 7 (design 5.1): the Plenum's and the Interstice's relic entries. Ordinary entries (no origin),
 * so they roll anywhere and canon powers can still come of them; their motifs wake at home (the Plenum near a Main, a
 * trip through the glue). Added last to the built-in pool, so every earlier entry keeps its roll order.
 * <ul>
 *   <li>Plenum: payload {@code slag} (spatter that hardens into a lump where it lands); forms {@code vent} (a jet
 *       under whatever steps on it), {@code pipe_run} (a run of Mainsteel plate stood up), {@code valve} (a valve that
 *       vents round itself); motifs {@code plant_bred} (stronger in the Nether, more so by a Main) and
 *       {@code pressure} (stronger the longer the relic was left alone).</li>
 *   <li>Interstice: payloads {@code splice} (what it strikes shares its wounds with whatever else you splice),
 *       {@code stitch} (pinned to the ground with staples) and {@code slip} (a few blocks on, through walls, never into
 *       a claim); forms {@code strand} (a walkable span) and {@code strand_knot} (a thrown knot that pulls everything
 *       near it together); motifs {@code in_transit} (stronger just after any teleport or gate trip) and {@code taut}
 *       (stronger the farther off the target).</li>
 * </ul>
 * Scald and overpressure, the plant's other two (5.1), were already the Boiler Rooms' own (rf282).
 */
public final class NetherEndEntries {
    private NetherEndEntries() {}

    public static void add(AxisPool pool) {
        // --- the Plenum ---------------------------------------------------------------------------------------
        pool.add(new AxisEntry("slag", AxisType.PAYLOAD, 5, Rarity.UNCOMMON, Set.of("damage", "earthwork"), Set.of(),
                Set.of("self_only", "toggle", "channel"), List.of("Slagging", "Clinkered"),
                List.of(fx("damage", "share", 0.5), fx("ignite", "seconds", 2), fx("prop", "prop", "slag"),
                        fx("set_block", "block", "minecraft:magma_block", "shape", "spot", "seconds", 4, "target", "point"),
                        fx("later", "seconds", 4, "effects", List.of(
                                fx("set_block", "block", "minecraft:blackstone", "shape", "spot", "seconds", 12, "target", "point")))),
                List.of(), ""));
        dataForm(pool, "vent", 4, Rarity.UNCOMMON, Set.of("placed"), Set.of("volatile"),
                FormSpec.of("mine", "", "charges", 3, "share", 0.8, "lifetime", 45).looking("", "relicforge:form.vent", ""),
                "Vent", "Steam Vent", "Blowhole");
        dataForm(pool, "pipe_run", 3, Rarity.COMMON, Set.of("placeable"), Set.of("bulwark"),
                FormSpec.of("barricade", "").looking("", "relicforge:form.pipe_run", "").raising("relicforge:mainsteel_plate"),
                "Pipe Run", "Pipework", "Manifold");
        dataForm(pool, "valve", 3, Rarity.UNCOMMON, Set.of("placed"), Set.of("centered", "pulsing"),
                FormSpec.of("totem", "").looking("", "relicforge:form.valve", ""), "Valve", "Stopcock", "Relief Valve");
        pool.add(new AxisEntry("plant_bred", AxisType.MOTIF, 4, Rarity.COMMON, Set.of(), Set.of(), Set.of(),
                List.of("of the Plant", "Plant-Bred", "of the Mains"), List.of(),
                List.of(MotifRule.of("cast", Map.of("dimension", "minecraft:the_nether"), fx("power", "multiplier", 1.2)),
                        MotifRule.of("cast", Map.of("world", "plant"), fx("power", "multiplier", 1.2))), ""));
        pool.add(new AxisEntry("pressure", AxisType.MOTIF, 4, Rarity.UNCOMMON, Set.of(), Set.of(), Set.of("toggle", "channel"),
                List.of("of Pressure", "of the Held Line"), List.of(),
                List.of(MotifRule.of("cast", Map.of("idle_for", 8), fx("power", "multiplier", 1.25)),
                        MotifRule.of("cast", Map.of("idle_for", 20), fx("power", "multiplier", 1.25),
                                fx("area", "radius", 3, "target", "self", "effects",
                                        List.of(fx("damage", "share", 0.3, "type", "steam"), fx("knockback", "strength", 1.0))))), ""));

        // --- the Interstice -----------------------------------------------------------------------------------
        pool.add(new AxisEntry("splice", AxisType.PAYLOAD, 4, Rarity.UNCOMMON, Set.of("damage", "exotic"), Set.of(),
                Set.of("self_only", "area", "centered", "zone", "toggle", "channel"), List.of("Splicing", "Spliced"),
                List.of(fx("damage", "share", 0.4), fx("link", "mode", "echo", "share", 0.5, "seconds", 8)), List.of(), ""));
        pool.add(new AxisEntry("stitch", AxisType.PAYLOAD, 5, Rarity.COMMON, Set.of("control"), Set.of(),
                Set.of("self_only", "toggle", "channel"), List.of("Stitching", "Stapled"),
                List.of(fx("damage", "share", 0.35), fx("root", "seconds", 1.5), fx("prop", "prop", "staples")), List.of(), ""));
        pool.add(new AxisEntry("slip", AxisType.PAYLOAD, 3, Rarity.UNCOMMON, Set.of("mobility", "exotic"), Set.of("self_only"),
                Set.of("channel", "toggle"), List.of("Slipping", "Unbound"),
                List.of(fx("teleport", "to", "through", "target", "self")), List.of(), ""));
        dataForm(pool, "strand", 4, Rarity.COMMON, Set.of("placeable"), Set.of("mobility"),
                FormSpec.of("bridge", "").looking("", "relicforge:form.strand", ""), "Strand", "Span", "Cable");
        dataForm(pool, "strand_knot", 3, Rarity.UNCOMMON, Set.of("lobbed"), Set.of("missile", "volatile"),
                FormSpec.of("grenade", "gather").looking("", "relicforge:form.strand_knot", "tumble"), "Knot", "Tangle", "Snarl");
        pool.add(new AxisEntry("in_transit", AxisType.MOTIF, 4, Rarity.COMMON, Set.of(), Set.of(), Set.of(),
                List.of("in Transit", "of the Glue", "of the Way Through"), List.of(),
                List.of(MotifRule.of("cast", Map.of("self", "in_transit"), fx("power", "multiplier", 1.35))), ""));
        pool.add(new AxisEntry("taut", AxisType.MOTIF, 4, Rarity.COMMON, Set.of(), Set.of("damage"), Set.of("self_only", "centered"),
                List.of("Taut", "of the Long Line"), List.of(),
                List.of(MotifRule.of("hit", Map.of("distance_above", 8), fx("hit_power", "multiplier", 1.2)),
                        MotifRule.of("hit", Map.of("distance_above", 16), fx("hit_power", "multiplier", 1.2))), ""));
    }

    private static EffectSpec fx(String type, Object... params) {
        return EffectSpec.of(type, params);
    }

    private static void dataForm(AxisPool p, String id, int w, Rarity min, Set<String> requiresAny, Set<String> provides, FormSpec settings,
                                 String... nouns) {
        p.add(new AxisEntry(id, AxisType.FORM, w, min, provides, requiresAny, Set.of(), List.of(nouns)).withConjure(settings));
    }
}
