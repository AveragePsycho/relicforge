package com.jams.relicforge.core.axis;

import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.relic.Rarity;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Strange side step 3 (design RM1-RM16, Jams X9A): the odd payloads and motifs, which bend rules of space, sight and
 * the Crew instead of numbers. Every one carries the {@link Provenance#OFF_PLAN} origin, so it rolls only on a relic of
 * the Off-Plan floors: their Facsimiles from Misfiled down (core.backrooms.FloorStock#OFF_PLAN), and Acting Heads that
 * deep. Such a relic is at home on any Off-Plan floor (cast.MotifRuntime#home). Added last to the built-in pool, so
 * every earlier entry keeps its roll order.
 * <ul>
 *   <li>Payloads: {@code redact} (a black box where its model was: nothing targets it, it targets nothing),
 *       {@code upside_down} (falls up, then back down), {@code scale_model} (a frozen figurine, the stored hurt landing
 *       when it pops back), {@code wrong_number} (the hit lands on whatever is fighting a random Crew-mate),
 *       {@code head_count} (a twin of it stands among its own side, then turns on them), {@code trapdoor} (the floor
 *       under it gives), {@code fold_over} (moved to the mirror point on your far side, facing away) and
 *       {@code instant_replay} (its chalk outline keeps hurting whatever stands in it).</li>
 *   <li>Motifs: {@code wraparound} (a shot that runs out of range comes back in from your other side),
 *       {@code strata} (grows with depth), {@code misfiled} (borrows another carried relic's element),
 *       {@code house_rule} (a rule kept for its power, broken for a lockout), {@code rerun} (every third cast comes
 *       back to you as a heal), {@code unfinished} (an outline first, the real hit a second later on what stayed),
 *       {@code unread} (its numbers fill in as it is used) and {@code quorum} (an odd Crew count near).</li>
 * </ul>
 */
public final class OffPlanEntries {
    private OffPlanEntries() {}

    /** Payloads on what the power hits. */
    private static final Set<String> ON_TARGET = Set.of("self_only", "toggle", "channel");
    /** Rules a pulse would fire every tick. */
    private static final Set<String> NO_PULSE = Set.of("toggle", "channel");

    public static void add(AxisPool pool) {
        String o = Provenance.OFF_PLAN;
        // --- payloads --------------------------------------------------------------------------------------
        payload(pool, o, "redact", 3, Set.of("control"), ON_TARGET,
                fx("damage", "share", 0.2), fx("redact", "seconds", 6));
        payload(pool, o, "upside_down", 4, Set.of("control"), ON_TARGET,
                fx("damage", "share", 0.25), fx("fall_up", "seconds", 2.5));
        payload(pool, o, "scale_model", 3, Set.of("control", "damage"), ON_TARGET,
                fx("mob_effect", "effect", "relicforge:shrunk", "seconds", 5, "amplifier", 0), fx("root", "seconds", 5),
                fx("later", "seconds", 5, "effects", List.of(fx("damage", "share", 0.6))));
        payload(pool, o, "wrong_number", 3, Set.of("damage"), ON_TARGET, fx("wrong_number", "share", 0.6));
        payload(pool, o, "head_count", 3, Set.of("control"), ON_TARGET,
                fx("damage", "share", 0.2), fx("head_count", "seconds", 10));
        payload(pool, o, "trapdoor", 4, Set.of("control", "earthwork"), ON_TARGET,
                fx("damage", "share", 0.2), fx("root", "seconds", 1), fx("quicksand", "radius", 1.2, "seconds", 3));
        payload(pool, o, "fold_over", 4, Set.of("control", "mobility"), ON_TARGET,
                fx("damage", "share", 0.25), fx("fold_over"));
        payload(pool, o, "instant_replay", 4, Set.of("damage"), ON_TARGET,
                fx("damage", "share", 0.3), fx("prop", "prop", "chalk_outline"),
                fx("cloud", "radius", 1.5, "seconds", 6, "effects", List.of(fx("damage", "share", 0.05))));

        // --- motifs ----------------------------------------------------------------------------------------
        motif(pool, o, "wraparound", 4, Set.of("projectile", "missile"), Set.of(), new String[]{"Wraparound", "of the Far Wall"},
                MotifRule.of("cast", Map.of(), fx("wraparound")));
        motif(pool, o, "strata", 4, Set.of(), Set.of(), new String[]{"of the Strata", "Deep-Filed", "of the Lower Floors"},
                MotifRule.of("cast", Map.of("depth_above", 1.0), fx("power", "multiplier", 1.1)),
                MotifRule.of("cast", Map.of("depth_above", 3.0), fx("power", "multiplier", 1.1)),
                MotifRule.of("cast", Map.of("depth_above", 8.0), fx("power", "multiplier", 1.15)),
                MotifRule.of("cast", Map.of("depth_above", 15.0), fx("power", "multiplier", 1.15)),
                MotifRule.of("cast", Map.of("depth_above", 25.0), fx("power", "multiplier", 1.15)));
        motif(pool, o, "misfiled", 3, Set.of(), Set.of(), new String[]{"Misfiled", "of the Wrong Drawer"},
                MotifRule.of("cast", Map.of(), fx("misfile"), fx("power", "multiplier", 1.1)));
        motif(pool, o, "house_rule", 3, Set.of(), NO_PULSE, new String[]{"of the House Rule", "of Standing Orders"},
                MotifRule.of("cast", Map.of(), fx("house_rule", "max", 0.5, "seconds", 60, "lockout", 10)));
        motif(pool, o, "rerun", 4, Set.of(), NO_PULSE, new String[]{"of the Rerun", "Played Back"},
                MotifRule.of("cast", Map.of("every", 3), fx("power", "multiplier", 1.2), fx("heal", "share", 0.2, "target", "self")));
        motif(pool, o, "unfinished", 4, Set.of("damage"), NO_PULSE, new String[]{"Unfinished", "of the Chalk Line"},
                MotifRule.of("hit", Map.of(), fx("prop", "prop", "chalk_outline"),
                        fx("later", "seconds", 1, "stay", 1.5, "effects", List.of(fx("damage", "share", 0.5)))));
        motif(pool, o, "unread", 3, Set.of(), Set.of(), new String[]{"Unread", "of the Sealed File"},
                MotifRule.of("cast", Map.of(), fx("unread", "casts", 25), fx("power", "multiplier", 1.15)));
        motif(pool, o, "quorum", 3, Set.of(), Set.of(), new String[]{"of the Quorum", "of the Odd Vote"},
                MotifRule.of("cast", Map.of("crew_odd", 16.0), fx("power", "multiplier", 1.4)));
    }

    private static void payload(AxisPool p, String o, String id, int w, Set<String> provides, Set<String> excludes, EffectSpec... effects) {
        p.add(new AxisEntry(id, AxisType.PAYLOAD, w, Rarity.COMMON, provides, Set.of(), excludes, List.of(), List.of(effects),
                List.of(), "").withOrigin(o));
    }

    private static void motif(AxisPool p, String o, String id, int w, Set<String> requiresAny, Set<String> excludes, String[] phrases,
                              MotifRule... rules) {
        p.add(new AxisEntry(id, AxisType.MOTIF, w, Rarity.COMMON, Set.of(), requiresAny, excludes, List.of(phrases), List.of(),
                List.of(rules), "").withOrigin(o));
    }

    private static EffectSpec fx(String type, Object... params) {
        return EffectSpec.of(type, params);
    }
}
