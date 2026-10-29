package com.jams.relicforge.core.leaf.ascend;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A player's Ascendancy for this run (kept with their New Leaf pages): the trials cleared, how far along the rest are,
 * and the nodes taken with the Marks they paid. A page turn starts it over (every Mark back, every blot dark again);
 * the capstones ever taken are kept, for the Paths that borrow from walked ones. Rules in {@link Ascends}.
 */
public final class AscendBook {
    private final List<String> taken = new ArrayList<>();
    private final Map<String, Integer> progress = new LinkedHashMap<>();
    private final Set<String> done = new LinkedHashSet<>();
    private final Set<String> capstones = new LinkedHashSet<>();

    /** The nodes taken this run, in the order taken. */
    public List<String> taken() {
        return Collections.unmodifiableList(taken);
    }

    public boolean has(String id) {
        return taken.contains(id);
    }

    /** How far each trial not yet cleared has come. */
    public Map<String, Integer> progress() {
        return Collections.unmodifiableMap(progress);
    }

    public int progress(String trial) {
        return progress.getOrDefault(trial, 0);
    }

    /** The trials cleared this run, in the order cleared. */
    public Set<String> done() {
        return Collections.unmodifiableSet(done);
    }

    public boolean cleared(String trial) {
        return done.contains(trial);
    }

    /** Every capstone ever taken, on any page. */
    public Set<String> capstones() {
        return Collections.unmodifiableSet(capstones);
    }

    void take(String id, boolean capstone) {
        if (!taken.contains(id)) taken.add(id);
        if (capstone) capstones.add(id);
    }

    void advance(String trial, int to) {
        if (to <= 0) progress.remove(trial);
        else progress.put(trial, to);
    }

    void clear(String trial) {
        progress.remove(trial);
        done.add(trial);
    }

    /** A fresh page: a fresh Ascendancy (the capstones remembered). */
    public void newRun() {
        taken.clear();
        progress.clear();
        done.clear();
    }

    /** Blank again (the test command). */
    public void clear() {
        newRun();
        capstones.clear();
    }

    /** Loads a book back (from a save). */
    public void restore(List<String> took, Map<String, Integer> along, Set<String> cleared, Set<String> kept) {
        clear();
        for (String t : took) if (!taken.contains(t)) taken.add(t);
        along.forEach((k, v) -> { if (v > 0) progress.put(k, v); });
        done.addAll(cleared);
        progress.keySet().removeAll(done);
        capstones.addAll(kept);
    }

    public void copyFrom(AscendBook o) {
        restore(o.taken, o.progress, o.done, o.capstones);
    }
}
