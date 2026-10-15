package com.jams.relicforge.core.nav;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Navigation payloads (rf109, Jams: "hostile seeking, expanded range and anything else"): what a survey or
 * waymark relic looks for. Each is a payload only those two deliveries take (it needs the {@code navigation}
 * tag); the relic reads its payloads itself rather than hitting anything.
 *
 * <p>On a survey a sense changes what the map shows; on a waymark it changes where the thread leads (the first
 * destination sense in the relic's order wins; without one the thread goes to your stake).
 */
public enum Sense {
    /** Hostile seeking. Map: only monsters get pins, and they glow through walls a while. Thread: to the nearest monster. */
    QUARRY("quarry", true),
    /** Expanded range. Map: twice the land. Thread: searches twice as far out. */
    FARSIGHT("farsight", false),
    /** Ore. Map: pins on ore veins, in the ore's colour. Thread: to the best ore close by. */
    PROSPECT("prospect", true),
    /** Containers. Map: pins on chests and barrels. Thread: to the nearest one nobody has opened yet (else the nearest). */
    CACHE("cache", true),
    /** Your last death. Map: a grave pin. Thread: back to where you died. */
    GRAVE("grave", true),
    /** Home. Map: a pin on your bed. Thread: home to your bed (or the world's spawn). */
    HEARTH("hearth", true),
    /** Other players. Map: only players get pins, and they glow through walls a while. Thread: to the nearest player. */
    KIN("kin", true);

    public final String id;
    /** Whether a waymark's thread can lead to what this sense finds. */
    public final boolean destination;

    Sense(String id, boolean destination) {
        this.id = id;
        this.destination = destination;
    }

    /** How long what a quarry or kin survey finds glows (ticks). */
    public static final int GLOW_TICKS = 200;
    /** How far a prospecting survey looks up and down for ore, and how far round a waymark looks for ore (blocks). */
    public static final int ORE_DEPTH = 12, ORE_REACH = 24;
    /** Ore blocks this close to a pinned one are the same vein. */
    public static final int VEIN = 3;
    /** How far a waymark looks for creatures and players to lead to (blocks). */
    public static final int SEEK_REACH = 48, KIN_REACH = 256;
    /** A prospecting survey looks for ore no further out than this, however far the map reaches. */
    public static final int ORE_SCAN = 32;

    public static Sense byId(String id) {
        for (Sense s : values()) if (s.id.equals(id)) return s;
        return null;
    }

    /** The senses among a relic's payload ids, in its order. */
    public static List<Sense> of(List<String> payloads) {
        List<Sense> out = new ArrayList<>();
        for (String p : payloads) {
            Sense s = byId(p.toLowerCase(Locale.ROOT));
            if (s != null && !out.contains(s)) out.add(s);
        }
        return out;
    }

    /** Where a waymark's thread goes: the first destination sense, or null for your stake. */
    public static Sense destination(List<Sense> senses) {
        for (Sense s : senses) if (s.destination) return s;
        return null;
    }

    /** How much further a survey or waymark with these senses reaches. */
    public static double rangeScale(List<Sense> senses) {
        return senses.contains(FARSIGHT) ? 2 : 1;
    }

    /** Ores a prospecting waymark prefers, best first; anything else ore-like comes after. */
    public static final List<String> ORE_RANK = List.of("ancient_debris", "diamond", "emerald", "gold", "lapis", "redstone",
            "iron", "copper", "quartz", "coal");

    /** An ore's own colour where it reads (diamond blue, gold yellow, redstone red...), else {@code fallback}. */
    public static int oreColour(String path, int fallback) {
        if (path.contains("diamond")) return 0x5CDBD5;
        if (path.contains("emerald")) return 0x17DD62;
        if (path.contains("gold")) return 0xFCEE4B;
        if (path.contains("lapis")) return 0x1F4FC4;
        if (path.contains("redstone")) return 0xE02020;
        if (path.contains("iron")) return 0xD8AF93;
        if (path.contains("copper")) return 0xE0743C;
        if (path.contains("coal")) return 0x2E2E2E;
        if (path.contains("quartz")) return 0xEDE6DE;
        if (path.contains("debris")) return 0x6A4A3E;
        return fallback;
    }

    /** How good an ore block (by its registry path) is: lower is better; -1 if it isn't ore. */
    public static int oreRank(String path) {
        if (!path.contains("ore") && !path.equals("ancient_debris")) return -1;
        if (path.startsWith("raw_") || path.endsWith("_block")) return -1;
        for (int i = 0; i < ORE_RANK.size(); i++) if (path.contains(ORE_RANK.get(i))) return i;
        return ORE_RANK.size();
    }
}
