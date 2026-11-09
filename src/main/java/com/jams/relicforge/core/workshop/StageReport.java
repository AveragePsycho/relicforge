package com.jams.relicforge.core.workshop;

import java.util.ArrayList;
import java.util.List;

/**
 * The results card after a crafting minigame (rf191): the score as a grade, and a few lines saying where it
 * came from and what cost points, so a smith can get better on purpose. Lines are translation keys under
 * {@code report.relicforge.} with one argument each (already formatted), and a tone.
 */
public record StageReport(double score, List<Line> lines) {
    public enum Tone { GOOD, FAIR, POOR, PLAIN }

    public record Line(String key, String arg, Tone tone) {
        /**
         * The lang key the card shows this line with. The older games give a short key ("heat.band"), the rf750
         * forging games the whole key ("report.relicforge.cast.purity"); prefixing those again showed the raw key.
         */
        public String langKey() {
            return key.startsWith("report.") ? key : "report.relicforge." + key;
        }
    }

    public StageReport {
        lines = List.copyOf(lines);
    }

    /** The grade for a score: S from 0.93 (Perfect), A from 0.82, B from 0.64, C from 0.42, else D (the quality bands). */
    public static String grade(double score) {
        if (score >= Grading.PERFECT) return "S";
        if (score >= Grading.MASTERWORK) return "A";
        if (score >= Grading.FINE) return "B";
        if (score >= Grading.PLAIN) return "C";
        return "D";
    }

    public String grade() {
        return grade(score);
    }

    public static Builder of(double score) {
        return new Builder(score);
    }

    /** "73%". */
    public static String pct(double v) {
        return Math.round(v * 100) + "%";
    }

    /** Good from {@code good}, fair from {@code fair}, else poor. */
    public static Tone tone(double v, double good, double fair) {
        return v >= good ? Tone.GOOD : v >= fair ? Tone.FAIR : Tone.POOR;
    }

    public static final class Builder {
        private final double score;
        private final List<Line> lines = new ArrayList<>();

        private Builder(double score) {
            this.score = score;
        }

        public Builder line(String key, String arg, Tone tone) {
            lines.add(new Line(key, arg, tone));
            return this;
        }

        public Builder line(String key, int arg, Tone tone) {
            return line(key, String.valueOf(arg), tone);
        }

        public StageReport build() {
            return new StageReport(Math.max(0, Math.min(1, score)), lines);
        }
    }
}
