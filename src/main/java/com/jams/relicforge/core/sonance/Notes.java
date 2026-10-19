package com.jams.relicforge.core.sonance;

import com.jams.relicforge.core.random.Seeds;

import java.util.ArrayList;
import java.util.List;

/**
 * Notes and harmony for the Sonance cornerstone. Every kind of creature and block rings at one of 24 notes (two
 * octaves, as a note block plays them, F#3 to F5), taken from its id, so a zombie is the same note in every world and
 * on every relic. A chord is graded by its intervals: unisons, thirds, fourths, fifths and sixths are consonant;
 * seconds, sevenths and the tritone are not.
 */
public final class Notes {
    private Notes() {}

    public static final int COUNT = 24;
    private static final String[] NAMES = {"F#", "G", "G#", "A", "A#", "B", "C", "C#", "D", "D#", "E", "F"};

    /** The note a kind rings at: fixed by its id. */
    public static int of(String id) {
        return (int) Math.floorMod(Seeds.mix(Seeds.ofString("sonance:" + id)), (long) COUNT);
    }

    /** "C4", "F#3": the note's name as a note block would play it. */
    public static String name(int note) {
        int n = Math.floorMod(note, COUNT);
        return NAMES[n % 12] + (3 + (n + 6) / 12);
    }

    /** The pitch a note-block sound plays {@code note} at (0.5 to 2). */
    public static float pitch(int note) {
        return (float) Math.pow(2, (Math.floorMod(note, COUNT) - 12) / 12.0);
    }

    /** The interval between two notes, folded into an octave and inverted: 0 (unison) to 6 (tritone). */
    public static int interval(int a, int b) {
        int i = Math.floorMod(a - b, 12);
        return Math.min(i, 12 - i);
    }

    /** Unison, thirds, fourths and fifths (their inversions included). */
    public static boolean consonant(int a, int b) {
        int i = interval(a, b);
        return i == 0 || i == 3 || i == 4 || i == 5;
    }

    /** The share of a chord's pairs that are consonant: 0 for a single note or none, 1 when every pair is. */
    public static double harmony(List<Integer> notes) {
        int pairs = 0, good = 0;
        for (int i = 0; i < notes.size(); i++) {
            for (int j = i + 1; j < notes.size(); j++) {
                pairs++;
                if (consonant(notes.get(i), notes.get(j))) good++;
            }
        }
        return pairs == 0 ? 0 : good / (double) pairs;
    }

    /**
     * How much harder a chord strikes than a lone note: each note past the first adds 15%, and harmony up to 35% more.
     */
    public static double chordPower(List<Integer> notes) {
        if (notes.isEmpty()) return 0;
        return 1 + 0.15 * (notes.size() - 1) + 0.35 * harmony(notes);
    }

    /** The notes of {@code tunings}. */
    public static List<Integer> notes(List<Tuning> tunings) {
        List<Integer> out = new ArrayList<>();
        for (Tuning t : tunings) out.add(t.note());
        return out;
    }
}
