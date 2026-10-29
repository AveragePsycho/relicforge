package com.jams.relicforge.core.backrooms;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Backrooms audit D (BR6 A, BR7 A): some of the floors' fixtures can be searched once (a desk's drawers, a locker, a
 * wardrobe, a till, a car's glovebox, a catalogue drawer, the plant's goods), refilled when their region shuffles.
 * What's in them is mostly the floor's own provision, which feeds you and winds your Overtime clock back a little; now
 * and then a staff memo, rarely a Staff Key tagged with the floor. Rewards stay flat with Overtime (O8A): the gain is
 * time, not loot.
 */
public final class Scavenging {
    private Scavenging() {}

    /** One floor's provision: its item id, food, and the minutes of Overtime it winds back. */
    public record Provision(String item, String floor, int nutrition, float saturation, double minutes, boolean drink) {}

    private static final Map<String, Provision> BY_FLOOR = new LinkedHashMap<>();

    private static void add(String item, String floor, int nutrition, float saturation, double minutes, boolean drink) {
        BY_FLOOR.put(floor, new Provision(item, floor, nutrition, saturation, minutes, drink));
    }

    static {
        add("almond_water", "lobby", 2, 0.3f, 3, true);
        add("glovebox_mints", "parkade", 1, 0.2f, 1.5, false);
        add("unlabelled_tin", "boiler_rooms", 6, 0.6f, 1, false);
        add("lifeguard_ice", "pool_rooms", 2, 0.3f, 2, false);
        add("food_court_fries", "mall", 5, 0.4f, 1, false);
        add("minibar_miniature", "hotel", 1, 0.2f, 2.5, true);
        add("packed_lunch", "school", 6, 0.6f, 1, false);
        add("throat_lozenge", "library", 1, 0.1f, 2, false);
    }

    /** Every floor's provision, Lobby first. */
    public static List<Provision> provisions() {
        return List.copyOf(BY_FLOOR.values());
    }

    /** A floor's provision, or null for one without (the Abyss). */
    public static Provision provision(String floor) {
        return BY_FLOOR.get(floor);
    }

    /** The provision an item id is, or null. */
    public static Provision ofItem(String item) {
        for (Provision p : BY_FLOOR.values()) if (p.item().equals(item)) return p;
        return null;
    }

    /** Ticks of Overtime one winds back. */
    public static long windBack(Provision p) {
        return Math.round(p.minutes() * 60 * 20);
    }

    /** What a search turns up. */
    public enum Find { PROVISION, MEMO, KEY, NOTHING }

    /** Jams 2026-10-28: provisions were too common (0.55, and a spent memo roll gave one too); now about one search in five. */
    public static final double PROVISION_CHANCE = 0.2, MEMO_CHANCE = 0.08, KEY_CHANCE = 0.03;

    /** A search's find from one roll in [0, 1); {@code memoLeft}: whether the searcher has a memo of this floor still to find. */
    public static Find roll(double r, boolean memoLeft) {
        if (r < KEY_CHANCE) return Find.KEY;
        if (r < KEY_CHANCE + MEMO_CHANCE) return memoLeft ? Find.MEMO : Find.NOTHING;
        if (r < KEY_CHANCE + MEMO_CHANCE + PROVISION_CHANCE) return Find.PROVISION;
        return Find.NOTHING;
    }

    // --- staff memos ------------------------------------------------------------------------------------------------

    /** Memos per floor. */
    public static final int MEMOS = 2;
    /** The advancement whose criteria the memos are (code-granted, tools/gen_advancements.py); each writes its guide page. */
    public static final String MEMO_ADVANCEMENT = "personnel/staff_memos";

    /** Every memo's id ({@code floor_n}), in guide order. */
    public static List<String> memos() {
        List<String> out = new ArrayList<>();
        for (String floor : BY_FLOOR.keySet()) for (int n = 1; n <= MEMOS; n++) out.add(floor + "_" + n);
        return Collections.unmodifiableList(out);
    }

    /** The advancement criterion a memo writes in. */
    public static String criterion(String memo) {
        return "memo_" + memo;
    }

    /** What a memo's guide page waits on: {@code relicforge:personnel/staff_memos#memo_<id>}. */
    public static String unlock(String memo) {
        return "relicforge:" + MEMO_ADVANCEMENT + "#" + criterion(memo);
    }

    /** The memo of {@code floor} a player who has read {@code read} finds next, or null with that floor's all read. */
    public static String nextMemo(String floor, java.util.function.Predicate<String> read) {
        if (!BY_FLOOR.containsKey(floor)) return null;
        for (int n = 1; n <= MEMOS; n++) {
            String id = floor + "_" + n;
            if (!read.test(id)) return id;
        }
        return null;
    }
}
