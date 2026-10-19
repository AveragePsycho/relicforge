package com.jams.relicforge.core.manifest;

import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.rite.Rite;

import java.util.List;
import java.util.Map;

/**
 * The numbers behind a Manifest spirit (core.rite.ManifestRite): what each grade of its four stats means, how many
 * points a relic has to spend on them, the ability its element gives it, the deeds a Mythic one can evolve by, and
 * the actions its presses can mean. Pure, so the panel, the explanation and the play all read the same numbers.
 *
 * <ul>
 *   <li><b>Power</b>: the weight of each blow (a share of the relic's own hit).</li>
 *   <li><b>Speed</b>: how many blows a rush lands, how fast they come, how fast it travels.</li>
 *   <li><b>Range</b>: how far from you it can go, rush and be sent.</li>
 *   <li><b>Durability</b>: how much of what hits you it takes while guarding, and how little of what hits it
 *       comes back to you.</li>
 * </ul>
 */
public final class StandRules {
    private StandRules() {}

    public static final String POWER = "power", SPEED = "speed", RANGE = "range", DURABILITY = "durability";
    public static final List<String> STATS = List.of(POWER, SPEED, RANGE, DURABILITY);
    /** E to A as the spirit grows; S only once it has evolved. */
    public static final int MAX_GRADE = 5, EVOLVED_GRADE = 6;
    public static final List<String> LETTERS = List.of("E", "D", "C", "B", "A", "S");

    /** Free points by rarity tier (Common..Mythic; it starts at Rare). */
    static final int[] BASE_POINTS = {2, 2, 3, 4, 5};
    /** A lone Manifest (no stacks around it) has the whole signature to itself. */
    public static final int LONE_POINTS = 2, EVOLVED_POINTS = 2;
    /** One point per this many relic levels. */
    public static final int LEVELS_PER_POINT = 8;
    /** Kills by the spirit's own blows that each earn a point of training. */
    public static final List<Integer> TRAINING = List.of(10, 25, 50, 100, 200);

    public static String letter(int grade) {
        return LETTERS.get(Math.max(1, Math.min(EVOLVED_GRADE, grade)) - 1);
    }

    // --- points ---------------------------------------------------------------------------------

    public static int trainedPoints(int kills) {
        int n = 0;
        for (int t : TRAINING) if (kills >= t) n++;
        return n;
    }

    /** The kills the next point of training needs, or -1 when it's all earned. */
    public static int nextTraining(int kills) {
        for (int t : TRAINING) if (kills < t) return t;
        return -1;
    }

    /** Every point this relic's spirit may spend now. */
    public static int points(Rite rite, int level, StandState s) {
        return rite.integer("points", 3) + Math.max(0, level) / LEVELS_PER_POINT + trainedPoints(s.kills())
                + (s.evolved() ? EVOLVED_POINTS : 0);
    }

    public static int free(Rite rite, int level, StandState s) {
        return points(rite, level, s) - s.spent();
    }

    /** Whether one more point can go into {@code stat}. */
    public static boolean canRaise(Rite rite, int level, StandState s, String stat) {
        return STATS.contains(stat) && free(rite, level, s) > 0 && s.grade(stat) < cap(s);
    }

    public static boolean canLower(StandState s, String stat) {
        return STATS.contains(stat) && s.grade(stat) > 1;
    }

    public static int cap(StandState s) {
        return s.evolved() ? EVOLVED_GRADE : MAX_GRADE;
    }

    /** A state whose spent points no longer fit (the relic changed under it) loses points from the top stat down. */
    public static StandState fit(Rite rite, int level, StandState s) {
        StandState out = s;
        while (free(rite, level, out) < 0) {
            String top = POWER;
            for (String st : STATS) if (out.grade(st) > out.grade(top)) top = st;
            if (out.grade(top) <= 1) break;
            out = out.withGrade(top, out.grade(top) - 1);
        }
        return out;
    }

    // --- what the grades mean -------------------------------------------------------------------

    /** Each blow's share of the relic's hit. */
    public static double blowPower(int power) {
        return 0.08 + 0.05 * power;
    }

    /** Blows in one rush. */
    public static int blows(int speed) {
        return 2 + 2 * speed;
    }

    /** Ticks between blows in a rush. */
    public static int blowGap(int speed) {
        return Math.max(1, 5 - speed / 2 - (speed >= EVOLVED_GRADE ? 1 : 0));
    }

    /** How fast it travels, blocks per tick. */
    public static double travel(int speed) {
        return 0.45 + 0.15 * speed;
    }

    /** How far from you it can be, in blocks. */
    public static double reach(int range, boolean automatic) {
        double r = 2 + 2.5 * range;
        return automatic ? r * 1.6 : r;
    }

    /** Share of a blow on you that it takes while guarding. */
    public static double guard(int durability) {
        return Math.min(0.8, 0.15 + 0.1 * durability);
    }

