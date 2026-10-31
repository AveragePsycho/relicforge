package com.jams.relicforge.core.secret;

import com.jams.relicforge.core.random.SeededRandom;

/**
 * One world's House Script (S4 B): which of the {@link HouseScript} glyphs means which {@link Word}, shuffled from the
 * secret's seed, so glyph 17 is "door" on one server and "three" on the next. Pure.
 */
public final class Script {
    private final int[] glyphOf = new int[Word.values().length];
    private final Word[] wordOf = new Word[HouseScript.COUNT];

    private Script() {}

    /** The script for {@code seed}. */
    public static Script roll(long seed) {
        SeededRandom r = new SeededRandom(seed);
        int[] g = new int[HouseScript.COUNT];
        for (int i = 0; i < g.length; i++) g[i] = i;
        for (int i = g.length - 1; i > 0; i--) {
            int j = r.nextInt(i + 1);
            int t = g[i];
            g[i] = g[j];
            g[j] = t;
        }
        Script s = new Script();
        Word[] words = Word.values();
        for (int i = 0; i < words.length; i++) {
            s.glyphOf[i] = g[i];
            s.wordOf[g[i]] = words[i];
        }
        return s;
    }

    /** The glyph that writes {@code w}. */
    public int glyph(Word w) {
        return glyphOf[w.ordinal()];
    }

    /** What glyph {@code g} means. */
    public Word word(int g) {
        return wordOf[Math.floorMod(g, HouseScript.COUNT)];
    }

    /** Words written out: one glyph each. */
    public int[] write(Word... words) {
        int[] out = new int[words.length];
        for (int i = 0; i < words.length; i++) out[i] = glyph(words[i]);
        return out;
    }
}
