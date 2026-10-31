package com.jams.relicforge.core.secret;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.Map;

/**
 * The Staff Lounge (secrets: "a quiet floor behind a door with no handle, a vendor who only takes House Script words").
 * The vendor's panel takes one glyph: a word of the building's own, written. Each word buys one thing, once a real day
 * per player; a numeral, a place or a time buys nothing. Pure.
 */
public final class LoungeRules {
    private LoungeRules() {}

    /** What a word buys: an item id and how many. */
    public record Ware(String item, int count) {}

    static final Map<Word, Ware> WARES = new EnumMap<>(Word.class);

    static {
        WARES.put(Word.BELL, new Ware("minecraft:bell", 1));
        WARES.put(Word.DOOR, new Ware("relicforge:hotel_room_key", 1));
        WARES.put(Word.OPEN, new Ware("relicforge:locker_key", 1));
        WARES.put(Word.SLEEP, new Ware("minecraft:white_bed", 1));
        WARES.put(Word.BURN, new Ware("minecraft:fire_charge", 4));
        WARES.put(Word.WAIT, new Ware("minecraft:cookie", 6));
        WARES.put(Word.SKY, new Ware("minecraft:firework_rocket", 3));
        WARES.put(Word.FLOOR, new Ware("minecraft:map", 1));
        WARES.put(Word.WALL, new Ware("minecraft:item_frame", 4));
        WARES.put(Word.RING, new Ware("relicforge:research_slip", 1));
        WARES.put(Word.KNOCK, new Ware("minecraft:torch", 16));
    }

    /** What {@code glyphs}, keyed in {@code script}, buys; null for nothing. */
    @Nullable
    public static Ware ware(Script script, int[] glyphs) {
        if (glyphs.length != 1) return null;
        return WARES.get(script.word(glyphs[0]));
    }

    @Nullable
    public static Ware ware(Word w) {
        return WARES.get(w);
    }

    /** The word a single glyph is, or null. */
    @Nullable
    public static Word word(Script script, int[] glyphs) {
        return glyphs.length == 1 ? script.word(glyphs[0]) : null;
    }
}
