package com.jams.relicforge.core.archivist;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import java.util.Locale;

/**
 * How a journal line reads on the page (design 3.2): from entry 4 on, more and more of its words are eaten by the
 * Blight's writing (drawn as Minecraft's scrambled text, {@code §k}), now and then a word stutters, and a line in the
 * other hand (lang lines starting with {@code |}) is the Blight's own: Hive blue, in capitals. Returns text with legacy
 * formatting codes, which the guide canvas draws as given. Deterministic per entry and line, so a page reads the same
 * every time it is opened.
 */
public final class JournalText {
    private JournalText() {}

    public static final String GLYPHS = "§k", RESET = "§r", OTHER_HAND = "§b";

    /** The share of words eaten in entry {@code n}: none to entry 3, then 3% more each entry. */
    public static double eaten(int n) {
        if (n > Journal.ENTRIES) return 0; // the cured voice's memories of the Climb (Transcendent) read clear
        return Math.max(0, n - 3) * 0.03;
    }

    /** Whether a raw lang line is in the other hand. */
    public static boolean otherHand(String raw) {
        return raw.startsWith("|");
    }

    /** Line {@code line} of entry {@code n}, as drawn. */
    public static String line(String raw, int n, int line) {
        if (otherHand(raw)) return OTHER_HAND + raw.substring(1).toUpperCase(Locale.ROOT) + RESET;
        double eat = eaten(n);
        if (eat <= 0) return raw;
        SeededRandom rng = new SeededRandom(Seeds.combine(Seeds.ofString("archivist.journal"), n * 64L + line));
        String[] words = raw.split(" ");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < words.length; i++) {
            if (i > 0) b.append(' ');
            String w = words[i];
            if (rng.chance(eat)) b.append(GLYPHS).append(w).append(RESET);
            else {
                b.append(w);
                if (n >= 7 && rng.chance(eat * 0.25)) b.append(' ').append(w);
            }
        }
        return b.toString();
    }

    /** Entry {@code n}'s title, as drawn: the eleventh can't keep count any more. */
    public static String title(String raw, int n) {
        return n == 11 ? raw + " " + GLYPHS + "40,1" + n + "?" + RESET : raw;
    }

    /**
     * Whether the Ledger misprints something right now (design 3.3): a contract's pay or a line of marginalia, flickering
     * on {@code seed} (an offer or line) every {@code window} ticks, more often as more of the journal surfaces.
     */
    public static boolean misprint(long seed, long tick, int window, int corruption, double perEntry) {
        if (corruption <= 0) return false;
        SeededRandom rng = new SeededRandom(Seeds.combine(seed, tick / Math.max(1, window)));
        return rng.chance(Math.min(0.6, corruption * perEntry));
    }
}
