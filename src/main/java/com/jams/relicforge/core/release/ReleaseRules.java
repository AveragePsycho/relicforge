package com.jams.relicforge.core.release;

import java.util.List;
import java.util.Map;

/**
 * The numbers of Release (Jams 2026-10-19, core.rite.ReleaseRite): a sealed blade with a spirit in it. Each stage is
 * learned by beating the spirit in a duel, and each one is a timed transformation with techniques of its own. Stage 0 is
 * the sealed blade, 1 the Release, 2 the Full Release (Fabled), 3 Union (Mythic). Pure, so tests and the explainer read
 * the same numbers the game uses.
 */
public final class ReleaseRules {
    private ReleaseRules() {}

    public static final int SEALED = 0, RELEASE = 1, FULL = 2, UNION = 3;
    /** Stage names, for lang keys ({@code release.relicforge.stage.<name>}). */
    public static final List<String> STAGES = List.of("sealed", "release", "full", "union");
    /** The relic level a stage's duel asks for (index = stage). Relics level to 15. */
    public static final int[] STAGE_LEVEL = {0, 1, 6, 12};

    /** The highest stage a relic of this tier (rarity ordinal) can learn: Rare the Release, Fabled the Full Release, Mythic Union. */
    public static int maxStage(int tier) {
        return Math.max(0, Math.min(UNION, tier - 1));
    }

    // --- techniques ---------------------------------------------------------------------------------

    /** Martial arts (core.martial.MartialArt ids, all instant) each stage's duels can teach. */
    public static final List<String> RELEASE_ARTS = List.of("crescent_wave", "flurry", "impale", "launcher", "rend", "sweeping_arc");
    public static final List<String> FULL_ARTS = List.of("blade_dance", "execute", "leap_slam");
    public static final List<String> UNION_ARTS = List.of("thousand_cuts");

    public static List<String> arts(int stage) {
        return switch (stage) {
            case RELEASE -> RELEASE_ARTS;
            case FULL -> FULL_ARTS;
            case UNION -> UNION_ARTS;
            default -> List.of();
        };
    }

    /** How many techniques a stage holds: two for the Release and the Full Release, one more standing alone; Union has one. */
    public static int slots(int stage, boolean alone) {
        if (stage == UNION) return 1;
        return stage == RELEASE || stage == FULL ? 2 + (alone ? 1 : 0) : 0;
    }

    /** A technique's strength (the cast's intensity) in each stage. */
    public static final double[] TECHNIQUE_POWER = {1.0, 1.0, 1.3, 1.6};
    /** Least ticks between two uses of one technique, on top of the art's own cooldown. */
    public static final int TECHNIQUE_MIN_TICKS = 20;

    // --- the release itself -------------------------------------------------------------------------

    /** Extra share of attack damage while a stage holds (before the rite's own roll). */
    public static final double[] DAMAGE = {0, 0.25, 0.6, 0.8};
    /** Extra share of movement speed. */
    public static final double[] SPEED = {0, 0.1, 0.2, 0.25};
    /** Armour and toughness added. */
    public static final double[] ARMOR = {0, 0, 4, 6};
    public static final double[] TOUGHNESS = {0, 0, 2, 3};
    /** Seconds of rest after a release ends before the blade can be released again (by the highest stage reached). */
    public static final int[] REST_SECONDS = {0, 20, 90, 120};
    /** Quick release: rests this share as long. */
    public static final double QUICK_REST = 0.6;
    /** Sustained release: stages last this much longer. */
    public static final double SUSTAINED = 1.5;
    /** Standing alone: stages last this much longer, and the spirit's rest after a lost duel is this share. */
    public static final double ALONE_LENGTH = 1.25, ALONE_DUEL_REST = 0.5;
    /** Ticks of exhaustion (Slowness I, Weakness I) after a Full Release or Union; half with sustained. */
    public static final int EXHAUSTION_TICKS = 160;
    /** Union (Mythic): each blow of the blade adds this many ticks, up to {@link #UNION_CAP} times the stage's length. */
    public static final int UNION_EXTEND_TICKS = 20;
    public static final double UNION_CAP = 2.0;

    /** Ticks a stage of this rite lasts (the rite rolls the seconds; modifiers are already in). */
    public static int stageTicks(int stage, double releaseSeconds, double fullSeconds, double unionSeconds) {
        double s = switch (stage) {
            case RELEASE -> releaseSeconds;
            case FULL -> fullSeconds;
            case UNION -> unionSeconds;
            default -> 0;
        };
        return (int) Math.round(Math.max(0, s) * 20);
    }

