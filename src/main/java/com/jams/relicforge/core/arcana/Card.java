package com.jams.relicforge.core.arcana;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * One card of an Arcana deck. A minor card has a suit (swords, wands, cups or pentacles) and a rank
 * from the ace (1) to the king (14), and may carry an element (the shard it was made from: a fire shard
 * makes a fire card) and be a trump (a Rare shard on a Fabled or Mythic deck). A Major Arcana card
 * ({@link MajorArcana}, Mythic decks only) has no suit or rank: it names one of the 22. A joker
 * ({@link #JOKER}, from the wild_card modifier) is any minor card the hand needs.
 *
 * @param suit    {@link Suit#id()}, {@link #MAJOR} or {@link #JOKER}
 * @param rank    1 (ace) to 14 (king); 0 for a major or a joker
 * @param element the element it was made with ("": the relic's own)
 * @param trump   it plays harder and lifts the hand (Fabled decks and up)
 * @param major   the Major Arcana id ("" for a minor card)
 * @param source  what it was made from (a shard's rarity, a part's id), for its tooltip
 */
public record Card(String suit, int rank, String element, boolean trump, String major, String source) {
    public static final String MAJOR = "major", JOKER = "joker";
    public static final int ACE = 1, PAGE = 11, KNIGHT = 12, QUEEN = 13, KING = 14;

    public Card {
        suit = Objects.requireNonNullElse(suit, "");
        element = Objects.requireNonNullElse(element, "");
        major = Objects.requireNonNullElse(major, "");
        source = Objects.requireNonNullElse(source, "");
        rank = Math.max(0, Math.min(KING, rank));
    }

    public static Card minor(Suit suit, int rank, String element, boolean trump, String source) {
        return new Card(suit.id(), Math.max(ACE, rank), element, trump, "", source);
    }

    public static Card major(String id) {
        return new Card(MAJOR, 0, "", false, id, "mythic");
    }

    public static Card joker() {
        return new Card(JOKER, 0, "", false, "", "wild_card");
    }

    public boolean isMajor() {
        return suit.equals(MAJOR);
    }

    public boolean isJoker() {
        return suit.equals(JOKER);
    }

    public boolean isMinor() {
        return !isMajor() && !isJoker();
    }

    /** Its suit, for a minor card (else null). */
    public Suit suitOf() {
        return Suit.of(suit);
    }

    /** "A", "2".."10", "P", "N", "Q", "K". */
    public static String rankLabel(int rank) {
        return switch (rank) {
            case ACE -> "A";
            case PAGE -> "P";
            case KNIGHT -> "N";
            case QUEEN -> "Q";
            case KING -> "K";
            default -> Integer.toString(rank);
        };
    }

    /** A short face for a tile or the HUD: "7♠", "K♥", "XVI" (a major), "★" (a joker). */
    public String face() {
        if (isMajor()) return MajorArcana.get(major).map(MajorArcana.Major::numeral).orElse("?");
        if (isJoker()) return "★";
        Suit s = suitOf();
        return rankLabel(rank) + (s == null ? "" : s.glyph());
    }

    /** Lang key of its full name ("Seven of Swords", "The Tower", "Joker"). */
    public String nameKey() {
        if (isMajor()) return "arcana.relicforge.major." + major;
        if (isJoker()) return "arcana.relicforge.joker";
        return "arcana.relicforge.rank." + rank;
    }

    /** Text colour (no alpha): the suit's, a major's gold, a joker's violet. */
    public int color() {
        if (isMajor()) return 0xF2C14E;
        if (isJoker()) return 0xC77DFF;
        Suit s = suitOf();
        return s == null ? 0xD8D0C0 : s.color();
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("s", suit);
        if (rank > 0) m.put("r", (double) rank);
        if (!element.isEmpty()) m.put("e", element);
        if (trump) m.put("t", 1.0);
        if (!major.isEmpty()) m.put("m", major);
        if (!source.isEmpty()) m.put("f", source);
        return m;
    }

    public static Card fromMap(Map<?, ?> m) {
        return new Card(str(m.get("s")), m.get("r") instanceof Number n ? n.intValue() : 0, str(m.get("e")),
                m.get("t") instanceof Number n && n.doubleValue() != 0, str(m.get("m")), str(m.get("f")));
    }

    private static String str(Object o) {
        return o instanceof String s ? s : "";
    }
}
