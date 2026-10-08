package com.jams.relicforge.core.rune;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Works out one array of a wild trap (rf148): which of its slots' runes are carved, the awl that cut them
 * (it cuts whatever the runes need; its rank grows with the place's danger and how many runes there are),
 * where each sits on the slate, and how much charge it was left with. Every carving it gives compiles
 * against the focus it was planned for, exactly as a player's would.
 */
public final class TrapPlanner {
    private TrapPlanner() {}

    /** Layouts tried before giving up on a part. */
    static final int ATTEMPTS = 8;
    /** How much likelier an optional rune is per step of danger. */
    static final double DANGER_CHANCE = 0.1;

    /** A planned array: its strokes in order, the runes they read as, the awl, its program and its charge. */
    public record Carving(List<Stroke> strokes, List<String> runes, Awl awl, Program program, double charge) {}

    /** Whether a part's runes could borrow a focus relic (so a wild array of it gets one set in it). */
    public static boolean wantsFocus(TrapBlueprint.Part part, RuneBook book) {
        for (String slot : part.runes()) {
            for (String id : TrapBlueprint.Slot.parse(slot).options()) {
                RuneDef r = book.get(id);
                if (r != null && (r.kind().focus() || !r.requiresAny().isEmpty())) return true;
            }
        }
        return false;
    }

    /**
     * @param focus the relic it will be set with (null for none); runes it can't serve aren't chosen
     * @return the carving, or null if this focus can't carry the part or its runes won't fit a slate
     */
    public static Carving plan(TrapBlueprint.Part part, RuneBook book, int danger, Focus focus, SeededRandom rng) {
        for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
            List<RuneDef> runes = choose(part, book, danger, focus, rng);
            if (runes == null) return null;
            Set<String> families = new TreeSet<>();
            for (RuneDef r : runes) if (!r.family().isEmpty()) families.add(r.family());
            int rank = Math.max(0, Math.min(4, danger));
            while (rank < 4 && Awl.RUNES[rank] < runes.size()) rank++;
            Awl awl = new Awl(4, rank, families);
            List<Stroke> strokes = SlateLayout.lay(runes.stream().map(RuneDef::shape).toList(), rng);
            if (strokes == null) continue;
            ArrayCompiler.Result r = ArrayCompiler.compile(strokes, book, awl, focus);
            if (!r.ok()) continue;
            int firings = 5 + 2 * danger + rng.nextInt(5);
            double charge = Math.min(SlatePanel.MAX_CHARGE[rank], r.program().cost() * firings);
            return new Carving(strokes, runes.stream().map(RuneDef::id).toList(), awl, r.program(), charge);
        }
        return null;
    }

    /** One rune per slot that comes up; null if a slot that must be carved has no rune this focus suits. */
    static List<RuneDef> choose(TrapBlueprint.Part part, RuneBook book, int danger, Focus focus, SeededRandom rng) {
        List<RuneDef> out = new ArrayList<>();
        for (String text : part.runes()) {
            TrapBlueprint.Slot slot = TrapBlueprint.Slot.parse(text);
            boolean must = slot.chance() >= 1;
            if (!must && !rng.chance(slot.chance() + DANGER_CHANCE * danger)) continue;
            List<String> opts = new ArrayList<>(slot.options());
            RuneDef pick = null;
            while (!opts.isEmpty() && pick == null) {
                RuneDef r = book.get(opts.remove(rng.nextInt(opts.size())));
                if (r != null && serves(r, focus)) pick = r;
            }
            if (pick != null) out.add(pick);
            else if (must) return null;
        }
        return out;
    }

    /** The focus can carry this rune (or it borrows nothing from one). */
    static boolean serves(RuneDef r, Focus focus) {
        if (r.kind().focus() && (focus == null || focus.brew())) return false;
        if (r.requiresAny().isEmpty()) return true;
        return focus != null && focus.hasAny(r.requiresAny());
    }
}
