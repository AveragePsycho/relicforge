package com.jams.relicforge.core.secret;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * An Incident Board's contents (secrets design, "The board"): pinned cards and sticky notes on the cork, red thread
 * between them, the drawer of unpinned pins, and the Key (players' guess for each glyph; three right at once ink in for
 * good, S7 A). The board never says "correct": its tells are a thread pulled taut between two clues of one Fact, and
 * brass pins once every clue of a Fact is strung together (S6 A). Positions are fractions of the cork (0-1). Pure.
 */
public final class Board {
    /** Most pins (cards and notes) one board holds; most threads; most pins in the drawer. */
    public static final int MOST_PINS = 96, MOST_THREADS = 160, MOST_DRAWN = 48;
    /** Longest sticky note. */
    public static final int NOTE_LENGTH = 60;
    /** Right guesses that must stand at once to ink in. */
    public static final int INK_AT_ONCE = 3;
    /** How long an unpinned pin waits in the drawer (real milliseconds): three days. */
    public static final long DRAWER_KEEP = 3L * 24 * 3600 * 1000;

    /** A pin: a card (or, with no card, a sticky note), who put it up, where. */
    public static final class Pin {
        public final int id;
        public final Evidence card;
        public final String note;
        public final String by;
        public float x, y;
        /** Jams 2026-11-03: how big it's pinned up, 0 (a slip) to {@link #SIZES} - 1; resized on the cork. */
        public int size = DEFAULT_SIZE;

        public Pin(int id, Evidence card, String note, String by, float x, float y) {
            this.id = id;
            this.card = card;
            this.note = note == null ? "" : note;
            this.by = by == null ? "" : by;
            this.x = clamp(x);
            this.y = clamp(y);
        }

        public boolean isNote() {
            return card == null;
        }
    }

    /** An unpinned pin and when (real time) it went in the drawer. */
    public record Drawn(Pin pin, long at) {}

    public final List<Pin> pins = new ArrayList<>();
    /** Threads as pairs of pin ids, smaller first. */
    public final List<int[]> threads = new ArrayList<>();
    public final List<Drawn> drawer = new ArrayList<>();
    /** The guessed word (ordinal) for each glyph, -1 for none; which are inked. */
    public final int[] guess = new int[HouseScript.COUNT];
    public final boolean[] inked = new boolean[HouseScript.COUNT];
    /** The secret the Key and its inked glyphs belong to. */
    public int keyRoll;
    public int nextId = 1;

    public Board() {
        Arrays.fill(guess, -1);
    }

    static float clamp(float v) {
        return Float.isNaN(v) ? 0.5f : Math.max(0, Math.min(1, v));
    }

    public Pin find(int id) {
        for (Pin p : pins) if (p.id == id) return p;
        return null;
    }

    /** Whether a card with {@code key} ({@link Evidence#key}) is pinned up. */
    public boolean pinned(String key) {
        for (Pin p : pins) if (p.card != null && p.card.key().equals(key)) return true;
        return false;
    }

    /**
     * Pins a card or a note; null when the board is full, the note empty, or that card is pinned up already (Jams
     * 2026-11-03: a board holds each card once). The same card waiting in the drawer comes out of it.
     */
    public Pin pin(Evidence card, String note, String by, float x, float y) {
        if (pins.size() >= MOST_PINS) return null;
        if (card != null) {
            if (pinned(card.key())) return null;
            drawer.removeIf(d -> d.pin().card != null && d.pin().card.key().equals(card.key()));
        }
        if (card == null) {
            note = note == null ? "" : note.strip();
            if (note.isEmpty()) return null;
            if (note.length() > NOTE_LENGTH) note = note.substring(0, NOTE_LENGTH);
        }
        Pin p = new Pin(nextId++, card, card == null ? note : "", by, x, y);
        pins.add(p);
        return p;
    }

    /** Sizes a pin can be (the screen draws each a step bigger); a new pin's. */
    public static final int SIZES = 4, DEFAULT_SIZE = 1;

    /** Resizes a pin (clamped to the sizes there are); false if there's no such pin or nothing changed. */
    public boolean resize(int id, int size) {
        Pin p = find(id);
        int s = Math.max(0, Math.min(SIZES - 1, size));
        if (p == null || p.size == s) return false;
        p.size = s;
        return true;
    }

    public boolean move(int id, float x, float y) {
        Pin p = find(id);
        if (p == null) return false;
        p.x = clamp(x);
        p.y = clamp(y);
        return true;
    }

    /** Takes a pin down into the drawer, its threads cut. */
    public boolean unpin(int id, long now) {
        Pin p = find(id);
        if (p == null) return false;
        pins.remove(p);
        threads.removeIf(t -> t[0] == id || t[1] == id);
        drawer.add(new Drawn(p, now));
        while (drawer.size() > MOST_DRAWN) drawer.remove(0);
        return true;
    }

