package com.jams.relicforge.core.rank;

import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.random.SeededRandom;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Grafts (the Annex, part 5, step 7c; project file blight/blight-annex-design.md section 8.1): the one door 61C opens
 * on Blight relics. A relic the Blight has touched carries one extra power in the Blight's language, growing with the
 * relic's level, and a Mark: while it's in your core the Blight knows you. Saved with the relic in its
 * {@link RankTraits} like a Bargain; a relic is touched once, and forging always carries the touch over. Pure.
 */
public final class Grafts {
    private Grafts() {}

    /** Hits leave lattice spikes on the ground that burst a beat later. */
    public static final String ACCRETION = "accretion";
    /** A kill buds a small lattice copy of your last cast that fires it once more. */
    public static final String RECURSION = "recursion";
    /** Your hits run along a lit line into the next foe. */
    public static final String CONDUIT = "conduit";
    /** Your hits draw a wireframe cage where they land, which holds what's inside. */
    public static final String BLUEPRINT = "blueprint";
    /** Blighted creatures and Constructs near you show through walls. */
    public static final String HIVE_SIGHT = "hive_sight";
    /** Once a fight, at low health, your body flakes and regrows. */
    public static final String REWRITE = "rewrite";

    public static final List<String> ALL = List.of(ACCRETION, RECURSION, CONDUIT, BLUEPRINT, HIVE_SIGHT, REWRITE);

    public static boolean known(String id) {
        return ALL.contains(id);
    }

    /** One Graft, picked by the seed. */
    public static String roll(long seed) {
        return new SeededRandom(seed).fork("graft").pick(ALL);
    }

    /** Chance a Reclaimed relic from a Vault arrives already touched: a quarter at tier 1, up to half. */
    public static double reclaimedChance(int tier) {
        return Math.min(0.5, 0.25 + 0.02 * (Math.max(1, tier) - 1));
    }

    /** How much a Graft has grown at a relic level: 6% a level past the first. */
    public static double growth(int level) {
        return 1 + 0.06 * (Math.max(1, level) - 1);
    }

    /**
     * The rules a Graft fires on the relic's own casts (hit, kill): they ride its motifs. Empty for the Grafts that
     * answer the wearer instead ({@link #reactive}).
     */
    public static List<MotifRule> live(String graft, int level) {
        double f = growth(level);
        return switch (graft) {
            case ACCRETION -> List.of(rule("hit", cond("chance", 0.3, "cooldown", 1),
                    fx("set_block", "block", "crystal", "shape", "pillar", "height", 2, "seconds", 3, "target", "point"),
                    area(2.5, fx("damage", "share", round(0.35 * f)))));
            case RECURSION -> List.of(rule("kill", cond(), fx("afterimage", "delay", 10, "power", round(Math.min(0.7, 0.4 * f)))));
            case CONDUIT -> List.of(rule("hit", cond("chance", 0.35, "cooldown", 2), fx("link", "mode", "echo", "share", round(0.3 * f), "seconds", 6)));
            case BLUEPRINT -> List.of(rule("hit", cond("chance", 0.3, "cooldown", 4, "target", "!boss"),
                    fx("root", "seconds", round(2 * f)),
                    fx("set_block", "block", "crystal", "shape", "dome", "radius", 2, "seconds", round(2 * f), "target", "point")));
            default -> List.of();
        };
    }

    /** The rules a Graft fires for its wearer (interval, low health), wherever the relic sits in the core. */
    public static List<MotifRule> reactive(String graft, int level) {
        double f = growth(level);
        return switch (graft) {
            case HIVE_SIGHT -> List.of(rule("interval", cond("seconds", 3),
                    fx("reveal", "what", "monsters", "radius", (int) Math.round(24 * f), "seconds", 4, "target", "self",
                            com.jams.relicforge.core.role.DataBoons.HELD_FLAG, true)));
            case REWRITE -> List.of(rule("low_health", cond("cooldown", 120),
                    fx("heal", "max_share", round(Math.min(0.6, 0.4 * f)), "target", "self"), fx("cleanse", "target", "self"),
                    fx("resist", "damage", "any", "share", 1.0, "seconds", 2, "target", "self")));
            default -> List.of();
        };
    }

    // --- the Mark ------------------------------------------------------------------------------------------------

    /** How far Hives in your own world notice a marked player (their Works watch for 24 otherwise). */
    public static final int MARK_NOTICE = 64;
    /** Strain added to a blighted creature's hits on a marked player. */
    public static final int MARK_STRAIN = 20;
    /** How much farther blighted creatures sense a marked player. */
    public static final double MARK_SENSE = 1.5;
    /** Annex Attention's rate for each Mark once a player carries two or more (×1.25 each: two make ×1.56). */
    public static final double MARK_ATTENTION = 1.25;

    /** Annex Attention's rate for {@code marks} Marks on one player: unchanged for one, ×1.25 for each once there are two. */
    public static double attentionRate(int marks) {
        return marks >= 2 ? Math.pow(MARK_ATTENTION, marks) : 1;
    }

    /** What a blighted creature's hit is worth on a marked player, against its own strain's damage scale. */
    public static double markedHit(int strain) {
        return com.jams.relicforge.core.blight.Strain.damage(strain + MARK_STRAIN) / com.jams.relicforge.core.blight.Strain.damage(strain);
    }

    /** Whether a relic can be touched: any rank can, once. */
    public static boolean touchable(RankTraits rank) {
        return !rank.hasGraft();
    }

    // --- builders ------------------------------------------------------------------------------------------------

    private static double round(double v) {
        return Math.round(v * 100) / 100.0;
    }

    private static MotifRule rule(String when, Map<String, Object> conds, EffectSpec... actions) {
        return new MotifRule(when, conds, List.of(actions));
    }

    private static Map<String, Object> cond(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    private static EffectSpec fx(Object... kv) {
        return EffectSpec.of((String) kv[0], java.util.Arrays.copyOfRange(kv, 1, kv.length));
    }

    private static EffectSpec area(double radius, EffectSpec... effects) {
        return EffectSpec.of("area", "radius", radius, "effects", List.of(effects));
    }
}
