package com.jams.relicforge.core.sonance;

import com.jams.relicforge.core.data.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A Sonance relic's tuning library (the cornerstone's collection), kept on the relic stack: the tunings it has
 * learned, the ones it is still hearing, the chord its strike plays (indices into the learned list) and, at Mythic,
 * the resonance built toward the world's note.
 *
 * <p>Immutable: every change returns a new library. A tuning is learned once it has been heard {@code need} times;
 * a full library learns nothing new until one is forgotten (it still says what it heard).
 */
public record TuningLibrary(List<Tuning> learned, List<Tuning> hearing, List<Integer> chord, int resonance) {
    public static final TuningLibrary EMPTY = new TuningLibrary(List.of(), List.of(), List.of(), 0);
    /** At most this many half-heard tunings are kept; the oldest goes for a new one. */
    public static final int HEARING = 4;
    public static final int MAX_RESONANCE = 100;

    public TuningLibrary {
        learned = List.copyOf(learned);
        hearing = List.copyOf(hearing);
        List<Integer> c = new ArrayList<>();
        for (Integer i : chord) if (i != null && i >= 0 && i < learned.size() && !c.contains(i)) c.add(i);
        chord = List.copyOf(c);
        resonance = Math.max(0, Math.min(MAX_RESONANCE, resonance));
    }

    /** What hearing something came to. */
    public enum Heard {
        /** Heard again, not learned yet. */
        HEARING,
        /** Just learned. */
        LEARNED,
        /** Already in the library. */
        KNOWN,
        /** Would be learned, but the library is full. */
        FULL
    }

    public record Result(TuningLibrary library, Heard heard, Tuning tuning) {}

    public boolean isEmpty() {
        return learned.isEmpty() && hearing.isEmpty();
    }

    public int indexOf(String kind, String id) {
        for (int i = 0; i < learned.size(); i++) if (learned.get(i).same(kind, id)) return i;
        return -1;
    }

    public boolean knows(String kind, String id) {
        return indexOf(kind, id) >= 0;
    }

    /** The learned tunings the chord plays, in order. */
    public List<Tuning> chordTunings() {
        List<Tuning> out = new ArrayList<>();
        for (int i : chord) out.add(learned.get(i));
        return out;
    }

    /**
     * Hears {@code id} once more.
     *
     * @param need     hearings that teach it (1 with perfect pitch)
     * @param capacity how many tunings the library holds
     */
    public Result hear(String kind, String id, String name, int need, int capacity) {
        int known = indexOf(kind, id);
        if (known >= 0) {
            List<Tuning> l = new ArrayList<>(learned);
            l.set(known, l.get(known).heardAgain());
            return new Result(new TuningLibrary(l, hearing, chord, resonance), Heard.KNOWN, l.get(known));
        }
        List<Tuning> h = new ArrayList<>(hearing);
        Tuning t = null;
        for (int i = 0; i < h.size(); i++) {
            if (h.get(i).same(kind, id)) {
                t = h.remove(i).heardAgain();
                break;
            }
        }
        if (t == null) t = Tuning.of(kind, id, name);
        if (t.heard() >= Math.max(1, need)) {
            if (learned.size() >= capacity) {
                // Held at the edge of learning until there's room.
                h.add(new Tuning(t.kind(), t.id(), t.name(), t.note(), Math.max(1, need) - 1));
                while (h.size() > HEARING) h.remove(0);
                return new Result(new TuningLibrary(learned, h, chord, resonance), Heard.FULL, t);
            }
            List<Tuning> l = new ArrayList<>(learned);
            l.add(t);
            return new Result(new TuningLibrary(l, h, chord, resonance), Heard.LEARNED, t);
        }
        h.add(t);
        while (h.size() > HEARING) h.remove(0);
        return new Result(new TuningLibrary(learned, h, chord, resonance), Heard.HEARING, t);
    }

    /** Forgets learned tuning {@code index}; the chord keeps the others. */
    public TuningLibrary forget(int index) {
        if (index < 0 || index >= learned.size()) return this;
        List<Tuning> l = new ArrayList<>(learned);
        l.remove(index);
        List<Integer> c = new ArrayList<>();
        for (int i : chord) if (i != index) c.add(i > index ? i - 1 : i);
        return new TuningLibrary(l, hearing, c, resonance);
    }

    /** Puts tuning {@code index} in the chord, or takes it out; at most {@code max} notes (a full chord drops its first). */
    public TuningLibrary toggle(int index, int max) {
        if (index < 0 || index >= learned.size() || max <= 0) return this;
        List<Integer> c = new ArrayList<>(chord);
        if (c.contains(index)) c.remove(Integer.valueOf(index));
        else {
            c.add(index);
            while (c.size() > max) c.remove(0);
        }
        return new TuningLibrary(learned, hearing, c, resonance);
    }

    /** The chord as just this one note. */
    public TuningLibrary only(int index) {
        if (index < 0 || index >= learned.size()) return this;
        return new TuningLibrary(learned, hearing, List.of(index), resonance);
    }

    public TuningLibrary withChord(List<Integer> c) {
        return new TuningLibrary(learned, hearing, c, resonance);
    }

    /** The chord cut to {@code max} notes (a relic's rite can't play more). */
    public TuningLibrary within(int max) {
        return chord.size() <= max ? this : withChord(chord.subList(0, Math.max(0, max)));
    }

    public TuningLibrary resonate(int amount) {
        return new TuningLibrary(learned, hearing, chord, resonance + amount);
    }

    public TuningLibrary withResonance(int r) {
        return new TuningLibrary(learned, hearing, chord, r);
    }

    public boolean resonant() {
        return resonance >= MAX_RESONANCE;
    }

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Object> l = new ArrayList<>(), h = new ArrayList<>(), c = new ArrayList<>();
        for (Tuning t : learned) l.add(t.toMap());
        for (Tuning t : hearing) h.add(t.toMap());
        for (int i : chord) c.add((double) i);
        m.put("learned", l);
        if (!h.isEmpty()) m.put("hearing", h);
        if (!c.isEmpty()) m.put("chord", c);
        if (resonance > 0) m.put("resonance", (double) resonance);
        return Json.write(m);
    }

    public static TuningLibrary fromJson(String text) {
        if (text == null || text.isBlank()) return EMPTY;
        try {
            Map<String, Object> m = Json.parseObject(text);
            List<Tuning> l = new ArrayList<>(), h = new ArrayList<>();
            List<Integer> c = new ArrayList<>();
            if (m.get("learned") instanceof List<?> list) for (Object o : list) if (o instanceof Map<?, ?> tm) l.add(Tuning.fromMap(tm));
            if (m.get("hearing") instanceof List<?> list) for (Object o : list) if (o instanceof Map<?, ?> tm) h.add(Tuning.fromMap(tm));
            if (m.get("chord") instanceof List<?> list) for (Object o : list) if (o instanceof Number n) c.add(n.intValue());
            int r = m.get("resonance") instanceof Number n ? n.intValue() : 0;
            return new TuningLibrary(l, h, c, r);
        } catch (RuntimeException e) {
            return EMPTY;
        }
    }
}
