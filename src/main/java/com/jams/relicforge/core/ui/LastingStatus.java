package com.jams.relicforge.core.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Lasting status (rf258): what a power leaves on a creature for a while that isn't a stack or a mob effect (a resist, a
 * guard, a link, a raised attribute, a mend, undying armed, a shape, a taunt, a reveal, a recall anchor, a data boon),
 * shown as a cell of the stack display ({@link StackEntry.Kind#STATUS} gold or {@link StackEntry.Kind#HEX} crimson)
 * with its timer, on you over the relic panel and on creatures over their heads. The runtime is effect.Statuses.
 *
 * <p>A cell's name rides in {@link StackEntry#name()} as a lang key and its arguments ({@link #text}); an argument
 * starting with {@code #} is a lang key itself (an attribute's, an entity's, an entry's), the rest are shown as is.
 * New powers that last add a kind here, with a glyph in {@link StackGlyphs} and a {@code status.relicforge.<id>} line.
 */
public enum LastingStatus {
    RESIST("resist", false),
    IMMUNE("immune", "resist", false),
    WEAKNESS("weakness", true),
    GUARDING("guarding", false),
    GUARDED("guarded", false),
    LINKING("linking", false),
    LINKED("linked", true),
    ECHOED("echoed", "linked", true),
    RAISED("raised", false),
    LOWERED("lowered", true),
    /** Raised where higher is worse (gravity, fall damage), and lowered where lower is better. */
    RAISED_HARM("raised_harm", "raised", true),
    LOWERED_GOOD("lowered_good", "lowered", false),
    MEND("mend", false),
    UNDYING("undying", false),
    SHAPE("shape", false),
    COVER_BLOWN("cover_blown", "shape", true),
    TAUNTED("taunted", true),
    LURED("lured", "taunted", true),
    PACIFIED("pacified", true),
    REVEAL("reveal", false),
    RECALL("recall", false),
    BOON("boon", false),
    // the damage payloads' wounds (effect.Wounds, 2026-10-23)
    RUPTURING("rupturing", true),
    BARBED("barbed", true),
    LACERATED("lacerated", true),
    GRIEVOUS("grievous", true);

    private final String id, glyph;
    private final boolean harmful;

    LastingStatus(String id, boolean harmful) {
        this(id, id, harmful);
    }

    LastingStatus(String id, String glyph, boolean harmful) {
        this.id = id;
        this.glyph = glyph;
        this.harmful = harmful;
    }

    public String id() {
        return id;
    }

    /** The glyph its cell shows (a data boon may show its own instead, see {@link #boonGlyph}). */
    public String glyph() {
        return glyph;
    }

    public boolean harmful() {
        return harmful;
    }

    public StackEntry.Kind kind() {
        return harmful ? StackEntry.Kind.HEX : StackEntry.Kind.STATUS;
    }

    /** {@code status.relicforge.<id>}: the cell's name, with one {@code %s} for its arguments when it takes any. */
    public String langKey() {
        return "status.relicforge." + id;
    }

    /** The glyph for data boon {@code id}: its own when it has one (stoneskin, sanctuary, regrowth), else the boon's. */
    public static String boonGlyph(String id) {
        return StackGlyphs.has(id) ? id : BOON.glyph;
    }

    // --- names -------------------------------------------------------------------------------------

    private static final char SEP = '|';

    /** The name a cell of {@code status} carries: its lang key and {@code args} (each "#lang.key" or literal text). */
    public String text(String... args) {
        StringBuilder sb = new StringBuilder(langKey());
        for (String a : args) {
            if (a == null || a.isEmpty()) continue;
            sb.append(SEP).append(a.replace(SEP, '/'));
        }
        return sb.toString();
    }

    /** A cell's name split back into its lang key (first) and arguments. */
    public static List<String> parts(String text) {
        List<String> out = new ArrayList<>();
        int from = 0;
        for (int i = 0; i <= text.length(); i++) {
            if (i == text.length() || text.charAt(i) == SEP) {
                out.add(text.substring(from, i));
                from = i + 1;
            }
        }
        return out;
    }

    /** An argument that is a lang key ({@code #key}), or null for literal text. */
    public static String key(String arg) {
        return arg.startsWith("#") && arg.length() > 1 ? arg.substring(1) : null;
    }

    /** What to show for a lang key with no line: its last part, words capitalised ("generic.armor_toughness" → "Armor Toughness"). */
    public static String fallback(String key) {
        String last = key.substring(Math.max(key.lastIndexOf('.'), key.lastIndexOf(':')) + 1);
        StringBuilder sb = new StringBuilder();
        for (String w : last.split("_")) {
            if (w.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return sb.toString();
    }

    /** Damage words a resist names, as arguments: the plain words have lines of their own, tags and ids show their name. */
    public static String[] damageArgs(List<String> words) {
        String[] out = new String[words.size()];
        for (int i = 0; i < words.size(); i++) {
            String w = words.get(i).toLowerCase(Locale.ROOT);
            out[i] = w.startsWith("#") || w.contains(":") ? fallback(w.replace('/', '.')) : "#status.relicforge.damage." + w;
        }
        return out;
    }

    /** What a reveal shows, as an argument. */
    public static String revealArg(String what) {
        return "#status.relicforge.reveal." + what;
    }
}
