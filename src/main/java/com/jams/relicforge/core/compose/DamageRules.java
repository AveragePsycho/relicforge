package com.jams.relicforge.core.compose;

import com.jams.relicforge.core.element.ElementBook;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Damage rules and links (rf209): the pure maths and vocabulary behind three primitives.
 * <ul>
 *   <li>{@code resist} [damage, share, seconds, target]: the creature takes {@code share} less of the named
 *   kinds of damage (1 = immune, negative = it takes more, down to -1 = double).</li>
 *   <li>{@code guard} [share, seconds, target]: the caster takes {@code share} of what each ally it guards
 *   would take (a bodyguard). The guard never takes enough to kill it; what it can't carry stays put.</li>
 *   <li>{@code link} [mode, share, seconds, target]: the caster is bound to what the power hits. "split"
 *   (the default): {@code share} of what the caster takes goes to the linked creature instead (pain split,
 *   a voodoo doll; an ally linked this way is never killed by it). "echo": whatever one of the caster's
 *   echo-linked creatures takes, {@code share} of it lands on each of the others too (a soul chain).</li>
 * </ul>
 * The Minecraft side is effect.DamageLinks.
 */
public final class DamageRules {
    private DamageRules() {}

    /**
     * Damage words a resist can name, beside the mod's own damage types ({@link ElementBook#DAMAGE_TYPES}),
     * damage type ids ("minecraft:cactus") and damage type tags ("#minecraft:is_fire"). Each family takes in
     * the relic damage that matches it (fire takes scalding, freezing takes cold, lightning takes shock).
     */
    public static final List<String> FAMILIES = List.of("any", "fire", "freezing", "lightning", "explosion", "fall", "projectile",
            "magic", "wither", "drowning", "melee", "relic");
    public static final Set<String> LINK_MODES = Set.of("split", "echo");

    /** How far a guard reaches to take a blow for its ward. */
    public static final double GUARD_RANGE = 24;
    /** How far a link holds before it snaps. */
    public static final double LINK_RANGE = 32;
    /** At most this much of a blow moves off the caster through split links, however many there are. */
    public static final double MAX_SPLIT = 0.9;
    /** A creature never takes more than this times a blow, however many weaknesses it has. */
    public static final double MAX_WEAKNESS = 2.0;

    private static final java.util.regex.Pattern ID = java.util.regex.Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    /** Whether {@code word} is a damage word a resist can name. */
    public static boolean knownWord(String word) {
        String bare = word.startsWith("#") ? word.substring(1) : word;
        return FAMILIES.contains(word) || ElementBook.DAMAGE_TYPES.contains(word) || ID.matcher(bare).matches();
    }

    /**
     * What a blow is multiplied by under these resist shares (each from a different source): 0 if any is
     * immunity; resistances multiply ((1 - a)(1 - b)), weaknesses add (1 + 0.3 + 0.2); at most
     * {@link #MAX_WEAKNESS}.
     */
    public static double multiplier(List<Double> shares) {
        double resist = 1, weak = 1;
        for (double s : shares) {
            if (s >= 1) return 0;
            if (s > 0) resist *= 1 - s;
            else weak += Math.min(1, -s);
        }
        return Math.min(MAX_WEAKNESS, resist * weak);
    }

    /**
     * A blow of {@code amount} with {@code share} of it moved to a carrier on {@code carrierHealth}: {kept,
     * carried}. When the carrier mustn't die of it, it carries at most its health less one point.
     */
    public static double[] carry(double amount, double share, double carrierHealth, boolean mayKill) {
        double carried = Math.max(0, amount * Math.max(0, Math.min(1, share)));
        if (!mayKill) carried = Math.min(carried, Math.max(0, carrierHealth - 1));
        return new double[]{amount - carried, carried};
    }

    /** The shares of the caster's split links, scaled down together if they'd move more than {@link #MAX_SPLIT}. */
    public static List<Double> splitShares(List<Double> shares) {
        double total = 0;
        for (double s : shares) total += Math.max(0, s);
        double scale = total > MAX_SPLIT ? MAX_SPLIT / total : 1;
        List<Double> out = new ArrayList<>();
        for (double s : shares) out.add(Math.max(0, s) * scale);
        return out;
    }

    /** Why a resist, guard or link can't be used, or null. */
    public static String problem(EffectSpec fx) {
        switch (fx.type()) {
            case "resist" -> {
                List<String> words = Conditions.words(fx.params().get("damage"));
                if (words.isEmpty()) return "resist names the \"damage\" it's about, like [\"fire\"] or [\"#minecraft:is_projectile\"]";
                for (String w : words) {
                    if (!knownWord(w)) return "resist can't name damage \"" + w + "\" (" + FAMILIES + ", the mod's damage types, ids or #tags)";
                }
                double share = fx.num("share", 1);
                if (share > 1 || share < -1) return "resist's \"share\" is between -1 (double damage) and 1 (immune)";
            }
            case "guard" -> {
                if (fx.target().equals("self")) return "guard is for others (target \"allies\" or an ally it hits)";
                if (fx.num("share", 0.5) <= 0 || fx.num("share", 0.5) > 1) return "guard's \"share\" is above 0 and at most 1";
            }
            case "damage" -> {
                // rf282: a payload's hit may name its own damage type (the Boiler Rooms' scald is "steam").
                String type = fx.str("type", "");
                if (!type.isEmpty() && !ElementBook.DAMAGE_TYPES.contains(type)) {
                    return "damage's \"type\" is one of the mod's damage types " + ElementBook.DAMAGE_TYPES + ", not \"" + type + "\"";
                }
            }
            case "link" -> {
                if (!LINK_MODES.contains(fx.str("mode", "split"))) return "link's \"mode\" is split or echo";
                if (fx.target().equals("self")) return "link binds you to something else, not yourself";
                if (fx.num("share", 0.4) <= 0 || fx.num("share", 0.4) > 1) return "link's \"share\" is above 0 and at most 1";
            }
            default -> {}
        }
        return null;
    }
}
