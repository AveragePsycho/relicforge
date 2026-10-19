package com.jams.relicforge.core.mimicry;

import com.jams.relicforge.core.data.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A Mimicry relic's library (rf443): every move it has copied, oldest first, which of them are readied to cast (in
 * order) and which readied copy a plain cast fires next. Kept on the relic stack as JSON, so it travels with the
 * relic. Immutable: every change returns a new library.
 *
 * <p>Boss trophies sit beside the library's count ({@link MimicryRules#TROPHIES} of them) and are never forgotten to
 * make room for a mob's move; when a new copy overflows the library, the oldest copy that isn't readied goes.
 */
public record Library(List<Technique> techniques, List<String> readiedIds, int next) {

    public static final Library EMPTY = new Library(List.of(), List.of(), 0);

    public Library {
        techniques = List.copyOf(techniques);
        List<String> ok = new ArrayList<>();
        for (String id : readiedIds) if (!ok.contains(id) && techniques.stream().anyMatch(t -> t.id().equals(id))) ok.add(id);
        readiedIds = List.copyOf(ok);
        next = ok.isEmpty() ? 0 : Math.floorMod(next, ok.size());
    }

    public boolean isEmpty() {
        return techniques.isEmpty();
    }

    public Technique get(String id) {
        for (Technique t : techniques) if (t.id().equals(id)) return t;
        return null;
    }

    public int indexOf(String id) {
        for (int i = 0; i < techniques.size(); i++) if (techniques.get(i).id().equals(id)) return i;
        return -1;
    }

    public boolean has(String id) {
        return get(id) != null;
    }

    public boolean isReadied(String id) {
        return readiedIds.contains(id);
    }

    /** The readied copies, in the order a sneak-cast steps through them. */
    public List<Technique> readied() {
        List<Technique> out = new ArrayList<>();
        for (String id : readiedIds) out.add(get(id));
        return out;
    }

    /** The copy a plain cast fires, or null with nothing readied. */
    public Technique current() {
        return readiedIds.isEmpty() ? null : get(readiedIds.get(next));
    }

    /** The next readied copy becomes the current one (a sneak-cast steps on, then fires it). */
    public Library advance() {
        return readiedIds.isEmpty() ? this : new Library(techniques, readiedIds, next + 1);
    }

    public Library withNext(int n) {
        return new Library(techniques, readiedIds, n);
    }

    /** Copies counted against the library's size (trophies aren't). */
    public int counted() {
        return (int) techniques.stream().filter(t -> !t.trophy()).count();
    }

    public int trophies() {
        return (int) techniques.stream().filter(Technique::trophy).count();
    }

    public int fusedCount() {
        return (int) techniques.stream().filter(Technique::fused).count();
    }

    /**
     * {@code t} copied (or, already known, seen again: its mastery grows by one). A new copy is readied if there's
     * room, and the library is trimmed to {@code spec}.
     */
    public Library learn(Technique t, MimicrySpec spec) {
        Technique known = get(t.id());
        if (known != null) return practised(t.id());
        List<Technique> ts = new ArrayList<>(techniques);
        ts.add(t.withMastery(0));
        List<String> ready = new ArrayList<>(readiedIds);
        if (ready.size() < spec.readied()) ready.add(t.id());
        return new Library(ts, ready, next).within(spec, t.id());
    }

    /** {@code id} cast or seen again: one more mastery. */
    public Library practised(String id) {
        List<Technique> ts = new ArrayList<>(techniques);
        int i = indexOf(id);
        if (i < 0) return this;
        ts.set(i, ts.get(i).withMastery(ts.get(i).mastery() + 1));
        return new Library(ts, readiedIds, next);
    }

    /** Readies or puts away {@code id}; readying past {@code spec.readied()} is refused. */
    public Library withReady(String id, boolean on, MimicrySpec spec) {
        if (!has(id) || on == isReadied(id)) return this;
        List<String> ready = new ArrayList<>(readiedIds);
        if (on) {
            if (ready.size() >= spec.readied()) return this;
            ready.add(id);
        } else {
            ready.remove(id);
        }
        return new Library(techniques, ready, next);
    }

    public Library forget(String id) {
        if (!has(id)) return this;
        List<Technique> ts = new ArrayList<>(techniques);
        ts.removeIf(t -> t.id().equals(id));
        List<String> ready = new ArrayList<>(readiedIds);
        ready.remove(id);
        return new Library(ts, ready, next);
    }

    /** Adds a fused copy (Mythic), if there's room for one more and it isn't already there. */
    public Library withFused(Technique fused, MimicrySpec spec) {
        if (!spec.fuse() || !fused.fused() || has(fused.id()) || fusedCount() >= MimicryRules.FUSED_MAX) return this;
        return learn(fused, spec);
    }

    /** Trimmed to {@code spec}: readied copies to its count, then the oldest copies past its size, sparing {@code keep}. */
    public Library within(MimicrySpec spec, String keep) {
        List<Technique> ts = new ArrayList<>(techniques);
        List<String> ready = new ArrayList<>(readiedIds);
        while (ready.size() > spec.readied()) ready.remove(ready.size() - 1);
        while (count(ts, false) > spec.library()) {
            if (!dropOldest(ts, ready, false, keep)) break;
        }
        while (count(ts, true) > MimicryRules.TROPHIES) {
            if (!dropOldest(ts, ready, true, keep)) break;
        }
        return new Library(ts, ready, next);
    }

    public Library within(MimicrySpec spec) {
        return within(spec, "");
    }

    private static int count(List<Technique> ts, boolean trophies) {
        return (int) ts.stream().filter(t -> t.trophy() == trophies).count();
    }

    /** Drops the oldest copy of the kind that isn't readied, else the oldest readied one; false if none can go. */
    private static boolean dropOldest(List<Technique> ts, List<String> ready, boolean trophies, String keep) {
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < ts.size(); i++) {
                Technique t = ts.get(i);
                if (t.trophy() != trophies || t.id().equals(keep) || (pass == 0 && ready.contains(t.id()))) continue;
                ts.remove(i);
                ready.remove(t.id());
                return true;
            }
        }
        return false;
    }

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Object> list = new ArrayList<>();
        for (Technique t : techniques) list.add(t.toMap());
        m.put("techniques", list);
        m.put("readied", readiedIds);
        m.put("next", (double) next);
        return Json.write(m);
    }

    public static Library fromJson(String text) {
        if (text == null || text.isBlank()) return EMPTY;
        try {
            Map<String, Object> m = Json.parseObject(text);
            List<Technique> ts = new ArrayList<>();
            if (m.get("techniques") instanceof List<?> l) for (Object o : l) if (o instanceof Map<?, ?> tm) ts.add(Technique.fromMap(tm));
            List<String> ready = new ArrayList<>();
            if (m.get("readied") instanceof List<?> l) for (Object o : l) if (o != null) ready.add(String.valueOf(o));
            int next = m.get("next") instanceof Number n ? n.intValue() : 0;
            return new Library(ts, ready, next);
        } catch (RuntimeException e) {
            return EMPTY;
        }
    }
}
