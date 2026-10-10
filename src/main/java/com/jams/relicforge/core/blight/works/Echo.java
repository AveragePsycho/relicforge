package com.jams.relicforge.core.blight.works;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * How a Hive copies without understanding (the Works design section 6, rf219): the text its glyph walls resolve into
 * for a beat (lines it took from signs and books, cut up and reordered, sometimes a player's name), and the pitch it
 * bends a borrowed sound to (into its chord, slowed). Pure, so it can be tested.
 */
public final class Echo {
    private Echo() {}

    /** Lines of text a Hive keeps, and the sounds it keeps (newest first). */
    public static final int READ_KEEP = 24, HEARD_KEEP = 12;
    /** Ticks between a watched Hive's chances to write (and to replay a sound), and how long the text shows (a beat). */
    public static final int WRITE_EVERY = 600, SOUND_EVERY = 300, SHOWN = 40;
    /** The most words a stretch of writing holds, and its longest line in characters. */
    public static final int WORDS = 5, LINE = 18;

    /**
     * A stretch of writing from what it has read: two to {@link #WORDS} words from up to two of its lines, kept in
     * their own order inside a line but the lines swapped about, or (one time in four, when it knows any) a name on
     * its own. Upper case, letters and digits only. Empty when it has read nothing and knows no names.
     */
    public static String cutUp(List<String> lines, List<String> names, long seed) {
        SeededRandom rng = new SeededRandom(seed ^ 0x6A09E667F3BCC908L);
        List<String> words = new ArrayList<>();
        if (!names.isEmpty() && (lines.isEmpty() || rng.nextInt(4) == 0)) return clean(names.get(rng.nextInt(names.size())));
        if (lines.isEmpty()) return "";
        int take = Math.min(2, lines.size());
        List<String> picked = new ArrayList<>();
        for (int i = 0; i < take; i++) {
            String l = lines.get(rng.nextInt(lines.size()));
            if (!picked.contains(l) || lines.size() == 1) picked.add(l);
        }
        // The later line first: reordered.
        for (int i = picked.size() - 1; i >= 0; i--) {
            String[] ws = clean(picked.get(i)).split(" +");
            List<String> real = new ArrayList<>();
            for (String w : ws) if (!w.isEmpty()) real.add(w);
            if (real.isEmpty()) continue;
            int n = Math.min(real.size(), 1 + rng.nextInt(3));
            int from = rng.nextInt(real.size() - n + 1);
            words.addAll(real.subList(from, from + n));
        }
        while (words.size() > WORDS) words.remove(words.size() - 1);
        return String.join(" ", words);
    }

    /** Upper case, letters, digits and single spaces. */
    static String clean(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toUpperCase(Locale.ROOT).toCharArray()) {
            if (Character.isLetterOrDigit(c)) b.append(c);
            else if (b.length() > 0 && b.charAt(b.length() - 1) != ' ') b.append(' ');
        }
        return b.toString().trim();
    }

    /** The writing broken into lines of at most {@link #LINE} characters (a long word stays whole). */
    public static List<String> lines(String text) {
        List<String> out = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        for (String w : text.split(" ")) {
            if (w.isEmpty()) continue;
            if (b.length() > 0 && b.length() + 1 + w.length() > LINE) {
                out.add(b.toString());
                b.setLength(0);
            }
            if (b.length() > 0) b.append(' ');
            b.append(w);
        }
        if (b.length() > 0) out.add(b.toString());
        return out;
    }

    /**
     * How much of the writing shows {@code t} ticks into its beat (0 to 1): it surfaces out of the glyphs, holds, and
     * sinks back (0 before and after).
     */
    public static double shown(double t) {
        if (t < 0 || t >= SHOWN) return 0;
        double p = t / SHOWN;
        return p < 0.25 ? p / 0.25 : p > 0.75 ? (1 - p) / 0.25 : 1;
    }

    /**
     * The two pitches a borrowed sound is replayed at: slowed (0.5 to 0.7), and the same a fifth up, quieter (the
     * Hive's chord). Never speech: only sounds, never words.
     */
    public static float[] bend(long seed) {
        SeededRandom rng = new SeededRandom(seed ^ 0xBB67AE8584CAA73BL);
        float low = (float) rng.nextDouble(0.5, 0.7);
        return new float[]{low, low * 1.5f};
    }
}