    /** Puts the {@code i}th pin in the drawer back where it was (one already pinned up again just leaves the drawer). */
    public boolean restore(int i) {
        if (i < 0 || i >= drawer.size()) return false;
        Pin p = drawer.get(i).pin();
        if (p.card != null && pinned(p.card.key())) {
            drawer.remove(i);
            return true;
        }
        if (pins.size() >= MOST_PINS) return false;
        pins.add(drawer.remove(i).pin());
        return true;
    }

    /** Jams 2026-11-03: takes the {@code i}th pin out of the drawer for good (into someone's Casebook, or thrown away). */
    public Pin take(int i) {
        if (i < 0 || i >= drawer.size()) return null;
        return drawer.remove(i).pin();
    }

    /**
     * Each card once (Jams 2026-11-03): later pins of a card already pinned come down (threads and all), and drawer
     * entries of a pinned card, or a second of one in the drawer, go. For boards saved with duplicates. True if any went.
     */
    public boolean tidy() {
        java.util.Set<String> seen = new java.util.HashSet<>();
        boolean any = false;
        for (int i = 0; i < pins.size(); i++) {
            Pin p = pins.get(i);
            if (p.card == null || seen.add(p.card.key())) continue;
            int id = p.id;
            pins.remove(i--);
            threads.removeIf(t -> t[0] == id || t[1] == id);
            any = true;
        }
        for (int i = 0; i < drawer.size(); i++) {
            Pin p = drawer.get(i).pin();
            if (p.card == null || seen.add(p.card.key())) continue;
            drawer.remove(i--);
            any = true;
        }
        return any;
    }

    /** Drawer pins older than {@link #DRAWER_KEEP} go for good. */
    public boolean expire(long now) {
        return drawer.removeIf(d -> now - d.at() > DRAWER_KEEP);
    }

    public boolean thread(int a, int b) {
        if (a == b || find(a) == null || find(b) == null || threads.size() >= MOST_THREADS || threaded(a, b)) return false;
        threads.add(new int[] {Math.min(a, b), Math.max(a, b)});
        return true;
    }

    public boolean cut(int a, int b) {
        int lo = Math.min(a, b), hi = Math.max(a, b);
        return threads.removeIf(t -> t[0] == lo && t[1] == hi);
    }

    public boolean threaded(int a, int b) {
        int lo = Math.min(a, b), hi = Math.max(a, b);
        for (int[] t : threads) if (t[0] == lo && t[1] == hi) return true;
        return false;
    }

    /** A new secret (a season turn): the Key starts over. Old cards stay pinned, yellowed. */
    public boolean season(int roll) {
        if (keyRoll == roll) return false;
        keyRoll = roll;
        Arrays.fill(guess, -1);
        Arrays.fill(inked, false);
        return true;
    }

    /**
     * Most wrong guesses that may stand on the sheet (not inked) for anything to ink (Jams 2026-11-03): a sheet filled
     * with guesses to sweep the script never inks; a few words really worked out still do.
     */
    public static final int MOST_WRONG = 2;

    /**
     * Someone writes {@code word} (an ordinal, -1 to rub out) as their guess for {@code glyph}. If {@link #INK_AT_ONCE}
     * or more guesses on the sheet are now right and not yet inked, and no more than {@link #MOST_WRONG} of the rest
     * are wrong, they all ink in. Returns how many inked.
     */
    public int guess(int glyph, int word, Script script) {
        if (glyph < 0 || glyph >= guess.length || inked[glyph]) return 0;
        guess[glyph] = word < 0 || word >= Word.values().length ? -1 : word;
        List<Integer> right = new ArrayList<>();
        int wrong = 0;
        for (int g = 0; g < guess.length; g++) {
            if (inked[g] || guess[g] < 0) continue;
            if (script.word(g).ordinal() == guess[g]) right.add(g);
            else wrong++;
        }
        if (right.size() < INK_AT_ONCE || wrong > MOST_WRONG) return 0;
        for (int g : right) inked[g] = true;
        return right.size();
    }

    /** The word under an inked glyph, or null. */
    public Word inkedWord(int glyph) {
        return glyph >= 0 && glyph < inked.length && inked[glyph] ? Word.values()[guess[glyph]] : null;
    }

