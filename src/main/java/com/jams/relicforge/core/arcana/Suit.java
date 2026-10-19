package com.jams.relicforge.core.arcana;

import com.jams.relicforge.core.element.ElementBook;

import java.util.List;
import java.util.Map;

/**
 * The four minor suits, each a kind of card (rf450). Which suit a shard's card takes is its element's
 * ({@link #ofElement}); a Facsimile part's is the part's ({@link ArcanaRules#PARTS}).
 *
 * <ul>
 *   <li>swords: cuts (damage, shredded armour)</li>
 *   <li>wands: force (damage, knocked back)</li>
 *   <li>cups: mending (heals you and your allies, slows what it lands on)</li>
 *   <li>pentacles: holding (wards you, roots what it lands on)</li>
 * </ul>
 */
public enum Suit {
    SWORDS("swords", "♠", 0xB8C4D8),
    WANDS("wands", "♣", 0xFF9A4A),
    CUPS("cups", "♥", 0x6FC8F0),
    PENTACLES("pentacles", "♦", 0xE8C35A);

    private final String id;
    private final String glyph;
    private final int color;

    Suit(String id, String glyph, int color) {
        this.id = id;
        this.glyph = glyph;
        this.color = color;
    }

    public String id() {
        return id;
    }

    /** The playing-card pip it borrows (swords spades, wands clubs, cups hearts, pentacles diamonds). */
    public String glyph() {
        return glyph;
    }

    public int color() {
        return color;
    }

    public static Suit of(String id) {
        for (Suit s : values()) if (s.id.equals(id)) return s;
        return null;
    }

    private static final Map<String, Suit> BY_ELEMENT = Map.ofEntries(
            Map.entry("fire", WANDS), Map.entry("lightning", WANDS), Map.entry("force", WANDS),
            Map.entry("water", CUPS), Map.entry("ice", CUPS), Map.entry("verdant", CUPS),
            Map.entry("earth", PENTACLES), Map.entry("spatial", PENTACLES), Map.entry("psychic", PENTACLES),
            Map.entry("blood", SWORDS), Map.entry("void", SWORDS), Map.entry("necrotic", SWORDS), Map.entry("corrosive", SWORDS));

    /** The suit an element's cards take (a datapack element reads as the built-in one it's like; none: swords). */
    public static Suit ofElement(String element) {
        if (element == null || element.isEmpty()) return SWORDS;
        return BY_ELEMENT.getOrDefault(ElementBook.base(element), SWORDS);
    }

    public static final List<Suit> ALL = List.of(values());
}
