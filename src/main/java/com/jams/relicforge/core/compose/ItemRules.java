package com.jams.relicforge.core.compose;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The item primitives of rf220 (runtime in effect.ItemWorks), for thieves, alchemists, smiths and enchanters. All
 * are players' only: a relic-bearing mob never steals, transmutes, enchants, repairs or conjures.
 * <ul>
 *   <li>{@code steal} [mode, chance]: "held" takes what the creature hit holds (a mob's weapon, or, where you may
 *   fight them, a player's held item); "pickpocket" rolls the creature's loot as if it had died, once per
 *   creature ever. Never from bosses.</li>
 *   <li>{@code transmute} [into | smelt, radius, hand]: items lying within radius of where the power landed (and
 *   your offhand with hand) turn into others: "into" maps item ids (or #tags) to item ids, "smelt" gives what a
 *   furnace would. Counts stay the same.</li>
 *   <li>{@code enchant} [enchantment, level, seconds, slot]: your held item ("hand") or worn armour ("armor") holds
 *   the enchantment for seconds, where it can take it; then it goes back to what it had. A lent enchantment
 *   can't be kept: stored, tossed, dropped, at the anvil or the grindstone it comes off.</li>
 *   <li>{@code repair} [share, slot, target]: share of each damaged item's durability comes back (held items,
 *   armour, or "all").</li>
 *   <li>{@code give} [item, count]: a stack of up to {@link #MAX_GIVE} items appears in your inventory.</li>
 * </ul>
 */
public final class ItemRules {
    private ItemRules() {}

    public static final Set<String> STEAL_MODES = Set.of("held", "pickpocket");
    public static final Set<String> SLOTS = Set.of("hand", "armor", "all");
    /** Most items one give conjures. */
    public static final int MAX_GIVE = 16;
    public static final int MAX_ENCHANT_LEVEL = 5;
    public static final double MAX_ENCHANT_SECONDS = 300;
    public static final double MAX_TRANSMUTE_RADIUS = 8;
    /** The NBT a lent enchantment leaves on its item. */
    public static final String LENT = "RelicforgeLent";
    /** The persistent flag on a creature that's been pickpocketed. */
    public static final String PICKED = "relicforge_picked";

    private static final Pattern ID = Pattern.compile("#?[a-z0-9_.-]+:[a-z0-9_./-]+|#?[a-z0-9_./-]+");

    /** A transmute's "into" table, in the order written. */
    public static Map<String, String> into(EffectSpec e) {
        Map<String, String> out = new LinkedHashMap<>();
        if (e.params().get("into") instanceof Map<?, ?> m) {
            for (Map.Entry<?, ?> en : m.entrySet()) out.put(String.valueOf(en.getKey()), String.valueOf(en.getValue()));
        }
        return out;
    }

    /**
     * What {@code id} turns into under {@code table}: the first entry naming it (or a tag it's in, by
     * {@code tags}); null when none does.
     */
    public static String transmuted(Map<String, String> table, String id, List<String> tags) {
        for (Map.Entry<String, String> en : table.entrySet()) {
            String from = en.getKey();
            if (from.startsWith("#") ? tags.contains(full(from.substring(1))) : full(from).equals(id)) return full(en.getValue());
        }
        return null;
    }

    // --- rf259: no farms --------------------------------------------------------------------------

    /** How long a player waits before the same give works again (a quiver refills, it doesn't spill arrows). */
    public static final double GIVE_GAP_SECONDS = 20;
    /** How many items one player's transmutes into other items (gold from a kill) may turn in a window; smelting is free. */
    public static final int TRANSMUTE_BUDGET = 12;
    public static final double TRANSMUTE_WINDOW_SECONDS = 60;

    /**
     * How many a give hands over to someone carrying {@code have}: by default ("top_up", true) only what tops them up to
     * {@code count}, so it refills rather than piles up; with "top_up": false the whole count.
     */
    public static int toGive(EffectSpec e, int have) {
        int count = Math.max(1, Math.min(MAX_GIVE, e.integer("count", 1)));
        return Boolean.FALSE.equals(e.params().get("top_up")) ? count : Math.max(0, count - Math.max(0, have));
    }

    /** Whether a give was last answered {@code since} ticks ago, too recently to answer again (any negative is a fresh world). */
    public static boolean giveCooling(long since) {
        return since >= 0 && since < GIVE_GAP_SECONDS * 20;
    }

    /** A running allowance, refilled when its window lapses: how many items a player's transmutes may still turn. */
    public static final class Budget {
        private long start = Long.MIN_VALUE;
        private int used;

        /** Takes up to {@code want} at game time {@code now}, returning how many it may have. */
        public int take(long now, int want) {
            long window = (long) (TRANSMUTE_WINDOW_SECONDS * 20);
            if (start == Long.MIN_VALUE || now < start || now - start >= window) {
                start = now;
                used = 0;
            }
            int n = Math.max(0, Math.min(want, TRANSMUTE_BUDGET - used));
            used += n;
            return n;
        }

        /** Hands back {@code n} taken for something that didn't turn after all. */
        public void give(int n) {
            used = Math.max(0, used - Math.max(0, n));
        }
    }

    /** "stone" as "minecraft:stone". */
    public static String full(String id) {
        return id.contains(":") ? id : "minecraft:" + id;
    }

    /** Durability that comes back to an item at {@code damage} of {@code max} for {@code share}: at least 1, at most all. */
    public static int repaired(int max, int damage, double share) {
        if (damage <= 0 || max <= 0 || share <= 0) return 0;
        return (int) Math.max(1, Math.min(damage, Math.round(max * share)));
    }

    /** The level an item holds while lent {@code lent} over its own {@code own}: the higher of the two. */
    public static int lentLevel(int own, int lent) {
        return Math.max(own, lent);
    }

    /** Why an item effect can't be used, or null. */
    public static String problem(EffectSpec e) {
        String t = e.target();
        switch (e.type()) {
            case "steal" -> { if (!t.equals("target")) return "steal takes from what the power hits (\"target\")"; }
            case "transmute" -> { if (t.equals("allies")) return "transmute works where the power lands (\"target\", \"point\" or \"self\")"; }
            case "enchant", "give" -> { if (!t.equals("self")) return e.type() + " is for you: give it \"target\": \"self\""; }
            case "repair" -> { if (!t.equals("self") && !t.equals("allies")) return "repair mends you or your allies (\"self\" or \"allies\")"; }
            default -> {}
        }
        switch (e.type()) {
            case "steal" -> {
                if (!STEAL_MODES.contains(e.str("mode", "held"))) return "steal's \"mode\" is held or pickpocket";
            }
            case "transmute" -> {
                boolean smelt = Boolean.TRUE.equals(e.params().get("smelt"));
                Map<String, String> table = into(e);
                if (smelt == !table.isEmpty()) return "transmute takes \"into\" (item ids to item ids) or \"smelt\": true";
                for (Map.Entry<String, String> en : table.entrySet()) {
                    if (!ID.matcher(en.getKey()).matches()) return "transmute can't read \"" + en.getKey() + "\"";
                    if (en.getValue().startsWith("#") || !ID.matcher(en.getValue()).matches()) {
                        return "transmute turns things into an item id, not \"" + en.getValue() + "\"";
                    }
                }
                double r = e.num("radius", 3);
                if (r < 0 || r > MAX_TRANSMUTE_RADIUS) return "transmute reaches 0 to " + (int) MAX_TRANSMUTE_RADIUS + " blocks";
            }
            case "enchant" -> {
                String id = e.str("enchantment", "");
                if (id.isEmpty() || id.startsWith("#") || !ID.matcher(id).matches()) return "enchant needs an \"enchantment\" id, like minecraft:sharpness";
                int level = e.integer("level", 1);
                if (level < 1 || level > MAX_ENCHANT_LEVEL) return "enchant's level is 1 to " + MAX_ENCHANT_LEVEL;
                double s = e.num("seconds", 20);
                if (s <= 0 || s > MAX_ENCHANT_SECONDS) return "a lent enchantment lasts 1 to " + (int) MAX_ENCHANT_SECONDS + " seconds";
                if (!e.str("slot", "hand").equals("hand") && !e.str("slot", "hand").equals("armor")) return "enchant's \"slot\" is hand or armor";
            }
            case "repair" -> {
                double share = e.num("share", 0.1);
                if (share <= 0 || share > 1) return "repair's share is above 0 and at most 1";
                if (!SLOTS.contains(e.str("slot", "hand"))) return "repair's \"slot\" is hand, armor or all";
            }
            case "give" -> {
                String id = e.str("item", "");
                if (id.isEmpty() || id.startsWith("#") || !ID.matcher(id).matches()) return "give needs an \"item\" id";
                int count = e.integer("count", 1);
                if (count < 1 || count > MAX_GIVE) return "give conjures 1 to " + MAX_GIVE + " items";
                Object top = e.params().get("top_up");
                if (top != null && !(top instanceof Boolean)) return "give's \"top_up\" is true or false";
            }
            default -> {}
        }
        return null;
    }
}