    /**
     * Boards joining (rf655): takes in everything on {@code o}, a board that now sits at column {@code col} and row
     * {@code rowFromTop} of a joined board {@code cols} x {@code rows} with this one; its pins keep their place on the
     * wall. Pins past {@link #MOST_PINS} go in the drawer. The Key keeps what either had inked.
     */
    public void absorb(Board o, int col, int rowFromTop, int cols, int rows, long now) {
        Map<Integer, Integer> ids = new HashMap<>();
        for (Pin p : o.pins) {
            float x = (col + p.x) / Math.max(1, cols), y = (rowFromTop + p.y) / Math.max(1, rows);
            Pin q = new Pin(nextId++, p.card, p.note, p.by, clamp(x), clamp(y));
            q.size = p.size;
            if (pins.size() < MOST_PINS) {
                pins.add(q);
                ids.put(p.id, q.id);
            } else drawer.add(new Drawn(q, now));
        }
        for (int[] t : o.threads) {
            Integer a = ids.get(t[0]), b = ids.get(t[1]);
            if (a != null && b != null) thread(a, b);
        }
        for (Drawn d : o.drawer) {
            Pin q = new Pin(nextId++, d.pin().card, d.pin().note, d.pin().by, d.pin().x, d.pin().y);
            q.size = d.pin().size;
            drawer.add(new Drawn(q, d.at()));
        }
        while (drawer.size() > MOST_DRAWN) drawer.remove(0);
        if (o.keyRoll == keyRoll)
            for (int g = 0; g < inked.length; g++)
                if (o.inked[g] && !inked[g]) {
                    inked[g] = true;
                    guess[g] = o.guess[g];
                }
        tidy();   // the same card on both boards: once
        o.pins.clear();
        o.threads.clear();
        o.drawer.clear();
    }

    /**
     * Pin holes (S6 A): cards of this secret whose Fact names a Backrooms level nobody on the board (whoever pinned a
     * card or found one) has been to. {@code been} says whether a name has been to a level.
     */
    public Set<Integer> holes(SecretWeb web, int roll, java.util.function.BiPredicate<String, String> been) {
        Set<Integer> out = new HashSet<>();
        if (!web.tuning.pinHoles) return out;
        Set<String> names = new HashSet<>();
        for (Pin p : pins) {
            if (!p.by.isEmpty()) names.add(p.by);
            if (p.card != null && !p.card.finder().isEmpty()) names.add(p.card.finder());
        }
        for (Pin p : pins) {
            if (!live(p, roll) || p.card.clue() >= web.clues.size()) continue;
            String level = SealRules.level(web.facts.get(web.clues.get(p.card.clue()).fact()));
            if (level == null) continue;
            boolean any = false;
            for (String n : names) any |= been.test(n, level);
            if (!any) out.add(p.id);
        }
        return out;
    }

    /** Whether a card is a clue of the current secret. */
    private static boolean live(Pin p, int roll) {
        return p != null && p.card != null && p.card.clue() >= 0 && p.card.roll() == roll;
    }

    /** The one real hint (S6 A): a thread between two clues of the same Fact pulls taut. */
    public boolean taut(int[] thread, SecretWeb web, int roll) {
        if (!web.tuning.tautThreads) return false;
        Pin a = find(thread[0]), b = find(thread[1]);
        if (!live(a, roll) || !live(b, roll) || a.card.clue() >= web.clues.size() || b.card.clue() >= web.clues.size()) return false;
        return a.card.clue() != b.card.clue() && web.clues.get(a.card.clue()).fact() == web.clues.get(b.card.clue()).fact();
    }

    /** Pins that turn brass: clues of a Fact whose every clue is pinned and strung together, one way or another. */
    public Set<Integer> brass(SecretWeb web, int roll) {
        Map<Integer, List<Integer>> byFact = new HashMap<>();
        Map<Integer, List<Integer>> links = new HashMap<>();
        for (int[] t : threads) {
            links.computeIfAbsent(t[0], k -> new ArrayList<>()).add(t[1]);
            links.computeIfAbsent(t[1], k -> new ArrayList<>()).add(t[0]);
        }
        for (Pin p : pins) {
            if (!live(p, roll) || p.card.clue() >= web.clues.size()) continue;
            byFact.computeIfAbsent(web.clues.get(p.card.clue()).fact(), k -> new ArrayList<>()).add(p.id);
        }
        Set<Integer> out = new HashSet<>();
        for (Map.Entry<Integer, List<Integer>> e : byFact.entrySet()) {
            int[] clues = web.facts.get(e.getKey()).clues();
            // every clue of it on the board...
            Set<Integer> have = new HashSet<>();
            for (int id : e.getValue()) have.add(find(id).card.clue());
            boolean all = true;
            for (int c : clues) all &= have.contains(c);
            if (!all) continue;
            // ...and one pin of each joined to the first, through any pins at all
            Set<Integer> reached = new HashSet<>();
            Deque<Integer> q = new ArrayDeque<>();
            int start = e.getValue().get(0);
            q.add(start);
            reached.add(start);
            while (!q.isEmpty()) for (int n : links.getOrDefault(q.poll(), List.of())) if (reached.add(n)) q.add(n);
            Set<Integer> joined = new HashSet<>();
            for (int id : e.getValue()) if (reached.contains(id)) joined.add(find(id).card.clue());
            boolean strung = true;
            for (int c : clues) strung &= joined.contains(c);
            if (strung) for (int id : e.getValue()) if (reached.contains(id)) out.add(id);
        }
        return out;
    }
}