    /** Share of a blow on it that comes back to you. */
    public static double feedback(int durability) {
        return Math.max(0.15, 1.05 - 0.15 * durability);
    }

    /** A whole rush's weight, in the relic's hits (the panel's summary line). */
    public static double rushWeight(StandState s) {
        return blows(s.grade(SPEED)) * blowPower(s.grade(POWER));
    }

    // --- presses --------------------------------------------------------------------------------

    /** Cast: call it out (when it isn't), rush the creature you look at, or send it where you look. */
    public static final String SUMMON = "manifest_summon", RUSH = "manifest_rush", SEND = "manifest_send", CALL_BACK = "manifest_back";
    /** Sneak-cast: guard you; again, withdraw it. */
    public static final String GUARD = "manifest_guard", WITHDRAW = "manifest_withdraw";
    /** Commands that steer a spirit already out: free, and they work while the relic recharges. */
    public static final java.util.Set<String> FREE = java.util.Set.of(SEND, CALL_BACK, GUARD, WITHDRAW);
    /** Above the relic's own sneak secondary, as every rite's controls are. */
    public static final int PRIORITY = 5;

    /**
     * What the cast press means right now.
     *
     * @param out     the spirit is out
     * @param aimed   a creature is in your sights within its reach
     * @param away    it is away from your side (sent or rushing)
     * @param steered false for an automatic spirit, which fights by itself and only comes and goes
     */
    public static String castAction(boolean out, boolean aimed, boolean away, boolean steered) {
        if (!out) return SUMMON;
        if (!steered) return WITHDRAW;
        if (aimed) return RUSH;
        return away ? CALL_BACK : SEND;
    }

    /** What sneak-cast means right now (null: nothing, the relic's own secondary may take it). */
    public static String sneakAction(boolean out, boolean guarding, boolean steered) {
        if (!out) return null;
        if (!steered) return null;
        return guarding ? WITHDRAW : GUARD;
    }

    // --- abilities (Fabled) ---------------------------------------------------------------------

    /**
     * The spirit's own ability: its element's, landed by the last blow of each rush. Evolved, it takes its
     * absolute form.
     */
    public record Ability(String id, List<EffectSpec> finisher, List<EffectSpec> absolute) {}

    private static EffectSpec fx(String type, Object... kv) {
        return EffectSpec.of(type, kv);
    }

    private static EffectSpec area(double radius, EffectSpec... children) {
        return EffectSpec.of("area", "radius", radius, "effects", List.of(children));
    }

    private static Ability ab(String id, List<EffectSpec> finisher, List<EffectSpec> absolute) {
        return new Ability(id, finisher, absolute);
    }

