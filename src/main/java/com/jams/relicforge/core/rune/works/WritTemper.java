package com.jams.relicforge.core.rune.works;

import java.util.Map;

/**
 * A module's temperament (design automation/writ-language, "Temperament"): one mild quirk it rolls as it wakes, from its
 * keystone relic and where it stands, so two modules of a kind want slightly different writs. Shown as one word on the
 * Works page; the Smith's Guide says what each word means. Pure.
 */
public enum WritTemper {
    /** Left turns cost an extra beat. */
    STIFF,
    /** A writ mirrored about its seal's column costs 10% less ink. */
    ORDERLY,
    /** It hates idling: a Hush still pays the ink of the glyphs it stepped on. */
    RESTLESS,
    /** Deeds run a tenth faster, every glyph costs 5% more ink. */
    HASTY,
    /** Is costs no ink, Take costs double. */
    FRUGAL,
    /** Four more beats a cycle, deeds run a tenth slower. */
    PATIENT;

    /** A mirrored writ's saving for an Orderly module. */
    public static final double ORDERLY_SAVES = 0.10;
    public static final double HASTY_SPEED = 0.10, HASTY_INK = 0.05, PATIENT_SLOW = 0.10;
    public static final int PATIENT_BEATS = 4;

    public final String id = name().toLowerCase(java.util.Locale.ROOT);

    /** The temperament a module with keystone relic seed {@code relic} (0: no relic) rolls at block {@code place}. */
    public static WritTemper roll(long relic, long place) {
        long h = relic * 0x9E3779B97F4A7C15L ^ place;
        h ^= h >>> 33;
        h *= 0xFF51AFD7ED558CCDL;
        h ^= h >>> 33;
        return values()[(int) Math.floorMod(h, (long) values().length)];
    }

    public static WritTemper byId(String id) {
        for (WritTemper t : values()) if (t.id.equals(id)) return t;
        return null;
    }

    /**
     * Whether {@code glyphs} read the same mirrored about column {@code seal}: every glyph has a twin across it (a Left's
     * is a Right), and glyphs on the column itself mirror onto themselves.
     */
    public static boolean mirrored(Map<Long, Glyph> glyphs, Long seal) {
        if (seal == null || glyphs.isEmpty()) return false;
        int mid = WritGrid.col(seal);
        for (Map.Entry<Long, Glyph> e : glyphs.entrySet()) {
            int c = WritGrid.col(e.getKey()), r = WritGrid.row(e.getKey());
            Glyph twin = glyphs.get(WritGrid.key(2 * mid - c, r));
            if (twin == null || twin.op() != mirror(e.getValue().op())) return false;
            if (twin.op() != Glyph.Op.LEFT && twin.op() != Glyph.Op.RIGHT && !twin.word().equals(e.getValue().word())) return false;
        }
        return true;
    }

    private static Glyph.Op mirror(Glyph.Op op) {
        return op == Glyph.Op.LEFT ? Glyph.Op.RIGHT : op == Glyph.Op.RIGHT ? Glyph.Op.LEFT : op;
    }
}
