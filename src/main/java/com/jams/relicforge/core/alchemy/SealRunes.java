package com.jams.relicforge.core.alchemy;

import com.jams.relicforge.core.rune.ArrayCompiler;
import com.jams.relicforge.core.rune.Awl;
import com.jams.relicforge.core.rune.Clause;
import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.RuneDef;
import com.jams.relicforge.core.rune.RuneTypes;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.ui.panel.Txt;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Reads the runes pressed into a flask's wax seal (rf114). A seal is a tiny array about its bearer: one
 * When rune says when the flask goes off on its own (drunk, burst at their feet, or wiped on their blade),
 * and a better awl leaves room for a twist or two (amplify, delay, every). The rune grammar and the awl's
 * limits are an array's ({@link ArrayCompiler}), with the When runes a bearer can trip.
 */
public final class SealRunes {
    private SealRunes() {}

    /** Most runes a seal holds, by awl rank: the When alone, then up to two twists. */
    public static final int[] MAX = {1, 2, 2, 3, 3};
    /** Least ticks between two firings of the same seal. */
    public static final int REST = 60;
    /** How much more toxic an amplified draught is, per amplify. */
    public static final double AMPLIFY_TOXICITY = 2;

    /**
     * A compiled seal.
     *
     * @param when  the trigger (a {@link RuneTypes#SEAL_WHEN})
     * @param arg   its number: share of health for wounded, seconds for pulse, range for sight
     * @param power how strongly the brew lands (x)
     * @param toxic how much more toxic the draught is (x)
     */
    public record Seal(String when, double arg, double power, double toxic, int delayTicks, int every, List<Map<String, Object>> lines) {}

    public record Result(List<RuneDef> runes, Seal seal, List<ArrayCompiler.Problem> problems) {
        public boolean ok() {
            return seal != null;
        }
    }

    public static int max(Awl awl) {
        return Math.min(awl.maxRunes(), MAX[awl.rank()]);
    }

    public static Result compile(List<Stroke> strokes, RuneBook book, Awl awl) {
        List<RuneDef> runes = new ArrayList<>();
        List<ArrayCompiler.Problem> problems = new ArrayList<>();
        for (int i = 0; i < strokes.size(); i++) {
            Stroke s = strokes.get(i);
            String bad = s.problem();
            RuneDef r = bad == null ? book.read(s) : null;
            runes.add(r);
            if (bad != null) problems.add(problem(i, "stroke_" + bad));
            else if (r == null) problems.add(problem(i, "unknown"));
        }
        if (strokes.size() > max(awl)) problems.add(new ArrayCompiler.Problem(-1, "seal_too_many", List.of((double) max(awl))));

        RuneDef when = null;
        double power = 1, toxic = 1;
        int delay = 0, every = 1;
        boolean twisted = false;
        for (int i = 0; i < runes.size(); i++) {
            RuneDef r = runes.get(i);
            if (r == null) continue;
            if (r.tier() > awl.tier()) problems.add(new ArrayCompiler.Problem(i, "tier", List.of(Txt.of("rune.relicforge.tier." + r.tier()))));
            else if (!awl.cuts(r)) problems.add(new ArrayCompiler.Problem(i, "family", List.of(Txt.of("rune.relicforge.family." + r.family()))));
            switch (r.clause()) {
                case WHEN -> {
                    if (!RuneTypes.SEAL_WHEN.contains(r.type())) problems.add(problem(i, "seal_when"));
                    else if (when != null) problems.add(problem(i, "seal_one_when"));
                    else {
                        if (twisted) problems.add(new ArrayCompiler.Problem(i, "order", List.of(Txt.of("rune.relicforge.clause.when"),
                                Txt.of("rune.relicforge.clause.how"))));
                        when = r;
                    }
                }
                case HOW -> {
                    twisted = true;
                    switch (r.type()) {
                        case "amplify" -> {
                            power *= r.num("power", 1.5);
                            toxic *= AMPLIFY_TOXICITY;
                        }
                        case "delay" -> delay += (int) Math.round(r.num("seconds", 1) * 20);
                        case "every" -> every = Math.max(every, (int) Math.max(2, Math.min(8, r.num("n", 3))));
                        default -> problems.add(problem(i, "seal_how"));
                    }
                }
                default -> problems.add(problem(i, "seal_clause"));
            }
        }
        if (when == null && problems.stream().noneMatch(p -> p.key().equals("seal_when"))) problems.add(problem(-1, "seal_no_when"));
        if (!problems.isEmpty()) return new Result(runes, null, problems);

        double arg = switch (when.type()) {
            case "wounded" -> Math.max(0.05, Math.min(0.95, when.num("share", 0.4)));
            case "pulse" -> Math.max(3, when.num("seconds", 2) * 5); // a flask a pulse would empty fast: every 10 s for the plain rune
            case "sight" -> when.num("range", 16);
            default -> 0;
        };
        List<Map<String, Object>> lines = new ArrayList<>();
        lines.add(Txt.of("rune.relicforge.seal.when." + when.type(), display(when.type(), arg)));
        if (power != 1) lines.add(Txt.of("rune.relicforge.seal.amplify", Math.round(power * 100) / 100.0, Math.round(toxic * 100) / 100.0));
        if (delay > 0) lines.add(Txt.of("rune.relicforge.how.delay", delay / 20.0));
        if (every > 1) lines.add(Txt.of("rune.relicforge.how.every", (double) every));
        return new Result(runes, new Seal(when.type(), arg, power, toxic, delay, every, lines), List.of());
    }

    /** The number a trigger's line shows: wounded's share as a percentage. */
    public static double display(String when, double arg) {
        return when.equals("wounded") ? Math.round(arg * 100) : arg;
    }

    /**
     * Whether the bearer's health just crossed a wounded seal's line: above it last look, below it now.
     * Healing back over the line re-arms it.
     */
    public static boolean crossed(double before, double now, double line) {
        return before >= line && now < line;
    }

    private static ArrayCompiler.Problem problem(int stroke, String key) {
        return new ArrayCompiler.Problem(stroke, key, List.of());
    }
}