    static final Map<String, Ability> ABILITIES = Map.ofEntries(
            Map.entry("fire", ab("embers", List.of(fx("ignite", "seconds", 4), area(2.5, fx("ignite", "seconds", 3))),
                    List.of(area(5, fx("ignite", "seconds", 8), fx("damage", "share", 0.5))))),
            Map.entry("ice", ab("rime", List.of(fx("root", "seconds", 2), fx("mob_effect", "effect", "minecraft:slowness", "seconds", 4, "amplifier", 1)),
                    List.of(area(4.5, fx("root", "seconds", 4), fx("mob_effect", "effect", "minecraft:slowness", "seconds", 6, "amplifier", 2))))),
            Map.entry("lightning", ab("overcharge", List.of(fx("stun", "seconds", 1), area(2.5, fx("damage", "share", 0.2))),
                    List.of(area(4.5, fx("stun", "seconds", 1.5), fx("damage", "share", 0.45))))),
            Map.entry("earth", ab("bedrock", List.of(fx("launch", "strength", 1.3)),
                    List.of(area(4.5, fx("launch", "strength", 1.1), fx("damage", "share", 0.4))))),
            Map.entry("water", ab("undertow", List.of(fx("pull", "strength", 1.2), fx("mob_effect", "effect", "minecraft:slowness", "seconds", 3, "amplifier", 0)),
                    List.of(fx("gravity_well", "radius", 5, "seconds", 3, "strength", 1.2)))),
            Map.entry("wind", ab("gale", List.of(fx("knockback", "strength", 2.2)),
                    List.of(area(5, fx("knockback", "strength", 2.2), fx("launch", "strength", 0.6))))),
            Map.entry("force", ab("impact", List.of(fx("knockback", "strength", 1.6), fx("stun", "seconds", 1)),
                    List.of(area(4, fx("knockback", "strength", 2.6), fx("damage", "share", 0.5))))),
            Map.entry("metal", ab("plating", List.of(fx("shred", "seconds", 8, "amplifier", 1)),
                    List.of(area(4, fx("shred", "seconds", 10, "amplifier", 3))))),
            Map.entry("verdant", ab("overgrowth", List.of(fx("root", "seconds", 3), fx("heal", "share", 0.15, "target", "self")),
                    List.of(area(4, fx("root", "seconds", 4)), fx("mend", "share", 0.6, "seconds", 6, "target", "self")))),
            Map.entry("necrotic", ab("wither", List.of(fx("mob_effect", "effect", "minecraft:wither", "seconds", 4, "amplifier", 1), fx("vulnerable", "seconds", 4)),
                    List.of(area(4.5, fx("mob_effect", "effect", "minecraft:wither", "seconds", 6, "amplifier", 2))))),
            Map.entry("blood", ab("transfusion", List.of(fx("heal", "share", 0.3, "target", "self")),
                    List.of(fx("heal", "share", 0.6, "target", "self"), area(4, fx("damage", "share", 0.35))))),
            Map.entry("psychic", ab("time_skip", List.of(fx("time_slow", "seconds", 3), fx("mob_effect", "effect", "minecraft:speed", "seconds", 3, "amplifier", 1, "target", "self")),
                    List.of(area(7, fx("time_slow", "seconds", 5)), fx("mob_effect", "effect", "minecraft:speed", "seconds", 5, "amplifier", 2, "target", "self")))),
            Map.entry("spatial", ab("rift", List.of(fx("pull", "strength", 1.6)),
                    List.of(area(5.5, fx("pull", "strength", 1.6), fx("stun", "seconds", 0.75))))),
            Map.entry("void", ab("erasure", List.of(fx("vulnerable", "seconds", 6, "amplifier", 1), fx("silence", "seconds", 2)),
                    List.of(fx("damage", "share", 0.8), fx("vulnerable", "seconds", 8, "amplifier", 2), fx("silence", "seconds", 3)))),
            Map.entry("radiance", ab("smite", List.of(fx("damage", "share", 0.3), fx("mob_effect", "effect", "minecraft:glowing", "seconds", 8, "amplifier", 0)),
                    List.of(area(5, fx("damage", "share", 0.4), fx("mob_effect", "effect", "minecraft:glowing", "seconds", 10, "amplifier", 0)),
                            fx("heal", "share", 0.25, "target", "self")))),
            Map.entry("shadow", ab("ambush", List.of(fx("fear", "seconds", 2), fx("mob_effect", "effect", "minecraft:blindness", "seconds", 3, "amplifier", 0)),
                    List.of(area(5, fx("fear", "seconds", 3), fx("mob_effect", "effect", "minecraft:blindness", "seconds", 4, "amplifier", 0))))),
            Map.entry("sound", ab("resonance", List.of(fx("confuse", "seconds", 3)),
                    List.of(area(5, fx("confuse", "seconds", 4), fx("stun", "seconds", 1))))),
            Map.entry("corrosive", ab("rot", List.of(fx("mob_effect", "effect", "minecraft:poison", "seconds", 5, "amplifier", 1), fx("shred", "seconds", 6, "amplifier", 0)),
                    List.of(area(4, fx("mob_effect", "effect", "minecraft:poison", "seconds", 6, "amplifier", 2), fx("shred", "seconds", 8, "amplifier", 2))))));

    /** An element no table names (a datapack's) still gets a plain finisher: a heavy last blow. */
    static final Ability PLAIN = ab("heavy_blow", List.of(fx("damage", "share", 0.3), fx("knockback", "strength", 1.2)),
            List.of(area(4, fx("damage", "share", 0.5), fx("knockback", "strength", 1.6))));

    public static Ability ability(String element) {
        return ABILITIES.getOrDefault(element, PLAIN);
    }

    public static Ability abilityById(String id) {
        for (Ability a : ABILITIES.values()) if (a.id().equals(id)) return a;
        return PLAIN;
    }

    public static java.util.Collection<Ability> abilities() {
        return ABILITIES.values();
    }

    // --- deeds (Mythic) -------------------------------------------------------------------------

    /**
     * A named deed a Mythic spirit evolves by.
     *
     * @param goal how much of it (a count, or damage for guardian)
     */
    public record Deed(String id, double goal) {}

    public static final List<Deed> DEEDS = List.of(
            new Deed("giant_slayer", 1),     // fell a boss with its own blow
            new Deed("thousand_blows", 1000), // land a thousand blows
            new Deed("guardian", 300),       // take 300 damage for you while guarding
            new Deed("long_arm", 30),        // finish 30 creatures 8 or more blocks from you
            new Deed("reaper", 150));        // finish 150 creatures

    /** How far from you a long_arm kill must be. */
    public static final double LONG_ARM_DISTANCE = 8;

    public static Deed deed(String id) {
        for (Deed d : DEEDS) if (d.id().equals(id)) return d;
        return DEEDS.get(0);
    }

    /** Whether the deed is done. */
    public static boolean deedDone(String id, double progress) {
        return progress >= deed(id).goal();
    }

    // --- in sync and the evolved counter --------------------------------------------------------

    /** Ticks after the spirit's blow (or yours) that the other's still counts as together. */
    public static final int SYNC_WINDOW = 30;
    /** Ticks between an evolved spirit's counters. */
    public static final int COUNTER_GAP = 30;
}