    /** Ticks of rest after a release whose highest stage was {@code stage}. */
    public static int restTicks(int stage, boolean quick) {
        int s = REST_SECONDS[Math.max(0, Math.min(UNION, stage))];
        return (int) Math.round(s * 20 * (quick ? QUICK_REST : 1.0));
    }

    // --- the spirit's duels -------------------------------------------------------------------------

    /** The spirit's health as a share of the challenger's max health, by the stage it guards. */
    public static final double[] SPIRIT_HEALTH = {1.0, 1.0, 1.4, 1.9};
    /** Its own attack before the blade it holds. */
    public static final double[] SPIRIT_ATTACK = {3, 3, 5, 8};
    /** Ticks between the spirit's techniques. */
    public static final int[] SPIRIT_TECHNIQUE_TICKS = {100, 100, 80, 60};
    /** Seconds before the spirit will fight again after it beat you. */
    public static final int DUEL_REST_SECONDS = 120;
    /** A spar (a stage already learned, for one more technique) rests less after a loss. */
    public static final double SPAR_REST = 0.5;
    /** Health a challenger is left with when the spirit wins: it spares them. */
    public static final float SPARED_HEALTH = 2f;

    /** Ticks of rest the spirit takes after beating you. */
    public static int duelRestTicks(boolean spar, boolean alone) {
        return (int) Math.round(DUEL_REST_SECONDS * 20 * (spar ? SPAR_REST : 1) * (alone ? ALONE_DUEL_REST : 1));
    }

    // --- supporting entries -------------------------------------------------------------------------

    /** Spirit Cut (payload): how long the cut stays, what the released blade does to a cut creature, and the time it gives back. */
    public static final int CUT_TICKS = 160;
    public static final double CUT_BONUS = 0.25, CUT_TECHNIQUE_BONUS = 0.5;
    public static final int CUT_REFUND_TICKS = 20;
    /** Kindred Edge (motif): while your blade is released, this relic's hits deal this share more, as the blade's spirit. */
    public static final double KINDRED_SHARE = 0.2;

    // --- forms --------------------------------------------------------------------------------------

    /** Built-in wielded forms the sealed blade can be, by lead element. */
    static final Map<String, List<String>> SEALED_FORMS = Map.ofEntries(
            Map.entry("fire", List.of("katana", "blade")), Map.entry("ice", List.of("katana", "rapier")),
            Map.entry("water", List.of("blade", "halberd")), Map.entry("earth", List.of("greatsword", "mace")),
            Map.entry("lightning", List.of("katana", "rapier")), Map.entry("blood", List.of("claws", "dagger", "scythe")),
            Map.entry("necrotic", List.of("scythe", "katana")), Map.entry("void", List.of("dagger", "katana")),
            Map.entry("psychic", List.of("rapier", "blade")), Map.entry("force", List.of("greatsword", "blade")),
            Map.entry("spatial", List.of("katana", "dagger")), Map.entry("corrosive", List.of("dagger", "scythe")),
            Map.entry("verdant", List.of("halberd", "blade")));
    /** What the Release turns it into. */
    static final Map<String, List<String>> RELEASE_FORMS = Map.ofEntries(
            Map.entry("fire", List.of("greatsword", "scythe")), Map.entry("ice", List.of("halberd", "katana")),
            Map.entry("water", List.of("halberd", "scythe")), Map.entry("earth", List.of("hammer", "greataxe")),
            Map.entry("lightning", List.of("halberd", "greatsword")), Map.entry("blood", List.of("scythe", "claws")),
            Map.entry("necrotic", List.of("scythe")), Map.entry("void", List.of("scythe", "claws")),
            Map.entry("psychic", List.of("halberd", "greatsword")), Map.entry("force", List.of("hammer", "greatsword")),
            Map.entry("spatial", List.of("scythe", "halberd")), Map.entry("corrosive", List.of("scythe", "claws")),
            Map.entry("verdant", List.of("halberd", "scythe")));
    /** The Full Release's form: usually a great weapon, sometimes the blade grown small again. */
    static final List<String> FULL_FORMS = List.of("greatsword", "greataxe", "scythe", "hammer", "halberd");
    static final List<String> SMALL_FULL_FORMS = List.of("katana", "blade");
    static final double SMALL_FULL_CHANCE = 0.3;
    static final List<String> DEFAULT_SEALED = List.of("katana", "blade"), DEFAULT_RELEASE = List.of("greatsword", "scythe");

    public static List<String> sealedForms(String element) {
        return SEALED_FORMS.getOrDefault(element, DEFAULT_SEALED);
    }

    public static List<String> releaseForms(String element) {
        return RELEASE_FORMS.getOrDefault(element, DEFAULT_RELEASE);
    }
}
